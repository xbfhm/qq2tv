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
    public String images = "";      // 逗号分隔的图片原始 URL
    public String imgFiles = "";    // 逗号分隔的图片 file id（URL 失效时兜底）
    public String videos = "";      // 逗号分隔的视频 URL
    public String senderId = "";
    public String peerName = "";
    public String senderName = "";
    public boolean self = false;

    public Message() {
    }

    public String displayTitle() {
        if (title == null) return app;
        String t = title.trim();
        return t.isEmpty() ? app : t;
    }
}
