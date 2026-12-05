package com.ajinusa.aspire.util;

import java.util.HashMap;
import java.util.Map;

/**
 * Spells a name written in Korean letters (Hangul) in English letters, for the
 * English and Spanish screens (owner, 2026-11-30).
 *
 * Used only until ADMIN types the person's own spelling on the Users screen.
 *  - Surnames: the usual spellings (김 -> Kim, 이 -> Lee, 박 -> Park ...); any other surname
 *    is spelled letter by letter.
 *  - Given names: letter by letter with the official Revised Romanization
 *    (민수 -> Minsu, 지은 -> Jieun). People often spell theirs differently
 *    ("Min-Soo"); ADMIN fixes that by typing it.
 * Anything that is not Korean (Latin letters, spaces, hyphens) is kept as it is.
 */
public final class KoreanNames {

    private KoreanNames() {
    }

    // A Korean syllable (가 .. 힣) is built from: first consonant x vowel x last consonant.
    private static final char FIRST_SYLLABLE = '가'; // 가
    private static final char LAST_SYLLABLE = '힣';  // 힣

    private static final String[] FIRST = {
        "g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h"};
    private static final String[] VOWEL = {
        "a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we", "wi",
        "yu", "eu", "ui", "i"};
    private static final String[] LAST = {
        "", "k", "k", "k", "n", "n", "n", "t", "l", "k", "m", "l", "l", "l", "p", "l", "m", "p", "p", "t", "t",
        "ng", "t", "t", "k", "t", "p", "t"};

    /** Usual English spellings of common Korean surnames. */
    private static final Map<String, String> SURNAMES = new HashMap<String, String>();

    static {
        String[] pairs = {
            "김", "Kim", "이", "Lee", "박", "Park", "최", "Choi", "정", "Jung", "강", "Kang", "조", "Cho",
            "윤", "Yoon", "장", "Jang", "임", "Lim", "한", "Han", "오", "Oh", "서", "Seo", "신", "Shin",
            "권", "Kwon", "황", "Hwang", "안", "Ahn", "송", "Song", "류", "Ryu", "유", "Yoo", "전", "Jeon",
            "홍", "Hong", "고", "Ko", "문", "Moon", "양", "Yang", "손", "Son", "배", "Bae", "백", "Baek",
            "허", "Heo", "남", "Nam", "심", "Shim", "노", "Noh", "하", "Ha", "곽", "Kwak", "성", "Sung",
            "차", "Cha", "주", "Joo", "우", "Woo", "구", "Koo", "민", "Min", "진", "Jin", "나", "Na",
            "지", "Ji", "엄", "Um", "변", "Byun", "채", "Chae", "원", "Won", "천", "Chun", "방", "Bang",
            "공", "Kong", "현", "Hyun", "함", "Ham", "염", "Yeom", "여", "Yeo", "추", "Choo", "도", "Do",
            "석", "Seok", "선", "Sun", "설", "Seol", "마", "Ma", "길", "Gil", "연", "Yeon", "표", "Pyo",
            "명", "Myung", "기", "Ki", "반", "Ban", "왕", "Wang", "금", "Keum", "옥", "Ok", "육", "Yook",
            "인", "In", "맹", "Maeng", "제", "Je", "모", "Mo", "탁", "Tak", "국", "Kook", "은", "Eun",
            "용", "Yong", "경", "Kyung", "봉", "Bong", "황보", "Hwangbo", "남궁", "Namgung", "제갈", "Jegal",
            "선우", "Sunwoo", "독고", "Dokgo"};
        for (int i = 0; i < pairs.length; i += 2) {
            SURNAMES.put(pairs[i], pairs[i + 1]);
        }
    }

    /** True if the text has at least one Korean letter. */
    public static boolean hasKorean(String text) {
        if (text == null) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (isSyllable(text.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /** A surname in English letters: the usual spelling if known, else letter by letter. */
    public static String surname(String text) {
        if (text == null) {
            return null;
        }
        String known = SURNAMES.get(text.trim());
        return known != null ? known : given(text);
    }

    /** A given name in English letters (each word starts with a capital): 민수 -> Minsu. */
    public static String given(String text) {
        if (text == null) {
            return null;
        }
        StringBuilder out = new StringBuilder();
        boolean wordStart = true;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            String part = isSyllable(c) ? syllable(c) : String.valueOf(c);
            if (wordStart && !part.isEmpty()) {
                part = Character.toUpperCase(part.charAt(0)) + part.substring(1);
            }
            out.append(part);
            wordStart = Character.isWhitespace(c) || c == '-';
        }
        return out.toString().trim();
    }

    private static boolean isSyllable(char c) {
        return c >= FIRST_SYLLABLE && c <= LAST_SYLLABLE;
    }

    private static String syllable(char c) {
        int n = c - FIRST_SYLLABLE;
        return FIRST[n / 588] + VOWEL[(n % 588) / 28] + LAST[n % 28];
    }
}
