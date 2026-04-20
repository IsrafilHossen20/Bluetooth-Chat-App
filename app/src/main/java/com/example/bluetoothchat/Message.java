package com.example.bluetoothchat;

public class Message {
    private String text;
    private boolean isSent;
    private String msgType = "TEXT";  // "TEXT", "IMAGE", "AUDIO", "FILE"
    private String filePath = null;
    private String fileName = null;
    private String uuid = null;
    private int status = 0;

    private String senderName = "Unknown";
    
    public Message(String uuid, String text, boolean isSent) {
        this.uuid = uuid;
        this.text = text;
        this.isSent = isSent;
    }

    public Message(String text, boolean isSent) {
        this.uuid = java.util.UUID.randomUUID().toString();
        this.text = text;
        this.isSent = isSent;
    }

    public String getSenderName() { return senderName; }
    public void setSenderName(String name) { this.senderName = name; }

    public String getText() { return text; }
    public boolean isSent() { return isSent; }

    public String getMsgType() { return msgType; }
    public void setMsgType(String msgType) { this.msgType = msgType; }

    public String getFilePath() { return filePath; }
    public void setFilePath(String filePath) { this.filePath = filePath; }

    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }

    public String getUuid() { return uuid; }
    public void setUuid(String uuid) { this.uuid = uuid; }

    public int getStatus() { return status; }
    public void setStatus(int status) { this.status = status; }
}
