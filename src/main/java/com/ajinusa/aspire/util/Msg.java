package com.ajinusa.aspire.util;

import java.io.Serializable;
import java.util.Arrays;

/**
 * A message to show a person, in a language-neutral form: a KEY from the
 * messages files plus values for its {0}, {1} ... placeholders.
 * (Copied from the uniform app.)
 *
 * The page turns it into English, Spanish or Korean when it is shown (I18n.format).
 * Values may themselves be a Msg or a LocalText, which are translated too.
 */
public final class Msg implements Serializable {

    private static final long serialVersionUID = 1L;

    private final String key;
    private final Object[] args;

    private Msg(String key, Object[] args) {
        this.key = key;
        this.args = args == null ? new Object[0] : args.clone();
    }

    public static Msg of(String key, Object... args) {
        return new Msg(key, args);
    }

    public String getKey() {
        return key;
    }

    public Object[] getArgs() {
        return args.clone();
    }

    /** The English text (used for logs, the audit trail, and tests). */
    @Override
    public String toString() {
        return I18n.english(this);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Msg && key.equals(((Msg) o).key) && Arrays.equals(args, ((Msg) o).args);
    }

    @Override
    public int hashCode() {
        return key.hashCode() * 31 + Arrays.hashCode(args);
    }
}
