package com.patrolmode.data

import android.icu.util.IslamicCalendar
import android.icu.util.ULocale
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Madhab
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import java.util.Calendar
import java.util.Date

enum class PrayerName(val en: String, val ar: String) {
    FAJR("Fajr", "الفجر"),
    SUNRISE("Sunrise", "الشروق"),
    DHUHR("Dhuhr", "الظهر"),
    ASR("Asr", "العصر"),
    MAGHRIB("Maghrib", "المغرب"),
    ISHA("Isha", "العشاء"),
}

data class DayPrayers(val times: List<Pair<PrayerName, Date>>) {
    fun next(now: Date = Date()): Pair<PrayerName, Date>? =
        times.firstOrNull { it.first != PrayerName.SUNRISE && it.second.after(now) }
}

/**
 * Offline prayer times with the UAE method (Fajr and Isha at 18.2°, as used by the
 * General Authority of Islamic Affairs & Endowments), Shafi'i Asr.
 */
object Prayer {
    fun forDay(lat: Double, lon: Double, day: Calendar = Calendar.getInstance()): DayPrayers {
        val params = CalculationMethod.DUBAI.parameters.apply { madhab = Madhab.SHAFI }
        val t = PrayerTimes(
            Coordinates(lat, lon),
            DateComponents(day.get(Calendar.YEAR), day.get(Calendar.MONTH) + 1, day.get(Calendar.DAY_OF_MONTH)),
            params,
        )
        return DayPrayers(
            listOf(
                PrayerName.FAJR to t.fajr, PrayerName.SUNRISE to t.sunrise, PrayerName.DHUHR to t.dhuhr,
                PrayerName.ASR to t.asr, PrayerName.MAGHRIB to t.maghrib, PrayerName.ISHA to t.isha,
            )
        )
    }

    /** Next prayer, rolling over to tomorrow's Fajr after Isha. */
    fun next(lat: Double, lon: Double, now: Date = Date()): Pair<PrayerName, Date> {
        forDay(lat, lon).next(now)?.let { return it }
        val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, 1) }
        return forDay(lat, lon, tomorrow).times.first()
    }

    /** Hijri date (Umm al-Qura). Official UAE dates can differ by a day after moon sighting. */
    fun hijri(arabic: Boolean): String {
        val cal = IslamicCalendar(ULocale("ar_AE")).apply {
            calculationType = IslamicCalendar.CalculationType.ISLAMIC_UMALQURA
            timeInMillis = System.currentTimeMillis()
        }
        val monthsAr = listOf("محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة",
            "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة")
        val monthsEn = listOf("Muharram", "Safar", "Rabi al-Awwal", "Rabi al-Thani", "Jumada al-Ula", "Jumada al-Akhirah",
            "Rajab", "Shaban", "Ramadan", "Shawwal", "Dhu al-Qadah", "Dhu al-Hijjah")
        val d = cal.get(IslamicCalendar.DAY_OF_MONTH)
        val m = cal.get(IslamicCalendar.MONTH)
        val y = cal.get(IslamicCalendar.YEAR)
        return if (arabic) "$d ${monthsAr[m]} $y هـ" else "$d ${monthsEn[m]} $y AH"
    }
}
