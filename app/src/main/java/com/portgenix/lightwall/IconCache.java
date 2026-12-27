package com.portgenix.lightwall;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

/**
 * Icon cache to improve performance by caching app icons
 * Uses LruCache to limit memory usage
 */
public class IconCache {
    private static IconCache instance;
    private final LruCache<String, Drawable> iconCache;
    private final Context context;
    private final PackageManager packageManager;

    private static final int MAX_CACHE_SIZE = 100; // Number of icons to cache

    private IconCache(Context context) {
        this.context = context.getApplicationContext();
        this.packageManager = this.context.getPackageManager();
        this.iconCache = new LruCache<>(MAX_CACHE_SIZE);
    }

    public static synchronized IconCache getInstance(Context context) {
        if (instance == null) {
            instance = new IconCache(context);
        }
        return instance;
    }

    /**
     * Get app icon from cache or load it
     * @param packageName Package name of the app
     * @return App icon or null if not found
     */
    public Drawable getIcon(String packageName) {
        Drawable cached = iconCache.get(packageName);
        if (cached != null) {
            return cached;
        }

        try {
            Drawable icon = packageManager.getApplicationIcon(packageName);
            iconCache.put(packageName, icon);
            return icon;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /**
     * Preload icon into cache
     * @param packageName Package name
     * @param icon Icon drawable
     */
    public void putIcon(String packageName, Drawable icon) {
        if (icon != null) {
            iconCache.put(packageName, icon);
        }
    }

    /**
     * Clear the cache
     */
    public void clearCache() {
        iconCache.evictAll();
    }

    /**
     * Get cache size
     */
    public int getCacheSize() {
        return iconCache.size();
    }
}
