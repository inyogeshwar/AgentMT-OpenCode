package com.inyogeshwar.agentmt.core.linux

/**
 * apt hook that rewrites Termux .deb files for AgentMT's prefix before dpkg unpacks them (AgentMT's own code, D-049).
 * apt runs it through DPkg::Pre-Install-Pkgs and writes one .deb path per line on stdin.
 */
object RelocateDebsScript {
    const val NAME = "agentmt-relocate-debs"
    const val APT_CONF = "99agentmt-relocate"

    fun aptConf(prefix: String) = "// AgentMT: Termux packages are built for /data/data/com.termux; rewrite them for this app first.\n" +
        "DPkg::Pre-Install-Pkgs {\"$prefix/libexec/$NAME\";};\n"

    fun script(prefix: String) = """#!$prefix/bin/sh
# agentmt-relocate-debs - part of AgentMT (MIT). Rewrites Termux .deb packages so they install under
# /data/data/${Relocator.TO} instead of /data/data/${Relocator.FROM}. Both names are 10 bytes, so binaries keep
# their layout. Called by apt (DPkg::Pre-Install-Pkgs) with one .deb path per line on stdin; can also be run
# by hand: echo /path/pkg.deb | agentmt-relocate-debs
OLD='${Relocator.FROM}'
NEW='${Relocator.TO}'
OLD_RE='com\.termux'
P='$prefix'
export LC_ALL=C
PATH="${'$'}P/bin:${'$'}PATH"
T="${'$'}{TMPDIR:-${'$'}P/tmp}"
mkdir -p "${'$'}T"
status=0

relocate_one() {
    deb=${'$'}1
    w=${'$'}(mktemp -d "${'$'}T/agentmt-deb.XXXXXX") || return 1
    r="${'$'}w/root"
    if ! dpkg-deb -R "${'$'}deb" "${'$'}r"; then rm -rf "${'$'}w"; return 1; fi
    hits=${'$'}(grep -rlF "${'$'}OLD" "${'$'}r" 2>/dev/null | head -n 1)
    links=${'$'}(find "${'$'}r" -type l -lname "*${'$'}OLD*" 2>/dev/null | head -n 1)
    names=${'$'}(find "${'$'}r" -name "*${'$'}OLD*" 2>/dev/null | head -n 1)
    if [ -z "${'$'}hits" ] && [ -z "${'$'}links" ] && [ -z "${'$'}names" ]; then rm -rf "${'$'}w"; return 0; fi
    # 1. Paths: data/data/com.termux -> data/data/in.agentmt (and any other name that contains the old id).
    find "${'$'}r" -depth -name "*${'$'}OLD*" | while IFS= read -r f; do
        d=${'$'}(dirname "${'$'}f"); b=${'$'}(basename "${'$'}f")
        nb=${'$'}(printf '%s' "${'$'}b" | sed "s/${'$'}OLD_RE/${'$'}NEW/g")
        mv "${'$'}f" "${'$'}d/${'$'}nb"
    done
    # 2. Contents of regular files (binaries too; same length), including DEBIAN maintainer scripts.
    grep -rlF "${'$'}OLD" "${'$'}r" 2>/dev/null | while IFS= read -r f; do
        if [ -f "${'$'}f" ] && [ ! -L "${'$'}f" ]; then sed -i "s/${'$'}OLD_RE/${'$'}NEW/g" "${'$'}f"; fi
    done
    # 3. Symlink targets.
    find "${'$'}r" -type l | while IFS= read -r l; do
        t=${'$'}(readlink "${'$'}l")
        case "${'$'}t" in
            *"${'$'}OLD"*) n=${'$'}(printf '%s' "${'$'}t" | sed "s/${'$'}OLD_RE/${'$'}NEW/g"); rm -f "${'$'}l"; ln -s "${'$'}n" "${'$'}l" ;;
        esac
    done
    # 4. md5sums no longer match the rewritten files: regenerate them.
    if [ -f "${'$'}r/DEBIAN/md5sums" ]; then
        (cd "${'$'}r" && find . -path ./DEBIAN -prune -o -type f -print | sed 's|^\./||' | sort | while IFS= read -r f; do md5sum "${'$'}f"; done) > "${'$'}w/md5sums" &&
            mv "${'$'}w/md5sums" "${'$'}r/DEBIAN/md5sums"
    fi
    chmod 0755 "${'$'}r/DEBIAN"
    if dpkg-deb -b "${'$'}r" "${'$'}w/out.deb" >/dev/null && mv -f "${'$'}w/out.deb" "${'$'}deb"; then
        rm -rf "${'$'}w"; return 0
    fi
    rm -rf "${'$'}w"; return 1
}

while IFS= read -r line; do
    case "${'$'}line" in
        *.deb) [ -f "${'$'}line" ] || continue
            echo "AgentMT: relocating ${'$'}(basename "${'$'}line")" >&2
            relocate_one "${'$'}line" || { echo "AgentMT: could not relocate ${'$'}line" >&2; status=1; } ;;
    esac
done
exit ${'$'}status
"""
}
