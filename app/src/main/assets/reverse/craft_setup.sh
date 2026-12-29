#!/bin/sh
# AgentMT: install or update Craft Anything from its prebuilt Linux release, inside Ubuntu Linux.
# Clean-room setup script written for AgentMT. Placeholders are filled in by the app.
# Progress markers: @@STEP i/N title   @@WARN text   @@FAIL text   @@RETRY n   @@DONE
set -u

MODE="@MODE@"
N=5
STATE=/var/lib/agentmt
PROG=$STATE/craft_progress
CUR=0
DONE=0
mkdir -p "$STATE" /root/work/craft_out
rm -f "$STATE/craft_ready"
: > "$PROG"

say() { printf '%s\n' "$*"; printf '%s\n' "$*" >> "$PROG"; }
step() { CUR=$1; say "@@STEP $1/$N $2"; }
warn() { say "@@WARN $*"; }
fail() { say "@@FAIL $*"; exit 1; }
on_exit() {
  rc=$?
  if [ "$DONE" != 1 ]; then
    if ! grep -q '^@@FAIL' "$PROG" 2>/dev/null; then
      say "@@FAIL Setup stopped at step $CUR (exit $rc). Tap Retry: finished downloads are kept and resume."
    fi
  fi
}
trap on_exit EXIT

export DEBIAN_FRONTEND=noninteractive
export HOME=/root
export PATH=/usr/local/bin:/opt/node/bin:/usr/sbin:/usr/bin:/sbin:/bin:/usr/local/sbin
export LANG=C.UTF-8

case "$(uname -m)" in
  aarch64|arm64) ARCH=aarch64 ;;
  x86_64|amd64)  ARCH=x86_64 ;;
  *) fail "Unsupported CPU architecture: $(uname -m)" ;;
esac

dl() {
  url=$1; out=$2
  mkdir -p "$(dirname "$out")"
  if command -v aria2c >/dev/null 2>&1; then
    aria2c --async-dns=false -x16 -s16 -k2M -c --max-tries=5 --retry-wait=3 --console-log-level=warn --summary-interval=0 \
      --file-allocation=none -d "$(dirname "$out")" -o "$(basename "$out")" "$url" && return 0
    echo "aria2 failed, falling back to curl"
  fi
  curl -fL -sS --retry 5 --retry-delay 3 -C - -o "$out" "$url"
}

# ---------------------------------------------------------------- 1
step 1 "Updating package lists"
apt-get update || fail "apt-get update failed. Check the internet connection, then retry."

# ---------------------------------------------------------------- 2
step 2 "Installing base packages and runtime libraries"
apt-get install -y --no-install-recommends ca-certificates curl jq xz-utils tar gzip procps unzip python3 aria2 file \
  || fail "Could not install the base packages with apt."
for P in libxkbcommon0 libx11-6 libgl1 libwayland-client0 libxrandr2 libxi6 libfontconfig1 libfreetype6; do
  apt-get install -y --no-install-recommends "$P" >/dev/null 2>&1 || true
done

# ---------------------------------------------------------------- 3
step 3 "Downloading the newest Craft Anything release ($ARCH)"
INFO=$(curl -fsSL --retry 3 https://api.github.com/repos/storytold/craft-anything/releases/latest | python3 -c '
import json, sys, re
arch = sys.argv[1]
try:
    r = json.load(sys.stdin)
except Exception:
    sys.exit(1)
tag = r.get("tag_name", "")
tar = sums = digest = ""
for a in r.get("assets", []):
    n = a.get("name", "")
    if not tar and re.search(r"linux-" + arch + r"\.tar\.gz$", n):
        tar = a.get("browser_download_url", "")
        digest = a.get("digest") or ""
    if n == "SHA256SUMS.txt":
        sums = a.get("browser_download_url", "")
print(tag)
print(tar)
print(digest)
print(sums)
' "$ARCH") || fail "Could not query GitHub for the newest Craft Anything release (offline or rate limited)."
TAG=$(printf '%s\n' "$INFO" | sed -n 1p)
URL=$(printf '%s\n' "$INFO" | sed -n 2p)
DIGEST=$(printf '%s\n' "$INFO" | sed -n 3p)
SUMS=$(printf '%s\n' "$INFO" | sed -n 4p)
[ -n "$TAG" ] && [ -n "$URL" ] || fail "The newest release has no linux-$ARCH archive."
echo "release $TAG: $(basename "$URL")"
DIR="/opt/craft-anything-$TAG"
if [ -d "$DIR" ] && [ -n "$(find "$DIR" -type f -perm -u+x -name 'craft-anything*' 2>/dev/null | head -n1)" ]; then
  echo "$TAG is already downloaded"
else
  rm -f /tmp/agentmt-craft.tar.gz
  dl "$URL" /tmp/agentmt-craft.tar.gz || fail "Craft Anything download failed. Check the internet and retry."
  WANT=""
  case "$DIGEST" in sha256:*) WANT=${DIGEST#sha256:} ;; esac
  if [ -z "$WANT" ] && [ -n "$SUMS" ]; then
    WANT=$(curl -fsSL --retry 3 "$SUMS" 2>/dev/null | grep " $(basename "$URL")\$" | awk '{print $1}' | head -n1)
  fi
  if [ -n "$WANT" ]; then
    printf '%s  %s\n' "$WANT" /tmp/agentmt-craft.tar.gz | sha256sum -c - \
      || { rm -f /tmp/agentmt-craft.tar.gz; fail "SHA-256 of the Craft Anything download did not match. Retry."; }
  else
    warn "No checksum was published for this download, so it could not be verified."
  fi
  rm -rf "$DIR"; mkdir -p "$DIR"
  tar -xzf /tmp/agentmt-craft.tar.gz -C "$DIR" || { rm -f /tmp/agentmt-craft.tar.gz; fail "Could not unpack the Craft Anything archive."; }
  rm -f /tmp/agentmt-craft.tar.gz
fi
ln -sfn "$DIR" /opt/craft-anything
for d in /opt/craft-anything-*; do
  [ -d "$d" ] && [ "$(readlink -f "$d")" != "$(readlink -f /opt/craft-anything)" ] && rm -rf "$d"
done

# ---------------------------------------------------------------- 4
step 4 "Creating the craft-anything-cli command"
BIN=$(find "$DIR" -type f -name craft-anything-cli -perm -u+x 2>/dev/null | head -n1)
KIND=cli
if [ -z "$BIN" ]; then
  BIN=$(find "$DIR" -type f -name craft-anything -perm -u+x 2>/dev/null | head -n1)
  KIND=app
fi
if [ -z "$BIN" ]; then
  BIN=$(find "$DIR" -type f -name 'craft-anything*' 2>/dev/null | while read -r f; do file "$f" 2>/dev/null | grep -q ELF && echo "$f"; done | head -n1)
  if [ -n "$BIN" ]; then
    chmod +x "$BIN"
    case "$(basename "$BIN")" in *cli*) KIND=cli ;; *) KIND=app ;; esac
  fi
fi
[ -n "$BIN" ] || fail "The release archive has no runnable Craft Anything program for this CPU."
chmod +x "$BIN"
MISSING=$(ldd "$BIN" 2>/dev/null | grep "not found" | awk '{print $1}' | tr '\n' ' ')
[ -n "$MISSING" ] && warn "Missing system libraries: $MISSING"
{
  echo '#!/bin/sh'
  echo 'export PATH=/usr/local/bin:/opt/node/bin:$PATH'
  echo '[ -f /var/lib/agentmt/rea.env ] && . /var/lib/agentmt/rea.env'
  echo 'unset DISPLAY WAYLAND_DISPLAY'
  if [ "$KIND" = app ]; then
    printf 'exec "%s" --cli "$@"\n' "$BIN"
  else
    printf 'exec "%s" "$@"\n' "$BIN"
  fi
} > /usr/local/bin/craft-anything-cli
chmod +x /usr/local/bin/craft-anything-cli

# ---------------------------------------------------------------- 5
step 5 "Verifying Craft Anything"
VER=$(timeout 120 craft-anything-cli --version 2>&1 | head -n1)
[ -n "$VER" ] || fail "craft-anything-cli did not start. See the setup log."
echo "version: $VER"
case "$VER" in
  *"error while loading shared libraries"*|*"not found"*|*"cannot execute"*|*"Exec format"*)
    fail "craft-anything-cli cannot run on this Android Linux: $VER" ;;
esac
timeout 300 craft-anything-cli doctor > "$STATE/craft_doctor.txt" 2>&1 || true
{
  echo "craft-anything: $VER"
  echo "release: $TAG"
  echo "command: $KIND"
  if grep -q GHIDRA_INSTALL_DIR "$STATE/rea.env" 2>/dev/null; then
    echo "ghidra: shared from REA install"
  else
    echo "ghidra: not installed (install REA with the native engine to enable Deep mode)"
  fi
} > "$STATE/craft_ready"
DONE=1
say "@@DONE"
