#!/system/bin/sh
# 开机把上次在 WebUI 里选的值写回系统属性。
# 没有配置文件 = 什么都不做（保持系统默认 true）。
CONF=/data/adb/moonbridge_bitrate.conf
[ -f "$CONF" ] || exit 0
v=$(cat "$CONF" 2>/dev/null | tr -d ' \r\n')
case "$v" in
  true|false)
    /system/bin/setprop persist.bluetooth.a2dp.limit_bitrate "$v"
    ;;
esac
exit 0
