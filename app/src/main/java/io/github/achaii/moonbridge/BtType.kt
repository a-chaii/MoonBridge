package io.github.achaii.moonbridge

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice

/**
 * 蓝牙设备类型检测（0.9.23）。
 *
 * 水月雨的 TWS 会在系统里留下好几个**同名**条目：
 *  - 真正的耳机：类型 BR/EDR、BluetoothClass 主类 = AUDIO_VIDEO（0x240404）
 *  - 给「双耳镜像」用的无效条目：类型未知、主类 = UNCATEGORIZED（0x001F00）
 * 后者永远连不上，插件一旦拿它当目标就会弹窗、弹了又连不上链路。
 * 所以这里统一判：主类不是 AUDIO_VIDEO 的一概不认。
 */
object BtType {

    /** 该设备的主类是不是音频设备（耳机 / 音箱一类） */
    fun isAudioDevice(d: BluetoothDevice?): Boolean {
        if (d == null) return false
        return try {
            val c = d.bluetoothClass ?: return false
            c.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO
        } catch (t: Throwable) {
            false
        }
    }

    /** 按 MAC 查（getRemoteDevice）再验主类 */
    fun isAudioMac(mac: String?): Boolean {
        if (mac.isNullOrEmpty()) return false
        return try {
            isAudioDevice(BluetoothAdapter.getDefaultAdapter()?.getRemoteDevice(mac))
        } catch (t: Throwable) {
            false
        }
    }
}
