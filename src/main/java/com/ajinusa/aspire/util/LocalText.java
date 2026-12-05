package com.ajinusa.aspire.util;

import java.io.Serializable;
import java.util.HashMap;

/**
 * A piece of reference data that exists in several languages, e.g. a shift
 * name ("Day shift" / "Turno de día" / "주간"). (Copied from the uniform app.)
 */
public final class LocalText implements Serializable {

    private static final long serialVersionUID = 1L;

    private final HashMap<String, String> texts = new HashMap<String, String>();

    /** English is required; translations may be null (English is then used). */
    public LocalText(String english, String spanish, String korean) {
        texts.put(I18n.EN, english);
        if (spanish != null) {
            texts.put(I18n.ES, spanish);
        }
        if (korean != null) {
            texts.put(I18n.KO, korean);
        }
    }

    public String get(String lang) {
        String text = texts.get(lang);
        return text != null ? text : texts.get(I18n.EN);
    }

    @Override
    public String toString() {
        return texts.get(I18n.EN);
    }
}
