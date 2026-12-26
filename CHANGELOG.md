# 更新日志（MoonBridge）

> 每个版本的安装包见 [Releases](https://github.com/a-chaii/MoonBridge/releases)。
> 0.9.4 之前的改动没有单独记录过 Release。

## 0.9.24 — versionCode 44

- **修「链路建上了但功能全废」**：0.9.16 移植的「classic 设备直走 RFCOMM/SPP」按 `dev.type == CLASSIC` 一刀切，把 GOLDEN AGES 2 的 BLE GATT 路径（LE 地址 …0D:22）整个旁路掉了。RFCOMM/SPP 那条通道对任何命令都只回固定空应答 `00 1D 01 00 03 01`，所以 `features=[]`、（卡片）电量一直「电量获取中…」、降噪/透传点了没反应。现在只对档案 `PUDDING` 保留直走 SPP，其余一律先试 GATT、失败再回退 RFCOMM
- **诊断日志**：`GaiaClient` 收到 `00 1D 01 00 03 01` 固定空应答时打一行提示「这条 RFCOMM/SPP 通道不是 GAIA，应走 BLE GATT」

## 0.9.23 — versionCode 43

- **设备类型检测**：新增 `BtType`（`BluetoothClass` 主类必须 = `AUDIO_VIDEO`）。水月雨 TWS 会留下同名「幽灵」条目（类型未知、主类 0x1F00，双耳镜像用，永远连不上）；扫描发现、`classify`、广播入口都会拒掉它，不再弹它的窗
- **修「弹窗后一直连不上链路」**：日志里主进程与 `:cards` 各建了一条 GAIA RFCOMM 链路，互相把对方踢掉（「链路被设备关闭」）。现在 `PanelInjector` 只允许面板进程（`:cards`）建链/prewarm，主进程跳过
- **修 `isAudioConnected` 抛异常**：ColorOS 上 `BluetoothManager.getConnectedDevices(A2DP)` 抛 `IllegalArgumentException: Profile not supported: 2`（0.9.22 的闸门一直没生效），改走 `getProfileProxy` 查 `connectedDevices`

## 0.9.22 — versionCode 42

- **修复「已连接还反复弹窗」**：GMS 常驻扫描在耳机连着时照样每 15 秒命中一次 LE 广播，5 分钟去重一过又弹一次（日志里每 5 分钟一次）。现在「扫描发现」这条路径会先查 A2DP / HFP 已连接设备（按水月雨型号名或地址），已连接就直接跳过不弹
- 只有「开盖还没连上」的扫描发现和连接瞬间（ACL / 广播 state=2）才会弹

## 0.9.21 — versionCode 41

- **修复「自动弹窗反复弹出」**：同一副耳机 5 分钟去重从进程内变量改为 filesDir 共享文件（文件锁原子读写）。宿主有主进程和 `:cards` 两个进程各注册一份 GMS 回信，原来各记各的，5 分钟窗口形同虚设；断开（state=0）时同步清掉共享记录

## 0.9.20 — versionCode 40

- **状态卡新增「限流」一行**：读取 `persist.bluetooth.a2dp.limit_bitrate`，显示「开 / 关 / 未设置」。0.9.14 之后 known 的 bit15(ABR) 表示的是 ABR 是否开启，而这个属性是**码率上限**的开关；置 false 只松开上限，ABR 仍开着，所以「码率变了但还写着自适应」不再看起来矛盾
- 附：`ksu/moonbridge-bitrate` KernelSU 模块（WebUI 切换上述属性）
- `setup_android_env.sh`：下载超时从 120s 放宽到 1800s 并支持断点续传（proot 环境下 146MB 的 cmdline-tools 2 分钟下不完）

## 0.9.19 — versionCode 39

- **撤回 0.9.17 的“已配对水月雨兜底”**：它只看配对表、跟当前设备无关，可能把卡片注入到别的耳机面板；门禁回到只看当前设备名（`MOONDROP` / 已知型号档案）
- 跳过注入日志仍保留「已配对设备」一行，纯诊断不参与放行
- 羽翼联名款 `Nicole Reeyn` 靠 0.9.18 的显式档案通过门禁

## 0.9.18 — versionCode 38

- 新增 羽翼联名款档案：出厂蓝牙名即 `Nicole Reeyn`，纳入已知型号（同走名义映射 `[1,2,3,4]`，无实测）
- 0.9.17 的已配对设备兜底仍保留，名字被改或系统没上报时也能兜住

## 0.9.17 — versionCode 37

- 放宽设备门禁：设备名不像水月雨（例如用户自己改名）时，若系统已配对设备里仍有水月雨型号（名字含 MOONDROP 或命中已知档案），照常注入卡片
- 跳过注入的日志补全：把设备名与已配对设备列表一起打出来，方便定位
- 新增 羽翼 `EDGE` / 羽翼2 `EDGE2`（无线降噪头戴）名义档案：ANC 走协议名义值 `[1,2,3,4]`，增益 / 指示灯 / 空间音频不宣称支持（上游也只标「理论上支持，待实机验证」，暂无实测抓包）

## 0.9.16 — versionCode 36

**ColorOS 17「设备空间」适配**
- 详情页 Activity 改名 `PluginPanelHostActivity` 后仍可注入；自动弹窗同步改用新类名（旧名兜底）
- 顶部耳机头图改为查找 `BlueToothCardView → bt_heaset_imageView`（BottomSheet 窗口里），不再依赖列表第 0 格
- 面板卡片中空的宿主行不再误触跳转「音频设备设置」

**新增：蓝牙编码状态卡**
- 模块 App 新增「蓝牙编码」：手工点刷新，一次读取当前编解码器 / 采样率 / 位深 / 码率模式（自适应 ABR）
- 不做定时轮询，只在面板绑定、自动弹窗和手动刷新时读一次

**新增：默认采样率**
- 可选跟随系统 / 48 / 96 / 192 kHz；耳机连接时由模块通过宿主特权 `setCodecConfigPreference` 自动下发
- 注：ColorOS 17 把 ABR 自适应码率锁在 native 蓝牙栈，本模块无法改固定码率（实验开关默认关）

**修复与同步**
- 修复 Space Travel 2 Ultra 档位控制无效（V2 无档案设备改为恒等映射）
- 修复布丁增益方向反了（低/中/高 → 2/1/0）、布丁增益/指示灯 feature 改为 0x1E / 0x26
- 同步上游 MoonEar：设备名回退（Intent → 系统名 → 已配对名）、无 BATTERY(0x0D) 设备不再发电量查询并显示「电量获取失败」、经典蓝牙设备直走 RFCOMM/SPP、建链 20 秒硬超时
- 液态玻璃 / 毛玻璃等 UI 不跟随上游

## 0.9.7 — versionCode 25

- 修复点击注入卡片会跳进「音频设备设置」详情页
- 修复布丁增益方向反了（低/中/高 → 2/1/0）、布丁增益/指示灯 feature 改为 0x1E / 0x26
- 适配 ColorOS 17 设备空间改版：详情页新类名、注入位置、头图位置（起始于 0.9.6，0.9.7 收尾）

## 0.9.6 — versionCode 24

- 修复 ColorOS 17 设备空间改版后 UI 注入失效：详情页 Activity 由 `BlueToothDetailActivity` 改名 `PluginPanelHostActivity`，hook 同时尝试新旧类名
- 新增条目诊断日志（`条目 N: 类名 child=… text=[…]`）

## 0.9.5 — versionCode 23

- 修复 Space Travel 2 Ultra 档位控制无效（ANC_V2 无档案设备改为恒等映射）
- 新增 ANC 诊断日志（型号 / 档案 / features / 档位映射）
- 新增 GitHub Actions 自动发版流水线（打 `v*` 标签或手动触发即构建并上传 APK + md5）

## 0.9.4 — versionCode 22

- 首个建立 GitHub Release 的版本（此前只有源码，没有发布安装包）
- 仓库移除 `apk/` 目录，安装包统一放 Releases
