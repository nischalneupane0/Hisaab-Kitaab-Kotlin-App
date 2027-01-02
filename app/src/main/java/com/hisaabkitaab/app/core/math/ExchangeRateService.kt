package com.hisaabkitaab.app.core.math

import android.content.Context
import com.hisaabkitaab.app.BuildConfig
import com.hisaabkitaab.app.HisaabKitaabApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@Serializable
data class NprExchangeRates(
    val date: String,
    val source: String,
    val ratesToNpr: Map<String, Double>,
    val fetchedNepalDate: String = date,
    val publishedOn: String? = null,
    val modifiedOn: String? = null,
    val fetchedAtMs: Long = System.currentTimeMillis(),
    val isLive: Boolean = true,
) {
    /**
     * Returns the value of 1 unit of [currencyCode] in NPR.
     */
    fun rateToNpr(currencyCode: String): Double? {
        val code = currencyCode.trim().uppercase(Locale.ROOT)
        if (code == "NPR") return 1.0
        return ratesToNpr[code]?.takeIf { it > 0.0 }
    }

    /**
     * Returns the value of 1 unit of [fromCurrency] in [targetCurrency] via NPR.
     */
    fun conversionRate(fromCurrency: String, targetCurrency: String = "NPR"): Double? {
        val from = fromCurrency.trim().uppercase(Locale.ROOT)
        val target = targetCurrency.trim().uppercase(Locale.ROOT)
        if (from == target) return 1.0
        val fromToNpr = rateToNpr(from) ?: return null
        val targetToNpr = rateToNpr(target) ?: return null
        return fromToNpr / targetToNpr
    }

    /**
     * Human-readable NRB date/time stamp showing intraday modification time when available.
     */
    fun displayStamp(): String {
        val timePart = (modifiedOn?.takeIf { it.startsWith(date) } ?: publishedOn)
            ?.substringAfter(" ", "")
            ?.take(5)
            ?.takeIf { it.length == 5 }
        return if (timePart != null) "$date $timePart NPT" else date
    }
}

/**
 * Fetches and caches official Nepal Rastra Bank (NRB) forex rates in NPR.
 *
 * - For **today**: uses a 15-minute freshness window so any intraday NRB rate updates
 *   are reflected accurately without excessive requests or database load.
 * - For **past dates**: fetches the exact historical NRB published rate for that expense date
 *   and caches it immutably per date.
 */
object ExchangeRateService {
    private const val PREFS_NAME = "hk_npr_exchange_rates"
    private const val KEY_TODAY_RATES = "cached_npr_rates_v2"
    private const val KEY_HIST_PREFIX = "cached_npr_hist_"

    private const val NRB_APP_RATE_URL = "https://www.nrb.org.np/api/forex/v1/app-rate"
    private const val NRB_RATES_URL = "https://www.nrb.org.np/api/forex/v1/rates"
    private const val OPEN_ER_NPR_URL = "https://open.er-api.com/v6/latest/NPR"
    private const val USER_AGENT = "HisaabKitaab/1.2 (Android)"

    // 15-minute intraday freshness window for today's live NRB rate
    private const val INTRADAY_TTL_MS = 15L * 60L * 1000L

    private val NEPAL_OFFSET: ZoneOffset = ZoneOffset.ofHoursMinutes(5, 45)
    private val ISO_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val ISO_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    private val json get() = HisaabKitaabApp.sharedJson

    val FALLBACK_RATES_TO_NPR: Map<String, Double> = linkedMapOf(
        "NPR" to 1.0,
        "INR" to 1.60,
        "USD" to 149.70,
        "EUR" to 157.80,
        "GBP" to 189.77,
        "AUD" to 96.95,
        "CAD" to 103.49,
        "JPY" to 0.9185,
        "AED" to 40.76,
        "QAR" to 41.05,
        "SAR" to 39.89,
        "MYR" to 35.82,
        "SGD" to 114.79,
        "CNY" to 22.46,
        "KRW" to 0.1125,
        "THB" to 4.39,
        "HKD" to 19.09,
        "CHF" to 171.08,
        "KWD" to 482.21,
        "BHD" to 397.01,
        "OMR" to 388.80,
    )

    private val allowedCodes: Set<String> = CurrencyFormatter.supportedCurrencies.map { it.code }.toSet()

    @Volatile
    private var todayMemoryCache: NprExchangeRates? = null
    private val historicalMemoryCache = ConcurrentHashMap<String, NprExchangeRates>()

    fun todayNepalDate(instant: Instant = Instant.now()): String =
        ZonedDateTime.ofInstant(instant, NEPAL_OFFSET).toLocalDate().format(ISO_DATE_FMT)

    fun fallbackRates(date: String = todayNepalDate()): NprExchangeRates = NprExchangeRates(
        date = date,
        source = "Offline Reference Rates",
        ratesToNpr = FALLBACK_RATES_TO_NPR,
        fetchedNepalDate = todayNepalDate(),
        fetchedAtMs = System.currentTimeMillis(),
        isLive = false,
    )

    /**
     * Returns immediately available cached rates (memory or SharedPreferences) or built-in fallback.
     */
    fun getCachedOrFallback(context: Context, targetDateIso: String? = null): NprExchangeRates {
        val today = todayNepalDate()
        if (!targetDateIso.isNullOrBlank() && ISO_DATE_REGEX.matches(targetDateIso) && targetDateIso < today) {
            historicalMemoryCache[targetDateIso]?.let { return it }
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val rawHist = prefs.getString("$KEY_HIST_PREFIX$targetDateIso", null)
            if (!rawHist.isNullOrBlank()) {
                val parsed = runCatching {
                    json.decodeFromString(NprExchangeRates.serializer(), rawHist)
                }.getOrNull()
                if (parsed != null && parsed.ratesToNpr.isNotEmpty()) {
                    historicalMemoryCache[targetDateIso] = parsed
                    return parsed
                }
            }
        }

        todayMemoryCache?.let { return it }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_TODAY_RATES, null)
        if (!raw.isNullOrBlank()) {
            val parsed = runCatching {
                json.decodeFromString(NprExchangeRates.serializer(), raw)
            }.getOrNull()
            if (parsed != null && parsed.ratesToNpr.isNotEmpty()) {
                todayMemoryCache = parsed
                return parsed
            }
        }
        return fallbackRates(targetDateIso ?: today)
    }

    private fun saveTodayCache(context: Context, rates: NprExchangeRates) {
        todayMemoryCache = rates
        runCatching {
            val encoded = json.encodeToString(NprExchangeRates.serializer(), rates)
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_TODAY_RATES, encoded)
                .apply()
        }
    }

    private fun saveHistoricalCache(context: Context, requestedDate: String, rates: NprExchangeRates) {
        historicalMemoryCache[requestedDate] = rates
        runCatching {
            val encoded = json.encodeToString(NprExchangeRates.serializer(), rates)
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString("$KEY_HIST_PREFIX$requestedDate", encoded)
                .apply()
        }
    }

    suspend fun getTodayRates(
        context: Context,
        httpClient: OkHttpClient,
        forceRefresh: Boolean = false,
    ): NprExchangeRates = getRatesForDate(context, httpClient, targetDateIso = null, forceRefresh = forceRefresh)

    /**
     * Fetches official NRB NPR rates for [targetDateIso] (or today if null/today).
     * - Today: cached for 15 minutes to capture intraday NRB updates accurately.
     * - Past date: cached immutably per date.
     */
    suspend fun getRatesForDate(
        context: Context,
        httpClient: OkHttpClient,
        targetDateIso: String? = null,
        forceRefresh: Boolean = false,
    ): NprExchangeRates = withContext(Dispatchers.IO) {
        val today = todayNepalDate()
        val effectiveDate = targetDateIso
            ?.takeIf { ISO_DATE_REGEX.matches(it) && it < today }
            ?: today
        val isHistorical = effectiveDate < today
        val nowMs = System.currentTimeMillis()

        if (!forceRefresh) {
            if (isHistorical) {
                val cachedHist = historicalMemoryCache[effectiveDate]
                    ?: getCachedOrFallback(context, effectiveDate).takeIf { it.isLive && it.date <= effectiveDate && it.fetchedNepalDate == effectiveDate }
                if (cachedHist != null) return@withContext cachedHist
            } else {
                val cachedToday = getCachedOrFallback(context)
                val ageMs = nowMs - cachedToday.fetchedAtMs
                if (cachedToday.isLive && cachedToday.fetchedNepalDate == today && ageMs in 0L..INTRADAY_TTL_MS) {
                    return@withContext cachedToday
                }
            }
        }

        val quickClient = httpClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        if (isHistorical) {
            val fromDate = runCatching {
                LocalDate.parse(effectiveDate, ISO_DATE_FMT).minusDays(6).format(ISO_DATE_FMT)
            }.getOrDefault(effectiveDate)
            val histUrl = "$NRB_RATES_URL?page=1&per_page=10&from=$fromDate&to=$effectiveDate"
            fetchRawJson(quickClient, histUrl)?.let { raw ->
                parseNrbHistoricalRates(raw, effectiveDate)?.let { parsed ->
                    saveHistoricalCache(context, effectiveDate, parsed)
                    return@withContext parsed
                }
            }

            // Fallback to Hisaab Kitaab backend proxy for historical date
            val backendHistUrl = "${BuildConfig.API_BASE_URL.trimEnd('/')}/api/v1/exchange-rates?date=$effectiveDate"
            fetchRawJson(quickClient, backendHistUrl)?.let { raw ->
                parseBackendEnvelopeRates(raw, effectiveDate)?.let { parsed ->
                    saveHistoricalCache(context, effectiveDate, parsed)
                    return@withContext parsed
                }
            }
        }

        // 1. Official Nepal Rastra Bank (NRB) live app-rate
        fetchRawJson(quickClient, NRB_APP_RATE_URL)?.let { raw ->
            parseNrbAppRates(raw, today)?.let { parsed ->
                saveTodayCache(context, parsed)
                return@withContext parsed
            }
        }

        // 2. Hisaab Kitaab backend proxy (/api/v1/exchange-rates)
        val backendUrl = "${BuildConfig.API_BASE_URL.trimEnd('/')}/api/v1/exchange-rates"
        fetchRawJson(quickClient, backendUrl)?.let { raw ->
            parseBackendEnvelopeRates(raw, today)?.let { parsed ->
                saveTodayCache(context, parsed)
                return@withContext parsed
            }
        }

        // 3. Fallback: Open ExchangeRate API (NPR base)
        fetchRawJson(quickClient, OPEN_ER_NPR_URL)?.let { raw ->
            parseOpenErRates(raw, today)?.let { parsed ->
                saveTodayCache(context, parsed)
                return@withContext parsed
            }
        }

        val cached = getCachedOrFallback(context, effectiveDate)
        if (cached.ratesToNpr.isNotEmpty()) {
            cached.copy(isLive = false)
        } else {
            fallbackRates(effectiveDate)
        }
    }

    private fun fetchRawJson(client: OkHttpClient, url: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .cacheControl(CacheControl.Builder().noCache().build())
            .get()
            .build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@use null
            res.body?.string()?.takeIf { it.isNotBlank() }
        }
    }.getOrNull()

    private fun computeNrbRate(code: String, unit: Double, buy: Double?, sell: Double?): Double? {
        if (unit <= 0.0) return null
        val perUnit = when {
            code == "INR" && buy != null && buy > 0.0 -> buy / unit
            buy != null && buy > 0.0 && sell != null && sell > 0.0 -> ((buy + sell) / 2.0) / unit
            sell != null && sell > 0.0 -> sell / unit
            buy != null && buy > 0.0 -> buy / unit
            else -> return null
        }
        return if (perUnit.isFinite() && perUnit > 0.0) roundRate(perUnit) else null
    }

    /**
     * Parses Nepal Rastra Bank `app-rate` JSON array (includes `published_on` and `modified_on`).
     */
    internal fun parseNrbAppRates(rawJson: String, todayNepal: String = todayNepalDate()): NprExchangeRates? {
        val arr = runCatching { json.parseToJsonElement(rawJson).jsonArray }.getOrNull() ?: return null
        if (arr.isEmpty()) return null

        val map = LinkedHashMap<String, Double>()
        map["NPR"] = 1.0
        var latestDate = ""
        var publishedOn: String? = null
        var modifiedOn: String? = null

        for (el in arr) {
            val obj = el as? JsonObject ?: continue
            val code = obj["iso3"]?.jsonPrimitive?.contentOrNull?.trim()?.uppercase(Locale.ROOT) ?: continue
            if (code !in allowedCodes || code == "NPR") continue

            val unit = obj["unit"]?.jsonPrimitive?.doubleOrNull ?: continue
            val buy = obj["buy"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
            val sell = obj["sell"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()

            computeNrbRate(code, unit, buy, sell)?.let { map[code] = it }

            val dateStr = obj["date"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (ISO_DATE_REGEX.matches(dateStr) && dateStr > latestDate) {
                latestDate = dateStr
            }
            val pub = obj["published_on"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
            if (pub != null && (publishedOn == null || pub > publishedOn!!)) {
                publishedOn = pub
            }
            val mod = obj["modified_on"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
            if (mod != null && (modifiedOn == null || mod > modifiedOn!!)) {
                modifiedOn = mod
            }
        }

        if (map.size < 4) return null
        if (!map.containsKey("INR")) map["INR"] = 1.60

        return NprExchangeRates(
            date = latestDate.ifBlank { todayNepal },
            source = "NRB",
            ratesToNpr = map,
            fetchedNepalDate = todayNepal,
            publishedOn = publishedOn,
            modifiedOn = modifiedOn,
            fetchedAtMs = System.currentTimeMillis(),
            isLive = true,
        )
    }

    /**
     * Parses Nepal Rastra Bank historical `/rates` endpoint payload for a specific date.
     */
    internal fun parseNrbHistoricalRates(rawJson: String, requestedDate: String): NprExchangeRates? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val data = root["data"] as? JsonObject ?: return null
        val payload = data["payload"]?.jsonArray ?: return null
        if (payload.isEmpty()) return null

        val days = payload.mapNotNull { it as? JsonObject }
            .filter { ISO_DATE_REGEX.matches(it["date"]?.jsonPrimitive?.contentOrNull.orEmpty()) }
            .sortedBy { it["date"]?.jsonPrimitive?.contentOrNull.orEmpty() }

        val picked = days.firstOrNull { it["date"]?.jsonPrimitive?.contentOrNull == requestedDate }
            ?: days.lastOrNull { (it["date"]?.jsonPrimitive?.contentOrNull ?: "") <= requestedDate }
            ?: days.lastOrNull()
            ?: return null

        val ratesArr = picked["rates"]?.jsonArray ?: return null
        val map = LinkedHashMap<String, Double>()
        map["NPR"] = 1.0

        for (el in ratesArr) {
            val item = el as? JsonObject ?: continue
            val curObj = item["currency"] as? JsonObject ?: continue
            val code = curObj["iso3"]?.jsonPrimitive?.contentOrNull?.trim()?.uppercase(Locale.ROOT) ?: continue
            if (code !in allowedCodes || code == "NPR") continue
            val unit = curObj["unit"]?.jsonPrimitive?.doubleOrNull ?: continue
            val buy = item["buy"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
            val sell = item["sell"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
            computeNrbRate(code, unit, buy, sell)?.let { map[code] = it }
        }

        if (map.size < 4) return null
        if (!map.containsKey("INR")) map["INR"] = 1.60

        val resolvedDate = picked["date"]?.jsonPrimitive?.contentOrNull ?: requestedDate
        return NprExchangeRates(
            date = resolvedDate,
            source = "NRB",
            ratesToNpr = map,
            fetchedNepalDate = requestedDate,
            publishedOn = picked["published_on"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() },
            modifiedOn = picked["modified_on"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() },
            fetchedAtMs = System.currentTimeMillis(),
            isLive = true,
        )
    }

    internal fun parseBackendEnvelopeRates(rawJson: String, targetDate: String = todayNepalDate()): NprExchangeRates? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val data = root["data"] as? JsonObject ?: return null
        val ratesObj = data["ratesToNpr"] as? JsonObject ?: return null

        val map = LinkedHashMap<String, Double>()
        map["NPR"] = 1.0
        for ((k, v) in ratesObj) {
            val code = k.trim().uppercase(Locale.ROOT)
            if (code !in allowedCodes || code == "NPR") continue
            val num = v.jsonPrimitive.doubleOrNull ?: continue
            if (num.isFinite() && num > 0.0) {
                map[code] = roundRate(num)
            }
        }
        if (map.size < 4) return null
        val date = data["date"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: targetDate
        val source = data["source"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "NRB"
        return NprExchangeRates(
            date = date,
            source = if (source.contains("NRB", ignoreCase = true)) "NRB" else source,
            ratesToNpr = map,
            fetchedNepalDate = targetDate,
            publishedOn = data["publishedOn"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            modifiedOn = data["modifiedOn"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            fetchedAtMs = System.currentTimeMillis(),
            isLive = !source.contains("Offline", ignoreCase = true),
        )
    }

    internal fun parseOpenErRates(rawJson: String, todayNepal: String = todayNepalDate()): NprExchangeRates? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val ratesObj = root["rates"] as? JsonObject ?: return null

        val map = LinkedHashMap<String, Double>()
        map["NPR"] = 1.0
        for ((k, v) in ratesObj) {
            val code = k.trim().uppercase(Locale.ROOT)
            if (code !in allowedCodes || code == "NPR") continue
            val foreignPerNpr = v.jsonPrimitive.doubleOrNull ?: continue
            if (foreignPerNpr.isFinite() && foreignPerNpr > 0.0) {
                map[code] = roundRate(1.0 / foreignPerNpr)
            }
        }
        if (map.size < 4) return null
        return NprExchangeRates(
            date = todayNepal,
            source = "ExchangeRate-API",
            ratesToNpr = map,
            fetchedNepalDate = todayNepal,
            fetchedAtMs = System.currentTimeMillis(),
            isLive = true,
        )
    }

    /**
     * Converts an amount string entered in [fromCurrencyCode] into exact minor units of [targetCurrencyCode]
     * (default NPR paisa) using BigDecimal precision.
     */
    fun convertToTargetMinorUnits(
        amountInput: String,
        fromCurrencyCode: String,
        targetCurrencyCode: String = "NPR",
        rates: NprExchangeRates,
    ): Long {
        val cleaned = amountInput.trim().replace(",", "")
        require(cleaned.isNotEmpty()) { "Amount is required" }
        val from = fromCurrencyCode.trim().uppercase(Locale.ROOT)
        val target = targetCurrencyCode.trim().uppercase(Locale.ROOT)
        if (from == target) {
            return CurrencyFormatter.toMinorUnits(cleaned, target)
        }
        val rate = rates.conversionRate(from, target)
            ?: throw IllegalStateException("Exchange rate unavailable for $from")
        val targetMeta = CurrencyFormatter.getMeta(target)
        val factor = BigDecimal.TEN.pow(targetMeta.decimals)
        val bd = BigDecimal(cleaned)
            .multiply(BigDecimal.valueOf(rate))
            .multiply(factor)
            .setScale(0, RoundingMode.HALF_UP)
        return bd.longValueExact()
    }

    fun formatRateBadge(rate: Double): String {
        val bd = BigDecimal.valueOf(rate)
        val scale = if (rate < 1.0) 4 else 2
        return bd.setScale(scale, RoundingMode.HALF_UP).toPlainString()
    }

    private fun roundRate(value: Double): Double =
        BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP).toDouble()
}
