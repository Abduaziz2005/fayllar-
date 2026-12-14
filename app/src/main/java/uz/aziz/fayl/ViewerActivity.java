package uz.aziz.fayl;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;

public class ViewerActivity extends Activity {
  static List<File> files = new ArrayList<>();
  int i; float scale = 1;
  FrameLayout box; View view; VideoView video; MediaController mc; TextView name;

  protected void onCreate(Bundle b) {
    super.onCreate(b);
    if (files.isEmpty()) { finish(); return; }
    LinearLayout root = new LinearLayout(this); root.setOrientation(1); root.setBackgroundColor(Color.BLACK);
    name = new TextView(this); name.setPadding(24,24,24,12); root.addView(name);
    box = new FrameLayout(this); root.addView(box, new LinearLayout.LayoutParams(-1,0,1));
    LinearLayout bar = new LinearLayout(this); root.addView(bar);
    String[] labels = {"◀ Oldingi", "➖", "➕", "Keyingi ▶"};
    for (int k = 0; k < 4; k++) {
      int n = k; Button x = new Button(this); x.setText(labels[k]); x.setAllCaps(false);
      x.setOnClickListener(v -> { if (n == 0) show(i-1); else if (n == 3) show(i+1); else zoom(n == 1 ? scale/1.5f : scale*1.5f); });
      bar.addView(x, new LinearLayout.LayoutParams(0,-2,1));
    }
    setContentView(root);
    ScaleGestureDetector pinch = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
      public boolean onScale(ScaleGestureDetector d) { zoom(scale * d.getScaleFactor()); return true; }
    });
    GestureDetector g = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
      public boolean onDown(MotionEvent e) { return true; }
      public boolean onScroll(MotionEvent a, MotionEvent c, float x, float y) { move(view.getTranslationX() - x, view.getTranslationY() - y); return true; }
      public boolean onDoubleTap(MotionEvent e) { zoom(scale > 1 ? 1 : 3); return true; }
      public boolean onSingleTapConfirmed(MotionEvent e) { if (video != null) { if (mc.isShowing()) mc.hide(); else mc.show(); } return true; }
      public boolean onFling(MotionEvent a, MotionEvent c, float x, float y) {
        if (scale == 1 && Math.abs(x) > 1000 && Math.abs(x) > Math.abs(y)) show(x < 0 ? i+1 : i-1);
        return true;
      }
    });
    box.setOnTouchListener((v,e) -> { pinch.onTouchEvent(e); if (!pinch.isInProgress()) g.onTouchEvent(e); return true; });
    show(getIntent().getIntExtra("i", 0));
  }

  void zoom(float s) { scale = Math.max(1, Math.min(8, s)); view.setScaleX(scale); view.setScaleY(scale); move(view.getTranslationX(), view.getTranslationY()); }
  void move(float x, float y) {
    float mx = view.getWidth() * (scale-1) / 2, my = view.getHeight() * (scale-1) / 2;
    view.setTranslationX(Math.max(-mx, Math.min(mx, x))); view.setTranslationY(Math.max(-my, Math.min(my, y)));
  }

  void show(int n) {
    i = (n + files.size()) % files.size(); scale = 1;
    File f = files.get(i);
    if (mc != null) mc.hide();
    if (video != null) video.stopPlayback();
    video = null; box.removeAllViews();
    name.setText((i+1) + " / " + files.size() + "  •  " + f.getName() + "  •  " + MainActivity.date(f.lastModified()));
    name.setTextColor(Color.WHITE);
    if (MainActivity.isVideo(f)) {
      video = new VideoView(this); view = video;
      box.addView(video, new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
      mc = new MediaController(this); mc.setAnchorView(box); video.setMediaController(mc);
      video.setVideoPath(f.getPath()); video.start();
    } else {
      ImageView img = new ImageView(this); view = img;
      box.addView(img, new FrameLayout.LayoutParams(-1,-1));
      try {
        if (Build.VERSION.SDK_INT >= 28) {
          Drawable d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(f), (dec, info, src) ->
            dec.setTargetSampleSize(Math.max(1, Math.max(info.getSize().getWidth(), info.getSize().getHeight()) / 2500)));
          img.setImageDrawable(d);
          if (d instanceof AnimatedImageDrawable) ((AnimatedImageDrawable) d).start();
        } else {
          BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; BitmapFactory.decodeFile(f.getPath(), o);
          o.inSampleSize = Math.max(1, Math.max(o.outWidth, o.outHeight) / 2500); o.inJustDecodeBounds = false;
          img.setImageBitmap(BitmapFactory.decodeFile(f.getPath(), o));
        }
      } catch (Exception e) { name.setText("Ochib bo'lmadi: " + f.getName()); }
    }
  }
  protected void onPause() { super.onPause(); if (video != null) video.pause(); }
}
