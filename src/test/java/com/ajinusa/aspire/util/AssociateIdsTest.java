package com.ajinusa.aspire.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AssociateIdsTest {

    @Test
    void normalizes() {
        assertEquals("0057", AssociateIds.normalize(" 57 "));
        assertEquals("0001", AssociateIds.normalize("1"));
        assertEquals("1001", AssociateIds.normalize("1001"));
        assertEquals("12345", AssociateIds.normalize("12345"));
        assertEquals("G3ABC12", AssociateIds.normalize("g3abc12"));
        assertEquals("", AssociateIds.normalize(null));
    }

    @Test
    void validates() {
        assertTrue(AssociateIds.isValid("0057"));
        assertTrue(AssociateIds.isValid("G3ABC12"));
        assertFalse(AssociateIds.isValid(""));
        assertFalse(AssociateIds.isValid("12 34"));
        assertFalse(AssociateIds.isValid("XX!"));
        assertFalse(AssociateIds.isValid("123456789012345678901")); // 21 characters
    }
}
