package com.ajinusa.aspire.model;

import java.time.Instant;

/**
 * The weather at the plant now, for the side bar time card (owner, 2026-12-10; from the National
 * Weather Service, see WeatherService). Kind picks the owner's 3D icon and background picture
 * (img/weather); day / night = whether the sun is up (the NWS forecast says), not the shift.
 */
public class Weather {

    /** The kinds of weather the owner has pictures for. */
    public enum Kind { CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, RAIN, THUNDERSTORMS, WINTER_WEATHER }

    private final int temperature;
    private final String unit;
    private final Kind kind;
    private final boolean daytime;
    private final String forecast;
    private final Instant fetchedAt;

    public Weather(int temperature, String unit, Kind kind, boolean daytime, String forecast, Instant fetchedAt) {
        this.temperature = temperature;
        this.unit = unit == null || unit.isEmpty() ? "F" : unit;
        this.kind = kind;
        this.daytime = daytime;
        this.forecast = forecast;
        this.fetchedAt = fetchedAt;
    }

    public int getTemperature() { return temperature; }
    public String getUnit() { return unit; }
    public Kind getKind() { return kind; }
    public boolean isDaytime() { return daytime; }
    /** The service's own words, e.g. "Mostly Clear" (English only; used as a tooltip). */
    public String getForecast() { return forecast; }
    public Instant getFetchedAt() { return fetchedAt; }

    /** "Day_Partly_Cloudy" / "Night_Rain": the picture names in img/weather. */
    public String getPictureName() {
        StringBuilder b = new StringBuilder(daytime ? "Day" : "Night");
        for (String word : kind.name().split("_")) {
            b.append('_').append(word.charAt(0)).append(word.substring(1).toLowerCase());
        }
        return b.toString();
    }

    /** The 3D icon, e.g. /img/weather/Night_Clear.png. */
    public String getIcon() {
        return "/img/weather/" + getPictureName() + ".png";
    }

    /**
     * CSS class for the card's background (pictures cannot be set from the page: CSP): "wx-day-rain".
     * Night has pictures for thunderstorms and winter weather only; every other night = the starry sky.
     */
    public String getCardClass() {
        return "wx-" + getPictureName().toLowerCase().replace('_', '-');
    }

    /** Message key for the kind, e.g. weather.kind.PARTLY_CLOUDY (alt text, 3 languages). */
    public String getKindKey() {
        return "weather.kind." + kind.name();
    }
}
