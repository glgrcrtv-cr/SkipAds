package com.vindroid.skipads;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;

class FadeOverlay {
    private static final long MAX_MS = 900;
    private final AccessibilityService mService;
    private final WindowManager mWindows;
    private View mView;
    private long mShownAt;
    private int mOutMs = 120;

    FadeOverlay(AccessibilityService service) {
        mService = service;
        mWindows = service.getSystemService(WindowManager.class);
    }

    void show(int alpha, int holdMs, int outMs) {
        if (mView != null) {
            return;
        }
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
            params.setBlurBehindRadius(60);
        }
        View view = new View(mService);
        view.setBackgroundColor(Color.argb(Math.max(0, Math.min(255, alpha)), 0, 0, 0));
        view.setAlpha(0f);
        try {
            mWindows.addView(view, params);
        } catch (RuntimeException e) {
            return;
        }
        view.animate().alpha(1f).setDuration(Constants.SYNC_MS).start();
        mOutMs = outMs;
        view.postDelayed(this::hide, holdMs);
        mView = view;
        mShownAt = SystemClock.uptimeMillis();
    }

    void tick(boolean labelVisible) {
        if (mView != null && (!labelVisible || SystemClock.uptimeMillis() - mShownAt > MAX_MS)) {
            hide();
        }
    }

    void hide() {
        final View view = mView;
        if (view == null) {
            return;
        }
        mView = null;
        view.animate().alpha(0f).setDuration(mOutMs)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).withEndAction(() -> {
            try {
                mWindows.removeView(view);
            } catch (RuntimeException ignored) {
            }
        }).start();
    }
}
