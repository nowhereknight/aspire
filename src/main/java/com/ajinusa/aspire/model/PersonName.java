package com.ajinusa.aspire.model;

import java.util.Objects;

/**
 * An employee's name as stored (owner, 2026-11-30):
 *  - last/first: always in English letters (English and Spanish screens);
 *  - lastKo/firstKo: the ADP name in Korean letters, or null when ADP's name is
 *    already in English letters (Korean screens show it when there is one);
 *  - typed: true when ADMIN typed the English spelling (else ASPIRE spelled it,
 *    see util.KoreanNames, or it came from ADP as it is).
 */
public final class PersonName {

    private final String last;
    private final String first;
    private final String lastKo;
    private final String firstKo;
    private final boolean typed;

    public PersonName(String last, String first, String lastKo, String firstKo, boolean typed) {
        this.last = last;
        this.first = first;
        this.lastKo = lastKo;
        this.firstKo = firstKo;
        this.typed = typed;
    }

    public String getLast() { return last; }
    public String getFirst() { return first; }
    public String getLastKo() { return lastKo; }
    public String getFirstKo() { return firstKo; }
    public boolean isTyped() { return typed; }

    /** True when ADP gave the name in Korean letters. */
    public boolean isKorean() { return lastKo != null || firstKo != null; }

    /** Same spellings (whether typed is not compared). */
    public boolean sameAs(PersonName o) {
        return Objects.equals(last, o.last) && Objects.equals(first, o.first)
                && Objects.equals(lastKo, o.lastKo) && Objects.equals(firstKo, o.firstKo);
    }
}
