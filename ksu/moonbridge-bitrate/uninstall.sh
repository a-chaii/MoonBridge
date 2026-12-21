#!/system/bin/sh
# 卸载模块时把属性恢复成系统默认 true，并清掉我们的配置。
/system/bin/setprop persist.bluetooth.a2dp.limit_bitrate true 2>/dev/null
rm -f /data/adb/moonbridge_bitrate.conf
exit 0