package com.xbfhm.qq2tv;

public class Message {
    public String pkg = "";
    public String app = "QQ";
    public String title = "";
    public String text = "";
    public long time = System.currentTimeMillis();
    public String key = "";
    public String peerType = "";
    public String peerId = "";

    public Message() {
    }

    public String displayTitle() {
        if (title == null) return app;
        String t = title.trim();
        return t.isEmpty() ? app : t;
    }
}
