# MoonBridge TODO（按序推进）

> 2026-12-19 起使用。完成一项勾一项，暂不推送 GitHub，等全部做完再一次性推。

- [x] **1. ColorOS 17 头图注入修复**（0.9.9 完成，用户确认头图覆盖成功）
  - 头图在 `BlueToothCardView → bt_heaset_imageView`，详情页是 BottomSheet 对话框窗口
  - 改：遍历 `WindowManagerGlobal.mViews` 找 id 名 `bt_heaset_imageView` 的 ImageView
  - 待用户开一次详情页，日志确认 `头图：已找到 bt_heaset_imageView`
- [x] **2. 探测 ColorOS 码率覆盖点**（2026-12-19 抓到）
  - 设置确实下发到蓝牙：`setCodecConfigPreferenceNative … LHDC`、`btif_av_source_set_codec_config_preference codec_preferences=[1]`
  - 目标：`sample_rate: 192000 bits_per_sample: 24 codec_specific_1: 32776/32777`（bit15=1 即 ABR 自适应）
  - native 直接拒绝：`soc_bta_av.cc:501 soc_bta_av_update_codec_config: ignore target bitrate 8` → `Config didn't change, returning.`
  - 流重启（19:28:57）时：`oplus_btif_av.cc:776 oplus_btif_av_update_lhdc_maxbitrate: config lhdc max bitrate is not support!`
    → `oplus_lhdcv5_encoder.cc:1205 reset ABR!` → `oplus default bitrate 256kbps` → 实测 ~248kbps
  - **结论：覆盖点不在 Java 层，在 native 蓝牙栈（`oplus_btif_av.cc` / `oplus_lhdc_encoder_dynamic_abr_logic.cc`），
    Java Xposed hook 改不了，需要评估其它方案（如能否用隐藏 API 下发固定码率码、或该功能不可做）**
- [ ] **3. 蓝牙码率锁定 / 默认采样率 / 状态页实时显示**（0.9.11 已写，待真机验证）
  - ✅ 宿主有 `BLUETOOTH_PRIVILEGED`，无需加 `com.android.bluetooth` 作用域：`BluetoothA2dp.getCodecStatus` 实测能读到
    当前 `LHDC V5 · 192000 · 24bit · specific1=0x8009(bit15=ABR)`
  - ✅ 状态显示：`CodecProbe` 解析 → 广播 `CODEC_STATUS` → 模块 App「蓝牙编码」卡（事件驱动 + 手动刷新，不定时轮询）
  - ✅ 默认采样率：`setCodecConfigPreference` 下发（48/96/192k），连接时一次、30s 内不重复
  - ✅ 顺手修：`AutoPopup` 详情页类名新名 `PluginPanelHostActivity` 优先、旧名兜底
  - ✅ 真机验证（21:14）：`mCodecConfig` 变成 `0x20(192000)`；日志 `setCodecConfigPreferenceNative … LHDC` → `BTIF_AV_RECONFIGURE_REQ_EVT` 成功
    - 踩坑：`BluetoothCodecConfig` 构造器采样率参数是位掩码（192k=0x20），传裸 192000 会被判 `invalid codec (0x2ee00)`
  - [x] 码率锁定：**试过了，native 级锁死，Java 层做不了**（0.9.14 实测 21:19）
    - 清 bit15 下发后 native 日志：`soc_bta_av_update_codec_config: target codec: … codec_specific_1: 9`
      → 紧接着 `Config didn't change, returning.`（native 把 ABR 位归一化后判为「没变化」，直接丢弃）
    - 流重启时 encoder 自己 `a2dp_vendor_lhdcv5_feeding_reset: reset ABR!`，配置回 `32777(0x8009)`
    - → 结论：ABR 由 `oplus_lhdc_encoder_dynamic_abr_logic.cc` / vendor LHDCv5 encoder 强制，**只能另起 Zygisk/native hook 才可能改**；
      保留「试固定码率（实验）」开关但默认关，状态卡如实显示「自适应（ABR）」
- [ ] **4. 同步上游 MoonEar 3.4.2–3.5.0（不含液态玻璃/毛玻璃 UI）**
  - ❌ GAIA codec 开关：0.9.15 做过，**用户决定撤掉**（和插件目的不一致），0.9.16 已移除
  - ✅ 设备名回退链（0.9.16）：Intent 名空 → 系统该 MAC 的蓝牙名 → 已配对设备名
    （上游还有「GMS 扫描缓存名」一环，我们没存名字，缺）
  - ✅ 无 BATTERY feature(0x0D)：不再发电量查询/不开轮询，电量位置直接显示「电量获取失败」
    （**不用**上游的系统 Battery Service 方案 —— OPPO 卡片左上角已有系统电量，重复显示很蠢）
  - ✅ 经典设备直走 RFCOMM/SPP（跳过 GATT 空等）、建链防护窗口 12s → 20s 硬超时
  - ✅ （已完成）布丁增益反向 [2,1,0]、布丁增益/LED feature 0x1E/0x26
- [x] **5. 汇总检查后推送 GitHub 并发版** → v0.9.16 Release 已发（CI success，`MoonBridge-0.9.16.apk` + `.md5`）
