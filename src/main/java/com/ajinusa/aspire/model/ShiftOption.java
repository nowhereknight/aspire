package com.ajinusa.aspire.model;

import com.ajinusa.aspire.util.LocalText;

/** A shift for drop-down lists: code plus its name in three languages. */
public final class ShiftOption {

    private final String code;
    private final LocalText name;

    public ShiftOption(String code, LocalText name) {
        this.code = code;
        this.name = name;
    }

    public String getCode() { return code; }
    public LocalText getName() { return name; }
}
