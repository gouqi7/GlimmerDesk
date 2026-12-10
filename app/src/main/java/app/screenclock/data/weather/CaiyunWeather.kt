package app.screenclock.data.weather

import app.screenclock.domain.weather.CityCandidate
import app.screenclock.domain.weather.WeatherCache
import app.screenclock.domain.weather.caiyunSkyconCode
import app.screenclock.domain.weather.celsiusInt
import app.screenclock.domain.weather.coordinateOk
import java.io.IOException

/**
 * Caiyun general forecast (`weather.json` returns realtime + daily in one call).
 * There is no Caiyun city-search endpoint, so [search] stays with Open-Meteo.
 */
internal fun caiyunForecastUrl(token: String, latitude: Double, longitude: Double): String {
    require(coordinateOk(latitude, longitude))
    // Caiyun wants longitude first — the opposite of the Open-Meteo query params.
    return "https://$CAIYUN_HOST/v2.5/$token/" +
        "${coordinateText(longitude)},${coordinateText(latitude)}/weather.json" +
        "?lang=zh_CN&unit=metric:v2&dailysteps=1&alert=false"
}

/**
 * One weather.json body as a cache. Null when realtime temperature is missing,
 * the API reports an error, or the body is not JSON.
 */
internal fun parseCaiyunForecast(body: String, fetchedAtEpochMillis: Long): WeatherCache? {
    val root = parseJson(body) as? JsonValue.Obj ?: return null
    if (root.str("status") != "ok") return null
    val result = root.fields["result"] as? JsonValue.Obj ?: return null
    val realtime = result.fields["realtime"] as? JsonValue.Obj ?: return null
    val temperature = realtime.num("temperature")?.let(::celsiusInt) ?: return null
    val code = caiyunSkyconCode(realtime.str("skycon"))
    val daily = result.fields["daily"] as? JsonValue.Obj
    val today = ((daily?.fields?.get("temperature") as? JsonValue.Arr)?.items
        ?.firstOrNull() as? JsonValue.Obj)
    val high = today?.num("max")?.let(::celsiusInt)
    val low = today?.num("min")?.let(::celsiusInt)
    val range = if (high != null && low != null) high to low else null
    return WeatherCache(
        temperatureC = temperature,
        code = code,
        highC = range?.first,
        lowC = range?.second,
        fetchedAtEpochMillis = fetchedAtEpochMillis,
    )
}

class CaiyunClient(
    private val token: String,
    private val transport: WeatherTransport = HttpWeatherTransport(),
) : WeatherSource {
    /** Caiyun has no search endpoint; callers keep Open-Meteo for city search. */
    override fun search(rawQuery: String): List<CityCandidate> = emptyList()

    override fun forecast(latitude: Double, longitude: Double, fetchedAtEpochMillis: Long): WeatherCache {
        if (!coordinateOk(latitude, longitude)) throw IOException("weather coordinate")
        val body = transport.get(caiyunForecastUrl(token, latitude, longitude))
        return parseCaiyunForecast(body, fetchedAtEpochMillis) ?: throw IOException("weather body")
    }
}
