package com.hisaabkitaab.app.core.date

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

enum class CalendarSystem {
    AD, BS
}

data class BsDate(
    val year: Int,
    val month: Int,
    val day: Int,
    val monthName: String,
)

/**
 * Authoritative Bikram Sambat (BS) <-> Gregorian (AD) converter (1975 BS - 2100 BS / 1918 AD - 2044 AD).
 *
 * Month-length dataset sourced from amitgaru/nepali-datetime & cross-verified against
 * subeshb1/Nepali-Date (nepali-date-converter) and opensource-nepal/node-nepali-datetime.
 * Anchor: 1975-01-01 BS = 1918-04-13 AD (2000-01-01 BS = 1943-04-14 AD).
 */
object NepaliDateConverter {
    const val MIN_BS_YEAR = 1975
    const val MAX_BS_YEAR = 2100

    private val monthNames = listOf(
        "Baisakh",
        "Jestha",
        "Ashadh",
        "Shrawan",
        "Bhadra",
        "Ashwin",
        "Kartik",
        "Mangsir",
        "Poush",
        "Magh",
        "Falgun",
        "Chaitra",
    )

    // Authoritative BS month lengths indexed by (bsYear - 1975)
    private val bsMonthDays: Array<IntArray> = arrayOf(
        intArrayOf(31, 31, 32, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 1975
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 1976
        intArrayOf(30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31), // 1977
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 1978
        intArrayOf(31, 31, 32, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 1979
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 1980
        intArrayOf(31, 31, 31, 32, 31, 31, 29, 30, 30, 29, 30, 30), // 1981
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 1982
        intArrayOf(31, 31, 32, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 1983
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 1984
        intArrayOf(31, 31, 31, 32, 31, 31, 29, 30, 30, 29, 30, 30), // 1985
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 1986
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 1987
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 1988
        intArrayOf(31, 31, 31, 32, 31, 31, 29, 30, 30, 29, 30, 30), // 1989
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 1990
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 30), // 1991
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31), // 1992
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 1993
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 1994
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 30), // 1995
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31), // 1996
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 1997
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 1998
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 1999
        intArrayOf(30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31), // 2000
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2001
        intArrayOf(31, 31, 32, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 2002
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 2003
        intArrayOf(30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31), // 2004
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2005
        intArrayOf(31, 31, 32, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 2006
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 2007
        intArrayOf(31, 31, 31, 32, 31, 31, 29, 30, 30, 29, 29, 31), // 2008
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2009
        intArrayOf(31, 31, 32, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 2010
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 2011
        intArrayOf(31, 31, 31, 32, 31, 31, 29, 30, 30, 29, 30, 30), // 2012
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2013
        intArrayOf(31, 31, 32, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 2014
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 2015
        intArrayOf(31, 31, 31, 32, 31, 31, 29, 30, 30, 29, 30, 30), // 2016
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2017
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 2018
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31), // 2019
        intArrayOf(31, 31, 31, 32, 31, 31, 30, 29, 30, 29, 30, 30), // 2020
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2021
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 30), // 2022
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31), // 2023
        intArrayOf(31, 31, 31, 32, 31, 31, 30, 29, 30, 29, 30, 30), // 2024
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2025
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 2026
        intArrayOf(30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31), // 2027
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2028
        intArrayOf(31, 31, 32, 31, 32, 30, 30, 29, 30, 29, 30, 30), // 2029
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 2030
        intArrayOf(30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31), // 2031
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2032
        intArrayOf(31, 31, 32, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 2033
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 2034
        intArrayOf(30, 32, 31, 32, 31, 31, 29, 30, 30, 29, 29, 31), // 2035
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2036
        intArrayOf(31, 31, 32, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 2037
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 2038
        intArrayOf(31, 31, 31, 32, 31, 31, 29, 30, 30, 29, 30, 30), // 2039
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2040
        intArrayOf(31, 31, 32, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 2041
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 2042
        intArrayOf(31, 31, 31, 32, 31, 31, 29, 30, 30, 29, 30, 30), // 2043
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2044
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 2045
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 2046
        intArrayOf(31, 31, 31, 32, 31, 31, 30, 29, 30, 29, 30, 30), // 2047
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2048
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 30), // 2049
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31), // 2050
        intArrayOf(31, 31, 31, 32, 31, 31, 30, 29, 30, 29, 30, 30), // 2051
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2052
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 30), // 2053
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31), // 2054
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2055
        intArrayOf(31, 31, 32, 31, 32, 30, 30, 29, 30, 29, 30, 30), // 2056
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 2057
        intArrayOf(30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31), // 2058
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2059
        intArrayOf(31, 31, 32, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 2060
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 2061
        intArrayOf(31, 31, 31, 32, 31, 31, 29, 30, 29, 30, 29, 31), // 2062
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2063
        intArrayOf(31, 31, 32, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 2064
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 2065
        intArrayOf(31, 31, 31, 32, 31, 31, 29, 30, 30, 29, 29, 31), // 2066
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2067
        intArrayOf(31, 31, 32, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 2068
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 2069
        intArrayOf(31, 31, 31, 32, 31, 31, 29, 30, 30, 29, 30, 30), // 2070
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2071
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 2072
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31), // 2073
        intArrayOf(31, 31, 31, 32, 31, 31, 30, 29, 30, 29, 30, 30), // 2074
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2075
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 30), // 2076
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31), // 2077
        intArrayOf(31, 31, 31, 32, 31, 31, 30, 29, 30, 29, 30, 30), // 2078
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2079
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 30), // 2080
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31), // 2081
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2082
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30), // 2083
        intArrayOf(31, 31, 32, 31, 31, 30, 30, 30, 29, 30, 30, 30), // 2084
        intArrayOf(31, 32, 31, 32, 30, 31, 30, 30, 29, 30, 30, 30), // 2085
        intArrayOf(30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 30, 30), // 2086
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 30, 30, 30), // 2087
        intArrayOf(30, 31, 32, 32, 30, 31, 30, 30, 29, 30, 30, 30), // 2088
        intArrayOf(30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 30, 30), // 2089
        intArrayOf(30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 30, 30), // 2090
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 30, 29, 30, 30, 30), // 2091
        intArrayOf(30, 31, 32, 32, 31, 30, 30, 30, 29, 30, 30, 30), // 2092
        intArrayOf(30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 30, 30), // 2093
        intArrayOf(31, 31, 32, 31, 31, 30, 30, 30, 29, 30, 30, 30), // 2094
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 30, 30, 30, 30), // 2095
        intArrayOf(30, 31, 32, 32, 31, 30, 30, 29, 30, 29, 30, 30), // 2096
        intArrayOf(31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 30, 30), // 2097
        intArrayOf(31, 31, 32, 31, 31, 31, 29, 30, 29, 30, 29, 31), // 2098
        intArrayOf(31, 31, 32, 31, 31, 31, 30, 29, 29, 30, 30, 30), // 2099
        intArrayOf(31, 32, 31, 32, 30, 31, 30, 29, 30, 29, 30, 30), // 2100
    )

    private val yearDayOffsets: LongArray = LongArray(bsMonthDays.size + 1).apply {
        var total = 0L
        for (i in bsMonthDays.indices) {
            this[i] = total
            for (d in bsMonthDays[i]) total += d
        }
        this[bsMonthDays.size] = total
    }

    private val anchorAdDate: LocalDate = LocalDate.of(1918, 4, 13) // 1975-01-01 BS
    private val nepalZone: ZoneId = ZoneOffset.ofHoursMinutes(5, 45) // Asia/Kathmandu UTC+05:45

    private val adDateFmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())
    private val adDateTimeFmt = DateTimeFormatter.ofPattern("MMM d, yyyy, h:mm a", Locale.getDefault())
    private val timeOnlyFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
    private val dateOnlyRegex = Regex("""^\d{4}-\d{2}-\d{2}$""")

    fun adToBs(adDate: LocalDate): BsDate? {
        val diffDays = ChronoUnit.DAYS.between(anchorAdDate, adDate)
        val totalDays = yearDayOffsets[bsMonthDays.size]
        if (diffDays < 0L || diffDays >= totalDays) return null

        // Binary search year index
        var lo = 0
        var hi = bsMonthDays.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (yearDayOffsets[mid] <= diffDays) lo = mid else hi = mid - 1
        }
        var remaining = (diffDays - yearDayOffsets[lo]).toInt()
        val months = bsMonthDays[lo]
        for (m in 0 until 12) {
            if (remaining < months[m]) {
                return BsDate(
                    year = MIN_BS_YEAR + lo,
                    month = m + 1,
                    day = remaining + 1,
                    monthName = monthNames[m],
                )
            }
            remaining -= months[m]
        }
        return null
    }

    val bsMonthNames: List<String> get() = monthNames

    fun daysInBsMonth(bsYear: Int, bsMonth: Int): Int {
        val idx = bsYear - MIN_BS_YEAR
        if (idx !in bsMonthDays.indices || bsMonth !in 1..12) return 30
        return bsMonthDays[idx][bsMonth - 1]
    }

    fun bsToAd(bsYear: Int, bsMonth: Int, bsDay: Int): LocalDate? {
        val idx = bsYear - MIN_BS_YEAR
        if (idx !in bsMonthDays.indices || bsMonth !in 1..12) return null
        val months = bsMonthDays[idx]
        if (bsDay !in 1..months[bsMonth - 1]) return null

        var offset = yearDayOffsets[idx]
        for (m in 0 until bsMonth - 1) offset += months[m]
        offset += (bsDay - 1)
        return anchorAdDate.plusDays(offset)
    }

    fun toLocalDate(iso: String): LocalDate? {
        val trimmed = iso.trim()
        if (dateOnlyRegex.matches(trimmed)) {
            return runCatching { LocalDate.parse(trimmed) }.getOrNull()
        }
        val instant = parseInstant(trimmed) ?: return null
        return instant.atZone(nepalZone).toLocalDate()
    }

    fun formatLocalDate(date: LocalDate, calendar: CalendarSystem): String {
        if (calendar == CalendarSystem.BS) {
            val bs = adToBs(date)
            if (bs != null) return "${bs.monthName} ${bs.day}, ${bs.year} BS"
        }
        return date.format(adDateFmt)
    }

    fun localDateToIsoNoonNpt(date: LocalDate): String =
        date.atTime(12, 0).atOffset(ZoneOffset.ofHoursMinutes(5, 45)).toInstant().toString()

    private val dateFormatCache = ConcurrentHashMap<String, String>(256)
    private val dateTimeFormatCache = ConcurrentHashMap<String, String>(256)

    fun formatDate(iso: String, calendar: CalendarSystem): String {
        val key = "${calendar.ordinal}:$iso"
        dateFormatCache[key]?.let { return it }

        val trimmed = iso.trim()
        val result = if (trimmed.length == 10 && trimmed[4] == '-' && trimmed[7] == '-') {
            val localDate = runCatching { LocalDate.parse(trimmed) }.getOrNull()
            if (localDate == null) {
                trimmed
            } else if (calendar == CalendarSystem.BS) {
                adToBs(localDate)?.let { "${it.monthName} ${it.day}, ${it.year} BS" }
                    ?: localDate.format(adDateFmt)
            } else {
                localDate.format(adDateFmt)
            }
        } else {
            val instant = parseInstant(trimmed)
            if (instant == null) {
                trimmed.take(10)
            } else if (calendar == CalendarSystem.BS) {
                adToBs(instant.atZone(nepalZone).toLocalDate())?.let { "${it.monthName} ${it.day}, ${it.year} BS" }
                    ?: instant.atZone(ZoneId.systemDefault()).format(adDateFmt)
            } else {
                instant.atZone(ZoneId.systemDefault()).format(adDateFmt)
            }
        }
        if (dateFormatCache.size < 1024) dateFormatCache[key] = result
        return result
    }

    fun formatDateTime(iso: String, calendar: CalendarSystem): String {
        val key = "${calendar.ordinal}:$iso"
        dateTimeFormatCache[key]?.let { return it }

        val trimmed = iso.trim()
        if (trimmed.length == 10 && trimmed[4] == '-' && trimmed[7] == '-') {
            return formatDate(trimmed, calendar)
        }

        val instant = parseInstant(trimmed)
        val result = if (instant == null) {
            trimmed.replace("T", " ").take(16)
        } else {
            val localZoned: ZonedDateTime = instant.atZone(ZoneId.systemDefault())
            if (calendar == CalendarSystem.BS) {
                adToBs(instant.atZone(nepalZone).toLocalDate())?.let {
                    "${it.monthName} ${it.day}, ${it.year} BS, ${localZoned.format(timeOnlyFmt)}"
                } ?: localZoned.format(adDateTimeFmt)
            } else {
                localZoned.format(adDateTimeFmt)
            }
        }
        if (dateTimeFormatCache.size < 1024) dateTimeFormatCache[key] = result
        return result
    }

    /**
     * Zero-exception fast path for SQLite UTC ("YYYY-MM-DD HH:MM:SS") and ISO-8601 ("...Z") timestamps.
     * Avoids throwing DateTimeParseException stack traces during fast LazyColumn scrolling.
     */
    private fun parseInstant(raw: String): Instant? {
        if (raw.length < 16) return null
        if (raw.length >= 19 && raw[10] == ' ') {
            val normalized = raw.substring(0, 10) + "T" + raw.substring(11)
            runCatching { return LocalDateTime.parse(normalized).toInstant(ZoneOffset.UTC) }
        }
        if (raw.endsWith("Z")) {
            runCatching { return Instant.parse(raw) }
        }
        runCatching { return OffsetDateTime.parse(raw).toInstant() }
        runCatching { return LocalDateTime.parse(raw).toInstant(ZoneOffset.UTC) }
        return null
    }
}
