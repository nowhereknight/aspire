package com.ajinusa.aspire.util;

import javax.naming.InitialContext;
import javax.naming.NamingException;
import javax.sql.DataSource;

/**
 * Finds the database connection pool that IT configures in Tomcat.
 * The user name and password live in Tomcat's configuration, never in this code.
 */
public final class Db {

    /** JNDI name of the connection pool (see web.xml resource-ref and README). */
    public static final String JNDI_NAME = "java:comp/env/jdbc/AspireDB";

    private Db() {
    }

    /** Looks up the connection pool. Throws if Tomcat has not been configured. */
    public static DataSource lookup() throws NamingException {
        return (DataSource) new InitialContext().lookup(JNDI_NAME);
    }
}
