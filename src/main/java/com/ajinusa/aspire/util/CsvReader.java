package com.ajinusa.aspire.util;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

/**
 * Minimal CSV reader (comma-separated values, as written by Excel and ADP).
 * (Copied from the uniform app.)
 *
 * Handles: quoted fields ("Kim, Byung Jong"), doubled quotes inside quoted
 * fields (""), and Windows (CRLF) or Unix (LF) line endings.
 */
public final class CsvReader implements Closeable {

    private final BufferedReader in;

    public CsvReader(Reader reader) {
        this.in = reader instanceof BufferedReader ? (BufferedReader) reader : new BufferedReader(reader);
    }

    /** The next line's fields, or null at the end of the file. */
    public List<String> next() throws IOException {
        List<String> fields = new ArrayList<String>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        boolean readAnything = false;
        int c;
        while ((c = in.read()) != -1) {
            readAnything = true;
            char ch = (char) c;
            if (inQuotes) {
                if (ch == '"') {
                    in.mark(1);
                    int nextChar = in.read();
                    if (nextChar == '"') {
                        field.append('"');           // "" inside quotes = one quote
                    } else {
                        inQuotes = false;            // closing quote
                        if (nextChar != -1) {
                            in.reset();
                        }
                    }
                } else {
                    field.append(ch);
                }
            } else if (ch == '"' && field.length() == 0) {
                inQuotes = true;                     // opening quote
            } else if (ch == ',') {
                fields.add(field.toString());
                field.setLength(0);
            } else if (ch == '\n') {
                fields.add(field.toString());
                return fields;
            } else if (ch != '\r') {
                field.append(ch);
            }
        }
        if (!readAnything) {
            return null;
        }
        fields.add(field.toString());
        return fields;
    }

    @Override
    public void close() throws IOException {
        in.close();
    }
}
