package com.ajinusa.aspire.util;

/**
 * A problem with what a person entered or asked for (not a bug), with a
 * message that can be shown to them in their language. (Copied from the uniform app.)
 * getMessage() returns the English text (for logs and tests).
 */
public class UserException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    private final Msg msg;

    public UserException(Msg msg) {
        super(I18n.english(msg));
        this.msg = msg;
    }

    public UserException(String key, Object... args) {
        this(Msg.of(key, args));
    }

    public Msg getMsg() {
        return msg;
    }
}
