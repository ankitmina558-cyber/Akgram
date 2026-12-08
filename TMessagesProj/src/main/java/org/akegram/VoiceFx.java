package org.akegram;
public class VoiceFx {
  static { System.loadLibrary("voicefx"); }
  public static native void setParam(int index, float value);
  public static native void processBuffer(java.nio.ByteBuffer pcm, int bytes);
  public static native void init(int sampleRate);
}
