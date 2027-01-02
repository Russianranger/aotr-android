#!/bin/bash
# Runs a Windows program in the app's Windows layer on an Arm Linux machine, after tools/lay_out_windows.py.
# The settings are those of the app. Variables that are set before the call count more.
rootfs=/data/data/com.aotr.app/files/rootfs
declare -A settings=(
    [HOME]=$rootfs/home/xuser [USER]=xuser [TMPDIR]=$rootfs/tmp [DISPLAY]=${DISPLAY:-:0} [LC_ALL]=en_US.utf8
    [WINEPREFIX]=$rootfs/home/xuser/.wine [WINEESYNC]=1 [WINEDEBUG]=fixme-all
    [PATH]=$rootfs/opt/wine/bin:$rootfs/usr/local/bin:$rootfs/usr/bin:$PATH
    [LD_LIBRARY_PATH]=$rootfs/lib [BOX64_LD_LIBRARY_PATH]=$rootfs/lib/x86_64-linux-gnu
    [BOX64_NOBANNER]=1 [BOX64_DYNAREC]=1 [BOX64_DYNACACHE]=0 [BOX64_DYNAREC_NOHOSTEXT]=lrcpc2
    [BOX64_RCFILE]=$rootfs/etc/config.box64rc
    # Winlator's preset "Performance"
    [BOX64_DYNAREC_SAFEFLAGS]=1 [BOX64_DYNAREC_FASTNAN]=1 [BOX64_DYNAREC_FASTROUND]=1 [BOX64_DYNAREC_X87DOUBLE]=0
    [BOX64_DYNAREC_BIGBLOCK]=3 [BOX64_DYNAREC_STRONGMEM]=0 [BOX64_DYNAREC_FORWARD]=512 [BOX64_DYNAREC_CALLRET]=1
    [BOX64_DYNAREC_WAIT]=1 [BOX64_DYNAREC_NATIVEFLAGS]=1 [BOX64_DYNAREC_WEAKBARRIER]=2)
arguments=()
for name in "${!settings[@]}"; do
    case $name in
        HOME | USER | PATH | LC_ALL | TMPDIR) ;;
        *) [ -z "${!name+set}" ] || settings[$name]=${!name} ;;
    esac
    arguments+=("$name=${settings[$name]}")
done
exec env "${arguments[@]}" "${BOX64:-$rootfs/usr/local/bin/box64}" "$rootfs/opt/wine/bin/wine" "$@"
