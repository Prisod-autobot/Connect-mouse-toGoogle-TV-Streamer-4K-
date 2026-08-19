#!/system/bin/sh

# Optional non-root companion for focus-only TV apps. It only reacts to
# MouseFocusBridge SHELL_KEY messages while MonoMax or YouTube TV is resumed.

first_line=1
last_foreground_check=0
foreground=""
logcat -T 1 -v raw -s MouseFocusBridge:I '*:S' | while IFS= read -r line; do
    if [ "$first_line" = "1" ]; then
        first_line=0
        continue
    fi

    case "$line" in
        *"SHELL_KEY keycode="*)
            keycode="${line##*SHELL_KEY keycode=}"
            keycode="${keycode%% *}"
            case "$keycode" in
                19|20|21|22|23) ;;
                *) continue ;;
            esac

            now="$(date '+%s')"
            if [ "$now" != "$last_foreground_check" ]; then
                foreground="$(dumpsys activity activities 2>/dev/null | grep topResumedActivity)"
                last_foreground_check="$now"
            fi
            case "$foreground" in
                *com.doonung.dtv*|*com.google.android.youtube.tv*)
                    input keyevent "$keycode"
                    echo "$(date '+%F %T') injected keycode=$keycode foreground=$foreground"
                    ;;
                *)
                    echo "$(date '+%F %T') ignored keycode=$keycode foreground=$foreground"
                    ;;
            esac
            ;;
    esac
done
