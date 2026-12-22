package com.ajinusa.aspire.web;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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

import com.ajinusa.aspire.dao.Settings;
import com.ajinusa.aspire.model.EmployeeImportResult;
import com.ajinusa.aspire.service.AdpEmployeeImportService;
import com.ajinusa.aspire.service.AdpEmployeeParser;
import com.ajinusa.aspire.service.AdpPunchParser;
import com.ajinusa.aspire.service.PunchImportService;
import com.ajinusa.aspire.util.AppConfig;
import com.ajinusa.aspire.util.CsvReader;
import com.ajinusa.aspire.util.Db;
import com.ajinusa.aspire.util.ReportFile;

/**
 * Optional automatic import from a folder. (Same pattern as the uniform app.)
 *
 * If IT sets aspire/adpImportDir in Tomcat, every IMPORT_POLL_MINUTES (setting,
 * read before each check) this looks in that folder for .csv files and imports
 * them (and .xls / .xlsx Excel files, owner 2026-12-21), oldest name first:
 *  - imported (OK or PARTIAL)  -> the file is DELETED
 *  - could not be imported     -> renamed NAME.csv.failed (NAME.xls.failed) so it is not retried;
 *                                 IT checks the Tomcat log and deletes it
 * Files changed in the last 2 minutes are skipped (they may still be copying).
 * The kind of report is recognised by its header row: the ADP employee report, or
 * the clock-in (ATD) report (Phase 5: employee ID + clock-in time).
 * If the folder setting is missing, nothing runs and ADMIN imports by upload.
 */
@WebListener
public class AdpFolderImporter implements ServletContextListener {

    private static final Logger LOG = Logger.getLogger(AdpFolderImporter.class.getName());

    static final long SETTLE_MILLIS = 2 * 60 * 1000L;
    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final int DEFAULT_POLL_MINUTES = 5;

    private ScheduledExecutorService scheduler;

    @Override
    public void contextInitialized(ServletContextEvent event) {
        String dir = AppConfig.adpImportDir();
        if (dir == null) {
            LOG.info("ADP folder import is off (aspire/adpImportDir not set). Use the upload page.");
            return;
        }
        final DataSource ds;
        try {
            ds = Db.lookup();
        } catch (NamingException e) {
            LOG.severe("ADP folder import NOT started: database connection " + Db.JNDI_NAME + " is not configured");
            return;
        }
        final Path folder = Paths.get(dir);
        final AdpEmployeeImportService employees = new AdpEmployeeImportService(ds);
        final PunchImportService punches = new PunchImportService(ds);
        scheduler = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "aspire-adp-folder-import");
                t.setDaemon(true);
                return t;
            }
        });
        // First check one minute after start, then every IMPORT_POLL_MINUTES.
        scheduler.schedule(new Runnable() {
            @Override
            public void run() {
                scanOnce(folder, employees, punches, SETTLE_MILLIS);
                scheduleNext(this, ds);
            }
        }, 1, TimeUnit.MINUTES);
        LOG.info("ADP folder import started for " + folder);
    }

    private void scheduleNext(Runnable task, DataSource ds) {
        int minutes = DEFAULT_POLL_MINUTES;
        try (Connection conn = ds.getConnection()) {
            minutes = Math.max(1, Settings.getInt(conn, Settings.IMPORT_POLL_MINUTES));
        } catch (Exception e) {
            LOG.log(Level.WARNING, "ADP folder import: could not read IMPORT_POLL_MINUTES; using "
                    + DEFAULT_POLL_MINUTES, e);
        }
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.schedule(task, minutes, TimeUnit.MINUTES);
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
    }

    /** One pass over the folder. Never throws, so the schedule keeps running. */
    static void scanOnce(Path folder, AdpEmployeeImportService employees, long settleMillis) {
        scanOnce(folder, employees, null, settleMillis);
    }

    /** One pass over the folder (punches null = clock-in reports not recognised). Never throws. */
    static void scanOnce(Path folder, AdpEmployeeImportService employees, PunchImportService punches,
                         long settleMillis) {
        try {
            for (Path file : readyFiles(folder, settleMillis)) {
                try {
                    importOne(file, employees, punches);
                } catch (Exception e) {
                    LOG.log(Level.SEVERE, "ADP folder import: " + file.getFileName() + " could not be imported", e);
                    markFailed(file);
                }
            }
        } catch (Exception e) {
            LOG.log(Level.SEVERE, "ADP folder import: could not scan " + folder, e);
        }
    }

    private static List<Path> readyFiles(Path folder, long settleMillis) throws IOException {
        List<Path> files = new ArrayList<Path>();
        if (!Files.isDirectory(folder)) {
            LOG.warning("ADP folder import: " + folder + " does not exist");
            return files;
        }
        long cutoff = System.currentTimeMillis() - settleMillis;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder)) {
            for (Path p : stream) {
                if (Files.isRegularFile(p)
                        && ReportFile.isAccepted(p.getFileName().toString())
                        && Files.getLastModifiedTime(p).toMillis() <= cutoff) {
                    files.add(p);
                }
            }
        }
        Collections.sort(files);
        return files;
    }

    private static void importOne(Path file, AdpEmployeeImportService employees, PunchImportService punches)
            throws Exception {
        String name = file.getFileName().toString();
        if (Files.size(file) > MAX_BYTES) {
            LOG.severe("ADP folder import: " + name + " is larger than 5 MB; marked .failed");
            markFailed(file);
            return;
        }
        // CSV or Excel (.xls / .xlsx, owner 2026-12-21): Excel becomes CSV text; unreadable = .failed.
        String text = ReportFile.text(name, Files.readAllBytes(file));

        List<String> header;
        try (CsvReader reader = new CsvReader(new StringReader(text))) {
            header = reader.next();
        }
        // Clock-in (ATD) report (Phase 5): employee ID + clock-in time (+ date).
        if (header != null && punches != null && !AdpEmployeeParser.looksLikeEmployeeReport(header)
                && AdpPunchParser.looksLikePunchReport(header)) {
            PunchImportService.Result result = punches.importCsv(new StringReader(text), name, null, "FOLDER");
            if (result.isProcessed()) {
                Files.delete(file);
                LOG.info("ADP folder import: clock-in report " + name + " imported (" + result.getStatus()
                        + ") and deleted");
            } else {
                markFailed(file);
                LOG.severe("ADP folder import: clock-in report " + name + " failed: "
                        + String.join("; ", result.getProblems()));
            }
            return;
        }
        if (header == null || !AdpEmployeeParser.looksLikeEmployeeReport(header)) {
            LOG.severe("ADP folder import: " + name + " is not a known ADP report (header not recognised); marked .failed");
            markFailed(file);
            return;
        }

        EmployeeImportResult result = employees.importCsv(new StringReader(text), name, null, "FOLDER");
        if (result.isProcessed()) {
            Files.delete(file);
            LOG.info("ADP folder import: " + name + " imported (" + result.getStatus() + ") and deleted");
        } else {
            markFailed(file);
            LOG.severe("ADP folder import: " + name + " failed: " + String.join("; ", result.getProblems()));
        }
    }

    private static void markFailed(Path file) {
        try {
            Files.move(file, file.resolveSibling(file.getFileName() + ".failed"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOG.log(Level.SEVERE, "ADP folder import: could not rename " + file + " to .failed", e);
        }
    }
}
