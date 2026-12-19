package io.github.achaii.moonbridge

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * 读 A2DP 编解码器状态（宿主有 BLUETOOTH_PRIVILEGED，注入进程里直接能调隐藏 API），
 * 解析成一行小 JSON 广播给模块 App 的状态卡显示。
 *
 * 另外按用户在模块 App 里设的「默认采样率」下发 setCodecConfigPreference：
 * 只有当前采样率和目标不一致时才发，同一次连接 30 秒内不重复发（避免打断音频）。
 *
 * 触发时机是「有事件的」：面板绑定 / 用户手动点刷新（模块 App 广播 REFRESH_CODEC），
 * 不做定时轮询 —— A2DP 代理连接本身有开销，没必要每隔几秒建一次连接。
 */
object CodecProbe {
    private const val TAG = "[MoonBridge]"
    /** 注入端 → 模块 App：状态 JSON */
    const val ACT_CODEC_STATUS = "io.github.achaii.moonbridge.CODEC_STATUS"
    /** 模块 App → 注入端：请读一次 */
    const val ACT_CODEC_REFRESH = "io.github.achaii.moonbridge.REFRESH_CODEC"

    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var retries = 0

    @Volatile
    private var lastApplyKey = ""
    @Volatile
    private var lastApplyAt = 0L

    @Volatile
    private var lastFixedKey = ""
    @Volatile
    private var lastFixedAt = 0L

    private fun log(s: String) = XposedBridge.log("$TAG $s")

    fun probe(ctx: Context, tag: String) {
        retries = 0
        doProbe(ctx.applicationContext ?: ctx, tag)
    }

    private fun doProbe(ctx: Context, tag: String) {
        try {
            val adapter = BluetoothAdapter.getDefaultAdapter()
            if (adapter == null) {
                log("$tag: 没有 BluetoothAdapter")
                return
            }
            val ok = adapter.getProfileProxy(ctx, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    try {
                        val devices = proxy.connectedDevices
                        log("$tag: A2DP 代理已连接，connectedDevices=${devices?.size ?: -1}")
                        if (devices.isNullOrEmpty()) {
                            if (retries < 10) {
                                retries++
                                main.postDelayed({ doProbe(ctx, tag) }, 2000)
                            }
                            return
                        }
                        val d = devices[0]
                        val st = try {
                            XposedHelpers.callMethod(proxy, "getCodecStatus", d)
                        } catch (t: Throwable) {
                            log(
                                "$tag: getCodecStatus 失败 ${t.javaClass.simpleName}: ${t.message} " +
                                    "(cause=${t.cause?.javaClass?.simpleName}: ${t.cause?.message})"
                            )
                            null
                        }
                        if (st != null) {
                            log("$tag: 设备 ${d.name} 当前=${d.address} codecStatus=$st")
                            val cfg = configOf(st)
                            if (cfg != null) {
                                publish(ctx, buildJson(st, cfg))
                                applyDefaultSampleRate(proxy, d, cfg)
                                applyFixedBitrate(proxy, d, cfg)
                            }
                        }
                    } catch (t: Throwable) {
                        log("$tag: 回调异常 ${t.javaClass.simpleName}: ${t.message}")
                    } finally {
                        try {
                            adapter.closeProfileProxy(BluetoothProfile.A2DP, proxy)
                        } catch (t: Throwable) {
                        }
                    }
                }

                override fun onServiceDisconnected(profile: Int) {
                    log("$tag: A2DP 代理断开")
                }
            }, BluetoothProfile.A2DP)
            log("$tag: getProfileProxy=$ok")
        } catch (t: Throwable) {
            log("$tag: probe 异常 ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    // ------------------------------------------------------------------ 解析

    private fun configOf(status: Any): Any? {
        return try {
            XposedHelpers.callMethod(status, "getCodecConfig")
        } catch (t: Throwable) {
            try {
                XposedHelpers.getObjectField(status, "mCodecConfig")
            } catch (t2: Throwable) {
                null
            }
        }
    }

    private fun intField(o: Any, name: String): Int =
        runCatching { XposedHelpers.getIntField(o, name) }.getOrDefault(-1)

    private fun longField(o: Any, name: String): Long =
        runCatching { XposedHelpers.getLongField(o, name) }.getOrDefault(0L)

    /**
     * 优先走公开 getter（getCodecType 等），拿不到再退回读字段。
     * 实测 ColorOS 17 上 `mCodecType` 字段读出来是 -1，但 sampleRate/bits/specific1 都正常 —— 直接用 getter 稳一点。
     */
    private fun intOf(o: Any, getter: String, field: String): Int {
        val v = runCatching { XposedHelpers.callMethod(o, getter) }
        if (v.isSuccess) {
            val n = v.getOrNull()
            if (n is Number) return n.toInt()
        } else {
            log("getter $getter 失败: ${v.exceptionOrNull()?.javaClass?.simpleName}: ${v.exceptionOrNull()?.message}")
        }
        return intField(o, field)
    }

    private fun longOf(o: Any, getter: String, field: String): Long {
        val v = runCatching { XposedHelpers.callMethod(o, getter) }
        if (v.isSuccess) {
            val n = v.getOrNull()
            if (n is Number) return n.toLong()
        } else {
            log("getter $getter 失败: ${v.exceptionOrNull()?.javaClass?.simpleName}: ${v.exceptionOrNull()?.message}")
        }
        return longField(o, field)
    }

    private val CODEC_NAMES = mapOf(
        0 to "SBC", 1 to "AAC", 2 to "aptX", 3 to "aptX HD", 4 to "LDAC",
        16 to "aptX Adaptive", 18 to "LHDC V3", 19 to "LHDC V5"
    )

    private fun codecName(type: Int): String = CODEC_NAMES[type] ?: "type=$type"

    /** A2DP 采样率是位掩码，当前配置一般只置一位；按从高到低取 */
    private fun sampleRateOf(mask: Int): Int = when {
        mask and 0x20 != 0 -> 192000
        mask and 0x10 != 0 -> 176400
        mask and 0x08 != 0 -> 96000
        mask and 0x04 != 0 -> 88200
        mask and 0x02 != 0 -> 48000
        mask and 0x01 != 0 -> 44100
        else -> 0
    }

    /** Hz → BluetoothCodecConfig 采样率位掩码 */
    private fun maskOf(hz: Int): Int = when (hz) {
        44100 -> 0x01
        48000 -> 0x02
        88200 -> 0x04
        96000 -> 0x08
        176400 -> 0x10
        192000 -> 0x20
        else -> 0
    }

    private fun bitsOf(mask: Int): Int = when {
        mask and 0x04 != 0 -> 32
        mask and 0x02 != 0 -> 24
        mask and 0x01 != 0 -> 16
        else -> 0
    }

    private fun buildJson(status: Any, cfg: Any): String {
        val type = intOf(cfg, "getCodecType", "mCodecType")
        val rate = sampleRateOf(intOf(cfg, "getSampleRate", "mSampleRate"))
        val bits = bitsOf(intOf(cfg, "getBitsPerSample", "mBitsPerSample"))
        val sp1 = longOf(cfg, "getCodecSpecific1", "mCodecSpecific1")
        // bit15 = 自适应码率（ABR）标志：置 1 表示当前是自适应，清 0 是固定码率
        val abr = (sp1 and 0x8000L) != 0L
        val name = codecName(type)
        return "{\"codec\":\"$name\",\"sampleRate\":$rate,\"bits\":$bits," +
            "\"abr\":$abr,\"specific1\":$sp1,\"at\":${System.currentTimeMillis()}}"
    }

    private fun publish(ctx: Context, json: String) {
        try {
            val i = Intent(ACT_CODEC_STATUS).apply {
                putExtra("json", json)
                addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
            }
            ctx.sendBroadcast(i)
            log("状态已广播：$json")
        } catch (t: Throwable) {
            log("状态广播失败: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    // ------------------------------------------------------------------ 默认采样率

    /**
     * 用户设了「默认采样率」且当前不是那个值 → 拼一个只改采样率的 BluetoothCodecConfig 下发。
     * 其余字段（位深、声道、codecSpecific）原样抄当前配置，避免改到别的东西。
     */
    private fun applyDefaultSampleRate(proxy: BluetoothProfile, device: android.bluetooth.BluetoothDevice, cfg: Any) {
        val want = SettingsSync.defaultSampleRate()
        if (want <= 0) return
        val cur = sampleRateOf(intOf(cfg, "getSampleRate", "mSampleRate"))
        if (cur == want) return
        val key = "${device.address}:$want"
        val now = System.currentTimeMillis()
        if (key == lastApplyKey && now - lastApplyAt < 30_000L) return
        lastApplyKey = key
        lastApplyAt = now
        try {
            // ★ 构造器要的是位掩码（192kHz=0x20、96kHz=0x08、48kHz=0x02），
            //   传裸 Hz 会被蓝牙进程判成 invalid codec：mSampleRate:0x2ee00(null)
            val newCfg = buildConfigLike(cfg, maskOf(want)) ?: run {
                log("默认采样率：拼不出 BluetoothCodecConfig，跳过（$want）")
                return
            }
            XposedHelpers.callMethod(proxy, "setCodecConfigPreference", device, newCfg)
            log("默认采样率：当前 $cur → 下发 $want（${device.address}）")
        } catch (t: Throwable) {
            log(
                "默认采样率：下发失败 ${t.javaClass.simpleName}: ${t.message} " +
                    "(cause=${t.cause?.javaClass?.simpleName}: ${t.cause?.message})"
            )
        }
    }

    /**
     * 「试固定码率」：用户开了这个开关且当前 specific1 的 bit15(ABR) 是 1 →
     * 清掉 bit15 再下发（例如 0x8009 → 0x0009），看 native 接不接。
     * 上次实测 native 对「码率数值」会 ignore；这里赌的是换一种表达方式能不能过。
     * 失败也没副作用：当前配置不变，状态卡照常显示 ABR。
     */
    private fun applyFixedBitrate(proxy: BluetoothProfile, device: android.bluetooth.BluetoothDevice, cfg: Any) {
        if (!SettingsSync.forceFixed()) return
        val sp1 = longOf(cfg, "getCodecSpecific1", "mCodecSpecific1")
        if (sp1 and 0x8000L == 0L) return // 已经是固定码率
        val key = "${device.address}:fixed"
        val now = System.currentTimeMillis()
        if (key == lastFixedKey && now - lastFixedAt < 30_000L) return
        lastFixedKey = key
        lastFixedAt = now
        try {
            val rateMask = intOf(cfg, "getSampleRate", "mSampleRate")
            val newSp1 = sp1 and 0x7FFFL
            val newCfg = buildConfigLike(cfg, rateMask, newSp1) ?: run {
                log("固定码率：拼不出 BluetoothCodecConfig，跳过")
                return
            }
            XposedHelpers.callMethod(proxy, "setCodecConfigPreference", device, newCfg)
            log("固定码率：下发 specific1 0x${sp1.toString(16)} → 0x${newSp1.toString(16)}（${device.address}）")
        } catch (t: Throwable) {
            log(
                "固定码率：下发失败 ${t.javaClass.simpleName}: ${t.message} " +
                    "(cause=${t.cause?.javaClass?.simpleName}: ${t.cause?.message})"
            )
        }
    }

    private fun buildConfigLike(cfg: Any, sampleRate: Int, sp1Override: Long? = null): Any? {
        val cls = cfg.javaClass
        val ctor = cls.declaredConstructors.firstOrNull { c ->
            val p = c.parameterTypes
            p.size == 9 &&
                p[0] == Int::class.javaPrimitiveType && p[1] == Int::class.javaPrimitiveType &&
                p[2] == Int::class.javaPrimitiveType && p[3] == Int::class.javaPrimitiveType &&
                p[4] == Int::class.javaPrimitiveType && p[5] == Long::class.javaPrimitiveType &&
                p[6] == Long::class.javaPrimitiveType && p[7] == Long::class.javaPrimitiveType &&
                p[8] == Long::class.javaPrimitiveType
        } ?: return null
        ctor.isAccessible = true
        return ctor.newInstance(
            intOf(cfg, "getCodecType", "mCodecType"),
            intOf(cfg, "getCodecPriority", "mCodecPriority"),
            sampleRate,
            intOf(cfg, "getBitsPerSample", "mBitsPerSample"),
            intOf(cfg, "getChannelMode", "mChannelMode"),
            sp1Override ?: longOf(cfg, "getCodecSpecific1", "mCodecSpecific1"),
            longOf(cfg, "getCodecSpecific2", "mCodecSpecific2"),
            longOf(cfg, "getCodecSpecific3", "mCodecSpecific3"),
            longOf(cfg, "getCodecSpecific4", "mCodecSpecific4")
        )
    }
}