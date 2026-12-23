package com.liquidglass.launcher.engine;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

import com.liquidglass.launcher.util.DisplayUtil;

/**
 * Smooth low-pass filtered gyroscope/rotation-vector parallax driver with
 * accelerometer fallback and automatic neutral-angle drift recentering.
 */
public class ParallaxSensorEngine implements SensorEventListener {
    public interface Listener {
        void onTiltChanged(float tiltX, float tiltY); // normalized roughly -1..+1
    }

    private final SensorManager sm;
    private final Sensor sensor;
    private final boolean isRotVector;
    private final Listener listener;

    private final float[] rotMat = new float[9];
    private final float[] orient = new float[3];
    private float basePitch = Float.NaN;
    private float baseRoll = Float.NaN;
    private float smoothX = 0f, smoothY = 0f;
    private float lastEmittedX = 0f, lastEmittedY = 0f;
    private boolean running = false;

    public ParallaxSensorEngine(Context ctx, Listener listener) {
        this.listener = listener;
        this.sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
        Sensor s = null;
        boolean rv = false;
        if (sm != null) {
            s = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
            if (s != null) {
                rv = true;
            } else {
                s = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
                if (s != null) rv = true;
                else s = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            }
        }
        this.sensor = s;
        this.isRotVector = rv;
    }

    public void start() {
        if (running || sm == null || sensor == null) return;
        running = true;
        basePitch = Float.NaN;
        baseRoll = Float.NaN;
        sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME);
    }

    public void stop() {
        if (!running || sm == null) return;
        running = false;
        sm.unregisterListener(this);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        float targetX = 0f, targetY = 0f;
        if (isRotVector) {
            SensorManager.getRotationMatrixFromVector(rotMat, event.values);
            SensorManager.getOrientation(rotMat, orient);
            float pitch = orient[1];
            float roll = orient[2];
            if (Float.isNaN(basePitch)) {
                basePitch = pitch;
                baseRoll = roll;
            }
            // Gently drift neutral resting pose so phone feels balanced at any viewing angle
            basePitch += (pitch - basePitch) * 0.004f;
            baseRoll += (roll - baseRoll) * 0.004f;

            targetX = DisplayUtil.clampf((roll - baseRoll) / 0.42f, -1f, 1f);
            targetY = DisplayUtil.clampf((pitch - basePitch) / 0.42f, -1f, 1f);
        } else {
            float ax = event.values[0];
            float ay = event.values[1];
            targetX = DisplayUtil.clampf(-ax / 5.5f, -1f, 1f);
            targetY = DisplayUtil.clampf((ay - 5.2f) / 5.5f, -1f, 1f);
        }

        smoothX += (targetX - smoothX) * 0.14f;
        smoothY += (targetY - smoothY) * 0.14f;

        if (Math.abs(smoothX - lastEmittedX) > 0.004f || Math.abs(smoothY - lastEmittedY) > 0.004f) {
            lastEmittedX = smoothX;
            lastEmittedY = smoothY;
            if (listener != null) listener.onTiltChanged(smoothX, smoothY);
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
