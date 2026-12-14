package com.example.rest;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import javax.servlet.annotation.WebListener;

@WebListener
public class MealContextListener implements ServletContextListener {

    private ScheduledExecutorService scheduler;

    @Override
    public void contextInitialized(ServletContextEvent event) {
        try {
            MealDatabase.initialize();
            scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "meal-expiry-worker");
                thread.setDaemon(true);
                return thread;
            });
            scheduler.scheduleAtFixedRate(() -> {
                try {
                    MealDatabase.expireReservations();
                } catch (Exception exception) {
                    event.getServletContext().log("过期预约处理失败", exception);
                }
            }, 5, 15, TimeUnit.SECONDS);
            event.getServletContext().log("余量餐食预约平台初始化完成");
        } catch (Exception exception) {
            throw new IllegalStateException("餐食平台初始化失败", exception);
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        if (scheduler != null) scheduler.shutdownNow();
    }
}
