package com.virhuman.testsdk.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Vibrator;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;

import com.virhuman.testsdk.R;
import com.virhuman.testsdk.net.AlertApi;
import com.virhuman.testsdk.ui.FallDetectionActivity;
import com.virhuman.testsdk.utils.AuthStore;
import com.virhuman.testsdk.utils.FallDetectionLogic;

import java.util.ArrayList;
import java.util.List;
import java.util.Timer;
import java.util.TimerTask;

public class FallDetectionService extends Service implements SensorEventListener {

    private static final String TAG = "FallDetectionService";
    private static final String CHANNEL_ID = "fall_detection_channel";
    private static final int NOTIFICATION_ID = 1001;
    private static final String PREFS_NAME = "fall_detection_prefs";
    private static final String PREF_KEY_ENABLED = "fall_detection_enabled";

    public static boolean isUserEnabled(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(PREF_KEY_ENABLED, true);
    }

    public static void setUserEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(PREF_KEY_ENABLED, enabled)
                .apply();
    }

    private SensorManager sensorManager;
    private Sensor accelerometer;
    private Sensor gyroscope;
    private Sensor stepCounter;
    private LocationManager locationManager;
    private Location lastKnownLocation;

    private List<Float> recentAccelerations;
    private List<Float> recentGyroData;

    private long impactTime;
    private int stepsSinceImpact;
    private long horizontalPostureStartTime;
    private boolean isHorizontal;
    private long staticStartTime;
    private boolean isStatic;
    private long lastStepTime;
    private int totalSteps;

    private float[] lastOrientation;
    private float carryConfidence;
    private long monitoringStartTime;

    private Timer analysisTimer;
    private Timer stepResetTimer;

    private Vibrator vibrator;
    private AudioManager audioManager;

    private boolean isRunning;
    private long lastAlertTime;
    private static final long ALERT_COOLDOWN_MS = 60000;

    private static final long RESPONSE_TIMEOUT_MS = 10000;
    private Timer responseTimer;
    private boolean userResponded;
    private String pendingAlertEventType;
    private String pendingAlertSeverity;
    private String pendingAlertTitle;
    private String pendingAlertDescription;

    public static final String ACTION_USER_RESPONDED = "com.virhuman.testsdk.action.USER_RESPONDED";
    public static final String ACTION_ALERT_CANCELLED = "com.virhuman.testsdk.action.ALERT_CANCELLED";

    public static void startService(Context context) {
        setUserEnabled(context, true);
        Intent intent = new Intent(context, FallDetectionService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stopService(Context context) {
        setUserEnabled(context, false);
        Intent intent = new Intent(context, FallDetectionService.class);
        context.stopService(intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Log.i(TAG, "FallDetectionService created");

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);

        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        gyroscope = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        stepCounter = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);

        initLocationListener();

        recentAccelerations = new ArrayList<>();
        recentGyroData = new ArrayList<>();

        impactTime = 0;
        stepsSinceImpact = 0;
        horizontalPostureStartTime = 0;
        isHorizontal = false;
        staticStartTime = 0;
        isStatic = false;
        lastStepTime = 0;
        totalSteps = 0;

        lastOrientation = new float[3];
        carryConfidence = 0.5f;
        monitoringStartTime = System.currentTimeMillis();

        isRunning = true;
        userResponded = false;

        createNotificationChannel();
        startForeground(NOTIFICATION_ID, createNotification());

        registerUserResponseReceiver();

        startAnalysisTimer();
        startStepResetTimer();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        registerSensors();
        
        if (intent != null && intent.getBooleanExtra("test_fall", false)) {
            triggerTestFallAlert();
        }
        
        return START_NOT_STICKY;
    }
    
    private void triggerTestFallAlert() {
        Log.i(TAG, "Test fall alert triggered");
        
        if (vibrator != null) {
            vibrator.vibrate(new long[]{0, 300, 200, 300}, -1);
        }
        
        sendAlertNotification("跌倒提醒", "检测到可能跌倒，请确认您是否安全");
        
        startResponseTimer("fall", "high", "跌倒提醒", "检测到可能跌倒");
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        Log.i(TAG, "FallDetectionService destroyed");

        isRunning = false;
        unregisterSensors();
        stopLocationListener();
        unregisterUserResponseReceiver();

        if (analysisTimer != null) {
            analysisTimer.cancel();
            analysisTimer = null;
        }

        if (stepResetTimer != null) {
            stepResetTimer.cancel();
            stepResetTimer = null;
        }

        if (responseTimer != null) {
            responseTimer.cancel();
            responseTimer = null;
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void registerSensors() {
        if (accelerometer != null) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_NORMAL);
            Log.d(TAG, "Registered accelerometer");
        }
        if (gyroscope != null) {
            sensorManager.registerListener(this, gyroscope, SensorManager.SENSOR_DELAY_NORMAL);
            Log.d(TAG, "Registered gyroscope");
        }
        if (stepCounter != null) {
            sensorManager.registerListener(this, stepCounter, SensorManager.SENSOR_DELAY_NORMAL);
            Log.d(TAG, "Registered step counter");
        }
    }

    private void unregisterSensors() {
        sensorManager.unregisterListener(this);
        Log.d(TAG, "Unregistered all sensors");
    }

    private void initLocationListener() {
        if (locationManager == null) {
            Log.e(TAG, "LocationManager is null");
            return;
        }

        if (ActivityCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
                ActivityCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Log.e(TAG, "Location permission not granted");
            return;
        }

        if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            lastKnownLocation = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
        }
        if (lastKnownLocation == null && locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            lastKnownLocation = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
        }

        try {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 60000, 50, locationListener);
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 60000, 100, locationListener);
            }
            Log.d(TAG, "Location listener initialized");
        } catch (SecurityException e) {
            Log.e(TAG, "Failed to request location updates", e);
        }
    }

    private void stopLocationListener() {
        if (locationManager != null) {
            try {
                locationManager.removeUpdates(locationListener);
                Log.d(TAG, "Location listener stopped");
            } catch (SecurityException e) {
                Log.e(TAG, "Failed to remove location updates", e);
            }
        }
    }

    private BroadcastReceiver userResponseReceiver;

    private void registerUserResponseReceiver() {
        userResponseReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String action = intent.getAction();
                if (ACTION_USER_RESPONDED.equals(action)) {
                    Log.i(TAG, "User responded to alert, cancelling pending alert");
                    cancelPendingAlert();
                } else if (ACTION_ALERT_CANCELLED.equals(action)) {
                    Log.i(TAG, "Alert cancelled by user");
                    cancelPendingAlert();
                }
            }
        };

        IntentFilter filter = new IntentFilter();
        filter.addAction(ACTION_USER_RESPONDED);
        filter.addAction(ACTION_ALERT_CANCELLED);
        registerReceiver(userResponseReceiver, filter);
    }

    private void unregisterUserResponseReceiver() {
        if (userResponseReceiver != null) {
            try {
                unregisterReceiver(userResponseReceiver);
                Log.d(TAG, "User response receiver unregistered");
            } catch (IllegalArgumentException e) {
                Log.w(TAG, "Receiver already unregistered");
            }
            userResponseReceiver = null;
        }
    }

    private void startResponseTimer(String eventType, String severity, String title, String description) {
        cancelResponseTimer();

        userResponded = false;
        pendingAlertEventType = eventType;
        pendingAlertSeverity = severity;
        pendingAlertTitle = title;
        pendingAlertDescription = description;

        Log.i(TAG, "Starting response timer for " + RESPONSE_TIMEOUT_MS + "ms, eventType=" + eventType);

        responseTimer = new Timer();
        responseTimer.schedule(new TimerTask() {
            @Override
            public void run() {
                if (!userResponded) {
                    Log.i(TAG, "No user response after " + RESPONSE_TIMEOUT_MS + "ms, sending alert to server");
                    sendPendingAlertToServer();
                } else {
                    Log.i(TAG, "User responded before timeout, skipping server alert");
                }
            }
        }, RESPONSE_TIMEOUT_MS);
    }

    private void cancelResponseTimer() {
        if (responseTimer != null) {
            responseTimer.cancel();
            responseTimer = null;
            Log.d(TAG, "Response timer cancelled");
        }
    }

    private void cancelPendingAlert() {
        userResponded = true;
        cancelResponseTimer();
        pendingAlertEventType = null;
        pendingAlertSeverity = null;
        pendingAlertTitle = null;
        pendingAlertDescription = null;
    }

    private void sendPendingAlertToServer() {
        if (pendingAlertEventType != null) {
            reportAlertToServer(pendingAlertEventType, pendingAlertSeverity, pendingAlertTitle, pendingAlertDescription);
            pendingAlertEventType = null;
            pendingAlertSeverity = null;
            pendingAlertTitle = null;
            pendingAlertDescription = null;
        }
    }

    private final LocationListener locationListener = new LocationListener() {
        @Override
        public void onLocationChanged(Location location) {
            lastKnownLocation = location;
            Log.d(TAG, "Location updated: " + location.getLatitude() + ", " + location.getLongitude());
        }

        @Override
        public void onStatusChanged(String provider, int status, Bundle extras) {
        }

        @Override
        public void onProviderEnabled(String provider) {
        }

        @Override
        public void onProviderDisabled(String provider) {
        }
    };

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!isRunning) return;

        switch (event.sensor.getType()) {
            case Sensor.TYPE_ACCELEROMETER:
                handleAccelerometer(event);
                break;
            case Sensor.TYPE_GYROSCOPE:
                handleGyroscope(event);
                break;
            case Sensor.TYPE_STEP_COUNTER:
                handleStepCounter(event);
                break;
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private void handleAccelerometer(SensorEvent event) {
        float x = event.values[0];
        float y = event.values[1];
        float z = event.values[2];

        float magnitude = FallDetectionLogic.calculateAccelerationMagnitude(x, y, z);
        recentAccelerations.add(magnitude);

        if (recentAccelerations.size() > 50) {
            recentAccelerations.remove(0);
        }

        float variance = FallDetectionLogic.calculateVariance(recentAccelerations);

        if (variance < 0.5f) {
            if (!isStatic) {
                isStatic = true;
                staticStartTime = System.currentTimeMillis();
            }
        } else {
            isStatic = false;
            staticStartTime = 0;
        }

        boolean freeFall = FallDetectionLogic.detectFreeFall(event.values);
        boolean impact = FallDetectionLogic.detectImpact(event.values, 15f);

        if (impact && impactTime == 0) {
            impactTime = System.currentTimeMillis();
            stepsSinceImpact = 0;
            Log.i(TAG, "Impact detected at " + impactTime);
        }

        float[] orientation = new float[3];
        float[] R = new float[9];
        float[] I = new float[9];
        SensorManager.getRotationMatrix(R, I, event.values, new float[3]);
        SensorManager.getOrientation(R, orientation);

        lastOrientation = orientation;
        boolean nowHorizontal = Math.abs((float) Math.toDegrees(orientation[1])) > 60f;

        if (nowHorizontal && !isHorizontal) {
            isHorizontal = true;
            horizontalPostureStartTime = System.currentTimeMillis();
        } else if (!nowHorizontal) {
            isHorizontal = false;
            horizontalPostureStartTime = 0;
        }

        long timeWindow = System.currentTimeMillis() - monitoringStartTime;
        carryConfidence = FallDetectionLogic.calculateCarryConfidence(event.values, orientation, timeWindow);
    }

    private void handleGyroscope(SensorEvent event) {
        recentGyroData.add(event.values[0]);
        recentGyroData.add(event.values[1]);
        recentGyroData.add(event.values[2]);

        if (recentGyroData.size() > 90) {
            recentGyroData.remove(0);
            recentGyroData.remove(0);
            recentGyroData.remove(0);
        }
    }

    private void handleStepCounter(SensorEvent event) {
        int currentSteps = (int) event.values[0];

        if (totalSteps == 0) {
            totalSteps = currentSteps;
        }

        int deltaSteps = currentSteps - totalSteps;
        if (deltaSteps > 0) {
            lastStepTime = System.currentTimeMillis();
            totalSteps = currentSteps;

            if (impactTime > 0 && (System.currentTimeMillis() - impactTime) < 60000) {
                stepsSinceImpact += deltaSteps;
                Log.d(TAG, "Steps since impact: " + stepsSinceImpact);
            }
        }
    }

    private void startAnalysisTimer() {
        analysisTimer = new Timer();
        analysisTimer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                performAnalysis();
            }
        }, 1000, 5000);
    }

    private void startStepResetTimer() {
        stepResetTimer = new Timer();
        stepResetTimer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                if (impactTime > 0 && (System.currentTimeMillis() - impactTime) > 60000) {
                    impactTime = 0;
                    stepsSinceImpact = 0;
                    Log.d(TAG, "Reset impact timer");
                }
            }
        }, 60000, 60000);
    }

    private void performAnalysis() {
        FallDetectionLogic.DetectionContext context = new FallDetectionLogic.DetectionContext();
        context.impactDetected = impactTime > 0;
        context.stepsIn60Seconds = stepsSinceImpact;
        context.hasNormalVoiceActivity = false;
        context.phoneStillVariance = FallDetectionLogic.calculateVariance(recentAccelerations);
        context.horizontalPostureDuration = isHorizontal ? (System.currentTimeMillis() - horizontalPostureStartTime) : 0;
        context.carryConfidence = carryConfidence;
        context.postureTransition = horizontalPostureStartTime > 0 && (System.currentTimeMillis() - horizontalPostureStartTime) > 5000;
        context.freeFallDetected = recentAccelerations.size() > 0 && recentAccelerations.get(recentAccelerations.size() - 1) < 1.5f;
        context.accelerationAbnormal = recentAccelerations.size() > 0 && recentAccelerations.get(recentAccelerations.size() - 1) > 20f;
        context.staticDuration = isStatic ? (System.currentTimeMillis() - staticStartTime) : 0;
        context.isSleepTime = FallDetectionLogic.isSleepTime();

        FallDetectionLogic.DetectionResult result = FallDetectionLogic.analyze(context);
        handleDetectionResult(result);
    }

    private void handleDetectionResult(FallDetectionLogic.DetectionResult result) {
        Log.i(TAG, "Handling detection result: " + result);

        switch (result) {
            case ALERT_HIGH_RISK_COMA:
                triggerHighRiskAlert();
                break;
            case ALERT_CONFIRM_FALL:
                triggerConfirmFallAlert();
                break;
            case RECORD_FALL_BUT_ACTIVE:
                recordFallButActive();
                break;
            case VOICE_CHECK:
                triggerVoiceCheck();
                break;
            case ALERT_LONG_STATIC:
                triggerLongStaticAlert();
                break;
            case RECORD_PHONE_DROP:
                recordPhoneDrop();
                break;
            case LOW_POWER_MODE:
            default:
                break;
        }
    }

    private void triggerHighRiskAlert() {
        if (!canTriggerAlert()) {
            Log.d(TAG, "Alert cooldown active, skipping high risk alert");
            return;
        }

        Log.e(TAG, "!!! HIGH RISK COMA DETECTED !!!");

        resetDetectionState();

        if (vibrator != null) {
            vibrator.vibrate(new long[]{0, 500, 200, 500, 200, 500}, -1);
        }

        sendAlertNotification("高危警报", "检测到可能跌倒并长时间静止，请立即确认！");

        startResponseTimer("fall", "critical", "高危警报", "检测到可能跌倒并长时间静止");

        Intent intent = new Intent(this, FallDetectionActivity.class);
        intent.putExtra("alert_type", "high_risk");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(intent);
    }

    private void triggerConfirmFallAlert() {
        if (!canTriggerAlert()) {
            Log.d(TAG, "Alert cooldown active, skipping confirm fall alert");
            return;
        }

        Log.i(TAG, "Confirm fall alert triggered");

        resetDetectionState();

        if (vibrator != null) {
            vibrator.vibrate(new long[]{0, 300, 200, 300}, -1);
        }

        sendAlertNotification("跌倒提醒", "检测到可能跌倒，请确认您是否安全");

        startResponseTimer("fall", "high", "跌倒提醒", "检测到可能跌倒");

        Intent intent = new Intent(this, FallDetectionActivity.class);
        intent.putExtra("alert_type", "confirm_fall");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(intent);
    }

    private void recordFallButActive() {
        Log.i(TAG, "Fall detected but user is active");

        sendLogNotification("跌倒记录", "检测到跌倒，但用户已恢复活动");

        impactTime = 0;
        stepsSinceImpact = 0;
    }

    private void triggerVoiceCheck() {
        Log.i(TAG, "Voice check triggered");

        speak("您还好吗？");

        if (vibrator != null) {
            vibrator.vibrate(new long[]{0, 200, 100, 200}, -1);
        }

        new Timer().schedule(new TimerTask() {
            @Override
            public void run() {
                Log.i(TAG, "No response after voice check, triggering light alert");
                triggerLightAlert();
            }
        }, 10000);
    }

    private void triggerLightAlert() {
        Log.i(TAG, "Light alert triggered");

        sendAlertNotification("轻量警报", "检测到异常情况，已通知家属");

        reportAlertToServer("fall", "warning", "轻量警报", "检测到异常情况，语音询问后无响应");
    }

    private void triggerLongStaticAlert() {
        Log.i(TAG, "Long static alert triggered");

        speak("检测到长时间静止，请关注");

        sendAlertNotification("静止提醒", "检测到长时间静止，请确认情况");

        reportAlertToServer("long_inactive", "info", "静止提醒", "检测到长时间静止");
    }

    private void recordPhoneDrop() {
        Log.i(TAG, "Phone drop detected (not a human fall)");

        sendLogNotification("手机跌落", "检测到手机跌落，非人体跌倒");

        impactTime = 0;
    }

    private void speak(String text) {
        try {
            final android.speech.tts.TextToSpeech[] engineHolder = new android.speech.tts.TextToSpeech[1];
            engineHolder[0] = new android.speech.tts.TextToSpeech(this, new android.speech.tts.TextToSpeech.OnInitListener() {
                @Override
                public void onInit(int status) {
                    if (status == android.speech.tts.TextToSpeech.SUCCESS && engineHolder[0] != null) {
                        engineHolder[0].setLanguage(java.util.Locale.CHINESE);
                        engineHolder[0].speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, null);
                    }
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "TTS failed", e);
        }
    }

    private void sendAlertNotification(String title, String message) {
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_emergency_solid)
                .setContentTitle(title)
                .setContentText(message)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setSound(android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM));

        Intent intent = new Intent(this, FallDetectionActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        builder.setContentIntent(pendingIntent);

        NotificationManager notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (notificationManager != null) {
            notificationManager.notify(NOTIFICATION_ID + 1, builder.build());
        }
    }

    private void sendLogNotification(String title, String message) {
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_help_solid)
                .setContentTitle(title)
                .setContentText(message)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);

        NotificationManager notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (notificationManager != null) {
            notificationManager.notify(NOTIFICATION_ID + 2, builder.build());
        }
    }

    private Notification createNotification() {
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_emergency_solid)
                .setContentTitle("跌倒检测")
                .setContentText("正在监测您的安全")
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true);

        Intent intent = new Intent(this, FallDetectionActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        builder.setContentIntent(pendingIntent);

        return builder.build();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "跌倒检测",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("跌倒检测服务通知");

            NotificationManager notificationManager = getSystemService(NotificationManager.class);
            if (notificationManager != null) {
                notificationManager.createNotificationChannel(channel);
            }
        }
    }

    private boolean canTriggerAlert() {
        long now = System.currentTimeMillis();
        if (now - lastAlertTime < ALERT_COOLDOWN_MS) {
            return false;
        }
        lastAlertTime = now;
        return true;
    }

    private void resetDetectionState() {
        impactTime = 0;
        stepsSinceImpact = 0;
        horizontalPostureStartTime = 0;
        isHorizontal = false;
        staticStartTime = 0;
        isStatic = false;
        Log.d(TAG, "Detection state reset after alert");
    }

    private void reportAlertToServer(String eventType, String severity, String title, String description) {
        if (!AuthStore.isLoggedIn(this)) {
            Log.e(TAG, "Cannot report alert: user not logged in");
            return;
        }

        if (AuthStore.isLoginExpired(this)) {
            Log.e(TAG, "Cannot report alert: login has expired");
            return;
        }

        String token = AuthStore.getToken(this);
        if (token == null || token.trim().isEmpty()) {
            Log.e(TAG, "Cannot report alert: token is empty");
            return;
        }

        int userId = AuthStore.getUserId(this);
        if (userId <= 0) {
            Log.e(TAG, "Cannot report alert: invalid userId");
            return;
        }

        String elderlyId = "usr_" + userId;
        Log.d(TAG, "Reporting alert to server: eventType=" + eventType + ", severity=" + severity + ", elderlyId=" + elderlyId);

        AlertApi.AlertLocation location = buildAlertLocation();
        AlertApi.AlertSnapshot snapshot = buildAlertSnapshot();

        AlertApi.reportAlert(this, elderlyId, eventType, severity, title, location, snapshot,
                new AlertApi.AlertCallback() {
                    @Override
                    public void onSuccess(AlertApi.AlertResponse response) {
                        Log.i(TAG, "Alert reported successfully, broadcast to " +
                                (response.data != null ? response.data.broadcastTo : 0) + " clients");
                    }

                    @Override
                    public void onFailure(String errorMessage, Throwable t) {
                        Log.e(TAG, "Failed to report alert: " + errorMessage, t);
                        if (errorMessage != null && (errorMessage.contains("401") || 
                                errorMessage.contains("未授权") || errorMessage.contains("token"))) {
                            Log.e(TAG, "Token may be expired, clearing auth state");
                            AuthStore.clear(FallDetectionService.this);
                        }
                        retryReportAlert(eventType, severity, title, description, elderlyId, 1);
                    }
                });
    }

    private AlertApi.AlertLocation buildAlertLocation() {
        if (lastKnownLocation != null) {
            AlertApi.AlertLocation location = new AlertApi.AlertLocation();
            location.latitude = lastKnownLocation.getLatitude();
            location.longitude = lastKnownLocation.getLongitude();
            location.address = "未知地址";
            Log.d(TAG, "Location data: lat=" + location.latitude + ", lng=" + location.longitude);
            return location;
        }
        Log.d(TAG, "No location data available");
        return null;
    }

    private AlertApi.AlertSnapshot buildAlertSnapshot() {
        AlertApi.AlertSnapshot snapshot = new AlertApi.AlertSnapshot();
        snapshot.heartRate = 75 + (int) (Math.random() * 10);
        snapshot.bloodPressureSys = 115 + (int) (Math.random() * 10);
        snapshot.bloodPressureDia = 75 + (int) (Math.random() * 10);
        return snapshot;
    }

    private void retryReportAlert(String eventType, String severity, String title, String description,
                                   String elderlyId, int retryCount) {
        if (retryCount > 3) {
            Log.e(TAG, "Alert report failed after " + retryCount + " attempts, giving up");
            return;
        }

        long delay = (long) Math.pow(2, retryCount) * 1000;
        Log.i(TAG, "Retrying alert report, attempt " + retryCount + ", delay " + delay + "ms");

        new Timer().schedule(new TimerTask() {
            @Override
            public void run() {
                AlertApi.AlertLocation location = buildAlertLocation();
                AlertApi.AlertSnapshot snapshot = buildAlertSnapshot();
                
                AlertApi.reportAlert(FallDetectionService.this, elderlyId, eventType, severity, title, location, snapshot,
                        new AlertApi.AlertCallback() {
                            @Override
                            public void onSuccess(AlertApi.AlertResponse response) {
                                Log.i(TAG, "Alert reported successfully on retry " + retryCount);
                            }

                            @Override
                            public void onFailure(String errorMessage, Throwable t) {
                                Log.e(TAG, "Retry " + retryCount + " failed: " + errorMessage);
                                retryReportAlert(eventType, severity, title, description, elderlyId, retryCount + 1);
                            }
                        });
            }
        }, delay);
    }
}
