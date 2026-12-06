package com.patrolmode.data

import android.content.Context
import com.patrolmode.obd.CustomPid

class Settings(context: Context) {
    private val p = context.getSharedPreferences("patrol", Context.MODE_PRIVATE)

    var arabic: Boolean
        get() = p.getBoolean("arabic", true)
        set(v) = p.edit().putBoolean("arabic", v).apply()

    var adapterAddress: String?
        get() = p.getString("adapter", null)
        set(v) = p.edit().putString("adapter", v).apply()

    var adapterName: String?
        get() = p.getString("adapterName", null)
        set(v) = p.edit().putString("adapterName", v).apply()

    var speedLimit: Int
        get() = p.getInt("speedLimit", 140)
        set(v) = p.edit().putInt("speedLimit", v).apply()

    /** AED per litre. Gulf fuel prices change monthly, so the owner sets it. */
    var fuelPrice: Float
        get() = p.getFloat("fuelPrice", 2.60f)
        set(v) = p.edit().putFloat("fuelPrice", v).apply()

    var voiceAlerts: Boolean
        get() = p.getBoolean("voice", true)
        set(v) = p.edit().putBoolean("voice", v).apply()

    var odometer: Int
        get() = p.getInt("odometer", 0)
        set(v) = p.edit().putInt("odometer", v).apply()

    var atfPid: CustomPid
        get() = CustomPid(
            header = p.getString("atfHeader", "7E1")!!,
            command = p.getString("atfCommand", "")!!,
            byteIndex = p.getInt("atfByte", 0),
            scale = p.getFloat("atfScale", 1f).toDouble(),
            offset = p.getFloat("atfOffset", -40f).toDouble(),
        )
        set(v) = p.edit()
            .putString("atfHeader", v.header).putString("atfCommand", v.command)
            .putInt("atfByte", v.byteIndex).putFloat("atfScale", v.scale.toFloat())
            .putFloat("atfOffset", v.offset.toFloat()).apply()

    fun serviceItems(): List<ServiceItem> = Maintenance.defaults.map {
        it.copy(
            intervalKm = p.getInt("svc_int_${it.id}", it.intervalKm),
            lastDoneKm = p.getInt("svc_last_${it.id}", 0),
        )
    }

    fun saveService(item: ServiceItem) = p.edit()
        .putInt("svc_int_${item.id}", item.intervalKm)
        .putInt("svc_last_${item.id}", item.lastDoneKm).apply()
}
