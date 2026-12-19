package com.ajinusa.aspire.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import com.ajinusa.aspire.model.Weather;
import com.ajinusa.aspire.util.Json;

/**
 * The weather at the plant for the side bar time card (owner, 2026-12-10), from the National Weather
 * Service's free public API (api.weather.gov; no key, no cost). Two steps:
 * <ol>
 * <li>"points": the plant's latitude,longitude -> the address of its hourly forecast (kept, it does
 * not change);</li>
 * <li>the hourly forecast -> the hour running now: temperature, whether the sun is up, and an icon
 * code ("skc", "rain", "tsra" ...) that picks one of the owner's pictures.</li>
 * </ol>
 * Only {@link com.ajinusa.aspire.web.WeatherJob} calls the service (every 15 minutes, in the
 * background); pages read the last answer kept in memory, so a slow or unreachable service never
 * slows a page. Off unless IT sets aspire/weatherPoint in Tomcat (AppConfig). An answer older than
 * {@link #MAX_AGE} is not shown (the card falls back to the plain sun / moon).
 */
public final class WeatherService {

    private static final Logger LOG = Logger.getLogger(WeatherService.class.getName());

    /** Older than this, the weather is not shown any more. */
    public static final Duration MAX_AGE = Duration.ofHours(3);

    private static final String BASE = "https://api.weather.gov/points/";
    private static final AtomicReference<Weather> LAST = new AtomicReference<>();
    private static final AtomicReference<String> HOURLY_URL = new AtomicReference<>();

    private WeatherService() {
    }

    /** The weather to show now, or null (off, never fetched, or too old). */
    public static Weather current(Instant now) {
        Weather w = LAST.get();
        if (w == null || w.getFetchedAt() == null || w.getFetchedAt().plus(MAX_AGE).isBefore(now)) {
            return null;
        }
        return w;
    }

    /**
     * Asks the service again (called by the job). point = "32.7426,-85.2875"; contact = optional text
     * added to the User-Agent (the service asks apps to say who they are). Never throws: a failure is
     * logged and the last answer stays until it is too old.
     */
    public static void refresh(String point, String contact, Instant now) {
        try {
            String hourly = HOURLY_URL.get();
            if (hourly == null) {
                hourly = hourlyUrl(fetch(BASE + point, contact));
                HOURLY_URL.set(hourly);
            }
            Weather w = fromHourly(fetch(hourly, contact), now);
            if (w != null) {
                LAST.set(w);
            }
        } catch (Exception e) {
            HOURLY_URL.set(null); // ask "points" again next time (the forecast address may have moved)
            LOG.warning("Weather: could not read the National Weather Service forecast: " + e);
        }
    }

    /** For a test or the dev preview: shows this weather as if just fetched. */
    public static void remember(Weather w) {
        LAST.set(w);
    }

    /** The hourly forecast address in a "points" answer. */
    static String hourlyUrl(String pointsJson) {
        String url = Json.text(Json.parse(pointsJson), "properties", "forecastHourly");
        if (url == null || !url.startsWith("https://api.weather.gov/")) {
            throw new IllegalArgumentException("No hourly forecast address in the points answer");
        }
        return url;
    }

    /** The hour running at "now" in an hourly forecast answer (else the first hour), or null if none. */
    public static Weather fromHourly(String json, Instant now) {
        Object periods = Json.get(Json.parse(json), "properties", "periods");
        if (!(periods instanceof List) || ((List<?>) periods).isEmpty()) {
            return null;
        }
        List<?> list = (List<?>) periods;
        Object pick = list.get(0);
        for (Object p : list) {
            String end = Json.text(p, "endTime");
            if (end != null && OffsetDateTime.parse(end).toInstant().isAfter(now)) {
                pick = p;
                break;
            }
        }
        Object temp = Json.get(pick, "temperature");
        if (temp instanceof java.util.Map) { // some answers give {"value": 58, "unitCode": ...}
            temp = Json.get(temp, "value");
        }
        if (!(temp instanceof Double)) {
            return null;
        }
        Object day = Json.get(pick, "isDaytime");
        String icon = Json.text(pick, "icon");
        String words = Json.text(pick, "shortForecast");
        boolean daytime = day instanceof Boolean ? (Boolean) day : icon == null || !icon.contains("/night/");
        Weather.Kind kind = kindOfIcon(icon);
        if (kind == null) {
            kind = kindOfWords(words);
        }
        return new Weather((int) Math.round((Double) temp), Json.text(pick, "temperatureUnit"), kind, daytime,
                words, now);
    }

    /**
     * The kind for an NWS icon address, e.g. https://api.weather.gov/icons/land/night/tsra_sct,40/rain?size=small
     * = the first condition ("tsra_sct") -> THUNDERSTORMS. Null when there is no code.
     */
    public static Weather.Kind kindOfIcon(String icon) {
        if (icon == null) {
            return null;
        }
        String s = icon;
        int q = s.indexOf('?');
        if (q >= 0) {
            s = s.substring(0, q);
        }
        int at = Math.max(s.indexOf("/day/"), s.indexOf("/night/"));
        if (at < 0) {
            return null;
        }
        s = s.substring(s.indexOf('/', at + 1) + 1); // after day/ or night/
        int slash = s.indexOf('/');
        if (slash >= 0) {
            s = s.substring(0, slash);
        }
        int comma = s.indexOf(',');
        if (comma >= 0) {
            s = s.substring(0, comma); // ",40" = chance in percent
        }
        String code = s.toLowerCase(Locale.ROOT);
        if (code.startsWith("wind_")) {
            code = code.substring(5);
        }
        switch (code) {
            case "skc": case "few": case "hot": case "cold":
                return Weather.Kind.CLEAR;
            case "sct":
                return Weather.Kind.PARTLY_CLOUDY;
            case "bkn": case "ovc":
                return Weather.Kind.CLOUDY;
            case "fog": case "haze": case "smoke": case "dust":
                return Weather.Kind.FOG;
            case "rain": case "rain_showers": case "rain_showers_hi":
                return Weather.Kind.RAIN;
            case "tsra": case "tsra_sct": case "tsra_hi": case "tornado": case "hurricane": case "tropical_storm":
                return Weather.Kind.THUNDERSTORMS;
            case "snow": case "rain_snow": case "rain_sleet": case "snow_sleet": case "fzra": case "rain_fzra":
            case "snow_fzra": case "sleet": case "blizzard":
                return Weather.Kind.WINTER_WEATHER;
            default:
                return null;
        }
    }

    /** The kind from the forecast words ("Chance Rain Showers"), when the icon says nothing. */
    static Weather.Kind kindOfWords(String words) {
        String w = words == null ? "" : words.toLowerCase(Locale.ROOT);
        if (w.contains("thunder")) {
            return Weather.Kind.THUNDERSTORMS;
        }
        if (w.contains("snow") || w.contains("sleet") || w.contains("freezing") || w.contains("ice")) {
            return Weather.Kind.WINTER_WEATHER;
        }
        if (w.contains("rain") || w.contains("shower") || w.contains("drizzle")) {
            return Weather.Kind.RAIN;
        }
        if (w.contains("fog") || w.contains("haze") || w.contains("smoke") || w.contains("dust")) {
            return Weather.Kind.FOG;
        }
        if (w.contains("partly") || w.contains("mostly sunny") || w.contains("mostly clear")) {
            return Weather.Kind.PARTLY_CLOUDY;
        }
        if (w.contains("cloud") || w.contains("overcast")) {
            return Weather.Kind.CLOUDY;
        }
        return Weather.Kind.CLEAR;
    }

    /**
     * Dev preview (aspire/devClock only, ?wx=night-rain): the weather of that kind with a made-up
     * temperature, so every picture can be checked without the service. Null for an unknown name.
     */
    public static Weather sample(String name, Instant now) {
        if (name == null) {
            return null;
        }
        String n = name.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        boolean day = n.startsWith("DAY_");
        if (!day && !n.startsWith("NIGHT_")) {
            return null;
        }
        try {
            Weather.Kind kind = Weather.Kind.valueOf(n.substring(day ? 4 : 6));
            return new Weather(day ? 72 : 58, "F", kind, day, "Preview", now);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String fetch(String address, String contact) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(10_000);
        c.setReadTimeout(15_000);
        c.setRequestProperty("User-Agent", "ASPIRE/1.0 (AJIN USA production app"
                + (contact == null || contact.isEmpty() ? "" : "; " + contact) + ")");
        c.setRequestProperty("Accept", "application/geo+json");
        try {
            int code = c.getResponseCode();
            if (code != 200) {
                throw new IOException("HTTP " + code + " from " + address);
            }
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (out.size() > 4_000_000) {
                        throw new IOException("Answer too long");
                    }
                    out.write(buf, 0, n);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }
}
