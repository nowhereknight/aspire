package com.ajinusa.aspire.model;

/**
 * One station for the plant structure screens. A critical station makes its
 * whole section critical (owner, 2026-11-24).
 */
public final class StationRow {

    private final long stationId;
    private final long sectionId;
    private final String stationCode;
    private final String name;
    private final boolean critical;
    private final boolean active;

    public StationRow(long stationId, long sectionId, String stationCode, String name, boolean critical,
                      boolean active) {
        this.stationId = stationId;
        this.sectionId = sectionId;
        this.stationCode = stationCode;
        this.name = name;
        this.critical = critical;
        this.active = active;
    }

    public long getStationId() { return stationId; }
    public long getSectionId() { return sectionId; }
    public String getStationCode() { return stationCode; }
    public String getName() { return name; }
    public boolean isCritical() { return critical; }
    public boolean isActive() { return active; }

    // Kinds of work and a free descriptor (owner, 2026-12-01; set by ADMIN). One active
    // station of a kind tags its whole section with it (see SectionRow).
    private boolean buffing;
    private boolean welding;
    private boolean taping;
    private String descriptor;

    public void setKinds(boolean buffing, boolean welding, boolean taping, String descriptor) {
        this.buffing = buffing;
        this.welding = welding;
        this.taping = taping;
        this.descriptor = descriptor;
    }

    /** "Is buffing station?" */
    public boolean isBuffing() { return buffing; }
    /** "Is welding/inspecting station?" */
    public boolean isWelding() { return welding; }
    /** "Is taping/inspection/grinding station?" */
    public boolean isTaping() { return taping; }
    /** Free description (null if none). */
    public String getDescriptor() { return descriptor; }

    private String criticalReason;

    /**
     * Why a critical station that is none of buffing, welding/inspecting or taping/
     * inspection/grinding is critical (owner, 2026-12-01: required then; null otherwise).
     */
    public String getCriticalReason() { return criticalReason; }
    public void setCriticalReason(String criticalReason) { this.criticalReason = criticalReason; }

    private boolean co2;

    /** "Is there CO2 weld inspection?" (owner, 2026-12-01). */
    public boolean isCo2() { return co2; }
    public void setCo2(boolean co2) { this.co2 = co2; }

    /** Buffing, welding/inspecting, taping/inspection/grinding and CO2 weld inspection stations are always critical (owner, 2026-12-01). */
    public boolean isCriticalByKind() { return buffing || welding || taping || co2; }
}
