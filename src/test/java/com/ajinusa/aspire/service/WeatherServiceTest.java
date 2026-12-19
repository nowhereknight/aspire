package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.model.Weather;
import com.ajinusa.aspire.util.Json;

/** The weather card's reading of the National Weather Service answers (no network in tests). */
class WeatherServiceTest {

    /** Shaped like api.weather.gov's hourly forecast (trimmed). */
    private static final String HOURLY = "{\"type\":\"Feature\",\"properties\":{\"units\":\"us\",\"periods\":["
            + "{\"number\":1,\"startTime\":\"2026-12-10T18:00:00-06:00\",\"endTime\":\"2026-12-10T19:00:00-06:00\","
            + "\"isDaytime\":false,\"temperature\":61,\"temperatureUnit\":\"F\","
            + "\"icon\":\"https://api.weather.gov/icons/land/night/sct?size=small\",\"shortForecast\":\"Partly Cloudy\"},"
            + "{\"number\":2,\"startTime\":\"2026-12-10T19:00:00-06:00\",\"endTime\":\"2026-12-10T20:00:00-06:00\","
            + "\"isDaytime\":false,\"temperature\":58,\"temperatureUnit\":\"F\","
            + "\"icon\":\"https://api.weather.gov/icons/land/night/few?size=small\",\"shortForecast\":\"Mostly Clear\"}"
            + "]}}";

    @Test
    void theHourRunningNowIsShown() {
        // 7:40 PM Central = 01:40 UTC the next day: the 7-8 PM hour.
        Weather w = WeatherService.fromHourly(HOURLY, Instant.parse("2026-12-11T01:40:00Z"));
        assertEquals(58, w.getTemperature());
        assertEquals("F", w.getUnit());
        assertFalse(w.isDaytime());
        assertEquals(Weather.Kind.CLEAR, w.getKind());
        assertEquals("/img/weather/Night_Clear.png", w.getIcon());
        assertEquals("wx-night-clear", w.getCardClass());
        // Before the first hour ends: the first hour.
        assertEquals(61, WeatherService.fromHourly(HOURLY, Instant.parse("2026-12-11T00:10:00Z")).getTemperature());
        // No periods: nothing.
        assertNull(WeatherService.fromHourly("{\"properties\":{\"periods\":[]}}", Instant.now()));
    }

    @Test
    void iconCodesPickTheOwnersPictures() {
        String base = "https://api.weather.gov/icons/land/day/";
        assertEquals(Weather.Kind.CLEAR, WeatherService.kindOfIcon(base + "skc?size=small"));
        assertEquals(Weather.Kind.PARTLY_CLOUDY, WeatherService.kindOfIcon(base + "wind_sct?size=small"));
        assertEquals(Weather.Kind.CLOUDY, WeatherService.kindOfIcon(base + "ovc"));
        assertEquals(Weather.Kind.RAIN, WeatherService.kindOfIcon(base + "rain_showers,40?size=small"));
        assertEquals(Weather.Kind.THUNDERSTORMS, WeatherService.kindOfIcon(base + "tsra_sct,30/rain,20?size=small"));
        assertEquals(Weather.Kind.WINTER_WEATHER, WeatherService.kindOfIcon(base + "rain_fzra,60"));
        assertEquals(Weather.Kind.FOG, WeatherService.kindOfIcon(base + "haze"));
        assertNull(WeatherService.kindOfIcon("https://example.com/nothing.png"));
        assertEquals(Weather.Kind.RAIN, WeatherService.kindOfWords("Chance Light Rain"));
        assertEquals(Weather.Kind.THUNDERSTORMS, WeatherService.kindOfWords("Showers And Thunderstorms"));
        assertEquals(Weather.Kind.PARTLY_CLOUDY, WeatherService.kindOfWords("Mostly Sunny"));
    }

    @Test
    void pointsGiveTheHourlyForecastAddressOnly() {
        assertEquals("https://api.weather.gov/gridpoints/FFC/10,20/forecast/hourly", WeatherService.hourlyUrl(
                "{\"properties\":{\"forecastHourly\":\"https://api.weather.gov/gridpoints/FFC/10,20/forecast/hourly\"}}"));
        // Never follow an address to another site.
        assertThrows(IllegalArgumentException.class,
                () -> WeatherService.hourlyUrl("{\"properties\":{\"forecastHourly\":\"https://evil.example/x\"}}"));
    }

    @Test
    void oldWeatherIsNotShownAndPreviewsWork() {
        Instant now = Instant.parse("2026-12-10T20:00:00Z");
        WeatherService.remember(new Weather(50, "F", Weather.Kind.RAIN, true, "Rain", now.minusSeconds(4 * 3600)));
        assertNull(WeatherService.current(now));
        WeatherService.remember(new Weather(50, "F", Weather.Kind.RAIN, true, "Rain", now.minusSeconds(600)));
        assertEquals(50, WeatherService.current(now).getTemperature());
        Weather p = WeatherService.sample("day-partly-cloudy", now);
        assertEquals("/img/weather/Day_Partly_Cloudy.png", p.getIcon());
        assertTrue(p.isDaytime());
        assertEquals("wx-day-winter-weather", WeatherService.sample("DAY_WINTER_WEATHER", now).getCardClass());
        assertNull(WeatherService.sample("noon-sunny", now));
        WeatherService.remember(null);
    }

    @Test
    void theJsonReaderReadsWhatTheServiceSends() {
        Object v = Json.parse("{\"a\": [1, -2.5e1, true, false, null, \"x\\\"y\\u00e9\"], \"b\": {}}");
        List<?> a = (List<?>) Json.get(v, "a");
        assertEquals(1.0, a.get(0));
        assertEquals(-25.0, a.get(1));
        assertEquals(Boolean.TRUE, a.get(2));
        assertNull(a.get(4));
        assertEquals("x\"yé", a.get(5));
        assertTrue(((Map<?, ?>) Json.get(v, "b")).isEmpty());
        assertNull(Json.get(v, "a", 9));
        assertThrows(IllegalArgumentException.class, () -> Json.parse("{\"a\": }"));
        assertThrows(IllegalArgumentException.class, () -> Json.parse("[1, 2] extra"));
        assertEquals("\"a\\u003cb\"", Json.quote("a<b"));
    }
}
