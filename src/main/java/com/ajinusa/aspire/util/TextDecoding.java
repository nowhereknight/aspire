package com.ajinusa.aspire.util;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * Turns the bytes of an uploaded file into text. (Copied from the uniform app,
 * plus removal of the byte-order mark Excel adds to "CSV UTF-8" files.)
 *
 * Files saved by Excel on Windows are often NOT UTF-8 but "Windows-1252".
 * We try strict UTF-8 first; if the bytes are not valid UTF-8, we read them
 * as Windows-1252, so names like "José" come through correctly either way.
 * (Korean names need the file saved as "CSV UTF-8".)
 */
public final class TextDecoding {

    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");

    private TextDecoding() {
    }

    public static String decode(byte[] bytes) {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            text = new String(bytes, WINDOWS_1252);
        }
        // Excel's "CSV UTF-8" starts with an invisible byte-order mark; drop it.
        return text.startsWith("﻿") ? text.substring(1) : text;
    }
}
