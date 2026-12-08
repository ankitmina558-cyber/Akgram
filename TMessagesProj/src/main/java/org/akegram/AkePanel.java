package org.akegram;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Floating bubble -> tap -> dark "AKEGRAM ~ SYSTEM" panel with sliders.
 * Shown automatically when a call / voice chat starts recording the mic, hidden when it stops.
 * Needs only the SYSTEM_ALERT_WINDOW permission (already in Telegram's manifest). No Service needed.
 */
public class AkePanel {
  // {label, min, max, default, AkeFx index}  (ranges derived from your screenshot)
  static final Object[][] S = {
    {"Gain (dB)", 0f, 60f, 24f, 1},
    {"Loudness Trim", 0f, 20f, 4f, 2},
    {"Saturation Drive", 0f, 1f, 0.28f, 3},
    {"Compressor Threshold (dB)", -60f, 0f, -38f, 4},
    {"Presence EQ (dB)", 0f, 20f, 8f, 5},
    {"Bass EQ (dB)", 0f, 12f, 3f, 6},
    {"Treble EQ (dB)", 0f, 20f, 6f, 7},
    {"Limiter Ceiling (dB)", -12f, 0f, -2f, 8},
    {"Smooth Noise (halka)", 0f, 10f, 3f, 9},
    {"Min Loudness (dBFS RMS, 0 = off)", -20f, 0f, -6.5f, 10}
  };

  static Context app;
  static WindowManager wm;
  static View bubble, panel;
  static SharedPreferences sp;
  static boolean on = true, asked = false;

  public static void show(final Context c) {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
      public void run() {
        try { showInternal(c); } catch (Throwable ignored) {}
      }
    });
  }

  public static void hide() {
    new Handler(Looper.getMainLooper()).post(new Runnable() {
      public void run() {
        try {
          if (wm != null) {
            if (panel != null) { wm.removeView(panel); panel = null; }
            if (bubble != null) { wm.removeView(bubble); bubble = null; }
          }
        } catch (Throwable ignored) {}
      }
    });
  }

  static int dp(int v) { return (int) (v * app.getResources().getDisplayMetrics().density); }

  static GradientDrawable box(int fill, int stroke, int r) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(fill); d.setStroke(dp(2), stroke); d.setCornerRadius(dp(r));
    return d;
  }

  static WindowManager.LayoutParams lp(int w, int h, boolean focusable) {
    int flags = WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
    if (!focusable) flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
    return new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT);
  }

  static void showInternal(Context c) {
    if (bubble != null) return;
    app = c.getApplicationContext();
    if (!Settings.canDrawOverlays(app)) {
      if (!asked) {
        asked = true;
        Toast.makeText(app, "Akegram: allow 'Display over other apps' for the voice bar", Toast.LENGTH_LONG).show();
        Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + app.getPackageName()));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        app.startActivity(i);
      }
      return;
    }
    wm = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
    sp = app.getSharedPreferences("akefx", 0);
    on = sp.getBoolean("on", true);
    AkeFx.set(AkeFx.ENABLED, on ? 1 : 0);
    for (Object[] s : S) AkeFx.set((Integer) s[4], sp.getFloat("p" + s[4], (Float) s[3]));
    addBubble();
  }

  static void addBubble() {
    TextView b = new TextView(app);
    b.setText("🎚");
    b.setTextSize(22);
    b.setGravity(Gravity.CENTER);
    b.setBackground(box(0xE6101018, 0xFF00D8FF, 28));
    final WindowManager.LayoutParams p = lp(dp(52), dp(52), false);
    p.gravity = Gravity.TOP | Gravity.START;
    p.x = dp(8);
    p.y = dp(220);
    b.setOnTouchListener(new View.OnTouchListener() { // drag to move, tap to open
      int sx, sy;
      float tx, ty;
      boolean moved;
      public boolean onTouch(View v, MotionEvent e) {
        switch (e.getAction()) {
          case MotionEvent.ACTION_DOWN:
            sx = p.x; sy = p.y; tx = e.getRawX(); ty = e.getRawY(); moved = false;
            return true;
          case MotionEvent.ACTION_MOVE:
            p.x = sx + (int) (e.getRawX() - tx);
            p.y = sy + (int) (e.getRawY() - ty);
            if (Math.abs(e.getRawX() - tx) > dp(6) || Math.abs(e.getRawY() - ty) > dp(6)) moved = true;
            try { wm.updateViewLayout(v, p); } catch (Throwable ignored) {}
            return true;
          case MotionEvent.ACTION_UP:
            if (!moved) showPanel();
            return true;
        }
        return false;
      }
    });
    bubble = b;
    wm.addView(b, p);
  }

  static void styleToggle(Button b) {
    b.setText("VOICE EFFECT: " + (on ? "ON" : "OFF"));
    b.setTextColor(Color.WHITE);
    b.setBackground(box(on ? 0xFF1E6B22 : 0xFF444444, on ? 0xFF2EDB3A : 0xFF888888, 16));
  }

  static void showPanel() {
    if (panel != null) return;
    LinearLayout root = new LinearLayout(app);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(14), dp(12), dp(14), dp(12));
    root.setBackground(box(0xF2101018, 0xFF00D8FF, 22));

    TextView t = new TextView(app);
    t.setText("AKEGRAM ~ SYSTEM");
    t.setTextColor(Color.WHITE);
    t.setTextSize(16);
    t.setGravity(Gravity.CENTER);
    root.addView(t);

    final Button tog = new Button(app);
    styleToggle(tog);
    tog.setOnClickListener(new View.OnClickListener() {
      public void onClick(View v) {
        on = !on;
        sp.edit().putBoolean("on", on).apply();
        AkeFx.set(AkeFx.ENABLED, on ? 1 : 0);
        styleToggle(tog);
      }
    });
    root.addView(tog);

    LinearLayout list = new LinearLayout(app);
    list.setOrientation(LinearLayout.VERTICAL);
    for (final Object[] s : S) {
      final float mn = (Float) s[1], mx = (Float) s[2];
      final int idx = (Integer) s[4];
      final String label = (String) s[0];
      float cur = sp.getFloat("p" + idx, (Float) s[3]);
      final TextView l = new TextView(app);
      l.setTextColor(Color.WHITE);
      l.setTextSize(13);
      l.setPadding(0, dp(8), 0, 0);
      l.setText(label + ": " + String.format("%.2f", cur));
      SeekBar sb = new SeekBar(app);
      sb.setMax(1000);
      sb.setProgress((int) ((cur - mn) / (mx - mn) * 1000));
      sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
        public void onProgressChanged(SeekBar bar, int pr, boolean fromUser) {
          float v = mn + (mx - mn) * pr / 1000f;
          l.setText(label + ": " + String.format("%.2f", v));
          AkeFx.set(idx, v);
          sp.edit().putFloat("p" + idx, v).apply();
        }
        public void onStartTrackingTouch(SeekBar bar) {}
        public void onStopTrackingTouch(SeekBar bar) {}
      });
      list.addView(l);
      list.addView(sb);
    }
    ScrollView sv = new ScrollView(app);
    sv.addView(list);
    root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

    Button close = new Button(app);
    close.setText("⚠ CLOSE ⚠");
    close.setTextColor(Color.WHITE);
    close.setBackground(box(0xFF5A0000, 0xFFFF3030, 16));
    close.setOnClickListener(new View.OnClickListener() {
      public void onClick(View v) { hidePanelOnly(); }
    });
    root.addView(close);

    int w = (int) (app.getResources().getDisplayMetrics().widthPixels * 0.92f);
    int h = (int) (app.getResources().getDisplayMetrics().heightPixels * 0.82f);
    WindowManager.LayoutParams p = lp(w, h, true);
    p.gravity = Gravity.CENTER;
    panel = root;
    wm.addView(root, p);
  }

  static void hidePanelOnly() {
    try {
      if (panel != null) { wm.removeView(panel); panel = null; }
    } catch (Throwable ignored) {}
  }
}
