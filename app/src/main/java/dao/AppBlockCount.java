package dao;

/** Blocked attempts for one app, for the statistics screen's top list. */
public class AppBlockCount {
    public String packageName;
    public String appName;
    public int uid;
    public int count;
}
