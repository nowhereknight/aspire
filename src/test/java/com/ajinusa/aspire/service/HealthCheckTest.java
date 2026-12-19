package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestDb;

class HealthCheckTest {

    @Test
    void upWhenSchemaIsInstalled() throws Exception {
        HealthCheck.Result r = HealthCheck.check(TestDb.create());
        assertTrue(r.ok);
        assertTrue(r.text.contains("status: UP"));
    }

    @Test
    void downWhenNotConfigured() {
        HealthCheck.Result r = HealthCheck.check(null);
        assertFalse(r.ok);
        assertTrue(r.text.contains("status: DOWN"));
    }

    @Test
    void downWhenSchemaIsMissing() {
        // An empty database: connection works but there is no app_setting table.
        JdbcDataSource empty = new JdbcDataSource();
        empty.setURL("jdbc:h2:mem:aspire_empty;MODE=MySQL;DATABASE_TO_LOWER=TRUE");
        HealthCheck.Result r = HealthCheck.check(empty);
        assertFalse(r.ok);
        // No database error details on the page.
        assertFalse(r.text.toUpperCase().contains("APP_SETTING"));
    }
}
