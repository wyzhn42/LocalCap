package com.k2fsa.sherpa.onnx;

/** Reports this native worker's Whisper inference. Stock JNI lacks this method. */
public final class TonSentenceNnapi {
    public static final int BOTH_OBSERVED = 5;
    public static final int NNAPI = 2;

    private TonSentenceNnapi() {}

    public static native void setFp16(boolean enabled);

    public static native int take();
}
