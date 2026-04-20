package com.example.bluetoothchat;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Switch;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;

public class SettingsActivity extends AppCompatActivity {

    Switch switchTheme, switchMic, switchLocation, switchStorage, switchNearby;
    SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        prefs = getSharedPreferences("ChatPrefs", Context.MODE_PRIVATE);

        switchTheme = findViewById(R.id.switchTheme);
        switchMic = findViewById(R.id.switchMic);
        switchLocation = findViewById(R.id.switchLocation);
        switchStorage = findViewById(R.id.switchStorage);
        switchNearby = findViewById(R.id.switchNearby);

        boolean isDark = prefs.getBoolean("isDark", false);
        switchTheme.setChecked(isDark);

        switchTheme.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.edit().putBoolean("isDark", isChecked).apply();
            if (isChecked) {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
            } else {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
            }
        });

        // Security override deep-links
        switchMic.setOnClickListener(v -> openSystemSettings());
        switchLocation.setOnClickListener(v -> openSystemSettings());
        switchStorage.setOnClickListener(v -> openSystemSettings());
        switchNearby.setOnClickListener(v -> openSystemSettings());
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Dynamically query Android OS for live status when opening or returning to this page
        boolean hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        boolean hasLoc = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean hasStorage = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasStorage = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED;
        }
        
        boolean hasNearby = true;
        if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            hasNearby = ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        }

        switchMic.setChecked(hasMic);
        switchLocation.setChecked(hasLoc);
        switchStorage.setChecked(hasStorage);
        switchNearby.setChecked(hasNearby);
    }

    private void openSystemSettings() {
        Toast.makeText(this, "Opening Advanced System Permissions", Toast.LENGTH_SHORT).show();
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        Uri uri = Uri.fromParts("package", getPackageName(), null);
        intent.setData(uri);
        startActivity(intent);
    }
}
