package com.portgenix.lightwall;

public class PreferenceHeader {
    public final String title;
    public final String summary;
    public final int iconResId;
    public final String fragment;
    
    public PreferenceHeader(String title, String summary, int iconResId, String fragment) {
        this.title = title;
        this.summary = summary;
        this.iconResId = iconResId;
        this.fragment = fragment;
    }
}
