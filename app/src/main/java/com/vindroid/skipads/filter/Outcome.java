package com.vindroid.skipads.filter;

/** Resultado de procesar una línea de lista. */
public final class Outcome {
    public static final Outcome OK = new Outcome(true, true, null);
    public static final Outcome NOT_MINE = new Outcome(false, false, null);

    private final boolean mOk;
    private final boolean mMine;
    private final String mReason;

    private Outcome(boolean ok, boolean mine, String reason) {
        mOk = ok;
        mMine = mine;
        mReason = reason;
    }

    public static Outcome reject(String reason) {
        return new Outcome(false, true, reason);
    }

    public boolean ok() {
        return mOk;
    }

    public boolean mine() {
        return mMine;
    }

    public String reason() {
        return mReason;
    }
}
