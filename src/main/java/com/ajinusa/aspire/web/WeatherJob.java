package com.ajinusa.aspire.web;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import javax.servlet.annotation.WebListener;

import com.ajinusa.aspire.service.WeatherService;
import com.ajinusa.aspire.util.AppConfig;

/**
 * Reads the weather at the plant every 15 minutes (owner, 2026-12-10; WeatherService), first 10 seconds
 * after Tomcat starts. Only when IT set aspire/weatherPoint (AppConfig); otherwise it does nothing and
 * ASPIRE makes no outside calls. Uses the real time (a tester's moved time does not change the weather).
 */
@WebListener
public class WeatherJob implements ServletContextListener {

    private static final Logger LOG = Logger.getLogger(WeatherJob.class.getName());

    private ScheduledExecutorService scheduler;

    @Override
    public void contextInitialized(ServletContextEvent event) {
        final String point = AppConfig.weatherPoint();
        if (point == null) {
            LOG.info("Weather is off (aspire/weatherPoint not set): the time card shows the sun / moon only.");
            return;
        }
        final String contact = AppConfig.weatherContact();
        scheduler = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "aspire-weather");
                t.setDaemon(true);
                return t;
            }
        });
        scheduler.scheduleWithFixedDelay(new Runnable() {
            @Override
            public void run() {
                WeatherService.refresh(point, contact, java.time.Instant.now());
            }
        }, 10, 15 * 60, TimeUnit.SECONDS);
        LOG.info("Weather job started for " + point + " (every 15 minutes)");
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
    }
}
