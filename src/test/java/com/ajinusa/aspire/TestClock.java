package com.ajinusa.aspire;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

/** A clock the test can move forward (e.g. to wait out a sign-in cooldown instantly). */
public final class TestClock extends Clock {

    private Instant now;
    private final ZoneId zone = ZoneId.systemDefault();

    public TestClock(Instant start) {
        this.now = start;
    }

    public void advance(Duration d) {
        now = now.plus(d);
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        return now;
    }
}
