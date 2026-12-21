#!/system/bin/sh
# 用法: apply.sh true|false|reset
# true  = 系统默认（ColorOS 限制码率）
# false = 放开限流（实验）
# reset = 清掉配置，回到系统默认
CONF=/data/adb/moonbridge_bitrate.conf
PROP=persist.bluetooth.a2dp.limit_bitrate
case "$1" in
  true|false)
    /system/bin/setprop "$PROP" "$1" || {
      echo "setprop 失败"
      exit 1
    }
    echo "$1" > "$CONF" 2>/dev/null || true
    echo "limit_bitrate=$1"
    ;;
  reset)
    /system/bin/setprop "$PROP" true || {
      echo "setprop 失败"
      exit 1
    }
    rm -f "$CONF"
    echo "limit_bitrate=true（已恢复默认）"
    ;;
  *)
    echo "用法: $0 <true|false|reset>"
    exit 2
    ;;
esac
exit 0