# MoonBridge TODO（按序推进）

> 2026-12-19 起使用。完成一项勾一项，暂不推送 GitHub，等全部做完再一次性推。

- [ ] **1. ColorOS 17 头图注入修复**（进行中）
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
- [ ] **3. 蓝牙码率锁定 / 默认采样率 / 状态页实时显示**
  - 手动设置并锁定码率（对抗 ColorOS 17 锁死自适应码率）
  - 设置默认采样率（LHDC V5 支持 48000|96000|192000，默认 48k）
  - 模块状态页显示当前蓝牙采样率、比特率模式
  - 可能需要 LSPosed 作用域加 `com.android.bluetooth`
- [ ] **4. 同步上游 MoonEar 3.4.2–3.5.0（不含液态玻璃/毛玻璃 UI）**
  - GAIA codec 开关（feature 0x10，读 1/2/5、写 3/4/6：LC3/LDAC/LHDC）
  - `connectedDeviceName` 回退链（已连接名 → 扫描缓存名 → 已配对名）
  - 无 BATTERY feature（0x0D）时用系统 Battery Service 电量
  - 经典设备直走 SPP、20 秒硬超时等连接稳定性修复
  - （已完成：布丁增益反向 [2,1,0]、布丁增益/LED feature 0x1E/0x26）
- [ ] **5. 汇总检查后推送 GitHub 并发版**
