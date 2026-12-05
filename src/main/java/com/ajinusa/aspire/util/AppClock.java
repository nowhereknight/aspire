package com.ajinusa.aspire.util;

import java.io.Serializable;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

/**
 * The time ASPIRE works with (owner, 2026-11-30).
 *
 * Normally it is simply the server's clock. On a DEVELOPMENT server only
 * (Tomcat setting aspire/devClock = true, see AppConfig) a tester can move the
 * time with the slider in the time bar: their session keeps an offset from the
 * real time, and every page they open is served as if it were that time (today's
 * date, the shift, how far into the shift, deadlines, the date of approvals...).
 * Each tester's offset is their own; other people and background jobs (the ADP
 * drop folder) always use the real time. In production the offset is ignored.
 *
 * Services read the time through INSTANCE (a normal java.time.Clock), so tests can
 * still pass their own fixed clock.
 */
public final class AppClock extends Clock implements Serializable {

    private static final long serialVersionUID = 1L;

    /** The clock every service uses by default. */
    public static final AppClock INSTANCE = new AppClock(ZoneId.systemDefault());

    /** Offset of the tester whose request this thread is serving (null = real time). */
    private static final ThreadLocal<Duration> OFFSET = new ThreadLocal<Duration>();

    private static volatile boolean devAllowed;

    private final ZoneId zone;

    private AppClock(ZoneId zone) {
        this.zone = zone;
    }

    /** Called once at start-up: may testers move the time on this server? */
    public static void allowDev(boolean allowed) {
        devAllowed = allowed;
    }

    /** True on a development server (the time slider can be moved). */
    public static boolean isDevAllowed() {
        return devAllowed;
    }

    /** Uses this offset for the rest of this request (ignored unless dev is allowed). */
    public static void useOffset(Duration offset) {
        if (devAllowed && offset != null && !offset.isZero()) {
            OFFSET.set(offset);
        } else {
            OFFSET.remove();
        }
    }

    /** Back to the real time (end of every request: the thread serves someone else next). */
    public static void clearOffset() {
        OFFSET.remove();
    }

    /** True while this request runs on a moved time. */
    public static boolean isMoved() {
        return OFFSET.get() != null;
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId newZone) {
        return newZone.equals(zone) ? this : new AppClock(newZone);
    }

    @Override
    public Instant instant() {
        Duration offset = OFFSET.get();
        Instant now = Instant.now();
        return offset == null ? now : now.plus(offset);
    }
}
