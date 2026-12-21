# MoonBridge 蓝牙码率助手（KernelSU 模块）

通过系统属性 `persist.bluetooth.a2dp.limit_bitrate` 切换 ColorOS 的 LHDC 码率限流开关。

- `true`：系统默认（限流开）
- `false`：放开限流（实验）

## 保守点

- 只改这一个系统属性，不改系统分区文件、不注入进程、不碰内核。
- 开机 `post-fs-data.sh` 按 `/data/adb/moonbridge_bitrate.conf` 恢复上次选择；没有配置就什么都不做。
- 卸载时 `uninstall.sh` 把属性恢复成 `true` 并删除配置。
- 切换后需要断开重连耳机（或关开蓝牙）才会重新协商；WebUI 有「系统默认」一键回退。

## 安装

用 KernelSU Manager 刷入 `MoonBridge-Bitrate-v1.0.0.zip` 后重启；
在模块页点「打开」进入 WebUI。

> 为什么不是滑块选 kbps：当前 ColorOS 的 LHDC 码率由 native 编码器 + vendor LHDC 库内部决定，
> 只暴露了这一个布尔限流开关；Java 层强塞 `codecSpecific1` 会被 native 归一化丢弃（见 MoonBridge 0.9.14 实测）。
