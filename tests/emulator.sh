#!/usr/bin/env bash
# Disposable, stock Android 10 ARM64 AVD only. This overwrites the test app's
# preferences and profile. There is no Magisk installation or PICO hook here.
set -euo pipefail
cd "$(dirname "$0")/.."
serial="${ANDROID_SERIAL:?Set ANDROID_SERIAL to a disposable emulator-NNNN}"
[[ "$serial" =~ ^emulator-[0-9]+$ ]] || exit 2
device() { adb -s "$serial" "$@"; }
[[ "$(device shell getprop ro.kernel.qemu)" == 1 ]]
[[ "$(device shell getprop ro.build.version.sdk)" == 29 ]]
[[ "$(device shell getprop ro.product.cpu.abi)" == arm64-v8a ]]
[[ "$(device shell id -u)" == 0 ]] || { echo "Run adb root on the AOSP emulator first."; exit 2; }
state=/data/adb/picoet-enhance
device shell "test ! -d /data/adb/modules && test ! -L $state"
device shell "mkdir -p -m 700 $state; chmod 700 $state"
case "$(device shell "ls -A $state")" in ""|lumaface.uid) ;; *) exit 2;; esac
logs=.deps/replay
mkdir -p "$logs"
out=PicoFacialBridge/bridge/build/outputs/apk
apk="$out/release/bridge-release.apk"
device install -r "$apk"
device install -r -t "$out/androidTest/release/bridge-release-androidTest.apk"
digest=$(python3 -c 'from hashlib import file_digest;import sys;print(file_digest(open(sys.argv[1],"rb"),"sha256").hexdigest())' "$apk")

# Check an unrelated digest in a disposable directory before arming the real fixture.
check_package() {
    local expect="$1" dir="$2" hash="$3"
    { printf 'STATE_DIR=%s\n' "$dir"
      sed "s/@APK_SHA@/$hash/g" local-camera/supervise.sh
      echo 'luma_check'
      echo 'if [ -s "$LUMA_UID_FILE" ]; then echo paired; else echo refused; fi'
    } > "$logs/verify.sh"
    device push "$logs/verify.sh" "$temp/verify.sh" >/dev/null
    [[ "$(device shell sh "$temp/verify.sh")" == "$expect" ]]
    echo "Package check: $expect"
}

# Trap owns only the temporary directory and the port mapping it created.
run_case() (
    set -euo pipefail
    local mode="$1" frames=samples.bin limit=2500 port="" daemon="" writer="" reader=""
    local temp="/data/local/tmp/luma-test-$$-$mode"
    device shell "mkdir -m 700 $temp"
    cleanup() {
        device shell "touch $temp/finish" >/dev/null 2>&1 || true
        if [[ -n "$port" && "$mode" == usb ]]; then device forward --remove "tcp:$port" || true; fi
        if [[ -n "$port" && "$mode" == udp ]]; then device emu redir del "udp:$port" || true; fi
        for pid in "$reader" "$writer" "$daemon"; do
            if [[ -n "$pid" ]]; then kill "$pid" 2>/dev/null || true; fi
        done
        device shell "rm -rf $temp"
    }
    trap cleanup EXIT
    if [[ "$mode" == guide ]]; then frames=patterns.bin; limit=14500; fi
    check_package refused "$temp" 0000000000000000000000000000000000000000000000000000000000000000
    check_package paired "$state" "$digest"
    device push local-camera/ptj_ipc_daemon .deps/libptj_source.so tests/producer ".deps/$frames" "$temp/" >/dev/null
    device shell "chmod 755 $temp/ptj_ipc_daemon $temp/producer"
    device shell "cd $temp && ./ptj_ipc_daemon $temp 45681 results-off eyes-off" >"$logs/$mode-daemon.log" 2>&1 &
    daemon=$!
    for _ in {1..100}; do if grep -q READY "$logs/$mode-daemon.log"; then break; fi; sleep .05; done
    grep READY "$logs/$mode-daemon.log"
    case "$mode" in
      usb) port=$(device forward tcp:0 tcp:19030) ;;
      udp) device emu redir add udp:29034:9030 && port=29034 ;;
    esac
    device shell "cd $temp && ./producer $temp $temp/$frames $limit" >"$logs/$mode-producer.log" 2>&1 &
    writer=$!
    if [[ -n "$port" ]]; then
        dotnet tests/Loop/bin/Release/net10.0/Loop.dll "$mode" "$port" >"$logs/$mode-pc.log" 2>&1 &
        reader=$!
    fi
    device shell am instrument -w -e test "$mode" dev.pico.lumaface.test/dev.pico.facialprobe.LumaCheck | tee "$logs/$mode-instrumentation.log"
    device shell "touch $temp/finish"
    grep -q '^OK' "$logs/$mode-instrumentation.log"
    wait "$writer"; writer=""
    wait "$daemon"; daemon=""
    if [[ -n "$reader" ]]; then
        wait "$reader"; reader=""
        grep "distinct snapshots" "$logs/$mode-pc.log"
    fi
    if [[ "$mode" == camera ]]; then
        for i in 0 1; do
            device pull "/data/user/0/dev.pico.lumaface/files/wire$i.bin" "$logs/" >/dev/null
        done
    fi
)

for mode in camera guide usb udp standby; do run_case "$mode"; done
LUMA_REPLAY="$PWD/$logs" dotnet run --project UnifiedPicoModule/tools/TongueTests -c Release -- "$PWD/$logs/results.json"

