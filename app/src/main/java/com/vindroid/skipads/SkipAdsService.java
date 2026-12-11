package com.vindroid.skipads;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Path;
import android.graphics.Rect;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.core.content.ContextCompat;

import java.util.List;
import java.util.Locale;

public class SkipAdsService extends AccessibilityService {
    private static final String TAG = "SkipAds.SkipAdsService";
    private static final long RETRY_MS = 300;
    private static final long WINDOW_MS = 6000;
    private static final long COOLDOWN_MS = 1500;
    private static final String[] DEFAULT_KEYWORDS = {
            Rule.DEFAULT_KEYWORD, "saltar anuncio", "omitir anuncio", "skip ad"};

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mRetry = this::attempt;
    private RuleBroadcastReceiver mRuleReceiver;
    private String mPackage = "";
    private String mClass = "";
    private long mDeadline;
    private long mLastAction;
    private boolean mDone;
    private final Runnable mLabelTick = this::checkLabels;
    private String mLabelPackage = "";
    private boolean mMuted;
    private FadeOverlay mFade;
    private HideOverlay mHide;
    private final Runnable mHideTick = this::updateHide;
    private final Runnable mHideWatch = this::watchHide;
    private static final long HIDE_DEBOUNCE_MS = 120;
    private static final long COSMETIC_LABEL_MS = 120;
    private boolean mHidePending;
    private long mCosmeticAt;
    private java.util.Map<CustomRule, java.util.List<com.vindroid.skipads.filter.NodeView>> mCosmeticHits =
            new java.util.HashMap<>();
    private long mLastPeek;
    private boolean mLatched;
    private boolean mGone;
    private long mLatchedAt;
    private long mLockUntil;
    private int mJumps;
    private TimingModel mTiming;
    private long mLastEventAt;
    private boolean mMeasuring;
    private boolean mAdaptive;
    private int mRetryMs = 1600;
    private long mLastSwipe;
    private int mSwipeSeen;

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || TextUtils.isEmpty(event.getPackageName())) {
            return;
        }
        String packageName = event.getPackageName().toString();
        if (DiagnosticLogger.isActive(this)
                && DiagnosticLogger.targetPackage(this).equals(packageName)) {
            DiagnosticLogger.record(this, event, getRootInActiveWindow());
        }
        if (RuleSettings.getInstance(this).getRule(packageName) == null) {
            return;
        }
        mLastEventAt = SystemClock.uptimeMillis();
        mLabelPackage = packageName;
        if (!mHidePending) {
            mHidePending = true;
            mHandler.postDelayed(mHideTick, HIDE_DEBOUNCE_MS);
        }
        mHandler.removeCallbacks(mLabelTick);
        mHandler.post(mLabelTick);
        if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            return;
        }
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && event.getClassName() != null) {
            mPackage = packageName;
            mClass = event.getClassName().toString().toLowerCase(Locale.ROOT);
            mDeadline = SystemClock.uptimeMillis() + WINDOW_MS;
            mDone = false;
        } else if (!packageName.equals(mPackage)) {
            return;
        }
        mHandler.removeCallbacks(mRetry);
        mHandler.postDelayed(mRetry, 100);
    }

    private void attempt() {
        long now = SystemClock.uptimeMillis();
        if (mDone || now > mDeadline) {
            return;
        }
        Rule rule = RuleSettings.getInstance(this).getRule(mPackage);
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (rule == null) {
            return;
        }
        if (now - mLastAction >= COOLDOWN_MS && root != null
                && mPackage.contentEquals(String.valueOf(root.getPackageName()))
                && skipAds(root, rule)) {
            mLastAction = now;
            mDone = true;
            Log.i(TAG, "skipped: " + mPackage + "/" + mClass);
            return;
        }
        mHandler.postDelayed(mRetry, RETRY_MS);
    }

    private void checkLabels() {
        Rule rule = RuleSettings.getInstance(this).getRule(mLabelPackage);
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (rule == null || root == null
                || !mLabelPackage.contentEquals(String.valueOf(root.getPackageName()))) {
            setMuted(false);
            mFade.hide();
            mLatched = false;
            return;
        }
        boolean active = false;
        boolean mute = false;
        boolean swipe = false;
        boolean scroll = false;
        boolean fade = false;
        CustomRule fadeRule = null;
        CustomRule trigger = null;
        long nowLabels = SystemClock.uptimeMillis();
        if (nowLabels - mCosmeticAt >= COSMETIC_LABEL_MS) {
            mCosmeticAt = nowLabels;
            java.util.List<CustomRule> cosmeticLabels = new java.util.ArrayList<>();
            for (CustomRule custom : rule.getCustomRules().values()) {
                if (custom.isCosmetic() && isLabelAction(custom.getAction())) {
                    cosmeticLabels.add(custom);
                }
            }
            if (cosmeticLabels.isEmpty()) {
                mCosmeticHits = new java.util.HashMap<>();
            } else {
                Rect scr = new Rect();
                root.getBoundsInScreen(scr);
                mCosmeticHits = LabelFinder.findCosmeticAll(root, cosmeticLabels, scr, false);
            }
        }
        for (CustomRule custom : rule.getCustomRules().values()) {
            String action = custom.getAction();
            if (!isLabelAction(action)) {
                continue;
            }
            active = true;
            String keyword = custom.getKeyword();
            AccessibilityNodeInfo hit;
            if (custom.isCosmetic()) {
                java.util.List<com.vindroid.skipads.filter.NodeView> hits = mCosmeticHits.get(custom);
                hit = hits == null || hits.isEmpty() ? null : ((AccessibilityNodeView) hits.get(0)).info();
            } else {
                hit = LabelFinder.find(root, custom, "exact");
            }
            if (hit == null) {
                long t = SystemClock.uptimeMillis();
                if (!custom.isCosmetic() && t - mLastPeek > 300) {
                    String hidden = LabelFinder.hidden(root, keyword);
                    if (hidden != null) {
                        mLastPeek = t;
                        Log.i(TAG, "peek: label not visible yet, bounds " + hidden);
                    }
                }
                continue;
            }
            if (Rule.ACTION_MUTE.equals(action)) {
                mute = true;
                continue;
            }
            if (Rule.ACTION_FADE.equals(action)) {
                fade = true;
                fadeRule = custom;
                continue;
            }
            boolean fullScreen = isFullScreenAd(hit, root);
            if (!Rule.ACTION_SCROLL.equals(action) && fullScreen) {
                swipe = true;
                trigger = custom;
            }
            if (!Rule.ACTION_SWIPE.equals(action) && !fullScreen) {
                scroll = true;
                trigger = custom;
            }
        }
        setMuted(mute);
        boolean seen = swipe || scroll;
        long now = SystemClock.uptimeMillis();
        if (mLatched) {
            if (!seen && !mGone) {
                mGone = true;
                if (mAdaptive) {
                    mTiming.addGone(now - mLatchedAt);
                }
            }
            if (mMeasuring) {
                if (now - mLatchedAt > 3000) {
                    mMeasuring = false;
                } else if (now - mLastEventAt >= 120 && now - mLatchedAt > 120) {
                    mMeasuring = false;
                    if (mAdaptive) {
                        mTiming.addSettle(mLastEventAt - mLatchedAt);
                    }
                }
            }
            if (now >= mLockUntil && (mGone || now - mLatchedAt >= mRetryMs)) {
                if (!mGone && mAdaptive) {
                    mTiming.failure();
                }
                mLatched = false;
            }
        }
        mSwipeSeen = !mLatched && seen ? mSwipeSeen + 1 : 0;
        if (mSwipeSeen >= 1 && now - mLastSwipe >= 250) {
            mLastSwipe = now;
            mSwipeSeen = 0;
            mLatched = true;
            mGone = false;
            mLatchedAt = now;
            mAdaptive = trigger == null || trigger.param("adaptive", 1) != 0;
            int baseLock = trigger != null ? trigger.param("lock", 700) : 700;
            int baseRetry = trigger != null ? trigger.param("retry", 1600) : 1600;
            mLockUntil = now + (mAdaptive ? mTiming.lock(baseLock) : baseLock);
            mRetryMs = mAdaptive ? mTiming.retry(baseRetry) : baseRetry;
            mMeasuring = true;
            Log.i(TAG, "jump #" + (++mJumps));
            if (fade) {
                int hold = fadeRule.param("hold", 160);
                mFade.show(fadeRule.param("alpha", 150),
                        mAdaptive ? mTiming.hold(hold) : hold, fadeRule.param("out", 120));
            }
            swipeUp(root, swipe ? 0.2f : 0.35f);
        }
        mFade.tick(swipe || scroll);
        if (active) {
            mHandler.postDelayed(mLabelTick, 20);
        }
    }

    /** Recalcula los recuadros de las reglas hide para la app en primer plano. */
    private void updateHide() {
        mHidePending = false;
        if (mHide == null) {
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        String pkg = root == null ? null : String.valueOf(root.getPackageName());
        Rule rule = pkg == null ? null : RuleSettings.getInstance(this).getRule(pkg);
        if (rule == null) {
            mHide.clear();
            return;
        }
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        java.util.List<int[]> bounds = new java.util.ArrayList<>();
        java.util.List<Integer> colors = new java.util.ArrayList<>();
        java.util.List<CustomRule> hideRules = new java.util.ArrayList<>();
        for (CustomRule custom : rule.getCustomRules().values()) {
            if (custom.isCosmetic() && Rule.ACTION_HIDE.equals(custom.getAction())) {
                hideRules.add(custom);
            }
        }
        java.util.Map<CustomRule, java.util.List<com.vindroid.skipads.filter.NodeView>> found =
                hideRules.isEmpty() ? java.util.Collections.<CustomRule, java.util.List<com.vindroid.skipads.filter.NodeView>>emptyMap()
                        : LabelFinder.findCosmeticAll(root, hideRules, screen, true);
        boolean experimental = Experimental.on(this);
        for (CustomRule custom : hideRules) {
            String spec = custom.cosmetic().color;
            boolean auto = "auto".equals(spec) && experimental;
            int color = HideOverlay.parseColor(spec);
            java.util.List<com.vindroid.skipads.filter.NodeView> nodes = found.get(custom);
            if (nodes == null) {
                continue;
            }
            for (com.vindroid.skipads.filter.NodeView n : nodes) {
                if (bounds.size() >= HideOverlay.MAX) {
                    break;
                }
                int[] b = n.bounds();
                bounds.add(b);
                colors.add(auto ? autoColor(b) : color);
            }
        }
        mHide.update(pkg, bounds, colors);
        mHandler.removeCallbacks(mHideWatch);
        if (mHide.isShowing()) {
            mHandler.postDelayed(mHideWatch, 300);
        }
    }

    private android.graphics.Bitmap mShot;
    private long mShotAt;

    /** Color del píxel 4 px por encima del recuadro, de la última captura (máx. una cada 2 s). */
    private int autoColor(int[] b) {
        long now = SystemClock.uptimeMillis();
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && now - mShotAt > 2000) {
            mShotAt = now;
            try {
                takeScreenshot(android.view.Display.DEFAULT_DISPLAY, getMainExecutor(),
                        new TakeScreenshotCallback() {
                            @Override
                            public void onSuccess(ScreenshotResult result) {
                                android.hardware.HardwareBuffer hb = result.getHardwareBuffer();
                                android.graphics.Bitmap hw = android.graphics.Bitmap.wrapHardwareBuffer(
                                        hb, result.getColorSpace());
                                mShot = hw == null ? null : hw.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
                                hb.close();
                            }

                            @Override
                            public void onFailure(int errorCode) {
                                Log.d(TAG, "screenshot: " + errorCode);
                            }
                        });
            } catch (RuntimeException e) {
                Log.d(TAG, "screenshot: " + e.getMessage());
            }
        }
        android.graphics.Bitmap shot = mShot;
        int x = b[0] + 4;
        int y = b[1] - 4;
        if (shot == null || x < 0 || y < 0 || x >= shot.getWidth() || y >= shot.getHeight()) {
            return HideOverlay.DEFAULT_COLOR;
        }
        return 0xFF000000 | shot.getPixel(x, y);
    }

    /** Sin eventos de otras apps: vigila que la app siga en primer plano mientras haya recuadros. */
    private void watchHide() {
        if (mHide == null || !mHide.isShowing()) {
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || !mHide.packageName().contentEquals(String.valueOf(root.getPackageName()))) {
            mHide.clear();
            return;
        }
        mHandler.postDelayed(mHideWatch, 300);
    }

    private static boolean isLabelAction(String action) {
        return Rule.ACTION_COVER.equals(action) || Rule.ACTION_FADE.equals(action) || Rule.ACTION_MUTE.equals(action)
                || Rule.ACTION_SWIPE.equals(action) || Rule.ACTION_SCROLL.equals(action);
    }

    private boolean isFullScreenAd(AccessibilityNodeInfo hit, AccessibilityNodeInfo root) {
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        Rect label = new Rect();
        hit.getBoundsInScreen(label);
        return label.top > screen.height() * 0.85f;
    }

    private void swipeUp(AccessibilityNodeInfo root, float end) {
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        Path path = new Path();
        path.moveTo(screen.centerX(), screen.height() * 0.7f);
        path.lineTo(screen.centerX(), screen.height() * end);
        GestureDescription.Builder builder = new GestureDescription.Builder();
        builder.addStroke(new GestureDescription.StrokeDescription(path, 0, mTiming.gestureMs()));
        boolean sent = dispatchGesture(builder.build(), null, null);
        Log.i(TAG, "swipe: " + sent);
    }

    private void setMuted(boolean mute) {
        AudioManager audio = getSystemService(AudioManager.class);
        if (mute && !mMuted && !audio.isStreamMute(AudioManager.STREAM_MUSIC)) {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0);
            mMuted = true;
        } else if (!mute && mMuted) {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0);
            mMuted = false;
        }
    }

    private boolean skipAds(AccessibilityNodeInfo root, Rule rule) {
        if (Rule.TYPE_DEFAULT.equals(rule.getType())) {
            return tryDefaults(root, Rule.ACTION_CLICK);
        }
        if (!Rule.TYPE_CUSTOM.equals(rule.getType())) {
            return false;
        }
        for (CustomRule custom : rule.getCustomRules().values()) {
            if (isLabelAction(custom.getAction()) || Rule.ACTION_HIDE.equals(custom.getAction())) {
                continue;
            }
            String cls = custom.getClassName();
            if (!TextUtils.isEmpty(cls) && !mClass.equalsIgnoreCase(cls)) {
                continue;
            }
            boolean ok;
            if (custom.isAdvanced()) {
                ok = performRule(root, custom);
            } else {
                ok = Rule.DEFAULT_KEYWORD.equals(custom.getKeyword())
                        ? tryDefaults(root, custom.getAction())
                        : performAction(root, custom.getKeyword(), custom.getAction());
            }
            if (ok) {
                return true;
            }
        }
        return false;
    }

    private boolean performRule(AccessibilityNodeInfo root, CustomRule custom) {
        AccessibilityNodeInfo node = LabelFinder.find(root, custom, "contains");
        if (node == null) {
            return false;
        }
        if (custom.isCosmetic() && Rule.ACTION_CLICK.equals(custom.getAction())) {
            com.vindroid.skipads.filter.NodeView target =
                    com.vindroid.skipads.filter.SelectorMatcher.clickTarget(new AccessibilityNodeView(node));
            return click(target != null ? ((AccessibilityNodeView) target).info() : node);
        }
        if (Rule.ACTION_BACK.equals(custom.getAction())) {
            return performGlobalAction(GLOBAL_ACTION_BACK);
        }
        return Rule.ACTION_CLICK.equals(custom.getAction()) && click(node);
    }

    private boolean tryDefaults(AccessibilityNodeInfo root, String action) {
        for (String keyword : DEFAULT_KEYWORDS) {
            if (performAction(root, keyword, action)) {
                return true;
            }
        }
        return false;
    }

    private static boolean contains(CharSequence value, String keyword) {
        return value != null && value.toString().toLowerCase(Locale.ROOT)
                .contains(keyword.toLowerCase(Locale.ROOT));
    }

    private boolean performAction(AccessibilityNodeInfo root, String keyword, String action) {
        if (TextUtils.isEmpty(keyword)) {
            return false;
        }
        List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(keyword);
        for (AccessibilityNodeInfo node : nodes) {
            if (!node.isVisibleToUser()
                    || !(contains(node.getText(), keyword)
                    || contains(node.getContentDescription(), keyword))) {
                continue;
            }
            if (Rule.ACTION_BACK.equals(action)) {
                return performGlobalAction(GLOBAL_ACTION_BACK);
            }
            if (!Rule.ACTION_CLICK.equals(action)) {
                return false;
            }
            return click(node);
        }
        return false;
    }

    private boolean click(AccessibilityNodeInfo node) {
        if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true;
        }
        Rect rect = new Rect();
        node.getBoundsInScreen(rect);
        if (rect.isEmpty() || rect.centerX() < 0 || rect.centerY() < 0) {
            return false;
        }
        Path path = new Path();
        path.moveTo(rect.centerX(), rect.centerY());
        GestureDescription.Builder builder = new GestureDescription.Builder();
        builder.addStroke(new GestureDescription.StrokeDescription(path, 0, 100));
        return dispatchGesture(builder.build(), null, null);
    }

    @Override
    public void onInterrupt() {
        if (mHide != null) {
            mHide.clear();
        }
        mHandler.removeCallbacks(mHideTick);
        mHandler.removeCallbacks(mHideWatch);
        mHidePending = false;
        mHandler.removeCallbacks(mRetry);
        mHandler.removeCallbacks(mLabelTick);
        setMuted(false);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        mFade = new FadeOverlay(this);
        mHide = new HideOverlay(this);
        mTiming = new TimingModel(this);
        mRuleReceiver = new RuleBroadcastReceiver();
        IntentFilter filter = new IntentFilter(Constants.ACTION_RULE_UPDATE);
        filter.addAction(Constants.ACTION_TIMING_RESET);
        filter.addAction(Experimental.ACTION_INSPECT);
        ContextCompat.registerReceiver(
                this, mRuleReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
        updateServiceInfo();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mFade != null) {
            mFade.hide();
        }
        if (mHide != null) {
            mHide.clear();
        }
        mHandler.removeCallbacks(mHideTick);
        mHandler.removeCallbacks(mHideWatch);
        mHidePending = false;
        mHandler.removeCallbacks(mRetry);
        mHandler.removeCallbacks(mLabelTick);
        setMuted(false);
        if (mRuleReceiver != null) {
            unregisterReceiver(mRuleReceiver);
        }
    }

    private void updateServiceInfo() {
        java.util.Set<String> packages = new java.util.LinkedHashSet<>(
                java.util.Arrays.asList(RuleSettings.getInstance(this).getManagedApps()));
        if (DiagnosticLogger.isActive(this)) {
            String target = DiagnosticLogger.targetPackage(this);
            if (DiagnosticLogger.validPackage(target)) {
                packages.add(target);
            }
        }
        AccessibilityServiceInfo info = getServiceInfo();
        info.packageNames = packages.isEmpty()
                ? new String[]{getPackageName()} : packages.toArray(new String[0]);
        info.flags = AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        setServiceInfo(info);
    }

    private class RuleBroadcastReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Constants.ACTION_RULE_UPDATE.equals(intent.getAction())) {
                updateServiceInfo();
            } else if (Constants.ACTION_TIMING_RESET.equals(intent.getAction())) {
                mTiming.reset();
            } else if (Experimental.ACTION_INSPECT.equals(intent.getAction())) {
                android.widget.Toast.makeText(SkipAdsService.this,
                        "Abre la app a inspeccionar: captura en 5 s", android.widget.Toast.LENGTH_LONG).show();
                mHandler.postDelayed(() -> new Thread(() -> {
                    String msg = Inspector.dump(SkipAdsService.this);
                    mHandler.post(() -> android.widget.Toast.makeText(SkipAdsService.this, msg,
                            android.widget.Toast.LENGTH_LONG).show());
                }).start(), 5000);
            }
        }
    }
}
