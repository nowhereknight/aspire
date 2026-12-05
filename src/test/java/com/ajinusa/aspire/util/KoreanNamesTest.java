package com.ajinusa.aspire.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Automatic English spelling of Korean names. */
class KoreanNamesTest {

    @Test
    void commonSurnamesUseTheUsualSpelling() {
        assertEquals("Kim", KoreanNames.surname("김"));
        assertEquals("Lee", KoreanNames.surname("이"));
        assertEquals("Park", KoreanNames.surname(" 박 "));
        assertEquals("Choi", KoreanNames.surname("최"));
        assertEquals("Namgung", KoreanNames.surname("남궁"));
        // Not in the list: letter by letter.
        assertEquals("Bin", KoreanNames.surname("빈"));
    }

    @Test
    void givenNamesAreSpelledLetterByLetter() {
        assertEquals("Minsu", KoreanNames.given("민수"));
        assertEquals("Jieun", KoreanNames.given("지은"));
        assertEquals("Seoyeon", KoreanNames.given("서연"));
        assertEquals("Hyeonu", KoreanNames.given("현우"));
        assertEquals("Min Su", KoreanNames.given("민 수"));
        assertEquals("Ji-Hun", KoreanNames.given("지-훈")); // official spelling; "Hoon" would be typed by ADMIN
    }

    @Test
    void textThatIsNotKoreanStaysAsItIs() {
        assertEquals("José María", KoreanNames.given("José María"));
        assertFalse(KoreanNames.hasKorean("López"));
        assertFalse(KoreanNames.hasKorean(null));
        assertTrue(KoreanNames.hasKorean("Kim 민수"));
    }
}
