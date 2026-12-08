package com.virhuman.testsdk.utils;

import android.util.Log;

import java.util.ArrayList;
import java.util.List;

public class FallDetectionLogic {

    private static final String TAG = "FallDetectionLogic";

    public enum DetectionResult {
        ALERT_HIGH_RISK_COMA,
        ALERT_CONFIRM_FALL,
        RECORD_FALL_BUT_ACTIVE,
        VOICE_CHECK,
        ALERT_LIGHT_WARNING,
        ALERT_LONG_STATIC,
        RECORD_PHONE_DROP,
        LOW_POWER_MODE
    }

    public static class DetectionContext {
        public boolean impactDetected;
        public int stepsIn60Seconds;
        public boolean hasNormalVoiceActivity;
        public float phoneStillVariance;
        public long horizontalPostureDuration;
        public float carryConfidence;
        public boolean postureTransition;
        public boolean freeFallDetected;
        public boolean accelerationAbnormal;
        public long staticDuration;
        public boolean isSleepTime;
    }

    private static final float STILL_VARIANCE_THRESHOLD = 0.5f;
    private static final long HORIZONTAL_POSTURE_THRESHOLD = 30000;
    private static final int STEPS_AFTER_IMPACT_THRESHOLD = 3;
    private static final float CARRY_CONFIDENCE_THRESHOLD = 0.6f;
    private static final long STATIC_DURATION_THRESHOLD = 60000;

    public static DetectionResult analyze(DetectionContext context) {
        if (context == null) {
            return DetectionResult.LOW_POWER_MODE;
        }

        Log.d(TAG, "Analyzing: impact=" + context.impactDetected +
                ", steps=" + context.stepsIn60Seconds +
                ", voice=" + context.hasNormalVoiceActivity +
                ", variance=" + context.phoneStillVariance +
                ", postureDuration=" + context.horizontalPostureDuration +
                ", carryConfidence=" + context.carryConfidence +
                ", postureTransition=" + context.postureTransition +
                ", freeFall=" + context.freeFallDetected +
                ", accelerationAbnormal=" + context.accelerationAbnormal +
                ", staticDuration=" + context.staticDuration +
                ", isSleepTime=" + context.isSleepTime);

        if (context.impactDetected && context.stepsIn60Seconds < STEPS_AFTER_IMPACT_THRESHOLD && !context.hasNormalVoiceActivity) {
            if (context.phoneStillVariance < STILL_VARIANCE_THRESHOLD && context.horizontalPostureDuration > HORIZONTAL_POSTURE_THRESHOLD) {
                Log.i(TAG, "Result: ALERT_HIGH_RISK_COMA");
                return DetectionResult.ALERT_HIGH_RISK_COMA;
            } else {
                Log.i(TAG, "Result: ALERT_CONFIRM_FALL");
                return DetectionResult.ALERT_CONFIRM_FALL;
            }
        }

        if (context.impactDetected && context.stepsIn60Seconds >= STEPS_AFTER_IMPACT_THRESHOLD) {
            Log.i(TAG, "Result: RECORD_FALL_BUT_ACTIVE");
            return DetectionResult.RECORD_FALL_BUT_ACTIVE;
        }

        if (!context.impactDetected && context.postureTransition && context.horizontalPostureDuration > HORIZONTAL_POSTURE_THRESHOLD && context.carryConfidence > CARRY_CONFIDENCE_THRESHOLD) {
            Log.i(TAG, "Result: VOICE_CHECK");
            return DetectionResult.VOICE_CHECK;
        }

        if (!context.impactDetected && context.accelerationAbnormal && context.staticDuration > STATIC_DURATION_THRESHOLD && !context.isSleepTime) {
            Log.i(TAG, "Result: ALERT_LONG_STATIC");
            return DetectionResult.ALERT_LONG_STATIC;
        }

        if (context.freeFallDetected && !context.impactDetected) {
            Log.i(TAG, "Result: RECORD_PHONE_DROP");
            return DetectionResult.RECORD_PHONE_DROP;
        }

        Log.i(TAG, "Result: LOW_POWER_MODE");
        return DetectionResult.LOW_POWER_MODE;
    }

    public static float calculateAccelerationMagnitude(float x, float y, float z) {
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    public static boolean detectImpact(float[] accelerometerData, float threshold) {
        if (accelerometerData == null || accelerometerData.length < 3) {
            return false;
        }
        float magnitude = calculateAccelerationMagnitude(accelerometerData[0], accelerometerData[1], accelerometerData[2]);
        return magnitude > threshold;
    }

    public static boolean detectFreeFall(float[] accelerometerData) {
        if (accelerometerData == null || accelerometerData.length < 3) {
            return false;
        }
        float magnitude = calculateAccelerationMagnitude(accelerometerData[0], accelerometerData[1], accelerometerData[2]);
        return magnitude < 1.5f;
    }

    public static float calculateVariance(List<Float> values) {
        if (values == null || values.isEmpty()) {
            return 0f;
        }
        float mean = 0;
        for (float v : values) {
            mean += v;
        }
        mean /= values.size();

        float variance = 0;
        for (float v : values) {
            variance += (v - mean) * (v - mean);
        }
        return variance / values.size();
    }

    public static boolean isHorizontalPosture(float[] orientationData) {
        if (orientationData == null || orientationData.length < 3) {
            return false;
        }
        float pitch = Math.abs(orientationData[1]);
        return pitch > 60f;
    }

    public static float calculateCarryConfidence(float[] accelerometerData, float[] orientationData, long timeWindow) {
        float confidence = 0.5f;

        if (accelerometerData != null && accelerometerData.length >= 3) {
            float mag = calculateAccelerationMagnitude(accelerometerData[0], accelerometerData[1], accelerometerData[2]);
            if (mag > 8f && mag < 12f) {
                confidence += 0.2f;
            }
        }

        if (orientationData != null && orientationData.length >= 3) {
            float roll = Math.abs(orientationData[2]);
            float pitch = Math.abs(orientationData[1]);
            if (roll < 45f && pitch < 60f) {
                confidence += 0.2f;
            }
        }

        if (timeWindow > 30000) {
            confidence += 0.1f;
        }

        return Math.min(confidence, 1.0f);
    }

    public static boolean isSleepTime() {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        int hour = cal.get(java.util.Calendar.HOUR_OF_DAY);
        return hour >= 22 || hour < 6;
    }
}
