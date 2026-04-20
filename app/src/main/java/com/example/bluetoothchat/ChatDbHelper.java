package com.example.bluetoothchat;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

public class ChatDbHelper extends SQLiteOpenHelper {

    private static final String DATABASE_NAME = "chat.db";
    private static final int DATABASE_VERSION = 5;

    public ChatDbHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE messages (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "uuid TEXT UNIQUE, " +
                "room_id TEXT, " +
                "sender_name TEXT, " +
                "text TEXT, " +
                "msg_type TEXT, " + 
                "file_path TEXT, " +
                "is_sent INTEGER, " +
                "status INTEGER DEFAULT 0)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS messages");
        onCreate(db);
    }

    public void insertMessage(Message msg, String roomId) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("uuid", msg.getUuid());
        values.put("room_id", roomId);
        values.put("sender_name", msg.getSenderName());
        values.put("text", msg.getText());
        values.put("msg_type", msg.getMsgType());
        values.put("file_path", msg.getFilePath());
        values.put("is_sent", msg.isSent() ? 1 : 0);
        values.put("status", msg.getStatus());
        db.insert("messages", null, values);
        db.close();
    }

    public List<Message> getMessagesForRoom(String roomId) {
        List<Message> list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor cursor = db.rawQuery("SELECT * FROM messages WHERE room_id = ?", new String[]{roomId});
        if (cursor.moveToFirst()) {
            do {
                boolean isSent = cursor.getInt(cursor.getColumnIndexOrThrow("is_sent")) == 1;
                String uuid = cursor.getString(cursor.getColumnIndexOrThrow("uuid"));
                String senderName = "Unknown";
                try {
                    senderName = cursor.getString(cursor.getColumnIndex("sender_name"));
                } catch(Exception e){}
                String text = cursor.getString(cursor.getColumnIndexOrThrow("text"));
                String msgType = cursor.getString(cursor.getColumnIndexOrThrow("msg_type"));
                String filePath = cursor.getString(cursor.getColumnIndexOrThrow("file_path"));
                
                                int status = cursor.getInt(cursor.getColumnIndexOrThrow("status"));
                Message msg = new Message(uuid, text, isSent);
                if (senderName != null) msg.setSenderName(senderName);
                msg.setMsgType(msgType);
                msg.setFilePath(filePath);
                msg.setStatus(status);
                list.add(msg);
            } while (cursor.moveToNext());
        }
        cursor.close();
        db.close();
        return list;
    }

    public void deleteMessageByUuid(String uuid) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete("messages", "uuid = ?", new String[]{uuid});
        db.close();
    }

    public void markMessageAsRead(String uuid) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("status", 1);
        db.update("messages", values, "uuid = ?", new String[]{uuid});
        db.close();
    }
}
