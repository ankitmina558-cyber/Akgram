package org.akegram;

import java.nio.ByteBuffer;

/** Akegram live mic chain (pure Java): HPF -> NoiseSmooth -> Gain -> EQ -> Saturation -> Comp -> Trim -> MinLoudness -> Limiter */
public final class AkeFx {
  public static final int ENABLED = 0, GAIN = 1, TRIM = 2, SAT = 3, COMP_TH = 4, PRESENCE = 5, BASS = 6, TREBLE = 7, LIMIT = 8, NOISE = 9, MIN_LOUD = 10,
      HPF = 11, BODY = 12, MID = 13, RATIO = 14, CLIP = 15, ATTACK = 16, RELEASE = 17, N = 18;
  // defaults = your screenshot values (+ Min Loudness guard, dBFS RMS, 0 = off)
  public static final float[] P = {1, 30, 6, 0.4f, -38, 1, 0, 2, -0.5f, 3, -6, 140, 4, 9, 6, 2.5f, 5, 80};

  public static void set(int i, float v) { if (i >= 0 && i < N) P[i] = v; }

  private static final class Biquad {
    double b0 = 1, b1, b2, a1, a2, z1, z2;
    void peak(double fs, double f, double q, double g) {
      double A = Math.pow(10, g / 40), w = 2 * Math.PI * f / fs, al = Math.sin(w) / (2 * q), c = Math.cos(w);
      double a0 = 1 + al / A; b0 = (1 + al * A) / a0; b1 = -2 * c / a0; b2 = (1 - al * A) / a0; a1 = -2 * c / a0; a2 = (1 - al / A) / a0;
    }
    void shelf(double fs, double f, double g, boolean hi) {
      double A = Math.pow(10, g / 40), w = 2 * Math.PI * f / fs, c = Math.cos(w), s = Math.sin(w), be = Math.sqrt(A) * s, a0;
      if (!hi) {
        a0 = (A + 1) + (A - 1) * c + be; b0 = A * ((A + 1) - (A - 1) * c + be) / a0; b1 = 2 * A * ((A - 1) - (A + 1) * c) / a0;
        b2 = A * ((A + 1) - (A - 1) * c - be) / a0; a1 = -2 * ((A - 1) + (A + 1) * c) / a0; a2 = ((A + 1) + (A - 1) * c - be) / a0;
      } else {
        a0 = (A + 1) - (A - 1) * c + be; b0 = A * ((A + 1) + (A - 1) * c + be) / a0; b1 = -2 * A * ((A - 1) + (A + 1) * c) / a0;
        b2 = A * ((A + 1) + (A - 1) * c - be) / a0; a1 = 2 * ((A - 1) - (A + 1) * c) / a0; a2 = ((A + 1) - (A - 1) * c - be) / a0;
      }
    }
    void hpf(double fs, double f) {
      double w = 2 * Math.PI * f / fs, al = Math.sin(w) / (2 * 0.707), c = Math.cos(w), a0 = 1 + al;
      b0 = (1 + c) / 2 / a0; b1 = -(1 + c) / a0; b2 = b0; a1 = -2 * c / a0; a2 = (1 - al) / a0;
    }
    double run(double x) { double y = b0 * x + z1; z1 = b1 * x - a1 * y + z2; z2 = b2 * x - a2 * y; return y; }
  }

  private static double fs = 48000;
  private static final Biquad hp = new Biquad(), bass = new Biquad(), pres = new Biquad(), treb = new Biquad(), body = new Biquad(), mid = new Biquad();
  private static float lBass = -999, lPres = -999, lTreb = -999, lBody = -999, lMid = -999, lHpf = -999;
  private static double envC, grC = 1, envN, gN = 1, rms2, gFloor = 1, gLim = 1;
  

  public static void setSampleRate(int sr) {
    if (sr > 0 && sr != fs) { fs = sr; lBass = lPres = lTreb = lBody = lMid = lHpf = -999; }
  }

  private static double db2lin(double d) { return Math.pow(10, d / 20); }
  private static double coef(double ms) { return Math.exp(-1.0 / (ms * 0.001 * fs)); }

  /** buf: direct ByteBuffer of 16-bit mono PCM (mic frame). Processed in place. */
  public static void process(ByteBuffer b, int bytes) {
    if (P[ENABLED] < 0.5f) return;
    final int n = bytes / 2;
    final double gain = db2lin(P[GAIN]), trim = db2lin(P[TRIM]), sat = P[SAT], th = P[COMP_TH], ceil = db2lin(P[LIMIT]);
    final float bs = P[BASS], pr = P[PRESENCE], tr = P[TREBLE], minL = P[MIN_LOUD], hf = P[HPF], bd = P[BODY], md = P[MID];
    final double ns = P[NOISE];
    if (bs != lBass) { bass.shelf(fs, 120, bs, false); lBass = bs; }
    if (pr != lPres) { pres.peak(fs, 3000, 0.9, pr); lPres = pr; }
    if (tr != lTreb) { treb.shelf(fs, Math.min(8000, fs * 0.4), tr, true); lTreb = tr; }
    if (bd != lBody) { body.peak(fs, 300, 0.8, bd); lBody = bd; }
    if (md != lMid) { mid.peak(fs, 900, 0.8, md); lMid = md; }
    if (hf != lHpf) { hp.hpf(fs, hf); lHpf = hf; }
    final double aA = coef(P[ATTACK]), aR = coef(P[RELEASE]), nA = coef(5), nR = coef(120), fA = coef(1500), fR = coef(300), lR = coef(60), rmsA = coef(400);
    final double ratio = Math.max(1, P[RATIO]), clipDrive = Math.max(0.5, P[CLIP]), gateTh = db2lin(-52), maxAtt = db2lin(-1.8 * ns), floorGate = db2lin(-55);
    final double target = minL < 0 ? db2lin(minL) : 0;
    for (int i = 0; i < n; i++) {
      double x = hp.run(b.getShort(i * 2) / 32768.0);
      double a = Math.abs(x); envN = a > envN ? nA * envN + (1 - nA) * a : nR * envN + (1 - nR) * a;
      double gT = envN < gateTh ? maxAtt : 1.0; gN = 0.999 * gN + 0.001 * gT; x *= gN;           // Smooth Noise (only very quiet noise)
      x *= gain; x = bass.run(x); x = body.run(x); x = mid.run(x); x = pres.run(x); x = treb.run(x);
      if (sat > 0) { double d = 1 + 5 * sat; x = (1 - sat) * x + sat * Math.tanh(d * x); }       // Saturation
      double lv = Math.abs(x); envC = lv > envC ? aA * envC + (1 - aA) * lv : aR * envC + (1 - aR) * lv;
      double ed = 20 * Math.log10(envC + 1e-9), g = 1.0;
      if (ed > th) { double over = ed - th; g = db2lin(-(over - over / ratio)); }                  // Compressor
      grC = g < grC ? 0.9 * grC + 0.1 * g : 0.9995 * grC + 0.0005 * g; x *= grC * trim;
      rms2 = rmsA * rms2 + (1 - rmsA) * x * x; double rms = Math.sqrt(rms2);                     // Min Loudness guard
      if (target > 0 && rms > floorGate) {
        double want = target / (rms + 1e-9); want = want < 1 ? 1 : (want > 16 ? 16 : want);
        gFloor = want > gFloor ? fA * gFloor + (1 - fA) * want : fR * gFloor + (1 - fR) * want;
      }
      x *= gFloor;
      double p = Math.abs(x) / (ceil * 2), gl = p > 1 ? 1 / p : 1; gLim = gl < gLim ? gl : lR * gLim + (1 - lR) * gl;
      x *= gLim; x = ceil * Math.tanh(x / ceil * clipDrive);                                            // Limiter + soft clip
      int v = (int) (x * 32767.0); b.putShort(i * 2, (short) (v > 32767 ? 32767 : (v < -32768 ? -32768 : v)));
    }
  }
}
