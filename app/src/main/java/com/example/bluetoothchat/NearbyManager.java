package com.example.bluetoothchat;

import android.content.Context;
import androidx.annotation.NonNull;

import com.google.android.gms.nearby.Nearby;
import com.google.android.gms.nearby.connection.AdvertisingOptions;
import com.google.android.gms.nearby.connection.ConnectionInfo;
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback;
import com.google.android.gms.nearby.connection.ConnectionResolution;
import com.google.android.gms.nearby.connection.ConnectionsClient;
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo;
import com.google.android.gms.nearby.connection.DiscoveryOptions;
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback;
import com.google.android.gms.nearby.connection.Payload;
import com.google.android.gms.nearby.connection.PayloadCallback;
import com.google.android.gms.nearby.connection.PayloadTransferUpdate;
import com.google.android.gms.nearby.connection.Strategy;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.json.JSONObject;

public class NearbyManager {

    private static final String SERVICE_ID = "com.example.bluetoothchat.NEARBY_SERVICE";
    private static final Strategy STRATEGY = Strategy.P2P_CLUSTER;

    private final ConnectionsClient connectionsClient;
    private final String localUserName;
    private final NearbyCallback listener;
    private final Context context;

    private final Map<String, String> connectedEndpoints = new HashMap<>(); 
    private final Map<String, String> pendingPrivateAuth = new HashMap<>(); // endpointId -> name
    private final Map<String, String> endpointPasskeys = new HashMap<>();

    private final Map<Long, Payload> incomingFilePayloads = new HashMap<>();
    private final Map<Long, JSONObject> incomingFileMetadata = new HashMap<>();
    private final Set<String> seenMessageIds = new HashSet<>();

    public interface NearbyCallback {
        void onUserConnected(String endpointId, String endpointName);
        void onUserDisconnected(String endpointId);
        void onTextMessageReceived(String endpointId, String sender, String text);
        void onFileReceived(String endpointId, String sender, android.net.Uri payloadUri, File payloadFile, String fileName, long payloadId, String roomMarker);
        void onPasskeyRequested(String endpointId, String endpointName, String passkey, boolean isIncoming);
    }

    public NearbyManager(Context context, String userName, NearbyCallback callback) {
        this.context = context;
        this.connectionsClient = Nearby.getConnectionsClient(context);
        this.localUserName = userName;
        this.listener = callback;
    }

    public void setPasskeyForUser(String userName, String passkey) {
        endpointPasskeys.put(userName, passkey);
    }

    public String getPasskeyForUser(String userName) {
        return endpointPasskeys.get(userName);
    }

    public static String encrypt(String passkey, String strAsJson) throws Exception {
        java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
        byte[] key = digest.digest(passkey.getBytes(StandardCharsets.UTF_8));
        javax.crypto.spec.SecretKeySpec spec = new javax.crypto.spec.SecretKeySpec(key, "AES");
        javax.crypto.Cipher cipher = javax.crypto.Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, spec);
        byte[] enc = cipher.doFinal(strAsJson.getBytes(StandardCharsets.UTF_8));
        return android.util.Base64.encodeToString(enc, android.util.Base64.NO_WRAP);
    }

    public static String decrypt(String passkey, String encryptedBase64) throws Exception {
        java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
        byte[] key = digest.digest(passkey.getBytes(StandardCharsets.UTF_8));
        javax.crypto.spec.SecretKeySpec spec = new javax.crypto.spec.SecretKeySpec(key, "AES");
        javax.crypto.Cipher cipher = javax.crypto.Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE, spec);
        byte[] dec = cipher.doFinal(android.util.Base64.decode(encryptedBase64, android.util.Base64.NO_WRAP));
        return new String(dec, StandardCharsets.UTF_8);
    }

    public void startNetworking() {
        startAdvertising();
        startDiscovery();
    }

    public void stopNetworking() {
        connectionsClient.stopAdvertising();
        connectionsClient.stopDiscovery();
        connectionsClient.stopAllEndpoints();
        connectedEndpoints.clear();
    }

    private void startAdvertising() {
        AdvertisingOptions options = new AdvertisingOptions.Builder().setStrategy(STRATEGY).build();
        connectionsClient.startAdvertising(localUserName, SERVICE_ID, connectionLifecycleCallback, options);
    }

    private void startDiscovery() {
        DiscoveryOptions options = new DiscoveryOptions.Builder().setStrategy(STRATEGY).build();
        connectionsClient.startDiscovery(SERVICE_ID, endpointDiscoveryCallback, options);
    }
    
    public void requestPrivateConnection(String endpointId, String endpointName) {
        // Manually trigger a connection. Handled by connectionLifecycleCallback.
        connectionsClient.requestConnection(localUserName, endpointId, connectionLifecycleCallback);
    }
    
    public void acceptPrivateConnection(String endpointId) {
        connectionsClient.acceptConnection(endpointId, payloadCallback);
    }
    
    public void rejectPrivateConnection(String endpointId) {
        connectionsClient.rejectConnection(endpointId);
        pendingPrivateAuth.remove(endpointId);
    }

    public void sendText(String text, String targetEndpointId) {
        if(connectedEndpoints.isEmpty()) return;
        try {
            JSONObject json = new JSONObject();
            json.put("id", UUID.randomUUID().toString());
            json.put("type", "TEXT");
            json.put("sender", localUserName);
            json.put("content", text);
            Payload bytesPayload = Payload.fromBytes(json.toString().getBytes(StandardCharsets.UTF_8));
            
            List<String> rawTargets = new ArrayList<>();
            if (targetEndpointId == null || targetEndpointId.isEmpty()) {
                rawTargets.addAll(connectedEndpoints.keySet());
            } else {
                rawTargets.add(targetEndpointId);
            }
            connectionsClient.sendPayload(rawTargets, bytesPayload);
        } catch (Exception e) {}
    }

    public long sendFile(File file, String fileName, String targetEndpointId, String roomMarker) {
        if(connectedEndpoints.isEmpty()) return -1;
        try {
            Payload filePayload = Payload.fromFile(file);
            long payloadId = filePayload.getId();
            
            JSONObject meta = new JSONObject();
            meta.put("id", UUID.randomUUID().toString());
            meta.put("type", "FILE_META");
            meta.put("sender", localUserName);
            meta.put("fileName", fileName != null ? fileName : file.getName());
            meta.put("roomMarker", roomMarker != null ? roomMarker : "GROUP");
            meta.put("filePayloadId", payloadId);
            Payload metaPayload = Payload.fromBytes(meta.toString().getBytes(StandardCharsets.UTF_8));

            List<String> rawTargets = new ArrayList<>();
            if (targetEndpointId == null || targetEndpointId.isEmpty()) {
                rawTargets.addAll(connectedEndpoints.keySet());
            } else {
                rawTargets.add(targetEndpointId);
            }
            connectionsClient.sendPayload(rawTargets, metaPayload);
            connectionsClient.sendPayload(rawTargets, filePayload);
            return payloadId;
        } catch (Exception e) {}
        return -1;
    }

    private final EndpointDiscoveryCallback endpointDiscoveryCallback = new EndpointDiscoveryCallback() {
        @Override
        public void onEndpointFound(@NonNull String endpointId, @NonNull DiscoveredEndpointInfo info) {
            // Auto-connect to form Mesh! Handshakes negotiated later via generic payload.
            connectionsClient.requestConnection(localUserName, endpointId, connectionLifecycleCallback);
        }

        @Override
        public void onEndpointLost(@NonNull String endpointId) { 
            listener.onUserDisconnected(endpointId);
        }
    };

    private final ConnectionLifecycleCallback connectionLifecycleCallback = new ConnectionLifecycleCallback() {
        @Override
        public void onConnectionInitiated(@NonNull String endpointId, @NonNull ConnectionInfo info) {
            // Auto-accept to form underlying Mesh link!
            connectionsClient.acceptConnection(endpointId, payloadCallback);
            pendingPrivateAuth.put(endpointId, info.getEndpointName());
        }

        @Override
        public void onConnectionResult(@NonNull String endpointId, @NonNull ConnectionResolution result) {
            if (result.getStatus().isSuccess()) {
                String name = pendingPrivateAuth.remove(endpointId);
                if (name != null) {
                    connectedEndpoints.put(endpointId, name);
                    listener.onUserConnected(endpointId, name);
                }
            } else {
                pendingPrivateAuth.remove(endpointId);
            }
        }

        @Override
        public void onDisconnected(@NonNull String endpointId) {
            connectedEndpoints.remove(endpointId);
            listener.onUserDisconnected(endpointId);
        }
    };

    private final PayloadCallback payloadCallback = new PayloadCallback() {
        @Override
        public void onPayloadReceived(@NonNull String endpointId, @NonNull Payload payload) {
            if (payload.getType() == Payload.Type.BYTES) {
                byte[] bytes = payload.asBytes();
                if (bytes != null) {
                    try {
                        String jsonStr = new String(bytes, StandardCharsets.UTF_8);
                        JSONObject json = new JSONObject(jsonStr);
                        String msgId = json.optString("id");
                        
                        if (msgId != null && !msgId.isEmpty()) {
                            if (seenMessageIds.contains(msgId)) return;
                            seenMessageIds.add(msgId);
                            
                            String type = json.optString("type");
                            
                            // DO NOT blind forward FILE_META immediately; we will rebuild and forward it when the file itself finishes downloading!
                            if (!"FILE_META".equals(type)) {
                                List<String> forwardTargets = new ArrayList<>();
                                for (String ep : connectedEndpoints.keySet()) {
                                    if (!ep.equals(endpointId)) forwardTargets.add(ep);
                                }
                                if (!forwardTargets.isEmpty()) {
                                    connectionsClient.sendPayload(forwardTargets, Payload.fromBytes(bytes));
                                }
                            }

                            if ("TEXT".equals(type)) {
                                listener.onTextMessageReceived(endpointId, json.optString("sender"), json.optString("content"));
                            } else if ("FILE_META".equals(type)) {
                                long filePayloadId = json.optLong("filePayloadId");
                                incomingFileMetadata.put(filePayloadId, json);
                            }
                        } else {
                            listener.onTextMessageReceived(endpointId, "Unknown", jsonStr);
                        }
                    } catch (Exception e) {
                        listener.onTextMessageReceived(endpointId, "Unknown", new String(bytes, StandardCharsets.UTF_8));
                    }
                }
            } else if (payload.getType() == Payload.Type.FILE) {
                incomingFilePayloads.put(payload.getId(), payload);
            }
        }

        @Override
        public void onPayloadTransferUpdate(@NonNull String endpointId, @NonNull PayloadTransferUpdate update) {
            if (update.getStatus() == PayloadTransferUpdate.Status.SUCCESS) {
                Payload payload = incomingFilePayloads.remove(update.getPayloadId());
                JSONObject metaJSON = incomingFileMetadata.remove(update.getPayloadId());
                
                if (payload != null && payload.getType() == Payload.Type.FILE) {
                    File payloadFile = payload.asFile().asJavaFile(); // May be null on Android 10+
                    android.net.Uri payloadUri = payload.asFile().asUri();
                    String fileName = (metaJSON != null) ? metaJSON.optString("fileName") : "UnknownFile_" + update.getPayloadId();
                    String sender = (metaJSON != null) ? metaJSON.optString("sender") : "Unknown";
                    String roomMarker = (metaJSON != null) ? metaJSON.optString("roomMarker") : "GROUP";
                    
                    listener.onFileReceived(endpointId, sender, payloadUri, payloadFile, fileName, update.getPayloadId(), roomMarker);

                    if (metaJSON != null) {
                        try {
                            List<String> forwardTargets = new ArrayList<>();
                            for (String ep : connectedEndpoints.keySet()) {
                                if (!ep.equals(endpointId)) forwardTargets.add(ep);
                            }
                            if (!forwardTargets.isEmpty()) {
                                Payload newFilePayload = null;
                                if (payloadFile != null) {
                                    newFilePayload = Payload.fromFile(payloadFile);
                                } else if (payloadUri != null && context != null) {
                                    try {
                                        android.os.ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(payloadUri, "r");
                                        if (pfd != null) newFilePayload = Payload.fromFile(pfd);
                                    } catch (Exception e) {}
                                }
                                
                                if (newFilePayload != null) {
                                    metaJSON.put("filePayloadId", newFilePayload.getId());
                                    Payload newMetaPayload = Payload.fromBytes(metaJSON.toString().getBytes(StandardCharsets.UTF_8));
                                    connectionsClient.sendPayload(forwardTargets, newMetaPayload);
                                    connectionsClient.sendPayload(forwardTargets, newFilePayload);
                                }
                            }
                        } catch (Exception e) {}
                    }
                }
            } else if (update.getStatus() == PayloadTransferUpdate.Status.FAILURE || update.getStatus() == PayloadTransferUpdate.Status.CANCELED) {
                incomingFilePayloads.remove(update.getPayloadId());
                incomingFileMetadata.remove(update.getPayloadId());
            }
        }
    };

    public Map<String, String> getConnectedEndpointsMap() {
        return new HashMap<>(connectedEndpoints);
    }
}
