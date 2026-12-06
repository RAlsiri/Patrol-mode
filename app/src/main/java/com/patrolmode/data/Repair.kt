package com.patrolmode.data

import android.content.Context
import com.patrolmode.obd.Monitor
import org.json.JSONArray
import org.json.JSONObject

/** One line in the fault history. */
data class FaultRecord(
    val code: String,
    val firstSeen: Long,
    val lastSeen: Long,
    val status: Status,
) {
    enum class Status(val en: String, val ar: String) {
        ACTIVE("Active", "موجود"),
        VERIFYING("Repaired, checking", "تصلّح، قاعد نتأكد"),
        RETURNED("Came back after repair", "رجع بعد التصليح"),
        FIXED("Fixed ✓", "انحل ✓"),
    }
}

/**
 * After a repair the codes are cleared and the car must re-run its self-tests
 * (readiness monitors) during normal driving. The repair is confirmed only when
 * the codes have not come back, every self-test is complete, and enough km were driven.
 */
data class RepairCheck(
    val codes: List<String>,
    val startedAt: Long,
    val startKm: Double,
    val kmDriven: Double = 0.0,
    val monitors: List<Monitor>? = null,
    val cameBack: List<String> = emptyList(),
    val result: Result = Result.CHECKING,
) {
    enum class Result { CHECKING, FIXED, FAILED }

    val monitorsDone: Int get() = monitors?.count { it.complete } ?: 0
    val monitorsTotal: Int get() = monitors?.size ?: 0
    val allMonitorsDone: Boolean get() = monitors != null && monitors.all { it.complete }

    companion object {
        /** Mixed city + highway driving; most self-tests finish well within this. */
        const val MIN_KM = 50.0
    }
}

class RepairStore(context: Context) {
    private val p = context.getSharedPreferences("repair", Context.MODE_PRIVATE)

    var totalKm: Double
        get() = p.getFloat("totalKm", 0f).toDouble()
        set(v) = p.edit().putFloat("totalKm", v.toFloat()).apply()

    fun loadCheck(): RepairCheck? {
        val codes = p.getString("codes", null)?.split(",")?.filter { it.isNotBlank() } ?: return null
        return RepairCheck(
            codes = codes,
            startedAt = p.getLong("startedAt", 0),
            startKm = p.getFloat("startKm", 0f).toDouble(),
            result = runCatching { RepairCheck.Result.valueOf(p.getString("result", "CHECKING")!!) }
                .getOrDefault(RepairCheck.Result.CHECKING),
        )
    }

    fun saveCheck(c: RepairCheck?) {
        val e = p.edit()
        if (c == null) e.remove("codes").remove("startedAt").remove("startKm").remove("result")
        else e.putString("codes", c.codes.joinToString(",")).putLong("startedAt", c.startedAt)
            .putFloat("startKm", c.startKm.toFloat()).putString("result", c.result.name)
        e.apply()
    }

    fun loadHistory(): List<FaultRecord> = runCatching {
        val a = JSONArray(p.getString("history", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            FaultRecord(o.getString("c"), o.getLong("f"), o.getLong("l"), FaultRecord.Status.valueOf(o.getString("s")))
        }
    }.getOrDefault(emptyList())

    fun saveHistory(list: List<FaultRecord>) {
        val a = JSONArray()
        list.takeLast(100).forEach {
            a.put(JSONObject().put("c", it.code).put("f", it.firstSeen).put("l", it.lastSeen).put("s", it.status.name))
        }
        p.edit().putString("history", a.toString()).apply()
    }
}
