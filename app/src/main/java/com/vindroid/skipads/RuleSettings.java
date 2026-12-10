package com.vindroid.skipads;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

public class RuleSettings {
    private final String TAG = "SkipAds.Settings";

    public static final String KEY_PACKAGE = "package";

    private final Context mContext;
    private final SharedPreferences mSp;
    private final Map<String, Rule> mRules;
    private final Map<String, Rule> mMerged = new HashMap<>();
    private com.vindroid.skipads.filter.FilterList mMergedFrom;

    private static RuleSettings sInstance = null;

    public static synchronized RuleSettings getInstance(Context context) {
        if (sInstance == null) {
            sInstance = new RuleSettings(context);
        }
        return sInstance;
    }

    private RuleSettings(Context context) {
        mContext = context.getApplicationContext();
        mSp = mContext.getSharedPreferences(Constants.SP_APP_CONFIG, Context.MODE_PRIVATE);
        mRules = new HashMap<>();

        String jsonStr = mSp.getString(Constants.KEY_CONFIG_DATA, "");
        if (!TextUtils.isEmpty(jsonStr)) {
            try {
                loadRules(new JSONArray(jsonStr));
            } catch (JSONException e) {
                Log.e(TAG, "catch exception", e);
            }
        }
    }

    public boolean load(Uri uri) {
        Log.d(TAG, "[loadConfig] file uri: " + uri);
        try (InputStream inputStream = mContext.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, java.nio.charset.StandardCharsets.UTF_8))) {
            StringBuilder stringBuilder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                stringBuilder.append(line);
            }
            String json = stringBuilder.toString();
            Log.d(TAG, "[loadConfig] data: " + json);
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                array.getJSONObject(i).getString(KEY_PACKAGE);
            }
            synchronized (this) {
                mRules.clear();
                mMerged.clear();
                loadRules(array);
            }
            mSp.edit().putString(Constants.KEY_CONFIG_DATA, json).apply();
            return true;
        } catch (IOException | JSONException e) {
            Log.e(TAG, "[load] catch exception", e);
        }
        return false;
    }

    public synchronized String[] getManagedApps() {
        java.util.Set<String> apps = new java.util.LinkedHashSet<>(mRules.keySet());
        apps.addAll(DnsList.current(mContext).packages());
        return apps.toArray(new String[0]);
    }

    public String getRuleData() {
        return mSp.getString(Constants.KEY_CONFIG_DATA, "");
    }

    public synchronized Rule getRule(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return null;
        }
        com.vindroid.skipads.filter.FilterList list = DnsList.current(mContext);
        if (list != mMergedFrom) {
            mMerged.clear();
            mMergedFrom = list;
        }
        if (mMerged.containsKey(packageName)) {
            return mMerged.get(packageName);
        }
        Rule base = mRules.get(packageName);
        Rule result = base;
        // Las reglas globales (*) solo aplican a apps gestionadas (JSON o reglas propias).
        if (base != null || list.packages().contains(packageName)) {
            java.util.List<com.vindroid.skipads.filter.CosmeticRule> extra = list.forPackage(packageName);
            if (!extra.isEmpty()) {
                result = Rule.withCosmetic(base, extra);
            }
        }
        mMerged.put(packageName, result);
        return result;
    }

    private void loadRules(JSONArray json) {
        if (json == null) {
            return;
        }
        for (int i = 0; i < json.length(); i++) {
            try {
                JSONObject ruleJson = json.getJSONObject(i);
                mRules.put(ruleJson.getString(KEY_PACKAGE), new Rule(ruleJson));
            } catch (JSONException e) {
                Log.e(TAG, "[loadRules] catch exception", e);
            }
        }
    }
}
