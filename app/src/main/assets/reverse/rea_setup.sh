#!/bin/sh
# AgentMT: install or update REA (the npm package rea-agents) inside Ubuntu Linux.
# Clean-room setup script written for AgentMT. Placeholders are filled in by the app.
# Progress markers written to stdout and /var/lib/agentmt/rea_progress:
#   @@STEP i/N title   @@WARN text   @@FAIL text   @@RETRY n   @@DONE
set -u

MODE="@MODE@"
WANT_JADX="@JADX@"
WANT_GHIDRA="@GHIDRA@"
WANT_EXTRAS="@EXTRAS@"
N=9
STATE=/var/lib/agentmt
PROG=$STATE/rea_progress
CUR=0
DONE=0
mkdir -p "$STATE" /root/work/rea_out
rm -f "$STATE/rea_ready"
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
  aarch64|arm64) NODE_ARCH=arm64; GHIDRA_OS=linux_arm_64 ;;
  x86_64|amd64)  NODE_ARCH=x64;   GHIDRA_OS=linux_x86_64 ;;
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
step 2 "Installing base packages"
apt-get install -y --no-install-recommends ca-certificates curl xz-utils procps jq git unzip zip python3 make g++ aria2 file tar gzip \
  || fail "Could not install the base packages with apt."

# Resolve the newest Ghidra 12.1.x release and start its download in the background while the rest installs.
G_URL=""; G_DIGEST=""; GPID=""
resolve_ghidra() {
  curl -fsSL --retry 3 "https://api.github.com/repos/NationalSecurityAgency/ghidra/releases?per_page=30" | python3 -c '
import json, sys, re
try:
    rel = json.load(sys.stdin)
except Exception:
    sys.exit(1)
best = None
for r in rel:
    m = re.match(r"Ghidra_(12\.1\.\d+)_build$", r.get("tag_name", ""))
    if not m or r.get("prerelease") or r.get("draft"):
        continue
    v = tuple(int(x) for x in m.group(1).split("."))
    for a in r.get("assets", []):
        if re.match(r"ghidra_.*_PUBLIC_.*\.zip$", a.get("name", "")):
            if best is None or v > best[0]:
                best = (v, a["browser_download_url"], a.get("digest") or "")
if best:
    print(best[1])
    print(best[2])
'
}
if [ "$WANT_GHIDRA" = 1 ]; then
  GH_OUT=$(resolve_ghidra || true)
  G_URL=$(printf '%s\n' "$GH_OUT" | sed -n 1p)
  G_DIGEST=$(printf '%s\n' "$GH_OUT" | sed -n 2p)
  if [ -n "$G_URL" ]; then
    G_TOP=$(basename "$G_URL" | sed 's/_[0-9]\{8\}\.zip$//')
    if [ ! -d "/opt/$G_TOP/Ghidra" ]; then
      echo "Pre-downloading $(basename "$G_URL") in the background"
      rm -f /tmp/agentmt-ghidra.zip
      ( dl "$G_URL" /tmp/agentmt-ghidra.zip ) &
      GPID=$!
    fi
  fi
fi

# ---------------------------------------------------------------- 3
step 3 "Installing Node.js 22+"
ver_ge() { [ "$(printf '%s\n%s\n' "$2" "$1" | sort -V | head -n1)" = "$2" ]; }
node_ok() {
  command -v node >/dev/null 2>&1 || return 1
  v=$(node -v 2>/dev/null | sed 's/^v//')
  maj=${v%%.*}
  [ -n "$v" ] || return 1
  case "$maj" in
    22) ver_ge "$v" 22.23.4 ;;
    24) ver_ge "$v" 24.22.1 ;;
    *)  [ "$maj" -ge 26 ] 2>/dev/null && ver_ge "$v" 26.12.1 ;;
  esac
}
install_node() {
  for MAJ in 24 26 22; do
    BASE="https://nodejs.org/dist/latest-v$MAJ.x"
    SUMS=$(curl -fsSL --retry 3 "$BASE/SHASUMS256.txt") || continue
    LINE=$(printf '%s\n' "$SUMS" | grep " node-v[0-9.]*-linux-$NODE_ARCH.tar.xz\$" | head -n1)
    [ -n "$LINE" ] || continue
    FILE=${LINE##* }
    SUM=${LINE%% *}
    V=${FILE#node-v}; V=${V%%-*}
    case "$MAJ" in 24) MIN=24.22.1 ;; 26) MIN=26.12.1 ;; *) MIN=22.23.4 ;; esac
    ver_ge "$V" "$MIN" || { echo "Skipping Node $V (older than $MIN)"; continue; }
    if [ -x "/opt/node-v$V/bin/node" ]; then
      ln -sfn "/opt/node-v$V" /opt/node
      return 0
    fi
    echo "Downloading $FILE"
    rm -f /tmp/agentmt-node.tar.xz
    dl "$BASE/$FILE" /tmp/agentmt-node.tar.xz || continue
    printf '%s  %s\n' "$SUM" /tmp/agentmt-node.tar.xz | sha256sum -c - || { rm -f /tmp/agentmt-node.tar.xz; continue; }
    rm -rf "/opt/node-v$V"; mkdir -p "/opt/node-v$V"
    tar -xJf /tmp/agentmt-node.tar.xz -C "/opt/node-v$V" --strip-components=1 || { rm -f /tmp/agentmt-node.tar.xz; continue; }
    rm -f /tmp/agentmt-node.tar.xz
    ln -sfn "/opt/node-v$V" /opt/node
    return 0
  done
  return 1
}
if [ "$MODE" = update ] || ! node_ok; then
  install_node || fail "Could not download a Node.js release that REA supports. Check the internet and retry."
fi
for B in node npm npx; do ln -sfn "/opt/node/bin/$B" "/usr/local/bin/$B"; done
for d in /opt/node-v*; do
  [ -d "$d" ] && [ "$(readlink -f "$d")" != "$(readlink -f /opt/node)" ] && rm -rf "$d"
done
hash -r 2>/dev/null || true
node_ok || fail "Node.js is installed but its version is not supported by REA ($(node -v 2>&1))."
echo "node $(node -v) npm $(npm -v)"

# ---------------------------------------------------------------- 4
step 4 "Installing REA CLI from npm (rea-agents)"
REA_PREFIX=/opt/rea-npm
mkdir -p "$REA_PREFIX"
export NPM_CONFIG_PREFIX="$REA_PREFIX"
export NPM_CONFIG_CACHE=/root/.npm
NPM_FLAGS="--no-fund --no-audit --loglevel=error --fetch-retries=5 --fetch-timeout=120000"
if ! npm install -g rea-agents@latest $NPM_FLAGS; then
  warn "npm install with build scripts failed; retrying with --ignore-scripts (some optional Frida runtime helpers may be unavailable)."
  npm install -g rea-agents@latest --ignore-scripts $NPM_FLAGS || fail "npm could not install rea-agents. Check the internet and free storage, then retry."
fi
[ -x "$REA_PREFIX/bin/rea" ] || fail "The rea command is missing after npm install."
cat > /usr/local/bin/rea <<'WRAPPER'
#!/bin/sh
export PATH=/usr/local/bin:/opt/node/bin:$PATH
[ -f /var/lib/agentmt/rea.env ] && . /var/lib/agentmt/rea.env
exec /opt/rea-npm/bin/rea "$@"
WRAPPER
chmod +x /usr/local/bin/rea

# ---------------------------------------------------------------- 5
JH=""
step 5 "Installing JDK for APK and native engines"
if [ "$WANT_JADX" = 1 ] || [ "$WANT_GHIDRA" = 1 ]; then
  apt-get install -y --no-install-recommends openjdk-21-jdk-headless >/dev/null 2>&1 \
    || apt-get install -y --no-install-recommends openjdk-25-jdk-headless >/dev/null 2>&1 \
    || apt-get install -y --no-install-recommends openjdk-17-jdk-headless >/dev/null 2>&1 \
    || warn "Could not install a JDK with apt. APK and Ghidra engines may be unavailable."
  for J in /usr/lib/jvm/java-21-openjdk-* /usr/lib/jvm/java-25-openjdk-* /usr/lib/jvm/java-17-openjdk-*; do
    if [ -x "$J/bin/javac" ] && [ -x "$J/bin/java" ]; then JH=$J; break; fi
  done
  [ -n "$JH" ] && echo "JAVA_HOME=$JH"
else
  echo "skipped (APK and native engines are off)"
fi

# ---------------------------------------------------------------- 6
JAR=""
step 6 "Setting up Android APK engine (JADX headless MCP)"
if [ "$WANT_JADX" = 1 ]; then
  JAR_DIR=/opt/rea-android
  JAR_FILE=$JAR_DIR/jadx-headless-mcp-0.7.1-all.jar
  JAR_SHA=6e5eacf500b64292bfb73c49797c1958f6ee44646e43e868039ae7feb573ff75
  JAR_URL=https://github.com/1013503897/jadx-headless-mcp/releases/download/v0.7.1/jadx-headless-mcp-0.7.1-all.jar
  mkdir -p "$JAR_DIR"
  if printf '%s  %s\n' "$JAR_SHA" "$JAR_FILE" | sha256sum -c - >/dev/null 2>&1; then
    echo "JADX engine already present"
    JAR=$JAR_FILE
  else
    rm -f "$JAR_FILE.part"
    if dl "$JAR_URL" "$JAR_FILE.part" && printf '%s  %s\n' "$JAR_SHA" "$JAR_FILE.part" | sha256sum -c - >/dev/null 2>&1; then
      mv -f "$JAR_FILE.part" "$JAR_FILE"
      JAR=$JAR_FILE
    else
      rm -f "$JAR_FILE.part"
      warn "JADX engine download failed or checksum mismatch. APK analysis will be unavailable."
    fi
  fi
else
  echo "skipped"
fi

# ---------------------------------------------------------------- 7
GHIDRA_DIR=""; DEC_OK=0
step 7 "Setting up native binary engine (Ghidra)"
if [ "$WANT_GHIDRA" = 1 ]; then
  if [ -z "$G_URL" ]; then
    GH_OUT=$(resolve_ghidra || true)
    G_URL=$(printf '%s\n' "$GH_OUT" | sed -n 1p)
    G_DIGEST=$(printf '%s\n' "$GH_OUT" | sed -n 2p)
  fi
  if [ -z "$G_URL" ]; then
    warn "Could not find a Ghidra 12.1.x release on GitHub. Native binary analysis will be unavailable."
  else
    G_NAME=$(basename "$G_URL")
    G_TOP=$(printf '%s' "$G_NAME" | sed 's/_[0-9]\{8\}\.zip$//')
    if [ ! -d "/opt/$G_TOP/Ghidra" ]; then
      if [ -n "$GPID" ]; then
        echo "Waiting for the background Ghidra download"
        wait "$GPID" 2>/dev/null || true
      fi
      if [ ! -s /tmp/agentmt-ghidra.zip ]; then
        rm -f /tmp/agentmt-ghidra.zip
        dl "$G_URL" /tmp/agentmt-ghidra.zip || warn "Ghidra download failed."
      fi
      if [ -s /tmp/agentmt-ghidra.zip ]; then
        case "$G_DIGEST" in
          sha256:*)
            printf '%s  %s\n' "${G_DIGEST#sha256:}" /tmp/agentmt-ghidra.zip | sha256sum -c - >/dev/null 2>&1 \
              || { rm -f /tmp/agentmt-ghidra.zip; warn "Ghidra checksum mismatch. Retry the setup."; }
            ;;
        esac
      fi
      if [ -s /tmp/agentmt-ghidra.zip ]; then
        rm -rf /opt/agentmt-ghidra-unpack; mkdir -p /opt/agentmt-ghidra-unpack
        if unzip -q /tmp/agentmt-ghidra.zip -d /opt/agentmt-ghidra-unpack; then
          rm -f /tmp/agentmt-ghidra.zip
          rm -rf "/opt/$G_TOP"
          if mv "/opt/agentmt-ghidra-unpack/$G_TOP" "/opt/$G_TOP"; then :; else warn "Unexpected Ghidra archive layout."; fi
        else
          rm -f /tmp/agentmt-ghidra.zip
          warn "Could not unpack Ghidra."
        fi
        rm -rf /opt/agentmt-ghidra-unpack
      fi
    fi
    if [ -d "/opt/$G_TOP/Ghidra" ]; then
      ln -sfn "/opt/$G_TOP" /opt/ghidra
      GHIDRA_DIR=/opt/ghidra
      for d in /opt/ghidra_*_PUBLIC; do
        [ -d "$d" ] && [ "$(readlink -f "$d")" != "$(readlink -f "$GHIDRA_DIR")" ] && rm -rf "$d"
      done
      MINJ=$(sed -n 's/^application\.java\.min=//p' "$GHIDRA_DIR/Ghidra/application.properties" 2>/dev/null | tr -d '\r' | head -n1)
      if [ -n "$MINJ" ]; then
        CURJ=""
        [ -n "$JH" ] && CURJ=$("$JH/bin/java" -version 2>&1 | sed -n '1s/.*"\([0-9]*\)[."].*/\1/p')
        if [ -z "$CURJ" ] || [ "$CURJ" -lt "$MINJ" ] 2>/dev/null; then
          apt-get install -y --no-install-recommends "openjdk-$MINJ-jdk-headless" >/dev/null 2>&1 \
            || warn "Ghidra needs JDK $MINJ+ but apt could not install openjdk-$MINJ-jdk-headless."
          for J in /usr/lib/jvm/java-$MINJ-openjdk-*; do
            if [ -x "$J/bin/javac" ]; then JH=$J; break; fi
          done
        fi
      fi
      DEC="$GHIDRA_DIR/Ghidra/Features/Decompiler/os/$GHIDRA_OS/decompile"
      ALT="$GHIDRA_DIR/Ghidra/Features/Decompiler/build/os/$GHIDRA_OS/decompile"
      if [ -x "$DEC" ] || [ -x "$ALT" ]; then
        DEC_OK=1
      else
        echo "Building the Ghidra native decompiler for $GHIDRA_OS (this can take 10-30 minutes)"
        apt-get install -y --no-install-recommends build-essential bison flex zlib1g-dev >/dev/null 2>&1 \
          || warn "Could not install build tools for the Ghidra decompiler."
        CPP="$GHIDRA_DIR/Ghidra/Features/Decompiler/src/decompile/cpp"
        GLOG="$STATE/ghidra_build.log"
        : > "$GLOG"
        BUILT=0
        for SPEC in "-j2:g++" "-j1:g++" "-j1:g++-14" "-j1:g++-14 -include cstdint"; do
          JOBS=${SPEC%%:*}; COMP=${SPEC#*:}
          command -v "${COMP%% *}" >/dev/null 2>&1 || continue
          ( cd "$CPP" && make clean >/dev/null 2>&1 || true; echo "attempt $JOBS CXX=$COMP" >> "$GLOG"; make $JOBS ghidra_opt CXX="$COMP" ARCH_TYPE= >> "$GLOG" 2>&1 ) \
            && [ -x "$CPP/ghidra_opt" ] && { BUILT=1; break; }
        done
        if [ "$BUILT" = 1 ]; then
          mkdir -p "$(dirname "$DEC")"
          install -m 755 "$CPP/ghidra_opt" "$DEC" && DEC_OK=1
        else
          warn "Ghidra decompiler build failed; see $GLOG. APK, JavaScript, .NET and other engines still work."
        fi
      fi
    fi
  fi
else
  echo "skipped"
fi

# ---------------------------------------------------------------- 8
EXTRAS_OK=""
step 8 "Installing extra tools REA can drive"
if [ "$WANT_EXTRAS" = 1 ]; then
  echo "wireshark-common wireshark-common/install-setuid boolean false" | debconf-set-selections 2>/dev/null || true
  for P in binutils rizin gdb wabt tshark sigrok-cli binwalk apktool android-tools-adb python3-pip python3-venv; do
    if apt-get install -y --no-install-recommends "$P" >/dev/null 2>&1; then
      EXTRAS_OK="$EXTRAS_OK $P"
    else
      warn "apt package $P is not available here; skipped."
    fi
  done
  apt-get install -y --no-install-recommends python3-dev libffi-dev libssl-dev pkg-config >/dev/null 2>&1 || true
  for PY in pwntools mitmproxy unblob; do
    if pip3 show "$PY" >/dev/null 2>&1 || pip3 install --break-system-packages --ignore-installed -q "$PY" >"$STATE/pip_$PY.log" 2>&1; then
      EXTRAS_OK="$EXTRAS_OK $PY"
    else
      warn "pip package $PY failed to install; see $STATE/pip_$PY.log"
    fi
  done
  if ! command -v rizin >/dev/null 2>&1; then
    RZ_URL=$(curl -fsSL --retry 3 https://api.github.com/repos/rizinorg/rizin/releases/latest 2>/dev/null | python3 -c '
import json, sys, re
arch = sys.argv[1]
try:
    r = json.load(sys.stdin)
except Exception:
    sys.exit(0)
for a in r.get("assets", []):
    n = a.get("name", "")
    if n.endswith((".tar.xz", ".tar.gz")) and "static" in n and arch in n:
        print(a.get("browser_download_url", ""))
        break
' "$(uname -m)" 2>/dev/null || true)
    if [ -n "$RZ_URL" ]; then
      rm -f /tmp/agentmt-rizin.tar
      if dl "$RZ_URL" /tmp/agentmt-rizin.tar; then
        rm -rf /opt/rizin && mkdir -p /opt/rizin
        case "$RZ_URL" in
          *.tar.xz) tar -xJf /tmp/agentmt-rizin.tar -C /opt/rizin ;;
          *) tar -xzf /tmp/agentmt-rizin.tar -C /opt/rizin ;;
        esac
        RZ_BIN=$(find /opt/rizin -type f -name rizin -perm -u+x 2>/dev/null | head -n1)
        [ -n "$RZ_BIN" ] && ln -sfn "$RZ_BIN" /usr/local/bin/rizin
      fi
      rm -f /tmp/agentmt-rizin.tar
    fi
  fi
  if command -v rizin >/dev/null 2>&1; then
    case " $EXTRAS_OK " in *" rizin "*) ;; *) EXTRAS_OK="$EXTRAS_OK rizin" ;; esac
  else
    warn "rizin could not be installed; other extras still work."
  fi
else
  echo "skipped"
fi

# ---------------------------------------------------------------- 9
step 9 "Writing configuration and health report"
MEM=$(awk '/MemTotal/ {print int($2/1024)}' /proc/meminfo 2>/dev/null)
[ -n "$MEM" ] || MEM=2048
HEAP=$((MEM * 40 / 100))
[ "$HEAP" -gt 4096 ] && HEAP=4096
[ "$HEAP" -lt 1024 ] && HEAP=1024
{
  echo "# AgentMT REA environment (written by setup)"
  [ -n "$JH" ] && echo "export JAVA_HOME=$JH"
  [ -n "$JAR" ] && echo "export REA_JADX_MCP_JAR=$JAR"
  [ -n "$GHIDRA_DIR" ] && echo "export GHIDRA_INSTALL_DIR=$GHIDRA_DIR"
  echo "export GHIDRA_HEADLESS_MAXMEM=${HEAP}M"
  echo "export REA_JADX_HEAP_MIB=$HEAP"
  [ -n "$(command -v tshark 2>/dev/null)" ] && echo "export REA_TSHARK_COMMAND=$(command -v tshark)"
  [ -n "$(command -v sigrok-cli 2>/dev/null)" ] && echo "export REA_SIGROK_COMMAND=$(command -v sigrok-cli)"
  [ -n "$(command -v wasm2wat 2>/dev/null)" ] && echo "export REA_WABT_BIN_DIRECTORY=$(dirname "$(command -v wasm2wat)")"
  echo "export REA_GHIDRA_STARTUP_TIMEOUT_MS=1800000"
  echo "export REA_JADX_OPERATION_TIMEOUT_MS=600000"
} > "$STATE/rea.env"

REA_VER=$(rea --version 2>&1 | tail -n1)
[ -n "$REA_VER" ] || fail "rea did not start (no version output). See the setup log."
echo "rea $REA_VER"
timeout 300 rea doctor --json > "$STATE/rea_doctor.json" 2> "$STATE/rea_doctor.err" || true
{
  echo "rea: $REA_VER"
  echo "node: $(node -v 2>/dev/null || echo unknown)"
  [ -n "$JH" ] && echo "java: $("$JH/bin/java" -version 2>&1 | head -n1)"
  if [ -n "$JAR" ]; then echo "apk engine: jadx-headless-mcp 0.7.1"; else echo "apk engine: not installed"; fi
  if [ -n "$GHIDRA_DIR" ]; then
    if [ "$DEC_OK" = 1 ]; then
      echo "native engine: $(basename "$(readlink -f "$GHIDRA_DIR")") (decompiler ready)"
    else
      echo "native engine: $(basename "$(readlink -f "$GHIDRA_DIR")") (decompiler missing)"
    fi
  else
    echo "native engine: not installed"
  fi
  [ -n "$EXTRAS_OK" ] && echo "extra tools:$EXTRAS_OK"
} > "$STATE/rea_ready"
DONE=1
say "@@DONE"
