package com.ajinusa.aspire.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.dao.ShiftDao;
import com.ajinusa.aspire.model.ShiftMoment;
import com.ajinusa.aspire.model.ShiftOption;
import com.ajinusa.aspire.util.AppClock;
import com.ajinusa.aspire.util.ShiftClock;

/**
 * The time bar under the menu (owner, 2026-11-30): now, the running shift and how
 * far into it we are. On a development server a tester can move the time
 * (AppClock); this class works out the offset for a chosen date and time.
 */
public class ClockService {

    private final DataSource dataSource;
    private final Clock clock;
    private final ShiftDao shiftDao = new ShiftDao();

    public ClockService(DataSource dataSource) {
        this(dataSource, AppClock.INSTANCE);
    }

    public ClockService(DataSource dataSource, Clock clock) {
        this.dataSource = dataSource;
        this.clock = clock;
    }

    /** Now, as the plant sees it. */
    public ShiftMoment now() throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            List<ShiftOption> shifts = shiftDao.active(conn);
            Map<String, ShiftClock> clocks = new HashMap<String, ShiftClock>();
            for (ShiftOption s : shifts) {
                clocks.put(s.getCode(), shiftDao.clock(conn, s.getCode()));
            }
            return ShiftMoment.of(LocalDateTime.now(clock), shifts, clocks,
                    Settings.getInt(conn, Settings.ROSTER_CONFIRM_MINUTES));
        }
    }

    /** The offset from the REAL time that makes the app clock show this date and time. */
    public static Duration offsetFor(LocalDateTime wanted) {
        Instant target = wanted.atZone(AppClock.INSTANCE.getZone()).toInstant();
        return Duration.between(Instant.now(), target);
    }
}
