# Locally paired release. Keep all trust decisions on the module side.
# Recheck PackageManager on boot, after an app change and after a reinstall.
LUMA_PACKAGE=dev.pico.lumaface
LUMA_APK_SHA=@APK_SHA@
LUMA_UID_FILE="$STATE_DIR/lumaface.uid"
luma_check_at=0
luma_path=
luma_verified_uid=
rm -f "$LUMA_UID_FILE"
luma_check() {
    local apk uid now actual
    now=$(cut -d. -f1 /proc/uptime)
    [ "$now" -ge "$luma_check_at" ] || return 0
    luma_check_at=$((now + 5))
    apk=$(/system/bin/cmd package path "$LUMA_PACKAGE" 2>/dev/null | sed -n 's/^package:\(\/data\/app\/.*\/base\.apk\)$/\1/p' | head -n 1)
    uid=$(stat -c %u "/data/user_de/0/$LUMA_PACKAGE" 2>/dev/null)
    case "$uid" in 1[0-9][0-9][0-9][0-9]) ;; *) uid= ;; esac
    if [ -n "$apk" ] && [ -n "$uid" ] && [ "$apk" = "$luma_path" ] && [ "$uid" = "$luma_verified_uid" ] && [ -s "$LUMA_UID_FILE" ]; then
        luma_check_at=$((now + 30))
        return 0
    fi
    if [ -n "$apk" ] && [ -n "$uid" ]; then
        actual=$(sha256sum "$apk" 2>/dev/null | cut -d' ' -f1)
        if [ "$actual" = "$LUMA_APK_SHA" ]; then
            (umask 077; printf '%s\n' "$uid" > "$LUMA_UID_FILE.new" && mv -f "$LUMA_UID_FILE.new" "$LUMA_UID_FILE") || return 1
            luma_verified_uid=$uid
            luma_path=$apk
            return 0
        fi
    fi
    luma_verified_uid=
    luma_path=
    rm -f "$LUMA_UID_FILE"
}
