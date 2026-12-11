package com.vindroid.skipads;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity implements View.OnClickListener {
    private final String TAG = "SkipAds.MainActivity";

    TextView mConfigPathTextView;
    TextView mConfigDataTextView;
    Button mPermissionBtn;
    Button mConfigBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        mConfigPathTextView = findViewById(R.id.text_config_path);
        mConfigDataTextView = findViewById(R.id.text_config_data);
        mPermissionBtn = findViewById(R.id.btn_permission);
        mConfigBtn = findViewById(R.id.btn_config);

        mPermissionBtn.setOnClickListener(this);
        androidx.appcompat.widget.SwitchCompat exp = findViewById(R.id.switch_experimental);
        exp.setChecked(Experimental.on(this));
        exp.setOnCheckedChangeListener((b, on) -> {
            Experimental.set(this, on);
            toast(on ? "Experimental activado (reinicie el filtro DNS para aplicarlo)" : "Experimental desactivado");
        });
        findViewById(R.id.btn_inspector).setOnClickListener(v -> {
            if (!Experimental.on(this)) {
                toast("Active primero Experimental");
                return;
            }
            sendBroadcast(new Intent(Experimental.ACTION_INSPECT).setPackage(getPackageName()));
        });
        findViewById(R.id.btn_timing_reset).setOnClickListener(v -> {
            getSharedPreferences("timing", MODE_PRIVATE).edit().clear().apply();
            sendBroadcast(new Intent(Constants.ACTION_TIMING_RESET).setPackage(getPackageName()));
            showTiming();
        });
        findViewById(R.id.btn_dns_list).setOnClickListener(v -> {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("*/*");
            startActivityForResult(pick, 12303);
        });
        final android.widget.EditText urlEdit = findViewById(R.id.edit_dns_url);
        final android.content.SharedPreferences prefs = getSharedPreferences("dns", MODE_PRIVATE);
        urlEdit.setText(prefs.getString("url", ""));
        findViewById(R.id.btn_dns_url).setOnClickListener(v -> {
            final String address = urlEdit.getText().toString().trim();
            toast("Descargando...");
            new Thread(() -> {
                String msg;
                try {
                    DnsList.importFromUrl(getApplicationContext(), address);
                    prefs.edit().putString("url", address).apply();
                    msg = null;
                } catch (Exception e) {
                    msg = "Error: " + e.getMessage();
                }
                final String result = msg;
                runOnUiThread(() -> {
                    if (result != null) {
                        toast(result);
                    } else {
                        showImport();
                    }
                });
            }).start();
        });
        findViewById(R.id.btn_dns).setOnClickListener(v -> {
            if (DnsFilterService.sRunning) {
                startService(new Intent(this, DnsFilterService.class)
                        .setAction(DnsFilterService.ACTION_STOP));
                toast("Filtro DNS desactivado");
                return;
            }
            Intent prepare = android.net.VpnService.prepare(this);
            if (prepare != null) {
                startActivityForResult(prepare, 12302);
            } else {
                startDns();
            }
        });
        findViewById(R.id.btn_shizuku).setOnClickListener(v -> new Thread(() -> {
            String result = ShizukuHelper.enable(getApplicationContext());
            runOnUiThread(() -> android.widget.Toast.makeText(
                    this, result, android.widget.Toast.LENGTH_LONG).show());
        }).start());
        mConfigBtn.setOnClickListener(this);

        mConfigDataTextView.setText(RuleSettings.getInstance(this).getRuleData());
    }

    @Override
    protected void onResume() {
        super.onResume();
        showTiming();
    }

    private void showTiming() {
        ((TextView) findViewById(R.id.text_timing)).setText(new TimingModel(this).summary());
    }

    private void toast(String text) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show();
    }

    /** Resumen de la lista importada y aviso al servicio para recargar reglas. */
    private void showImport() {
        final com.vindroid.skipads.filter.FilterList list = DnsList.current(this);
        sendBroadcast(new Intent(Constants.ACTION_RULE_UPDATE).setPackage(getPackageName()));
        androidx.appcompat.app.AlertDialog.Builder b = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Lista cargada")
                .setMessage(list.stats().summary())
                .setPositiveButton("Aceptar", null);
        if (!list.rejected().isEmpty()) {
            b.setNeutralButton("Ver rechazadas", (d, w) -> {
                StringBuilder sb = new StringBuilder();
                for (String[] r : list.rejected()) {
                    sb.append(r[0]).append("\n  — ").append(r[1]).append("\n\n");
                }
                android.widget.TextView tv = new android.widget.TextView(this);
                tv.setText(sb);
                tv.setTextIsSelectable(true);
                int pad = (int) (16 * getResources().getDisplayMetrics().density);
                tv.setPadding(pad, pad, pad, pad);
                android.widget.ScrollView sv = new android.widget.ScrollView(this);
                sv.addView(tv);
                new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("Rechazadas (máx. 200)")
                        .setView(sv)
                        .setPositiveButton("Cerrar", null)
                        .show();
            });
        }
        b.show();
    }

    private void startDns() {
        startService(new Intent(this, DnsFilterService.class));
        toast("Filtro DNS activado");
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
        } else if (R.id.btn_config == v.getId()) {
            intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            startActivityForResult(intent, 12301);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 12302) {
            if (resultCode == RESULT_OK) {
                startDns();
            }
            return;
        }
        if (requestCode == 12303) {
            if (data != null && data.getData() != null) {
                final Uri picked = data.getData();
                toast("Cargando lista...");
                new Thread(() -> {
                    String err = null;
                    try {
                        DnsList.importFrom(getApplicationContext(), picked);
                    } catch (Exception e) {
                        err = "Error: " + e.getMessage();
                    }
                    final String result = err;
                    runOnUiThread(() -> {
                        if (result != null) {
                            toast(result);
                        } else {
                            showImport();
                        }
                    });
                }).start();
            }
            return;
        }
        if (requestCode == 12301) {
            if (data != null) {
                Uri uri = data.getData();
                Log.d(TAG, "[onActivityResult] uri: " + uri);
                mConfigPathTextView.setText("Rule file: " + uri);
                boolean result = RuleSettings.getInstance(this).load(uri);
                if (result) {
                    mConfigDataTextView.setText(RuleSettings.getInstance(this).getRuleData());
                    Intent intent = new Intent(Constants.ACTION_RULE_UPDATE);
                    intent.setPackage(getPackageName());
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