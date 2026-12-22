package com.ajinusa.aspire.web;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.naming.NamingException;
import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import javax.servlet.annotation.WebListener;
import javax.sql.DataSource;

import com.ajinusa.aspire.model.ShiftMoment;
import com.ajinusa.aspire.service.ClockService;
import com.ajinusa.aspire.service.RosterService;
import com.ajinusa.aspire.util.Db;

/**
 * Starts each shift's rosters by themselves (owner, 2026-11-30; every line since 2026-12-05):
 * every minute, if a shift is running, the roster of every active main line is created for
 * the shift's work date (the people of its last roster, everyone ABSENT until marked present).
 * So at 6:30 AM and 6:30 PM everybody's status starts over; the earlier rosters keep their
 * marks as the record. Also catches up if Tomcat was down at the shift start.
 * Uses the real time (a tester's moved time only applies to their own pages; moving the
 * time with the slider starts that shift's rosters too, see DevClockServlet).
 */
@WebListener
public class ShiftStartJob implements ServletContextListener {

    private static final Logger LOG = Logger.getLogger(ShiftStartJob.class.getName());

    private ScheduledExecutorService scheduler;

    @Override
    public void contextInitialized(ServletContextEvent event) {
        final DataSource ds;
        try {
            ds = Db.lookup();
        } catch (NamingException e) {
            LOG.severe("Shift start job NOT started: database connection " + Db.JNDI_NAME + " is not configured");
            return;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "aspire-shift-start");
                t.setDaemon(true);
                return t;
            }
        });
        scheduler.scheduleWithFixedDelay(new Runnable() {
            @Override
            public void run() {
                startRunningShift(ds);
            }
        }, 1, 1, TimeUnit.MINUTES);
        LOG.info("Shift start job started (checks every minute)");
    }

    /**
     * Starts the rosters of the shift running now (if any are missing). Never throws.
     */
    static void startRunningShift(DataSource ds) {
        RosterService rosters = new RosterService(ds);
        ShiftMoment now = null;
        try {
            now = new ClockService(ds).now();
            if (now.getShift() != null) {
                int started = rosters.startShiftRosters(now.getWorkDate(), now.getShiftCode());
                if (started > 0) {
                    LOG.info("Shift start: " + started + " roster(s) started for " + now.getWorkDate() + " "
                            + now.getShiftCode());
                }
            }
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Shift start job: could not start the rosters", e);
        }
        // Owner, 2026-12-21: attendance still pending 15 minutes after the start (6:45) = absent.
        try {
            if (now != null && now.getShift() != null) {
                int marked = rosters.markPendingAbsent(now.getWorkDate(), now.getShiftCode());
                if (marked > 0) {
                    LOG.info("Attendance deadline: " + marked + " pending people marked absent for "
                            + now.getWorkDate() + " " + now.getShiftCode());
                }
            }
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Shift start job: could not mark pending attendance absent", e);
        }
        // (Rosters are no longer recorded as done by themselves: owner, 2026-12-10, the TL / SV
        // confirms each one with "Confirm roster · Start line".)
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
    }
}
