package com.virhuman.testsdk.ui;

import android.Manifest;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.virhuman.testsdk.R;
import com.virhuman.testsdk.service.FallDetectionService;
import com.virhuman.testsdk.utils.PermissionUtils;

public class FallDetectionActivity extends AppCompatActivity {

    private static final String TAG = "FallDetectionActivity";
    private static final int REQ_PERMISSIONS = 0x6001;

    private Switch switchFallDetection;
    private TextView tvStatus;
    private TextView tvAlertType;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_fall_detection);

        initViews();
        setupListeners();
        syncWithUserPreference();

        String alertType = getIntent().getStringExtra("alert_type");
        if (alertType != null) {
            handleAlert(alertType);
        }
    }

    private void syncWithUserPreference() {
        boolean userEnabled = FallDetectionService.isUserEnabled(this);
        boolean serviceRunning = isServiceRunning();
        if (userEnabled && !serviceRunning) {
            if (checkPermissions()) {
                FallDetectionService.startService(this);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    private void initViews() {
        switchFallDetection = findViewById(R.id.switch_fall_detection);
        tvStatus = findViewById(R.id.tv_detection_status);
        tvAlertType = findViewById(R.id.tv_alert_type);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_confirm_safe).setOnClickListener(v -> confirmSafe());
        findViewById(R.id.btn_need_help).setOnClickListener(v -> needHelp());
        findViewById(R.id.btn_test_fall).setOnClickListener(v -> testFallAlert());
    }

    private void setupListeners() {
        switchFallDetection.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                startFallDetection();
            } else {
                stopFallDetection();
            }
        });
    }

    private void startFallDetection() {
        if (!checkPermissions()) {
            switchFallDetection.setChecked(false);
            return;
        }

        FallDetectionService.startService(this);
        updateStatus();
        Toast.makeText(this, "跌倒检测已开启", Toast.LENGTH_SHORT).show();
    }

    private void stopFallDetection() {
        FallDetectionService.stopService(this);
        updateStatus();
        Toast.makeText(this, "跌倒检测已关闭", Toast.LENGTH_SHORT).show();
    }

    private void updateStatus() {
        boolean isRunning = isServiceRunning();
        switchFallDetection.setChecked(isRunning);
        tvStatus.setText(isRunning ? "正在监测" : "已关闭");
        tvStatus.setTextColor(isRunning ? getColor(R.color.profile_accent_green) : getColor(R.color.profile_text_subtle));
    }

    private boolean isServiceRunning() {
        ActivityManager manager = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        for (ActivityManager.RunningServiceInfo service : manager.getRunningServices(Integer.MAX_VALUE)) {
            if (FallDetectionService.class.getName().equals(service.service.getClassName())) {
                return true;
            }
        }
        return false;
    }

    private boolean checkPermissions() {
        boolean hasPermission = true;

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION)
                != PackageManager.PERMISSION_GRANTED) {
            hasPermission = false;
        }

        if (!hasPermission) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.ACTIVITY_RECOGNITION},
                    REQ_PERMISSIONS);
            return false;
        }

        return true;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMISSIONS) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startFallDetection();
            } else {
                Toast.makeText(this, "需要运动权限才能开启跌倒检测", Toast.LENGTH_LONG).show();
                switchFallDetection.setChecked(false);
            }
        }
    }

    private void handleAlert(String alertType) {
        tvAlertType.setVisibility(View.VISIBLE);

        switch (alertType) {
            case "high_risk":
                tvAlertType.setText("⚠️ 高危警报：检测到可能跌倒并长时间静止");
                tvAlertType.setTextColor(getColor(R.color.profile_accent_red));
                break;
            case "confirm_fall":
                tvAlertType.setText("⚠️ 跌倒提醒：检测到可能跌倒，请确认");
                tvAlertType.setTextColor(getColor(R.color.profile_accent_orange));
                break;
            default:
                tvAlertType.setVisibility(View.GONE);
                break;
        }
    }

    private void confirmSafe() {
        tvAlertType.setVisibility(View.GONE);
        
        Intent intent = new Intent(FallDetectionService.ACTION_USER_RESPONDED);
        sendBroadcast(intent);
        
        Toast.makeText(this, "已确认安全，预警已取消", Toast.LENGTH_SHORT).show();
    }

    private void needHelp() {
        Intent intent = new Intent(FallDetectionService.ACTION_USER_RESPONDED);
        sendBroadcast(intent);
        
        Intent dialIntent = new Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:120"));
        startActivity(dialIntent);
    }

    private void testFallAlert() {
        Toast.makeText(this, "正在模拟跌倒检测...10秒后将发送预警到小程序", Toast.LENGTH_LONG).show();
        
        handleAlert("confirm_fall");
        
        Intent intent = new Intent(this, FallDetectionService.class);
        intent.putExtra("test_fall", true);
        startService(intent);
    }
}
