package com.ajinusa.aspire.model;

import com.ajinusa.aspire.util.LocalText;

/**
 * One row of a small reference list (ILUO level, void reason) for screens:
 * its code, its name in three languages, and one yes/no flag whose meaning
 * depends on the list (level: counts as qualified; void reason: note required).
 */
public final class RefOption {

    private final String code;
    private final LocalText name;
    private final boolean flag;

    public RefOption(String code, LocalText name, boolean flag) {
        this.code = code;
        this.name = name;
        this.flag = flag;
    }

    public String getCode() { return code; }
    public LocalText getName() { return name; }
    public boolean isFlag() { return flag; }
}
