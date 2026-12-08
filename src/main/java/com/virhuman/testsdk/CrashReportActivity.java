package com.virhuman.testsdk;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class CrashReportActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        android.widget.LinearLayout layout = new android.widget.LinearLayout(this);
        layout.setOrientation(android.widget.LinearLayout.VERTICAL);
        layout.setPadding(32, 32, 32, 32);
        layout.setBackgroundColor(0xFFF5F5F5);

        TextView titleView = new TextView(this);
        titleView.setText("⚠️ 应用程序发生异常");
        titleView.setTextSize(20);
        titleView.setTextColor(0xFFD32F2F);
        titleView.setGravity(android.view.Gravity.CENTER);
        layout.addView(titleView);

        TextView messageView = new TextView(this);
        messageView.setText("很抱歉，应用程序发生了未预期的错误。\n以下是详细的错误信息：");
        messageView.setTextSize(14);
        messageView.setTextColor(0xFF666666);
        messageView.setPadding(0, 16, 0, 16);
        layout.addView(messageView);

        ScrollView scrollView = new ScrollView(this);
        TextView crashInfoView = new TextView(this);
        String crashInfo = getIntent().getStringExtra("crash_info");
        if (crashInfo == null) {
            crashInfo = "无法获取崩溃信息";
        }
        crashInfoView.setText(crashInfo);
        crashInfoView.setTextSize(12);
        crashInfoView.setTextColor(0xFF333333);
        crashInfoView.setTypeface(android.graphics.Typeface.MONOSPACE);
        crashInfoView.setPadding(16, 16, 16, 16);
        crashInfoView.setBackgroundColor(0xFFFFFFFF);
        scrollView.addView(crashInfoView);
        android.widget.LinearLayout.LayoutParams scrollParams = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1.0f
        );
        scrollView.setLayoutParams(scrollParams);
        layout.addView(scrollView);

        Button restartButton = new Button(this);
        restartButton.setText("重新启动应用");
        restartButton.setOnClickListener(v -> {
            android.content.Intent intent = getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (intent != null) {
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(intent);
            }
            finish();
            android.os.Process.killProcess(android.os.Process.myPid());
        });
        layout.addView(restartButton);

        Button exitButton = new Button(this);
        exitButton.setText("退出应用");
        exitButton.setOnClickListener(v -> {
            finish();
            android.os.Process.killProcess(android.os.Process.myPid());
        });
        layout.addView(exitButton);

        setContentView(layout);

        Toast.makeText(this, "应用发生异常，请查看详细信息", Toast.LENGTH_LONG).show();
    }

    @Override
    public void onBackPressed() {
        android.os.Process.killProcess(android.os.Process.myPid());
    }
}
