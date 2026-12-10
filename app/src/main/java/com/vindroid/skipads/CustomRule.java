package com.vindroid.skipads;

import android.text.TextUtils;
import android.util.Log;

import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public class CustomRule {
    private static final String TAG = "SkipAds.CustomRule";

    public static final String KEY_KEYWORD = "keyword";
    public static final String KEY_CLASS = "class";
    public static final String KEY_ACTION = "action";

    private final String mKeyword;
    private final String mClassName;
    private final String mAction;
    private org.json.JSONObject mParams;
    private com.vindroid.skipads.filter.CosmeticRule mCosmetic;

    /** Regla cosmética de la lista de filtros como CustomRule. */
    static CustomRule from(com.vindroid.skipads.filter.CosmeticRule c) {
        CustomRule r = new CustomRule(c.raw, "", c.action);
        r.mCosmetic = c;
        return r;
    }

    boolean isCosmetic() {
        return mCosmetic != null;
    }

    com.vindroid.skipads.filter.CosmeticRule cosmetic() {
        return mCosmetic;
    }

    public CustomRule(String keyword, String className, String action) {
        mKeyword = TextUtils.isEmpty(keyword) ? Rule.DEFAULT_KEYWORD : keyword;
        mClassName = TextUtils.isEmpty(className) ? Rule.DEFAULT_CLASS : className;
        mAction = TextUtils.isEmpty(action) ? Rule.DEFAULT_ACTION : action;
    }

    void setParams(org.json.JSONObject params) {
        mParams = params;
    }

    String text(String name, String fallback) {
        return mParams == null ? fallback : mParams.optString(name, fallback);
    }

    boolean flag(String name) {
        return mParams != null && mParams.optBoolean(name, false);
    }

    boolean isAdvanced() {
        if (mCosmetic != null) {
            return true;
        }
        if (mParams == null) {
            return false;
        }
        for (String key : new String[]{"match", "field", "node", "clickable", "unless",
                "x_min", "x_max", "y_min", "y_max", "inside"}) {
            if (mParams.has(key)) {
                return true;
            }
        }
        return false;
    }

    int param(String name, int fallback) {
        return mParams == null ? fallback : mParams.optInt(name, fallback);
    }

    public String getId() {
        String id = mKeyword + "|" + mClassName + "|" + mAction;
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            md.update(id.getBytes());
            BigInteger bigInt = new BigInteger(1, md.digest());
            StringBuilder md5 = new StringBuilder(bigInt.toString(16));
            while (md5.length() < 32) {
                md5.insert(0, "0");
            }
            return md5.toString();
        } catch (NoSuchAlgorithmException e) {
            Log.e(TAG, "[getId] catch exception", e);
        }
        return id;
    }

    public String getKeyword() {
        return mKeyword;
    }

    public String getClassName() {
        return mClassName;
    }

    public String getAction() {
        return mAction;
    }
}
