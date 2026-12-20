package io.github.achaii.moonbridge

/**
 * 水月雨型号档案库 —— 与上游 `AncProfileLib` / `DcProfile` 逐条对齐。
 *
 * 数据全部照参考实现（FxxkMoondrop 的 AncProfileLib、DcProfile）的**实测记录**抄，
 * 每条都能追溯到某次真机抓包，不是我推断的：
 *
 *  - GOLDEN AGES 2：SET 1=关 2=降 4=透传 3=抗风；GET 0-based 直传；空间音频 ✅；三档增益（反向 [2,1,0]）
 *  - SPACE TRAVEL 2：SET/GET 与 GA2 相同；无空间音频；三档增益（反向）
 *  - ROBIN（知更鸟）：只有「降噪(dev=1)」「透传(dev=2)」两档，关/抗风不存在 → -1；无 DC 能力
 *  - PUDDING（布丁）：走 ANC_V2（feature 0x20），SET [0,4,2,3,1,-1] / GET [0,4,2,3,1]；增益恒等；有 LED
 *  - NEKOCAKE / PILL：9ECA 蓝讯系，增益恒等 0/1/2，无 LED、无空间音频
 *  - MOCA（猫咖）：增益恒等，有 LED，无空间音频
 *
 * 约定：
 *  - `setMap` 下标 = UI 档位（0 关 / 1 降噪 / 2 透传 / 3 抗风噪），值 = 设备码，-1 = 该档设备没有
 *  - `getMap` 下标 = 设备码，值 = UI 档位；为 null 时用 setMap 反查
 *  - `ancV2Set/Get` 只在设备走 ANC_V2（feature 0x20）时用，多出「4 自适应」「5 直播」两档
 *  - `spatial` 来自 DC 档案的 hasSpatial（目前只有 GA2 为 true）
 *  - `hasGain/hasLed/gainMap` 来自 DC 档案；`gainMap` 下标 = 增益档（0 低 / 1 中 / 2 高），值 = 设备码
 *  - `ancHint` 只在探测拿不到结果时兜底（探测优先，见 PanelInjector.ancFeature()）
 */
object MoondropProfile {
    class Profile(
        val key: String,
        val setMap: IntArray,
        val getMap: IntArray? = null,
        val spatial: Boolean = false,
        val ancHint: Int = 8,
        /** ANC_V2（0x20）通道的 SET 映射，6 槽：[关,降,透,抗,自适应,直播] */
        val ancV2Set: IntArray? = null,
        /** ANC_V2 通道的 GET 映射（dev → UI） */
        val ancV2Get: IntArray? = null,
        val hasGain: Boolean = false,
        val hasLed: Boolean = false,
        /** 增益档 → 设备码（0 低 / 1 中 / 2 高），默认反向 [2,1,0] */
        val gainMap: IntArray = intArrayOf(2, 1, 0),
        /** 增益/指示灯所属的 feature：默认 0x0F / 0x13，布丁是 0x1E / 0x26（上游 3.4.2 起按型号档案下发） */
        val gainFeature: Int = 15,
        val ledFeature: Int = 19
    )

    private val PROFILES = listOf(
        // 梦回二 —— 官方 App 抓包 + 双向实测（SET 与 GET 是两套编号，不能互换）
        Profile(
            "GOLDEN AGES 2", intArrayOf(1, 2, 4, 3), intArrayOf(0, 1, 2, 3),
            spatial = true, hasGain = true, hasLed = false, gainMap = intArrayOf(2, 1, 0)
        ),
        // 太空漫游 2 Ultra —— 上游档案里**没有**这个型号（只有 SPACE TRAVEL 2）。
        //   注意：我们的匹配是 contains，而 "SPACE TRAVEL 2 ULTRA".contains("SPACE TRAVEL 2") 为真，
        //   所以以前 Ultra 会被**静默当成 2**、套用 2 的实测码（透传/抗风可能正好对调）。
        //   现在单独列一条：映射走协议名义值（和上游对未收录型号的处理一致），增益/LED 不宣称支持，
        //   至少不会把错的码发给它；等有真机日志再补实测映射。
        Profile(
            "SPACE TRAVEL 2 ULTRA", intArrayOf(1, 2, 3, 4),
            // 用户确认 Ultra 支持增益；方向（低/中/高 ↔ 0/1/2）暂无实测，
            // 先按同族（太空漫游 2）的反向 [2,1,0]，若真机上「低/高」反了改成 [0,1,2] 即可。
            // 卡片是否显示仍以设备自报的 F_DAC_GAIN 位为准，这里只影响兜底与档位映射。
            hasGain = true, hasLed = false, gainMap = intArrayOf(2, 1, 0)
        ),
        // 太空漫游 2 —— 同一套映射；增益反向（实测 0=高 / 2=低）
        Profile(
            "SPACE TRAVEL 2", intArrayOf(1, 2, 4, 3), intArrayOf(0, 1, 2, 3),
            hasGain = true, hasLed = false, gainMap = intArrayOf(2, 1, 0)
        ),
        // 知更鸟 —— 只有降噪/透传两档；-1 的槽位 UI 直接不显示，免得长出死按钮
        Profile("ROBIN", intArrayOf(-1, 1, 2, -1)),
        // 布丁 —— ANC_V2 路径（6 档：多出「自适应」，「直播」设备不支持 → -1）
        Profile(
            "PUDDING", intArrayOf(0, 4, 2, 3), intArrayOf(0, 4, 2, 3, 1),
            ancHint = 0x20,
            ancV2Set = intArrayOf(0, 4, 2, 3, 1, -1),
            ancV2Get = intArrayOf(0, 4, 2, 3, 1),
            // 上游 3.4.2：布丁增益方向反向（低/中/高 → 2/1/0），增益/指示灯 feature 是 0x1E / 0x26
            hasGain = true, hasLed = true, gainMap = intArrayOf(2, 1, 0),
            gainFeature = 30, ledFeature = 38
        ),
        // 羽翼 / 羽翼2（EDGE / EDGE2，无线降噪头戴）—— 上游 3.5.0 也只标「理论上支持，待实机验证」。
        // 没有实测映射 → 走名义值 [1,2,3,4]，增益/指示灯/空间音频一律不宣称支持（等设备自报位图）。
        // 放这两条主要是让「名字/型号对得上」的机器能注入卡片，而不是被白名单判成非水月雨。
        // 羽翼联名款：出厂蓝牙名就叫 "Nicole Reeyn"（网图常被误认成用户改名），同属头戴、无实测
        Profile("NICOLE REEYN", intArrayOf(1, 2, 3, 4)),
        Profile("EDGE2", intArrayOf(1, 2, 3, 4)),
        Profile("EDGE", intArrayOf(1, 2, 3, 4)),
        Profile("羽翼2", intArrayOf(1, 2, 3, 4)),
        Profile("羽翼", intArrayOf(1, 2, 3, 4)),
        // 其余已知型号：ANC 未实测 → 名义映射；增益恒等，部分有 LED
        Profile(
            "NEKOCAKE", intArrayOf(1, 2, 3, 4),
            hasGain = true, hasLed = false, gainMap = intArrayOf(0, 1, 2)
        ),
        Profile(
            "MOCA", intArrayOf(1, 2, 3, 4),
            hasGain = true, hasLed = true, gainMap = intArrayOf(0, 1, 2)
        ),
        Profile(
            "PILL", intArrayOf(1, 2, 3, 4),
            hasGain = true, hasLed = false, gainMap = intArrayOf(0, 1, 2)
        )
    )

    /** 未命中任何档案时用的名义映射（协议名义编码：1=关 2=降 3=透 4=抗） */
    val DEFAULT = Profile("默认", intArrayOf(1, 2, 3, 4))

    /** 所有已知型号的 key（顺序同档案表），给模块界面选型号用 */
    fun keys(): List<String> = PROFILES.map { it.key }

    /** 按设备名（大写 contains）找档案；找不到返回 null。**长 key 优先**，避免 "SPACE TRAVEL 2 ULTRA" 被 "SPACE TRAVEL 2" 抢走 */
    fun of(name: String?): Profile? {
        val n = name?.uppercase()?.trim()
        if (n.isNullOrEmpty()) return null
        for (p in PROFILES.sortedByDescending { it.key.length }) if (n.contains(p.key)) return p
        return null
    }

    fun ofOrDefault(name: String?): Profile = of(name) ?: DEFAULT

    /**
     * 是不是水月雨设备 —— 面板注入的唯一门禁。
     * 规则照参考实现：设备名含 "MOONDROP"，或命中任一已知型号档案。
     * 连名字都拿不到时返回 false（宁可不动别人家的面板）。
     */
    fun isMoondrop(name: String?): Boolean {
        val n = name?.uppercase()?.trim()
        if (n.isNullOrEmpty()) return false
        if (n.contains("MOONDROP")) return true
        return of(n) != null
    }

    /**
     * 该型号实际支持的 UI 档位。
     * @param ancV2 当前链路走的是否 ANC_V2（feature 0x20）；是则用 6 槽表，否则 4 槽
     */
    fun supportedUi(p: Profile, ancV2: Boolean = false): IntArray {
        // ANC_V2 且型号没有 V2 档案：照上游只宣告基础 4 档（0..3），映射走恒等。
        // 自适应(4)/直播(5) 属于固件新增能力，无档案时宣告出去就是「点了没反应」的死按钮。
        if (ancV2 && p.ancV2Set == null) return intArrayOf(0, 1, 2, 3)
        val map = if (ancV2) p.ancV2Set else null
        val n = map?.size ?: 4
        val out = ArrayList<Int>(n)
        for (ui in 0 until n) {
            val v = map?.getOrNull(ui) ?: p.setMap.getOrNull(ui) ?: -1
            if (v >= 0) out.add(ui)
        }
        return out.toIntArray()
    }
    /** UI 档位 → 设备码；-1 = 不支持 */
    fun devForUi(p: Profile, ui: Int, ancV2: Boolean = false): Int {
        if (ancV2) {
            p.ancV2Set?.let { return it.getOrNull(ui) ?: -1 }
            // 上游 GaiaCommands.ancDevFromUi：ANC_V2 无档案 → **恒等映射**（ui 即 dev，0..5），
            // 超范围返回 -1 拒绝发送。以前这里会掉到下面 4 槽 setMap，把 1/2/3/4 发给 V2 设备，
            // 于是「关」变成自适应、「降噪」变成别的档 —— 按钮在，档位全错，看着就是「控制无效」。
            return if (ui in 0..5) ui else -1
        }
        return p.setMap.getOrNull(ui) ?: -1
    }

    /** 设备码 → UI 档位；-1 = 认不出 */
    fun uiForDev(p: Profile, dev: Int, ancV2: Boolean = false): Int {
        if (ancV2) {
            p.ancV2Get?.let { m ->
                val i = m.indexOf(dev)
                if (i >= 0) return i
            }
            // 上游 GaiaCommands.ancUiFromDev：无 V2 档案时保持恒等（官方 AncV2Handler 0-5 直传）。
            // 以前这里直接 -1，导致 V2 设备的状态回报一律认不出，卡片高亮永远对不上。
            return if (dev in 0..5) dev else -1
        }
        p.getMap?.let { m ->
            val i = m.indexOf(dev)
            if (i >= 0) return i
        }
        return p.setMap.indexOf(dev)
    }

    /** UI 档位名（0 关 / 1 降噪 / 2 透传 / 3 抗风噪 / 4 自适应 / 5 直播） */
    fun uiName(ui: Int): String = when (ui) {
        0 -> "关闭"
        1 -> "降噪"
        2 -> "透传"
        3 -> "抗风噪"
        4 -> "自适应"
        5 -> "直播"
        else -> "档$ui"
    }

    /** ANC_V1（feature 0x02）只有「关 / 降噪」两态：UI0 → dev0，其余 UI → dev1（上游 ancDevFromUi 原文） */
    fun v1DevForUi(ui: Int): Int = if (ui == 0) 0 else 1

    /** ANC_V1 回读：dev0 → UI 关，其余 → UI 降噪 */
    fun v1UiForDev(dev: Int): Int = if (dev == 0) 0 else 1

    /** 增益档名（0 低 / 1 中 / 2 高） */
    fun gainName(index: Int): String = when (index) {
        0 -> "低"
        1 -> "中"
        2 -> "高"
        else -> "档$index"
    }
}