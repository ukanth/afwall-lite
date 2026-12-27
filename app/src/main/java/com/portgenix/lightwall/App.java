package com.portgenix.lightwall;

import android.app.Application;

import dao.AppDao;
import dao.AppsDatabase;
import dao.ConnectivityDao;
import dao.ConnectivityDatabase;
import dao.LogDao;
import dao.ProfileDao;
import dao.LogDatabase;

public class App extends Application {

    private static App instance;

    private AppDao appDao;
    private ConnectivityDao connectivityDao;
    private LogDao logDao;

    public static App getInstance() {
        return instance;
    }

    @Override
    public void onCreate() {
        // Initialize theme BEFORE super.onCreate()
        ThemeManager themeManager = new ThemeManager(this);
        themeManager.applyTheme();
        
        instance = this;
        super.onCreate();

        // Database initialization is lazy-loaded on first access.
        // Runs before the UI, boot receiver or VPN service read any rules.
        RulePolicy.migrateDefaultsIfNeeded(this);
        FirewallRecovery.installCrashHandler(this);
        Donations.init(this);
    }

    public AppDao getAppDao() {
        if (appDao == null) {
            synchronized (this) {
                if (appDao == null) {
                    AppsDatabase db = AppsDatabase.getInstance(getApplicationContext());
                    appDao = db.appDao();
                }
            }
        }
        return appDao;
    }

    public ConnectivityDao getConnectivityDao() {
        if (connectivityDao == null) {
            synchronized (this) {
                if (connectivityDao == null) {
                    ConnectivityDatabase db = ConnectivityDatabase.getInstance(getApplicationContext());
                    connectivityDao = db.connectivityDao();
                }
            }
        }
        return connectivityDao;
    }

    public ProfileDao getProfileDao() {
        return ConnectivityDatabase.getInstance(getApplicationContext()).profileDao();
    }

    public LogDao getLogDao() {
        if (logDao == null) {
            synchronized (this) {
                if (logDao == null) {
                    LogDatabase db = LogDatabase.getInstance(getApplicationContext());
                    logDao = db.logDao();
                }
            }
        }
        return logDao;
    }
}
