package com.vindroid.skipads;

import android.content.Context;
import android.content.SharedPreferences;

class TimingModel {
    private static final int MIN_SAMPLES = 3;
    private final SharedPreferences mSp;
    private float mGone;
    private float mSettle;
    private int mGoneN;
    private int mSettleN;
    private int mGesture;

    TimingModel(Context context) {
        mSp = context.getSharedPreferences("timing", Context.MODE_PRIVATE);
        load();
    }

    private void load() {
        mGone = mSp.getFloat("gone", 0);
        mSettle = mSp.getFloat("settle", 0);
        mGoneN = mSp.getInt("goneN", 0);
        mSettleN = mSp.getInt("settleN", 0);
        mGesture = mSp.getInt("gesture", Constants.SYNC_MS);
    }

    private void save() {
        mSp.edit().putFloat("gone", mGone).putFloat("settle", mSettle)
                .putInt("goneN", mGoneN).putInt("settleN", mSettleN)
                .putInt("gesture", mGesture).apply();
    }

    synchronized void addGone(long ms) {
        if (ms <= 0 || ms > 3000) {
            return;
        }
        mGone = mGoneN == 0 ? ms : mGone * 0.8f + ms * 0.2f;
        mGoneN++;
        save();
    }

    synchronized void addSettle(long ms) {
        if (ms <= 0 || ms > 3000) {
            return;
        }
        mSettle = mSettleN == 0 ? ms : mSettle * 0.8f + ms * 0.2f;
        mSettleN++;
        save();
    }

    synchronized void failure() {
        mGesture = Math.min(120, mGesture + 15);
        save();
    }

    synchronized int gestureMs() {
        return mGesture;
    }

    synchronized int lock(int fallback) {
        if (mSettleN >= MIN_SAMPLES) {
            return clamp((int) (mSettle * 1.2f) + 60, 300, 1500);
        }
        if (mGoneN >= MIN_SAMPLES) {
            return clamp((int) (mGone * 1.5f) + 100, 300, 1500);
        }
        return fallback;
    }

    synchronized int retry(int fallback) {
        return mGoneN >= MIN_SAMPLES ? clamp((int) (mGone * 3), 900, 3000) : fallback;
    }

    synchronized int hold(int fallback) {
        return mSettleN >= MIN_SAMPLES ? clamp((int) mSettle, 100, 500) : fallback;
    }

    synchronized void reset() {
        mSp.edit().clear().apply();
        load();
    }

    synchronized String summary() {
        return "Tiempos aprendidos: salida " + Math.round(mGone) + " ms (" + mGoneN
                + "), asentamiento " + Math.round(mSettle) + " ms (" + mSettleN
                + "), gesto " + mGesture + " ms";
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
