package org.akegram;

import android.app.Service;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.IBinder;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

/** Floating bubble -> tap -> dark "AKEGRAM ~ SYSTEM" panel with sliders. Start with startService(). */
public class VoiceFxPanel extends Service {
  // {label, min, max, default, paramIndex}  (indexes match voicefx.h enum; ranges derived from your screenshot)
  static final Object[][] S = {
    {"Gain (dB)", 0f, 60f, 24f, 1}, {"Loudness Trim", 0f, 20f, 4f, 2}, {"Saturation Drive", 0f, 1f, 0.28f, 3},
    {"Compressor Threshold (dB)", -60f, 0f, -38f, 4}, {"Presence EQ (dB)", 0f, 20f, 8f, 5}, {"Bass EQ (dB)", 0f, 12f, 3f, 6},
    {"Treble EQ (dB)", 0f, 20f, 6f, 7}, {"Limiter Ceiling (dB)", -12f, 0f, -2f, 8}, {"Smooth Noise (halka)", 0f, 10f, 3f, 9},
    {"Min Loudness (dBFS RMS, 0=off)", -20f, 0f, -6.5f, 10}};
  WindowManager wm; View bubble, panel; SharedPreferences sp; boolean on;

  @Override public IBinder onBind(Intent i) { return null; }

  @Override public void onCreate() {
    if (!Settings.canDrawOverlays(this)) { // ask once for "Display over other apps"
      startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      stopSelf(); return;
    }
    wm = (WindowManager) getSystemService(WINDOW_SERVICE);
    sp = getSharedPreferences("voicefx", 0);
    on = sp.getBoolean("on", true);
    VoiceFx.init(48000);
    for (Object[] s : S) VoiceFx.setParam((Integer) s[4], sp.getFloat("p" + s[4], (Float) s[3])); // restore saved values
    VoiceFx.setParam(0, on ? 1 : 0);
    addBubble();
  }

  int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
  WindowManager.LayoutParams lp(int w, int h, int g) {
    return new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
  }
  GradientDrawable box(int fill, int stroke, int r) {
    GradientDrawable d = new GradientDrawable(); d.setColor(fill); d.setStroke(dp(2), stroke); d.setCornerRadius(dp(r)); return d;
  }

  void addBubble() {
    TextView b = new TextView(this); b.setText("🎚"); b.setTextSize(22); b.setGravity(Gravity.CENTER);
    b.setBackground(box(0xE6101018, 0xFF00D8FF, 28));
    final WindowManager.LayoutParams p = lp(dp(52), dp(52), 0); p.gravity = Gravity.TOP | Gravity.START; p.x = dp(8); p.y = dp(220);
    b.setOnTouchListener(new View.OnTouchListener() { // drag to move, tap to open
      int sx, sy; float tx, ty; boolean moved;
      public boolean onTouch(View v, MotionEvent e) {
        switch (e.getAction()) {
          case MotionEvent.ACTION_DOWN: sx = p.x; sy = p.y; tx = e.getRawX(); ty = e.getRawY(); moved = false; return true;
          case MotionEvent.ACTION_MOVE: p.x = sx + (int) (e.getRawX() - tx); p.y = sy + (int) (e.getRawY() - ty);
            if (Math.abs(e.getRawX() - tx) > dp(6) || Math.abs(e.getRawY() - ty) > dp(6)) moved = true; wm.updateViewLayout(v, p); return true;
          case MotionEvent.ACTION_UP: if (!moved) showPanel(); return true;
        } return false;
      }});
    bubble = b; wm.addView(b, p);
  }

  void showPanel() {
    if (panel != null) return;
    LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(14), dp(12), dp(14), dp(12));
    root.setBackground(box(0xF2101018, 0xFF00D8FF, 22));
    TextView t = new TextView(this); t.setText("AKEGRAM ~ SYSTEM"); t.setTextColor(Color.WHITE); t.setTextSize(16); t.setGravity(Gravity.CENTER); root.addView(t);
    final Button tog = new Button(this); styleToggle(tog);
    tog.setOnClickListener(v -> { on = !on; sp.edit().putBoolean("on", on).apply(); VoiceFx.setParam(0, on ? 1 : 0); styleToggle(tog); });
    root.addView(tog);
    LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
    for (final Object[] s : S) {
      final float mn = (Float) s[1], mx = (Float) s[2]; final int idx = (Integer) s[4];
      float cur = sp.getFloat("p" + idx, (Float) s[3]);
      final TextView l = new TextView(this); l.setTextColor(Color.WHITE); l.setTextSize(13); l.setPadding(0, dp(8), 0, 0);
      l.setText(s[0] + ": " + String.format("%.2f", cur));
      SeekBar sb = new SeekBar(this); sb.setMax(1000); sb.setProgress((int) ((cur - mn) / (mx - mn) * 1000));
      sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
        public void onProgressChanged(SeekBar b, int pr, boolean u) {
          float v = mn + (mx - mn) * pr / 1000f; l.setText(s[0] + ": " + String.format("%.2f", v));
          VoiceFx.setParam(idx, v); sp.edit().putFloat("p" + idx, v).apply(); }
        public void onStartTrackingTouch(SeekBar b) {} public void onStopTrackingTouch(SeekBar b) {} });
      list.addView(l); list.addView(sb);
    }
    ScrollView sv = new ScrollView(this); sv.addView(list);
    root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
    Button close = new Button(this); close.setText("⚠ CLOSE ⚠"); close.setTextColor(Color.WHITE); close.setBackground(box(0xFF5A0000, 0xFFFF3030, 16));
    close.setOnClickListener(v -> hidePanel()); root.addView(close);
    WindowManager.LayoutParams p = lp((int) (getResources().getDisplayMetrics().widthPixels * 0.92f), (int) (getResources().getDisplayMetrics().heightPixels * 0.82f), 0);
    p.gravity = Gravity.CENTER; p.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
    panel = root; wm.addView(root, p);
  }

  void styleToggle(Button b) { b.setText("VOICE EFFECT: " + (on ? "ON" : "OFF")); b.setTextColor(Color.WHITE);
    b.setBackground(box(on ? 0xFF1E6B22 : 0xFF444444, on ? 0xFF2EDB3A : 0xFF888888, 16)); }
  void hidePanel() { if (panel != null) { wm.removeView(panel); panel = null; } }
  @Override public void onDestroy() { hidePanel(); if (bubble != null) wm.removeView(bubble); }
}
