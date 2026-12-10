package app.screenclock.data.weather

import app.screenclock.domain.weather.CityCandidate
import app.screenclock.domain.weather.caiyunSkyconCode
import app.screenclock.domain.weather.normalizeCaiyunToken
import app.screenclock.domain.weather.weatherPhrase
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CaiyunWeatherTest {
    @Test
    fun forecastUrlPutsLongitudeBeforeLatitudeInsideTheTokenPath() {
        val url = caiyunForecastUrl("TAkhjf8d1nlSlspN", 30.2741, 120.1551)
        assertTrue(url.startsWith("https://api.caiyunapp.com/v2.5/TAkhjf8d1nlSlspN/"))
        assertTrue(url.contains("/120.1551,30.2741/weather.json"))
        assertTrue(url.contains("unit=metric:v2"))
        assertTrue(allowedWeatherUrl(url))
    }

    @Test
    fun caiyunHostIsAllowedOnlyForTheVersionedForecastPath() {
        assertFalse(allowedWeatherUrl("https://api.caiyunapp.com/v2.5"))
        assertFalse(allowedWeatherUrl("https://api.caiyunapp.com/v2.5/tok/1,2/realtime.json"))
        assertFalse(allowedWeatherUrl("http://api.caiyunapp.com/v2.5/tok/1,2/weather.json"))
        assertFalse(allowedWeatherUrl("https://caiyunapp.com/v2.5/tok/1,2/weather.json"))
    }

    @Test
    fun skyconMapsToWmoOrPrivateCodes() {
        assertEquals(0, caiyunSkyconCode("CLEAR_DAY"))
        assertEquals(2, caiyunSkyconCode("PARTLY_CLOUDY_NIGHT"))
        assertEquals(3, caiyunSkyconCode("CLOUDY"))
        assertEquals(45, caiyunSkyconCode("FOG"))
        assertEquals(61, caiyunSkyconCode("LIGHT_RAIN"))
        assertEquals(65, caiyunSkyconCode("HEAVY_RAIN"))
        assertEquals(75, caiyunSkyconCode("HEAVY_SNOW"))
        assertNull(caiyunSkyconCode("WATERSPOUT"))
        assertNull(caiyunSkyconCode(null))
        // Private codes get their own Chinese words.
        assertEquals("霾", weatherPhrase(caiyunSkyconCode("MODERATE_HAZE")))
        assertEquals("浮尘", weatherPhrase(caiyunSkyconCode("DUST")))
        assertEquals("沙尘", weatherPhrase(caiyunSkyconCode("SAND")))
        assertEquals("大风", weatherPhrase(caiyunSkyconCode("WIND")))
        assertEquals("暴雨", weatherPhrase(caiyunSkyconCode("STORM_RAIN")))
        assertEquals("暴雪", weatherPhrase(caiyunSkyconCode("STORM_SNOW")))
    }

    @Test
    fun forecastReadsRealtimeAndTodayRange() {
        val body = """
            {"status":"ok","api_version":"v2.5",
             "result":{
               "realtime":{"temperature":18.5,"skycon":"PARTLY_CLOUDY_DAY","humidity":0.5},
               "daily":{"temperature":[{"max":26.4,"min":14.1,"avg":19.9}]}
             }}
        """.trimIndent()
        val cache = parseCaiyunForecast(body, 9) ?: error("body")
        assertEquals(19, cache.temperatureC)
        assertEquals(2, cache.code)
        assertEquals(26, cache.highC)
        assertEquals(14, cache.lowC)
        assertEquals(9L, cache.fetchedAtEpochMillis)
    }

    @Test
    fun forecastFailsOnErrorStatusOrMissingTemperature() {
        assertNull(parseCaiyunForecast("""{"status":"failed","error":"bad token"}""", 1))
        assertNull(parseCaiyunForecast("""{"status":"ok","result":{"realtime":{"skycon":"FOG"}}}""", 1))
        assertNull(parseCaiyunForecast("nope", 1))
    }

    @Test
    fun tokenKeepsOnlyPlainAsciiPathText() {
        assertEquals("TAkhjf8d1nlSlspN", normalizeCaiyunToken("  TAkhjf8d1nlSlspN  "))
        assertNull(normalizeCaiyunToken(""))
        assertNull(normalizeCaiyunToken("   "))
        assertNull(normalizeCaiyunToken("abc"))
        assertNull(normalizeCaiyunToken("tok/en?x=1"))
        assertNull(normalizeCaiyunToken("中文token12345"))
    }

    @Test
    fun clientKeepsCitySearchEmptyAndBadCoordinatesFailClosed() {
        var calls = 0
        val client = CaiyunClient("TAkhjf8d1nlSlspN") { calls += 1; "" }
        assertEquals(emptyList<CityCandidate>(), client.search("杭州"))
        assertEquals(0, calls)
        try {
            client.forecast(0.0, Double.NaN, 0)
            fail("bad coordinates must fail closed")
        } catch (error: IOException) {
            assertEquals(0, calls)
            assertEquals("weather coordinate", error.message)
        }
    }
}
