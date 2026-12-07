package com.ajinusa.aspire.model;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import com.ajinusa.aspire.util.LocalText;

/**
 * A training type (owner, 2026-12-05; table training), e.g. Forklift driving: how long a
 * certificate stays valid, the passing score and who approves a certificate.
 */
public class Training {

    /** Who approves a passed certificate: NONE = valid at once. */
    public static final List<String> APPROVERS = Collections.unmodifiableList(
            Arrays.asList("NONE", "SV", "QUALITY", "TRAINING"));

    private long trainingId;
    private String code;
    private String nameEn;
    private String nameEs;
    private String nameKo;
    private String description;
    private Integer validityMonths;
    private BigDecimal passingScore;
    private String approverRole;
    private boolean driver;
    private boolean active;
    private int activeCount;
    private int pendingCount;

    public long getTrainingId() { return trainingId; }
    public void setTrainingId(long v) { trainingId = v; }
    public String getCode() { return code; }

    /** Icon shown before the name (owner, 2026-12-05): one per built-in training; new ones get a cap. */
    public String getIcon() {
        if (code == null) {
            return "graduation-cap";
        }
        switch (code) {
            case "FORKLIFT": return "forklift";
            case "CO2_WELDING": return "flame";
            case "BRAZING_INSPECTION": return "scan-search";
            case "ALUMINUM_BUFFING": return "disc-3";
            case "CO2_INSPECTION": return "scan-eye";
            default: return driver ? "forklift" : "graduation-cap";
        }
    }
    public void setCode(String v) { code = v; }
    public String getNameEn() { return nameEn; }
    public void setNameEn(String v) { nameEn = v; }
    public String getNameEs() { return nameEs; }
    public void setNameEs(String v) { nameEs = v; }
    public String getNameKo() { return nameKo; }
    public void setNameKo(String v) { nameKo = v; }
    /** The name in the screen's language (English when not translated). */
    public LocalText getName() { return new LocalText(nameEn, nameEs, nameKo); }
    public String getDescription() { return description; }
    public void setDescription(String v) { description = v; }
    public Integer getValidityMonths() { return validityMonths; }
    public void setValidityMonths(Integer v) { validityMonths = v; }
    public BigDecimal getPassingScore() { return passingScore; }
    public void setPassingScore(BigDecimal v) { passingScore = v; }
    /** "80" or "82.5" (no trailing zeros), "" = no score. */
    public String getPassingScoreText() {
        return passingScore == null ? "" : passingScore.stripTrailingZeros().toPlainString();
    }
    public boolean isScored() { return passingScore != null; }
    public String getApproverRole() { return approverRole; }
    public void setApproverRole(String v) { approverRole = v; }
    public boolean isNeedsApproval() { return !"NONE".equals(approverRole); }
    public boolean isDriver() { return driver; }
    public void setDriver(boolean v) { driver = v; }
    public boolean isActive() { return active; }
    public void setActive(boolean v) { active = v; }
    /** People holding a valid certificate now. */
    public int getActiveCount() { return activeCount; }
    public void setActiveCount(int v) { activeCount = v; }
    public int getPendingCount() { return pendingCount; }
    public void setPendingCount(int v) { pendingCount = v; }
}
