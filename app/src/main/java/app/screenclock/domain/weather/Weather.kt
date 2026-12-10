package app.screenclock.domain.weather

import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** One saved place. The label is what the settings page shows. */
data class SavedCity(
    val label: String,
    val latitude: Double,
    val longitude: Double,
)

/** One row from city search, before the user picks it. */
data class CityCandidate(
    val label: String,
    val latitude: Double,
    val longitude: Double,
)

/**
 * Last forecast kept on the device.
 * [code] is the WMO code, or one of the app-private codes [CAIYUN_CODE_BASE]+
 * used for phenomena the WMO table does not name (haze, dust, storm…).
 * High and low are both present or both absent.
 */
data class WeatherCache(
    val temperatureC: Int,
    val code: Int?,
    val highC: Int?,
    val lowC: Int?,
    val fetchedAtEpochMillis: Long,
)

data class WeatherPreferences(
    val enabled: Boolean = false,
    val useLocation: Boolean = false,
    val city: SavedCity? = null,
    val cache: WeatherCache? = null,
    /** Caiyun API token. A non-null value switches the forecast source from Open-Meteo. */
    val caiyunToken: String? = null,
)

const val WEATHER_CACHE_TTL_MILLIS: Long = 30L * 60L * 1000L

/** Past this age the face hides the weather rather than show an old reading as current. */
const val WEATHER_DISPLAY_MAX_AGE_MILLIS: Long = 6L * 60L * 60L * 1000L
const val CITY_QUERY_MAX: Int = 40

/** App-private codes above this base cover phenomena without a WMO code. */
private const val CAIYUN_CODE_BASE = 500
private const val CODE_HAZE = CAIYUN_CODE_BASE
private const val CODE_DUST = CAIYUN_CODE_BASE + 1
private const val CODE_SAND = CAIYUN_CODE_BASE + 2
private const val CODE_WIND = CAIYUN_CODE_BASE + 3
private const val CODE_STORM_RAIN = CAIYUN_CODE_BASE + 4
private const val CODE_STORM_SNOW = CAIYUN_CODE_BASE + 5

/**
 * One Caiyun `skycon` value as a code [weatherPhrase] understands.
 * WMO codes are reused where a close meaning exists; the rest are private codes.
 */
fun caiyunSkyconCode(skycon: String?): Int? = when (skycon?.trim()?.uppercase()) {
    "CLEAR_DAY", "CLEAR_NIGHT" -> 0
    "PARTLY_CLOUDY_DAY", "PARTLY_CLOUDY_NIGHT" -> 2
    "CLOUDY" -> 3
    "FOG" -> 45
    "LIGHT_RAIN" -> 61
    "MODERATE_RAIN" -> 63
    "HEAVY_RAIN" -> 65
    "RAIN" -> 63
    "STORM_RAIN" -> CODE_STORM_RAIN
    "LIGHT_SNOW" -> 71
    "MODERATE_SNOW" -> 73
    "HEAVY_SNOW" -> 75
    "SNOW" -> 73
    "STORM_SNOW" -> CODE_STORM_SNOW
    "LIGHT_HAZE", "MODERATE_HAZE", "HEAVY_HAZE" -> CODE_HAZE
    "DUST" -> CODE_DUST
    "SAND" -> CODE_SAND
    "WIND" -> CODE_WIND
    else -> null
}

/** Short Chinese for a code. Unknown and null codes have no phenomenon word. */
fun weatherPhrase(code: Int?): String? = when (code) {
    0, 1 -> "晴"
    2 -> "多云"
    3 -> "阴"
    45, 48 -> "雾"
    51, 53, 55, 56, 57 -> "毛毛雨"
    61, 63, 65, 66, 67 -> "雨"
    71, 73, 75, 77 -> "雪"
    80, 81, 82 -> "阵雨"
    85, 86 -> "阵雪"
    95, 96, 99 -> "雷暴"
    CODE_HAZE -> "霾"
    CODE_DUST -> "浮尘"
    CODE_SAND -> "沙尘"
    CODE_WIND -> "大风"
    CODE_STORM_RAIN -> "暴雨"
    CODE_STORM_SNOW -> "暴雪"
    else -> null
}

private val CaiyunTokenPattern = Regex("[A-Za-z0-9_-]{8,64}")

/** Trimmed token, kept only when it is plain ASCII path text; anything else is no token. */
fun normalizeCaiyunToken(raw: String?): String? =
    raw?.trim()?.takeIf { it.matches(CaiyunTokenPattern) }

/** Nearest integer Celsius. Non-finite values are not a temperature. */
/** Nearest integer Celsius. Non-finite and absurd values are not a temperature. */
fun celsiusInt(value: Double): Int? {
    if (!value.isFinite()) return null
    if (value < TEMPERATURE_MIN_C || value > TEMPERATURE_MAX_C) return null
    return value.roundToInt()
}

/** Weather codes are whole numbers. Anything else is unknown, never rounded into a code. */
fun weatherCodeInt(value: Double): Int? {
    if (!value.isFinite() || value % 1.0 != 0.0) return null
    if (value < Int.MIN_VALUE || value > Int.MAX_VALUE) return null
    return value.toInt()
}

private const val TEMPERATURE_MIN_C: Double = -100.0
private const val TEMPERATURE_MAX_C: Double = 100.0

/**
 * One clock line: `晴 18°`, with today's high and low when asked: `晴 18° · 26° / 14°`.
 * A [city] leads the line without its region: `成都 · 晴 18° · 26° / 14°`.
 * An unknown code keeps the temperature and still may show the range. Null cache hides the slot.
 */
fun formatWeatherLine(cache: WeatherCache?, showRange: Boolean, city: String? = null): String? {
    if (cache == null) return null
    val temp = "${cache.temperatureC}°"
    val phrase = weatherPhrase(cache.code)
    val reading = if (phrase == null) temp else "$phrase $temp"
    val base = city?.let(::shortPlaceName)?.let { "$it · $reading" } ?: reading
    if (!showRange) return base
    val high = cache.highC ?: return base
    val low = cache.lowC ?: return base
    return "$base · $high° / $low°"
}

/** Fresh when the age is in `[0, 30 min)`. A clock that moved backwards is stale. */
fun cacheFresh(
    fetchedAtEpochMillis: Long?,
    nowEpochMillis: Long,
    ttlMillis: Long = WEATHER_CACHE_TTL_MILLIS,
): Boolean {
    if (fetchedAtEpochMillis == null) return false
    val age = nowEpochMillis - fetchedAtEpochMillis
    return age in 0 until ttlMillis
}

fun shouldFetchWeather(
    enabled: Boolean,
    city: SavedCity?,
    cache: WeatherCache?,
    nowEpochMillis: Long,
): Boolean {
    if (!enabled || city == null) return false
    return !cacheFresh(cache?.fetchedAtEpochMillis, nowEpochMillis)
}

/**
 * The minute loop refreshes at most once per cache window, so a failing network is not
 * polled every minute. A missing or backwards timestamp allows the attempt. User actions
 * (search, picking a city, returning to the front) skip this gate.
 */
fun weatherAttemptAllowed(
    lastAttemptEpochMillis: Long?,
    nowEpochMillis: Long,
    retryAfterMillis: Long = WEATHER_CACHE_TTL_MILLIS,
): Boolean {
    if (lastAttemptEpochMillis == null) return true
    val age = nowEpochMillis - lastAttemptEpochMillis
    return age < 0L || age >= retryAfterMillis
}

/** Trimmed query of 1–40 characters, or null when there is nothing to search. */
fun normalizeCityQuery(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    return trimmed.take(CITY_QUERY_MAX)
}

/** Name plus region, or country when the region is missing or repeats the name. */
fun placeLabel(name: String, admin1: String?, country: String?): String {
    val place = name.trim()
    val region = admin1?.trim()?.takeIf { it.isNotEmpty() && it != place }
    val nation = country?.trim()?.takeIf { it.isNotEmpty() && it != place && it != region }
    val extra = region ?: nation
    return if (extra == null) place else "$place · $extra"
}

/** The clock shows the city alone: `成都 · 四川` from a search becomes `成都`. Blank gives null. */
fun shortPlaceName(label: String): String? =
    label.substringBefore(" · ").trim().takeIf { it.isNotEmpty() }

fun coordinateOk(latitude: Double, longitude: Double): Boolean {
    return latitude.isFinite() && longitude.isFinite() &&
        latitude in -90.0..90.0 && longitude in -180.0..180.0
}

/** A city needs a label and a coordinate. A partial record is no city. */
fun savedCityOrNull(label: String?, latitude: Double?, longitude: Double?): SavedCity? {
    val name = label?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (latitude == null || longitude == null || !coordinateOk(latitude, longitude)) return null
    return SavedCity(name, latitude, longitude)
}

/** Temperature and fetch time are required. A one-sided high/low pair is dropped. */
fun weatherCacheOrNull(
    temperatureC: Int?,
    code: Int?,
    highC: Int?,
    lowC: Int?,
    fetchedAtEpochMillis: Long?,
): WeatherCache? {
    if (temperatureC == null || fetchedAtEpochMillis == null) return null
    val high = highC?.takeIf { lowC != null }
    val low = lowC?.takeIf { highC != null }
    return WeatherCache(temperatureC, code, high, low, fetchedAtEpochMillis)
}

/** Settings text after「更新于」. */
fun formatUpdatedAt(epochMillis: Long, zone: ZoneId): String {
    val time = Instant.ofEpochMilli(epochMillis).atZone(zone)
    val hour = time.hour.toString().padStart(2, '0')
    val minute = time.minute.toString().padStart(2, '0')
    return "${time.monthValue}月${time.dayOfMonth}日 $hour:$minute"
}
