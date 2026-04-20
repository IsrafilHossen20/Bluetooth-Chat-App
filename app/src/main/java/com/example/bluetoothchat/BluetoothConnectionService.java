package com.example.bluetoothchat;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.util.Log;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class BluetoothConnectionService {
    private static final String TAG = "BluetoothService";
    private static final String appName = "BluetoothChatJava";
    private static final UUID MY_UUID_INSECURE = UUID.fromString("8ce255c0-200a-11e0-ac64-0800200c9a66");

    private final BluetoothAdapter bluetoothAdapter;
    private AcceptThread mInsecureAcceptThread;
    Context mContext;

    // List to keep track of all connected threads (Sockets)
    private final List<ConnectedThread> connectedThreads = new ArrayList<>();

    public interface MessageListener {
        void onMessageReceived(String message);
        void onConnectionStateChanged(String state);
    }
    private MessageListener messageListener;

    public BluetoothConnectionService(Context context, MessageListener listener) {
        mContext = context;
        this.messageListener = listener;
        bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
    }

    @SuppressLint("MissingPermission")
    public synchronized void start() {
        Log.d(TAG, "start");
        if (mInsecureAcceptThread == null) {
            mInsecureAcceptThread = new AcceptThread();
            mInsecureAcceptThread.start();
        }
    }

    @SuppressLint("MissingPermission")
    public void startClient(BluetoothDevice device) {
        Log.d(TAG, "startClient: Started.");
        ConnectThread connectThread = new ConnectThread(device);
        connectThread.start();
    }

    private class AcceptThread extends Thread {
        private final BluetoothServerSocket mmServerSocket;

        @SuppressLint("MissingPermission")
        public AcceptThread() {
            BluetoothServerSocket tmp = null;
            try {
                tmp = bluetoothAdapter.listenUsingInsecureRfcommWithServiceRecord(appName, MY_UUID_INSECURE);
                Log.d(TAG, "AcceptThread: Setting up Server");
            } catch (IOException e) {
                Log.e(TAG, "AcceptThread: IOException: " + e.getMessage());
            }
            mmServerSocket = tmp;
        }

        public void run() {
            BluetoothSocket socket = null;
            while (true) {
                try {
                    socket = mmServerSocket.accept();
                } catch (IOException e) {
                    break;
                }
                if (socket != null) {
                    connected(socket, socket.getRemoteDevice());
                }
            }
        }
    }

    private class ConnectThread extends Thread {
        private BluetoothSocket mmSocket;

        @SuppressLint("MissingPermission")
        public ConnectThread(BluetoothDevice device) {
            try {
                mmSocket = device.createInsecureRfcommSocketToServiceRecord(MY_UUID_INSECURE);
            } catch (IOException e) { }
        }

        @SuppressLint("MissingPermission")
        public void run() {
            bluetoothAdapter.cancelDiscovery();
            try {
                mmSocket.connect();
            } catch (IOException e) {
                try {
                    mmSocket.close();
                } catch (IOException e1) { }
                return;
            }
            connected(mmSocket, mmSocket.getRemoteDevice());
        }
    }

    @SuppressLint("MissingPermission")
    private synchronized void connected(BluetoothSocket mmSocket, BluetoothDevice mmDevice) {
        ConnectedThread connectedThread = new ConnectedThread(mmSocket);
        connectedThread.start();
        
        synchronized (connectedThreads) {
            connectedThreads.add(connectedThread);
        }
        
        messageListener.onConnectionStateChanged("Connected to " + mmDevice.getName());
    }
    
    // Broadcast message to everyone
    public void writeBroadcast(byte[] out) {
        synchronized (connectedThreads) {
            for (ConnectedThread thread : connectedThreads) {
                thread.write(out);
            }
        }
    }
    
    // Private message sending
    public void writePrivate(byte[] out) {
        synchronized (connectedThreads) {
            if (!connectedThreads.isEmpty()) {
                connectedThreads.get(connectedThreads.size()-1).write(out);
            }
        }
    }

    private class ConnectedThread extends Thread {
        private final BluetoothSocket mmSocket;
        private final InputStream mmInStream;
        private final OutputStream mmOutStream;

        public ConnectedThread(BluetoothSocket socket) {
            mmSocket = socket;
            InputStream tmpIn = null;
            OutputStream tmpOut = null;
            try {
                tmpIn = mmSocket.getInputStream();
                tmpOut = mmSocket.getOutputStream();
            } catch (IOException e) { }
            mmInStream = tmpIn;
            mmOutStream = tmpOut;
        }

        public void run() {
            byte[] buffer = new byte[1024];
            int bytes;

            while (true) {
                try {
                    bytes = mmInStream.read(buffer);
                    String incomingMessage = new String(buffer, 0, bytes);
                    messageListener.onMessageReceived(incomingMessage);
                } catch (IOException e) {
                    break;
                }
            }
        }

        public void write(byte[] bytes) {
            try {
                mmOutStream.write(bytes);
            } catch (IOException e) {
                Log.e(TAG, "write: Error writing " + e.getMessage());
            }
        }
    }
}
