package com.vindroid.skipads;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.TextView;
import android.content.pm.PackageManager;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity implements View.OnClickListener {
    private final String TAG = "SkipAds.MainActivity";

    TextView mConfigPathTextView;
    TextView mConfigDataTextView;
    Button mPermissionBtn;
    Button mConfigBtn;
    Button mDaemonStartBtn;
    Button mDaemonStopBtn;
    Button mDaemonScanBtn;
    TextView mDaemonStatusTextView;

    private static final int SHIZUKU_REQUEST_CODE = 4321;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        mConfigPathTextView = findViewById(R.id.text_config_path);
        mConfigDataTextView = findViewById(R.id.text_config_data);
        mPermissionBtn = findViewById(R.id.btn_permission);
        mConfigBtn = findViewById(R.id.btn_config);
        mDaemonStartBtn = findViewById(R.id.btn_daemon_start);
        mDaemonStopBtn = findViewById(R.id.btn_daemon_stop);
        mDaemonScanBtn = findViewById(R.id.btn_daemon_scan);
        mDaemonScanBtn.setOnClickListener(this);
        mDaemonStatusTextView = findViewById(R.id.text_daemon_status);

        mPermissionBtn.setOnClickListener(this);
        mConfigBtn.setOnClickListener(this);
        mDaemonStartBtn.setOnClickListener(this);
        mDaemonStopBtn.setOnClickListener(this);

        mConfigDataTextView.setText(RuleSettings.getInstance(this).getRuleData());
    }

    @Override
    public void onClick(View v) {
        Intent intent;
        if (R.id.btn_permission == v.getId()) {
            try {
                intent = new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS);
                startActivity(intent);
            } catch (Exception e) {
                intent = new Intent(android.provider.Settings.ACTION_SETTINGS);
                startActivity(intent);
            }
        } else if (R.id.btn_daemon_start == v.getId()) {
            startDaemon();
        } else if (R.id.btn_daemon_scan == v.getId()) {
            startScan();
        } else if (R.id.btn_daemon_stop == v.getId()) {
            stopDaemon();
        } else if (R.id.btn_config == v.getId()) {
            intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            startActivityForResult(intent, 12301);
        }
    }

    private void startDaemon() {
        new Thread(() -> {
            try {
                DaemonController.ensureRulesFile(this);
            } catch (Throwable e) {
                Log.e(TAG, "[startDaemon] rules file", e);
                runOnUiThread(() -> mDaemonStatusTextView.setText(
                        "No se pudo crear /sdcard/app_rules.json (concede acceso a todos los archivos): " + e));
                return;
            }
            boolean ready = DaemonController.isShizukuReady();
            if (!ready) {
                String info = DaemonController.diagnose();
                Log.w(TAG, "[startDaemon] shizuku not ready: " + info);
                runOnUiThread(() -> {
                    mDaemonStatusTextView.setText("Shizuku no listo: " + info
                            + ". Rules: /sdcard/app_rules.json creado.");
                    DaemonController.requestShizukuPermission(SHIZUKU_REQUEST_CODE);
                });
                return;
            }
            try {
                DaemonController.start(this);
                Thread.sleep(2000);
                String status = DaemonController.status();
                runOnUiThread(() -> mDaemonStatusTextView.setText("Daemon iniciado\n" + status));
            } catch (Throwable e) {
                Log.e(TAG, "[startDaemon] failed", e);
                runOnUiThread(() -> mDaemonStatusTextView.setText("Error al iniciar: " + e));
            }
        }).start();
    }

    private void startScan() {
        new Thread(() -> {
            try {
                DaemonController.ensureRulesFile(this);
                if (!DaemonController.isShizukuReady()) {
                    runOnUiThread(() -> mDaemonStatusTextView.setText(
                            "Shizuku no listo: " + DaemonController.diagnose()));
                    return;
                }
                DaemonController.startScan(this, 300);
                runOnUiThread(() -> mDaemonStatusTextView.setText(
                        "Escaneo de 5 min iniciado. Usa Facebook, Instagram, YouTube y Discover con normalidad. "
                                + "Resultado: /sdcard/Download/skipads_scan.jsonl"));
            } catch (Throwable e) {
                Log.e(TAG, "[startScan] failed", e);
                runOnUiThread(() -> mDaemonStatusTextView.setText("Error al escanear: " + e));
            }
        }).start();
    }

    private void stopDaemon() {
        new Thread(() -> {
            try {
                DaemonController.stop();
                runOnUiThread(() -> mDaemonStatusTextView.setText("Daemon detenido"));
            } catch (Throwable e) {
                Log.e(TAG, "[stopDaemon] failed", e);
                runOnUiThread(() -> mDaemonStatusTextView.setText("Error al detener: " + e));
            }
        }).start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 12301) {
            if (data != null) {
                Uri uri = data.getData();
                Log.d(TAG, "[onActivityResult] uri: " + uri);
                mConfigPathTextView.setText("Rule file: " + uri);
                boolean result = RuleSettings.getInstance(this).load(uri);
                if (result) {
                    mConfigDataTextView.setText(RuleSettings.getInstance(this).getRuleData());
                    Intent intent = new Intent(Constants.ACTION_RULE_UPDATE);
                    sendBroadcast(intent);
                } else {
                    mConfigDataTextView.setText("The rule file has errors, cannot be loaded");
                }
            } else {
                Log.w(TAG, "[onActivityResult] uri is empty");
                mConfigPathTextView.setText("Rule file: WRONG PATH!");
                mConfigDataTextView.setText("");
            }
        }
    }
}