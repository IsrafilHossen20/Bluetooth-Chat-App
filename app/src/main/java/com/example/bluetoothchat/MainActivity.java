package com.example.bluetoothchat;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;

public class MainActivity extends AppCompatActivity implements NearbyManager.NearbyCallback {

    NearbyManager nearbyManager;
    ChatDbHelper dbHelper;

    Button btnSend, btnGroupChat, btnBack;
    ImageButton btnPhoto, btnVoice, btnSettings, btnFile, btnProfile;
    EditText etMessage;
    TextView tvChatTitle;
    LinearLayout layoutDashboard, layoutChatArea;
    ListView lvDiscovered;

    ArrayAdapter<String> discoveredAdapter;
    List<String> discoveredDisplayList;
    List<String> discoveredEndpointIds;

    private String currentRoomId = null;
    private final Map<String, String> activeConnections = new HashMap<>();

    RecyclerView recyclerViewMessages;
    List<Message> messageList;
    MessageAdapter messageAdapter;

    private static final int PICK_IMAGE_REQUEST = 1;
    private static final int PICK_FILE_REQUEST = 2;
    private String userName;

    private MediaRecorder recorder = null;
    private String audioFileName = null;

    @SuppressLint("ClickableViewAccessibility")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        android.content.SharedPreferences prefs = getSharedPreferences("ChatPrefs", Context.MODE_PRIVATE);
        if (prefs.getBoolean("isDark", false)) {
            androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES);
        } else {
            androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO);
        }

        setContentView(R.layout.activity_main);

        userName = "User_" + (int) (Math.random() * 100);
        dbHelper = new ChatDbHelper(this);

        btnSend = findViewById(R.id.btnSend);
        btnPhoto = findViewById(R.id.btnPhoto);
        btnVoice = findViewById(R.id.btnVoice);
        btnFile = findViewById(R.id.btnFile);
        btnProfile = findViewById(R.id.btnProfile);
        btnSettings = findViewById(R.id.btnSettings);
        btnSettings.setImageResource(R.drawable.ic_gear);

        etMessage = findViewById(R.id.etMessage);
        recyclerViewMessages = findViewById(R.id.recyclerViewMessages);

        btnGroupChat = findViewById(R.id.btnGroupChat);
        btnBack = findViewById(R.id.btnBack);
        tvChatTitle = findViewById(R.id.tvChatTitle);
        layoutDashboard = findViewById(R.id.layoutDashboard);
        layoutChatArea = findViewById(R.id.layoutChatArea);
        lvDiscovered = findViewById(R.id.lvDiscovered);

        btnProfile.setOnClickListener(v -> {
            AlertDialog.Builder b = new AlertDialog.Builder(this);
            b.setTitle("Edit Username");
            final EditText input = new EditText(this);
            input.setText(userName);
            b.setView(input);
            b.setPositiveButton("Save", (dialog, which) -> {
                String newName = input.getText().toString().trim();
                if (!newName.isEmpty() && !newName.equals(userName)) {
                    userName = newName;
                    if (nearbyManager != null) {
                        nearbyManager.stopNetworking();
                        nearbyManager = new NearbyManager(MainActivity.this, userName, MainActivity.this);
                        nearbyManager.startNetworking();
                        activeConnections.clear();
                        discoveredEndpointIds.clear();
                        discoveredDisplayList.clear();
                        updateActiveUsers();
                        Toast.makeText(MainActivity.this, "Username updated & network restarted", Toast.LENGTH_SHORT).show();
                    }
                }
            });
            b.setNegativeButton("Cancel", null);
            b.show();
        });

        discoveredDisplayList = new ArrayList<>();
        discoveredEndpointIds = new ArrayList<>();
        discoveredAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, discoveredDisplayList);
        lvDiscovered.setAdapter(discoveredAdapter);

        layoutDashboard.setVisibility(View.VISIBLE);
        layoutChatArea.setVisibility(View.GONE);

        btnBack.setOnClickListener(v -> closeChatRoom());
        btnGroupChat.setOnClickListener(v -> {
            currentRoomId = "GROUP";
            tvChatTitle.setText("Group Chat");
            openChatRoom();
        });

        lvDiscovered.setOnItemClickListener((parent, view, position, id) -> {
            String endpId = discoveredEndpointIds.get(position);
            String endpName = discoveredDisplayList.get(position);
            
            // Bypass security handshakes—open the Private Room immediately
            currentRoomId = endpName;
            tvChatTitle.setText(endpName + " (Private)");
            openChatRoom();
            Toast.makeText(this, "Opened private chat with " + endpName, Toast.LENGTH_SHORT).show();
        });

        btnSettings.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, SettingsActivity.class);
            startActivity(intent);
        });

        messageList = new ArrayList<>();
        messageAdapter = new MessageAdapter(messageList);
        messageAdapter.setOnMessageLongClickListener((msg, position) -> {
            if (msg.isSent()) {
                new AlertDialog.Builder(this)
                    .setTitle("Unsend Message")
                    .setMessage("Remove this message for everyone?")
                    .setPositiveButton("Unsend", (dialog, which) -> {
                        nearbyManager.sendText("UNSEND::" + msg.getUuid(), null);
                        dbHelper.getWritableDatabase().execSQL("DELETE FROM messages WHERE uuid=?", new String[]{msg.getUuid()});
                        messageList.remove(position);
                        messageAdapter.notifyItemRemoved(position);
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            }
        });
        
        recyclerViewMessages.setLayoutManager(new LinearLayoutManager(this));
        recyclerViewMessages.setAdapter(messageAdapter);

        checkPermissions();

        nearbyManager = new NearbyManager(this, userName, this);
        nearbyManager.startNetworking();
        updateActiveUsers();

        btnSend.setOnClickListener(v -> {
            String txt = etMessage.getText().toString();
            if (!txt.isEmpty() && currentRoomId != null) {
                String targetId = null; // Always broadcast reliably
                String roomMarker = "GROUP".equals(currentRoomId) ? "GROUP" : "PRIVATE";
                
                String uuid = UUID.randomUUID().toString();
                // Format: MESSAGE::uuid::roomMarker::senderName::recipientName::text
                String payload = "MESSAGE::" + uuid + "::" + roomMarker + "::" + userName + "::" + currentRoomId + "::" + txt;
                
                nearbyManager.sendText(payload, null);
                Message msg = new Message(uuid, txt, true);
                msg.setSenderName(userName);
                saveAndAddMessage(msg, currentRoomId);
                etMessage.setText("");
            }
        });

        btnPhoto.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
            startActivityForResult(intent, PICK_IMAGE_REQUEST);
        });

        btnFile.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("*/*");
            startActivityForResult(intent, PICK_FILE_REQUEST);
        });

        // omitted complex MediaRecorder touch listener logic just copying standard logic:
        btnVoice.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                audioFileName = getCacheDir().getAbsolutePath() + "/voice_" + System.currentTimeMillis() + ".3gp";
                recorder = new MediaRecorder();
                recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
                recorder.setOutputFormat(MediaRecorder.OutputFormat.THREE_GPP);
                recorder.setOutputFile(audioFileName);
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB);
                try {
                    recorder.prepare(); recorder.start();
                    Toast.makeText(this, "Recording...", Toast.LENGTH_SHORT).show();
                } catch (Exception e) {}
            } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                try {
                    recorder.stop(); recorder.release(); recorder = null;
                    File audioFile = new File(audioFileName);
                    
                    String roomMarker = "GROUP".equals(currentRoomId) ? "GROUP" : "PRIVATE";
                    String composedMarker = roomMarker.equals("PRIVATE") ? roomMarker + "::" + currentRoomId : roomMarker;
                    
                    String targetName = null;
                    if ("PRIVATE".equals(roomMarker)) {
                        targetName = currentRoomId; 
                    }
                    
                    long pid = nearbyManager.sendFile(audioFile, "Voice Note.3gp", null, composedMarker);
                    
                    String uuid = UUID.randomUUID().toString();
                    Message msg = new Message(uuid, "Voice Note Sent", true);
                    msg.setMsgType("AUDIO");
                    msg.setFilePath(audioFileName);
                    msg.setSenderName(userName);
                    saveAndAddMessage(msg, targetName != null ? targetName : currentRoomId);
                } catch (Exception e) {}
            }
            return false;
        });
    }

    private void openChatRoom() {
        layoutDashboard.setVisibility(View.GONE);
        layoutChatArea.setVisibility(View.VISIBLE);
        btnBack.setVisibility(View.VISIBLE);
        btnSettings.setVisibility(View.GONE);

        messageList.clear();
        messageList.addAll(dbHelper.getMessagesForRoom(currentRoomId));
        messageAdapter.notifyDataSetChanged();
        if (!messageList.isEmpty()) recyclerViewMessages.scrollToPosition(messageList.size() - 1);
    }

    private void closeChatRoom() {
        layoutDashboard.setVisibility(View.VISIBLE);
        layoutChatArea.setVisibility(View.GONE);
        btnBack.setVisibility(View.GONE);
        btnSettings.setVisibility(View.VISIBLE);
        updateActiveUsers();
        currentRoomId = null;
    }

    private void saveAndAddMessage(Message msg, String roomId) {
        dbHelper.insertMessage(msg, roomId);
        if (roomId != null && roomId.equals(currentRoomId)) {
            runOnUiThread(() -> {
                messageList.add(msg);
                messageAdapter.notifyItemInserted(messageList.size() - 1);
                recyclerViewMessages.scrollToPosition(messageList.size() - 1);
            });
        } else if (roomId != null && !"GROUP".equals(roomId) && !msg.isSent()) {
            runOnUiThread(() -> {
                Toast.makeText(this, "New private msg from: " + roomId, Toast.LENGTH_SHORT).show();
            });
        }
    }

    private void updateActiveUsers() {
        runOnUiThread(() -> {
            if(currentRoomId == null) {
                tvChatTitle.setText("Dashboard - Active: " + activeConnections.size());
            }
            discoveredAdapter.notifyDataSetChanged();
        });
    }

    @Override
    public void onUserConnected(String endpointId, String endpointName) {
        runOnUiThread(() -> {
            activeConnections.put(endpointId, endpointName);
            if (!discoveredEndpointIds.contains(endpointId)) {
                discoveredEndpointIds.add(endpointId);
                discoveredDisplayList.add(endpointName);
            }
            updateActiveUsers();
        });
    }

    @Override
    public void onUserDisconnected(String endpointId) {
        runOnUiThread(() -> {
            activeConnections.remove(endpointId);
            int idx = discoveredEndpointIds.indexOf(endpointId);
            if (idx != -1) {
                discoveredEndpointIds.remove(idx);
                discoveredDisplayList.remove(idx);
            }
            updateActiveUsers();
        });
    }

    @Override
    public void onTextMessageReceived(String endpointId, String sender, String text) {
        if (text.startsWith("UNSEND::")) {
            String uuidToRemove = text.substring(8);
            runOnUiThread(() -> {
                dbHelper.getWritableDatabase().execSQL("DELETE FROM messages WHERE uuid=?", new String[]{uuidToRemove});
                for(int i=0; i<messageList.size(); i++){
                    if(messageList.get(i).getUuid().equals(uuidToRemove)) {
                        messageList.remove(i);
                        messageAdapter.notifyItemRemoved(i);
                        break;
                    }
                }
            });
            return;
        }
        
        if (text.startsWith("HANDSHAKE_REQ::")) return;
        if (text.startsWith("HANDSHAKE_ACK::")) return;

        String decryptedPayload = text;
        if (text.startsWith("AES::")) {
            String passkey = nearbyManager.getPasskeyForUser(sender);
            if (passkey == null) return; // Drop encrypted payload we cannot decode
            try { decryptedPayload = NearbyManager.decrypt(passkey, text.substring(5)); }
            catch (Exception e) { return; } // Invalid passkey / decrypt fail
        }

        String uuid = UUID.randomUUID().toString();
        String roomMarker = "GROUP";
        String actualText = decryptedPayload;
        String senderName = sender;

        if (decryptedPayload.startsWith("MESSAGE::")) {
            String[] parts = decryptedPayload.split("::", 6);
            if (parts.length >= 6) {
                uuid = parts[1];
                roomMarker = parts[2];
                senderName = parts[3];
                String recipientName = parts[4];
                actualText = parts[5];
                
                if (userName.equals(senderName)) return; // I generated this message, drop echoed!
                
                if ("PRIVATE".equals(roomMarker) && !userName.equals(recipientName)) {
                    return; // Message is not for me, drop it!
                }
            } else if (parts.length == 5) {
                uuid = parts[1];
                roomMarker = parts[2];
                senderName = parts[3];
                actualText = parts[4];
                
                if (userName.equals(senderName)) return; // Drop echoed
            }
        }

        String targetRoomId = "PRIVATE".equals(roomMarker) ? senderName : "GROUP";
        Message msg = new Message(uuid, actualText, false);
        msg.setSenderName(senderName);
        saveAndAddMessage(msg, targetRoomId);
    }

    @Override
    public void onFileReceived(String endpointId, String sender, android.net.Uri payloadUri, File payloadFile, String fileName, long payloadId, String roomMarkerStr) {
        if (userName.equals(sender)) return; // Avoid echoed mesh messages

        String roomMarker = roomMarkerStr;
        String recipientName = "GROUP";
        if (roomMarkerStr != null && roomMarkerStr.contains("::")) {
            String[] parts = roomMarkerStr.split("::");
            roomMarker = parts[0];
            recipientName = parts[1];
        }
        
        if ("PRIVATE".equals(roomMarker) && !userName.equals(recipientName)) {
            // Note: NearbyManager silently forwarded the payload over Mesh, we just drop it from UI
            return;
        }

        Message msg = new Message(UUID.randomUUID().toString(), "File Received", false);
        String targetRoomId = "PRIVATE".equals(roomMarker) ? sender : "GROUP"; 
        
        new Thread(() -> {
            String finalPath = null;
            try {
                File properFile = new File(getCacheDir(), "recv_" + System.currentTimeMillis() + "_" + fileName);
                java.io.InputStream in = null;
                if (payloadUri != null) {
                    in = getContentResolver().openInputStream(payloadUri);
                } else if (payloadFile != null) {
                    in = new java.io.FileInputStream(payloadFile);
                }
                
                if (in != null) {
                    OutputStream out = new FileOutputStream(properFile);
                    byte[] buf = new byte[8192]; int len;
                    while((len = in.read(buf)) > 0) out.write(buf, 0, len);
                    in.close(); out.close();
                    finalPath = properFile.getAbsolutePath();
                }
            } catch (Exception e) {}
            
            String tPath = finalPath;
            runOnUiThread(() -> {
                try {
                    String lowerName = fileName.toLowerCase();
                    if (lowerName.endsWith(".jpg") || lowerName.endsWith(".png") || lowerName.endsWith(".jpeg")) {
                        msg.setMsgType("IMAGE");
                    } else if (lowerName.endsWith(".3gp") || lowerName.endsWith(".m4a") || lowerName.endsWith(".mp3")) {
                        msg.setMsgType("AUDIO");
                    } else {
                        msg.setMsgType("FILE");
                        msg.setFileName(fileName);
                    }
                } catch (Exception e) {}

                msg.setSenderName(sender);
                msg.setFilePath(tPath);
                saveAndAddMessage(msg, targetRoomId);
            });
        }).start();
    }
    
    @Override
    public void onPasskeyRequested(String endpointId, String endpointName, String passkey, boolean isIncoming) {
        // Unused. P2P_CLUSTER handshake is silent; we use manual AES overriding.
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == RESULT_OK && data != null && data.getData() != null && currentRoomId != null) {
            Uri fileUri = data.getData();
            String finalCurrentRoomId = currentRoomId;
            new Thread(() -> {
                try {
                    InputStream is = getContentResolver().openInputStream(fileUri);
                    String fileName = "SharedFile";
                    android.database.Cursor cursor = getContentResolver().query(fileUri, null, null, null, null);
                    if (cursor != null && cursor.moveToFirst()) {
                        int nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                        if (nameIndex != -1) fileName = cursor.getString(nameIndex);
                        cursor.close();
                    }

                    File file = new File(getCacheDir(), "send_" + System.currentTimeMillis() + "_" + fileName);
                    OutputStream os = new FileOutputStream(file);
                    byte[] buffer = new byte[8192]; int len;
                    while ((len = is.read(buffer)) > 0) os.write(buffer, 0, len);
                    is.close(); os.close();

                    String roomMarker = "GROUP".equals(finalCurrentRoomId) ? "GROUP" : "PRIVATE";
                    String composedMarker = roomMarker.equals("PRIVATE") ? roomMarker + "::" + finalCurrentRoomId : roomMarker;
                    
                    String targetName = null;
                    if ("PRIVATE".equals(roomMarker)) targetName = finalCurrentRoomId;
                    
                    long pid = nearbyManager.sendFile(file, fileName, null, composedMarker);

                    String fName = fileName;
                    runOnUiThread(() -> {
                        Message msg = new Message(UUID.randomUUID().toString(), fName + " Sent", true);
                        msg.setSenderName(userName);
                        if (requestCode == PICK_IMAGE_REQUEST) msg.setMsgType("IMAGE");
                        else { msg.setMsgType("FILE"); msg.setFileName(fName); }
                        msg.setFilePath(file.getAbsolutePath());
                        saveAndAddMessage(msg, targetName != null ? targetName : finalCurrentRoomId);
                    });
                } catch (Exception e) {}
            }).start();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (nearbyManager != null) nearbyManager.stopNetworking();
    }

    private void checkPermissions() {
        List<String> perms = new ArrayList<>();
        perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
        perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        perms.add(Manifest.permission.RECORD_AUDIO);
        perms.add(Manifest.permission.READ_EXTERNAL_STORAGE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_CONNECT);
            perms.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            perms.add(Manifest.permission.BLUETOOTH_SCAN);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.NEARBY_WIFI_DEVICES);
            perms.add(Manifest.permission.READ_MEDIA_IMAGES);
            perms.add(Manifest.permission.READ_MEDIA_AUDIO);
        }
        ActivityCompat.requestPermissions(this, perms.toArray(new String[0]), 1);
    }
}
