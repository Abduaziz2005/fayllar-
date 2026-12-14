package uz.aziz.fayl;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.webkit.MimeTypeMap;
import android.widget.*;
import androidx.core.content.FileProvider;
import java.io.*;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.zip.*;
import android.os.CancellationSignal;

public class MainActivity extends Activity {
  interface Job { String run() throws Exception; }
  interface Input { void ok(String s); }
  File home = Environment.getExternalStorageDirectory(), dir = home;
  List<File> items = new ArrayList<>(), found = null, clip = new ArrayList<>();
  Set<File> sel = new LinkedHashSet<>();
  boolean cut, hidden, desc;
  int sort;
  android.util.LruCache<String,android.graphics.Bitmap> thumbs = new android.util.LruCache<>(200);
  Set<String> asked = new HashSet<>();
  java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
  boolean gal, unlocked, viewing, counting;
  volatile boolean stop; long total, done, last; ProgressBar prog; TextView pct;
  LinearLayout crumbs; ListView list; List<Object> rows = new ArrayList<>();
  TextView title; Button act, paste; ArrayAdapter<File> ad;

  protected void onCreate(Bundle b) {
    super.onCreate(b);
    LinearLayout root = new LinearLayout(this); root.setOrientation(1);
    title = new TextView(this); title.setPadding(24,24,24,12); root.addView(title);
    HorizontalScrollView hs = new HorizontalScrollView(this); crumbs = new LinearLayout(this); hs.addView(crumbs); root.addView(hs);
    LinearLayout bar = new LinearLayout(this); root.addView(bar);
    button(bar,"⬆ Orqaga", v -> onBackPressed());
    button(bar,"➕ Yangi", v -> create());
    button(bar,"🔍", v -> ask("Qidirish (nom)", "", this::search));
    button(bar,"⋮ Menyu", v -> menu());
    list = new ListView(this);
    root.addView(list, new LinearLayout.LayoutParams(-1,0,1));
    LinearLayout bottom = new LinearLayout(this); root.addView(bottom);
    act = button(bottom,"", v -> { if (sel.isEmpty()) { sel.addAll(items); refresh(); } else actions(); });
    paste = button(bottom,"", v -> paste());
    setContentView(root);
    ad = new ArrayAdapter<File>(this, android.R.layout.simple_list_item_1, items) {
      public View getView(int i, View c, ViewGroup p) {
        TextView t = (TextView) super.getView(i,c,p);
        File f = getItem(i);
        t.setText((sel.contains(f) ? "✅ " : f.isDirectory() ? "📁 " : "📄 ") + f.getName() + "\n" + date(f.lastModified())
          + (f.isFile() ? "  •  " + size(f.length()) : "") + (found != null ? "\n" + f.getParent() : ""));
        android.graphics.Bitmap bm = thumbs.get(f.getPath());
        if (bm == null && isMedia(f) && asked.add(f.getPath())) thumb(f);
        t.setCompoundDrawablesWithIntrinsicBounds(bm == null ? null : new android.graphics.drawable.BitmapDrawable(getResources(), bm), null, null, null);
        t.setCompoundDrawablePadding(20); t.setTextSize(15); t.setBackgroundColor(sel.contains(f) ? 0x553388ff : 0);
        return t;
      }
    };
    list.setAdapter(ad);
    list.setOnItemClickListener((p,v,i,id) -> { if (!gal) tap(items.get(i)); });
    list.setOnItemLongClickListener((p,v,i,id) -> { if (!gal) toggle(items.get(i)); return true; });
    onNewIntent(getIntent());
    permission();
  }

  Button button(LinearLayout l, String s, View.OnClickListener c) {
    Button b = new Button(this); b.setText(s); b.setAllCaps(false); b.setOnClickListener(c);
    l.addView(b, new LinearLayout.LayoutParams(0,-2,1)); return b;
  }
  void permission() {
    if (Build.VERSION.SDK_INT >= 30) {
      if (!Environment.isExternalStorageManager())
        startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName())));
    } else if (checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE") != PackageManager.PERMISSION_GRANTED)
      requestPermissions(new String[]{"android.permission.WRITE_EXTERNAL_STORAGE"}, 1);
  }
  protected void onResume() { super.onResume(); viewing = false; load(); }
  public void onRequestPermissionsResult(int r, String[] p, int[] g) { load(); }
  public void onBackPressed() {
    if (!sel.isEmpty()) { sel.clear(); refresh(); }
    else if (found != null) { gal = false; found = null; load(); }
    else if (!roots().contains(dir)) go(dir.getParentFile());
    else super.onBackPressed();
  }
  void go(File d) {
    if (d.getPath().contains("/.Maxfiy") && !unlocked) { auth(() -> { unlocked = true; go(d); }); return; }
    if (!d.getPath().contains("/.Maxfiy")) unlocked = false;
    gal = false; dir = d; found = null; sel.clear(); load(); }
  void toggle(File f) { if (!sel.remove(f)) sel.add(f); refresh(); }

  void load() {
    items.clear();
    if (found != null) items.addAll(found);
    else { File[] a = dir.listFiles(); if (a != null) for (File f : a) if (hidden || !f.getName().startsWith(".")) items.add(f); }
    items.removeIf(f -> !f.exists());
    Comparator<File> c = sort == 1 ? Comparator.comparingLong(File::length)
      : sort == 2 ? Comparator.comparingLong(File::lastModified)
      : sort == 3 ? Comparator.comparing((File f) -> ext(f))
      : Comparator.comparing((File f) -> f.getName().toLowerCase());
    if (desc) c = c.reversed();
    items.sort(Comparator.comparing((File f) -> !f.isDirectory()).thenComparing(c));
    refresh();
  }
  void refresh() {
    title.setText((found != null ? "Natija: " + items.size() + " ta\n" : "") + "Bo'sh joy: " + size(dir.getUsableSpace()) + " / " + size(dir.getTotalSpace()));
    boolean all = sel.isEmpty() && found != null;
    act.setText(all ? "Hammasini belgilash (" + items.size() + ")" : "Amallar (" + sel.size() + ")");
    act.setEnabled(!sel.isEmpty() || (all && !items.isEmpty()));
    paste.setText("Qo'yish (" + clip.size() + ")"); paste.setEnabled(!clip.isEmpty());
    crumbs.removeAllViews();
    if (found == null) {
      File r = rootOf(dir);
      for (File d = dir; d != null; d = d.getParentFile()) {
        File x = d; Button c = new Button(this); c.setAllCaps(false);
        c.setText(d.equals(r) ? (r.equals(home) ? "Xotira" : "SD karta") : "› " + d.getName());
        c.setOnClickListener(v -> go(x)); crumbs.addView(c, 0);
        if (d.equals(r)) break;
      }
    }
    rows.clear();
    if (gal) {
      List<File> row = null; String day = "";
      for (File f : items) {
        String d = date(f.lastModified()).substring(0,10);
        if (!d.equals(day)) { rows.add(day = d); row = null; }
        if (row == null || row.size() == 3) rows.add(row = new ArrayList<>());
        row.add(f);
      }
    }
    BaseAdapter want = gal ? gad : ad;
    if (list.getAdapter() != want) list.setAdapter(want);
    want.notifyDataSetChanged();
  }

  List<File> roots() {
    List<File> r = new ArrayList<>(); r.add(home);
    for (File f : getExternalFilesDirs(null)) if (f != null) {
      File x = new File(f.getPath().split("/Android/")[0]); if (!r.contains(x)) r.add(x);
    }
    return r;
  }
  File rootOf(File f) { for (File r : roots()) if (f.getPath().startsWith(r.getPath())) return r; return home; }

  void pick(String t, String[] o, DialogInterface.OnClickListener c) { new AlertDialog.Builder(this).setTitle(t).setItems(o,c).show(); }
  void ask(String t, String def, Input in) {
    EditText e = new EditText(this); e.setText(def);
    new AlertDialog.Builder(this).setTitle(t).setView(e).setPositiveButton("OK", (d,w) -> in.ok(e.getText().toString().trim())).setNegativeButton("Bekor", null).show();
  }
  void msg(String s) { new AlertDialog.Builder(this).setMessage(s).setPositiveButton("OK", null).show(); }
  void bg(Job j) {
    total = done = 0; stop = false;
    LinearLayout l = new LinearLayout(this); l.setOrientation(1); l.setPadding(40,30,40,0);
    prog = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); prog.setIndeterminate(true);
    pct = new TextView(this); pct.setText("Bajarilmoqda..."); l.addView(prog); l.addView(pct);
    AlertDialog p = new AlertDialog.Builder(this).setView(l).setCancelable(false).setNegativeButton("Bekor qilish", null).show();
    p.getButton(-2).setOnClickListener(v -> stop = true);
    new Thread(() -> {
      String r;
      try { r = j.run(); } catch (Exception e) { r = stop ? "Bekor qilindi" : "Xato: " + e.getMessage(); }
      String out = r;
      runOnUiThread(() -> { counting = false; p.dismiss(); sel.clear(); load(); if (out != null) msg(out); });
    }).start();
  }
  void tick(long n) throws IOException {
    if (stop) throw new IOException("Bekor qilindi");
    done += n; long now = System.currentTimeMillis();
    if (total > 0 && now - last > 200) {
      last = now; int v = (int) Math.min(100, done * 100 / total);
      runOnUiThread(() -> { prog.setIndeterminate(false); prog.setProgress(v); pct.setText(v + "%"); });
    }
  }

  void menu() {
    pick("Menyu", new String[]{"Saralash", "Tartibni teskari qilish", "Yashirin fayllar", "Hammasini belgilash", "Xotira / SD karta", "Tezkor papkalar", "Chiqindi qutisi", "Ruxsat berish", "Barcha rasm va videolar", "Filtr", "Bir xil fayllar", "Maxfiy papka", "Sevimlilar"}, (d,i) -> {
      if (i == 0) pick("Saralash", new String[]{"Nom","Hajm","Sana","Turi"}, (x,k) -> { sort = k; load(); });
      if (i == 1) { desc = !desc; load(); }
      if (i == 2) { hidden = !hidden; load(); }
      if (i == 3) { sel.addAll(items); refresh(); }
      if (i == 4) { List<File> r = roots(); pick("Xotira", r.stream().map(File::getPath).toArray(String[]::new), (x,k) -> go(r.get(k))); }
      if (i == 5) { String[] n = {"Download","DCIM","Pictures","Documents","Music","Movies"}; pick("Papka", n, (x,k) -> go(new File(home,n[k]))); }
      if (i == 6) { File t = new File(rootOf(dir), ".Chiqindi"); t.mkdirs(); go(t); }
      if (i == 7) permission();
      if (i == 8) media(f -> true);
      if (i == 9) filter();
      if (i == 10) dups();
      if (i == 11) go(vault());
      if (i == 12) favorites();
    });
  }
  void media(java.util.function.Predicate<File> ok) {
    bg(() -> {
      List<File> r = new ArrayList<>();
      for (File x : roots()) collect(x, r);
      r.removeIf(ok.negate());
      found = r; gal = true; sort = 2; desc = true;
      return r.isEmpty() ? "Hech narsa topilmadi" : null;
    });
  }
  void collect(File d, List<File> r) {
    File[] c = d.listFiles(); if (c != null) for (File f : c) {
      String n = f.getName();
      if (stop) return;
      if (n.equals(".Chiqindi") || n.equals(".Maxfiy") || (!hidden && n.startsWith("."))) continue;
      if (f.isDirectory()) collect(f, r); else if (isMedia(f)) r.add(f);
    }
  }
  void filter() {
    LinearLayout l = new LinearLayout(this); l.setOrientation(1);
    Spinner[] sp = new Spinner[2];
    String[][] o = {{"Rasm va video","Faqat rasm","Faqat video"}, {"Hamma joy","WhatsApp","Telegram"}};
    for (int k = 0; k < 2; k++) { sp[k] = new Spinner(this); sp[k].setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, o[k])); l.addView(sp[k]); }
    String[] h = {"Sanadan (2026-01-31)", "Sanagacha (2026-12-31)", "N kundan eski (10)", "Kamida necha MB"};
    EditText[] e = new EditText[4];
    for (int k = 0; k < 4; k++) { e[k] = new EditText(this); e[k].setHint(h[k]); l.addView(e[k]); }
    ScrollView sv = new ScrollView(this); sv.addView(l);
    new AlertDialog.Builder(this).setTitle("Filtr").setView(sv).setNegativeButton("Bekor", null).setPositiveButton("Ko'rsatish", (d,w) -> {
      try {
        String[] v = new String[4]; for (int k = 0; k < 4; k++) v[k] = e[k].getText().toString().trim();
        SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd", Locale.US); df.setLenient(false);
        long from = v[0].isEmpty() ? 0 : df.parse(v[0]).getTime();
        long to = v[1].isEmpty() ? Long.MAX_VALUE : df.parse(v[1]).getTime() + 86399999L;
        if (!v[2].isEmpty()) to = Math.min(to, System.currentTimeMillis() - Long.parseLong(v[2]) * 86400000L);
        long min = v[3].isEmpty() ? 0 : Long.parseLong(v[3]) << 20, end = to;
        int type = sp[0].getSelectedItemPosition(), src = sp[1].getSelectedItemPosition();
        media(f -> f.lastModified() >= from && f.lastModified() <= end && f.length() >= min
          && (type == 0 || isVideo(f) == (type == 2)) && (src == 0 || f.getPath().toLowerCase().contains(o[1][src].toLowerCase())));
      } catch (Exception x) { msg("Sana yoki son noto'g'ri"); }
    }).show();
  }

  void dups() {
    File from = dir;
    bg(() -> {
      Map<Long,List<File>> by = new HashMap<>(); walk(from, by);
      for (List<File> g : by.values()) if (g.size() > 1) for (File f : g) total += f.length();
      List<File> extra = new ArrayList<>(); long sum = 0;
      for (List<File> g : by.values()) if (g.size() > 1) {
        g.sort(Comparator.comparingLong(File::lastModified));
        Set<String> seen = new HashSet<>();
        for (File f : g) if (!seen.add(hash(f))) { extra.add(f); sum += f.length(); }
      }
      found = extra; gal = false;
      return extra.size() + " ta ortiqcha nusxa (" + size(sum) + "). Har guruhdan eng eskisi ro'yxatga kirmadi.";
    });
  }
  void walk(File d, Map<Long,List<File>> by) throws IOException {
    File[] c = d.listFiles(); if (c != null) for (File f : c) {
      tick(0);
      if (f.getName().startsWith(".") || f.equals(new File(home, "Android"))) continue;
      if (f.isDirectory()) walk(f, by); else if (f.length() > 0) by.computeIfAbsent(f.length(), k -> new ArrayList<>()).add(f);
    }
  }
  String hash(File f) throws Exception {
    MessageDigest m = MessageDigest.getInstance("SHA-256"); byte[] b = new byte[65536];
    try (InputStream in = new FileInputStream(f)) { for (int n; (n = in.read(b)) > 0;) { m.update(b,0,n); tick(n); } }
    return Arrays.toString(m.digest());
  }

  BaseAdapter gad = new BaseAdapter() {
    public int getCount() { return rows.size(); }
    public Object getItem(int i) { return rows.get(i); }
    public long getItemId(int i) { return i; }
    public View getView(int i, View old, ViewGroup parent) {
      Context c = MainActivity.this;
      if (rows.get(i) instanceof String) {
        String day = (String) rows.get(i);
        TextView t = new TextView(c); t.setText(day + "   (kunni belgilash)"); t.setPadding(24,28,24,12);
        t.setOnClickListener(v -> { for (File f : items) if (date(f.lastModified()).startsWith(day)) sel.add(f); refresh(); });
        return t;
      }
      LinearLayout l = new LinearLayout(c);
      int w = parent.getWidth() / 3;
      for (Object item : (List<?>) rows.get(i)) {
        File f = (File) item;
        android.graphics.Bitmap bm = thumbs.get(f.getPath());
        if (bm == null && asked.add(f.getPath())) thumb(f);
        FrameLayout cell = new FrameLayout(c); cell.setPadding(3,3,3,3);
        ImageView img = new ImageView(c); img.setScaleType(ImageView.ScaleType.CENTER_CROP); img.setImageBitmap(bm); cell.addView(img, -1, -1);
        TextView mark = new TextView(c); mark.setTextSize(20); mark.setText((sel.contains(f) ? "✅" : "") + (isVideo(f) ? "▶" : "")); cell.addView(mark);
        cell.setOnClickListener(v -> tap(f));
        cell.setOnLongClickListener(v -> { toggle(f); return true; });
        l.addView(cell, w, w);
      }
      return l;
    }
  };
  void tap(File f) {
    if (!sel.isEmpty()) toggle(f);
    else if (f.isDirectory()) go(f);
    else if (isMedia(f)) {
      ViewerActivity.files = new ArrayList<>();
      for (File x : items) if (isMedia(x)) ViewerActivity.files.add(x);
      viewing = true;
      startActivity(new Intent(this, ViewerActivity.class).putExtra("i", ViewerActivity.files.indexOf(f)));
    } else if (f.getName().toLowerCase().matches(".*\\.(txt|md|json|xml|csv|log|py|java|html|css|js)") && f.length() < 200000) edit(f);
    else open(f);
  }

  SharedPreferences prefs() { return getSharedPreferences("p", 0); }
  File vault() {
    File v = new File(rootOf(dir), ".Maxfiy"); v.mkdirs();
    try { new File(v, ".nomedia").createNewFile(); } catch (IOException e) { }
    return v;
  }
  void auth(Runnable ok) {
    String saved = prefs().getString("pin", null);
    EditText e = new EditText(this); e.setInputType(18);
    AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(saved == null ? "Yangi PIN (kamida 4 raqam)" : "PIN").setView(e)
      .setPositiveButton("OK", (d,w) -> {
        String pin = e.getText().toString();
        String h = UUID.nameUUIDFromBytes(pin.getBytes()).toString();
        if (saved == null && pin.length() >= 4) { prefs().edit().putString("pin", h).apply(); ok.run(); }
        else if (h.equals(saved)) ok.run(); else msg("Noto'g'ri PIN");
      });
    if (saved != null && Build.VERSION.SDK_INT >= 28) b.setNeutralButton("Barmoq izi", (d,w) ->
      new android.hardware.biometrics.BiometricPrompt.Builder(this).setTitle("Maxfiy papka")
        .setNegativeButton("Bekor", getMainExecutor(), (x,y) -> { }).build()
        .authenticate(new CancellationSignal(), getMainExecutor(), new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
          public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult r) { ok.run(); }
        }));
    b.show();
  }
  protected void onStop() {
    super.onStop();
    if (!viewing) { unlocked = false; if (dir.getPath().contains("/.Maxfiy")) { dir = home; found = null; gal = false; sel.clear(); } }
  }
  protected void onNewIntent(Intent in) {
    super.onNewIntent(in);
    String p = in.getStringExtra("path");
    if (p != null && new File(p).isDirectory()) go(new File(p));
  }
  void favorites() {
    Set<String> set = new TreeSet<>(prefs().getStringSet("fav", new HashSet<>()));
    List<String> o = new ArrayList<>(set); int n = o.size();
    o.add(set.contains(dir.getPath()) ? "➖ Shu papkani olib tashlash" : "➕ Shu papkani qo'shish");
    pick("Sevimlilar", o.toArray(new String[0]), (d,k) -> {
      if (k < n) { go(new File(o.get(k))); return; }
      if (!set.remove(dir.getPath())) set.add(dir.getPath());
      prefs().edit().putStringSet("fav", set).commit(); Widget.update(this);
    });
  }
  static boolean isVideo(File f) { return ext(f).matches("mp4|mkv|webm|3gp|avi|mov|m4v|ts"); }
  static boolean isMedia(File f) { return f.isFile() && (isVideo(f) || ext(f).matches("jpe?g|png|gif|webp|bmp|heic|heif")); }
  void thumb(File f) {
    pool.execute(() -> {
      android.graphics.Bitmap b;
      if (isVideo(f)) b = ThumbnailUtils.createVideoThumbnail(f.getPath(), 3);
      else {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true; android.graphics.BitmapFactory.decodeFile(f.getPath(), o);
        o.inSampleSize = Math.max(1, Math.min(o.outWidth, o.outHeight) / 150); o.inJustDecodeBounds = false;
        b = android.graphics.BitmapFactory.decodeFile(f.getPath(), o);
      }
      if (b == null) return;
      android.graphics.Bitmap small = ThumbnailUtils.extractThumbnail(b, 150, 150);
      runOnUiThread(() -> { thumbs.put(f.getPath(), small); asked.remove(f.getPath()); ad.notifyDataSetChanged(); gad.notifyDataSetChanged(); });
    });
  }
  void create() {
    pick("Yangi", new String[]{"Papka","Matn fayli"}, (d,i) -> ask("Nomi", i == 0 ? "Yangi papka" : "yangi.txt", n -> {
      File f = new File(dir,n);
      try { if (n.isEmpty() || n.contains("/") || !(i == 0 ? f.mkdir() : f.createNewFile())) msg("Yaratib bo'lmadi"); }
      catch (IOException e) { msg(e.getMessage()); }
      load();
    }));
  }

  void actions() {
    List<File> s = new ArrayList<>(sel);
    pick(s.size() + " ta tanlandi", new String[]{"Nusxalash","Kesish","O'chirish","Nomini o'zgartirish","Sanasini o'zgartirish","ZIP qilish","ZIP ochish","Ulashish","Ma'lumot","Boshqa dasturda ochish","Maxfiyga ko'chirish"}, (d,i) -> {
      if (i < 2) { clip = s; cut = i == 1; sel.clear(); refresh(); }
      if (i == 2) delete(s);
      if (i == 3) rename(s);
      if (i == 4) redate(s);
      if (i == 5) ask("ZIP nomi", s.get(0).getName() + ".zip", n -> bg(() -> {
        File out = unique(new File(s.get(0).getParentFile(), n));
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(out))) { for (File f : s) zip(z,f,f.getName(),out); }
        return "Tayyor: " + out.getName();
      }));
      if (i == 6) bg(() -> { for (File f : s) unzip(f); return "Ochildi"; });
      if (i == 7) share(s);
      if (i == 8) info(s);
      if (i == 9) open(s.get(0));
      if (i == 10) auth(() -> { File v = vault(); bg(() -> { for (File f : s) move(f, unique(new File(v, f.getName()))); return "Yashirildi"; }); });
    });
  }
  void delete(List<File> s) {
    long[] r = new long[2];
    bg(() -> {
      for (File f : s) { tick(0); count(f, r); }
      runOnUiThread(() -> new AlertDialog.Builder(this)
        .setTitle(r[1] + " ta fayl, " + size(r[0])).setMessage("Butunlay o'chirilsa " + size(r[0]) + " bo'shaydi.")
        .setPositiveButton("Chiqindiga", (d,w) -> bg(() -> {
          total = s.size();
          for (File f : s) { tick(1); File t = new File(rootOf(f), ".Chiqindi"); t.mkdirs(); move(f, unique(new File(t, f.getName()))); }
          return null;
        }))
        .setNeutralButton("Butunlay", (d,w) -> bg(() -> {
          total = r[1]; counting = true;
          for (File f : s) { remove(f); scan(f); }
          return "O'chirildi";
        }))
        .setNegativeButton("Bekor", null).show());
      return null;
    });
  }
  void rename(List<File> s) {
    boolean one = s.size() == 1;
    ask(one ? "Yangi nom" : "Umumiy nom (nom_1, nom_2...)", one ? s.get(0).getName() : "fayl", n -> bg(() -> {
      if (n.isEmpty() || n.contains("/")) return "Noto'g'ri nom";
      int k = 1, bad = 0;
      for (File f : s) {
        String e = f.isFile() && !ext(f).isEmpty() ? "." + ext(f) : "";
        File to = new File(f.getParentFile(), one ? n : n + "_" + k++ + e);
        if (to.equals(f)) continue;
        if ((to.exists() && !to.getName().equalsIgnoreCase(f.getName())) || !f.renameTo(to)) bad++; else scan(f,to);
      }
      return bad == 0 ? null : bad + " ta fayl nomlanmadi (nom band yoki ruxsat yo'q)";
    }));
  }
  void redate(List<File> s) {
    ask("Sana (yyyy-MM-dd HH:mm)", date(s.get(0).lastModified()), v -> bg(() -> {
      SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US); in.setLenient(false);
      Date d = in.parse(v);
      int bad = 0;
      for (File f : s) {
        if (f.getName().toLowerCase().matches(".*\\.jpe?g")) try {
          ExifInterface x = new ExifInterface(f.getPath());
          String t = new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(d);
          x.setAttribute(ExifInterface.TAG_DATETIME, t);
          x.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, t);
          x.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, t);
          x.saveAttributes();
        } catch (IOException e) { bad++; }
        if (!f.setLastModified(d.getTime())) bad++;
        scan(f);
      }
      return bad == 0 ? "Sana o'zgartirildi" : bad + " ta xato (telefon ruxsat bermadi)";
    }));
  }
  void paste() {
    File to = dir; List<File> s = new ArrayList<>(clip); boolean m = cut;
    bg(() -> {
      long[] n = new long[2]; for (File f : s) count(f, n); total = n[0];
      for (File f : s) {
        if ((to.getCanonicalPath() + "/").startsWith(f.getCanonicalPath() + "/")) throw new IOException("Papkani o'z ichiga qo'yib bo'lmaydi");
        if (m && to.equals(f.getParentFile())) continue;
        File t = unique(new File(to, f.getName()));
        long[] one = new long[2]; count(f, one); long before = done;
        if (m) move(f,t); else copy(f,t);
        tick(Math.max(0, one[0] - (done - before)));
        scan(t);
      }
      if (m) clip = new ArrayList<>();
      return "Tayyor";
    });
  }

  void copy(File a, File b) throws IOException {
    tick(0);
    if (a.isDirectory()) {
      File[] c = a.listFiles();
      if (c == null || (!b.mkdirs() && !b.isDirectory())) throw new IOException("Papka: " + a.getName());
      for (File f : c) copy(f, new File(b, f.getName()));
    } else {
      boolean ok = false; byte[] buf = new byte[65536];
      try (InputStream in = new FileInputStream(a); OutputStream out = new FileOutputStream(b)) {
        for (int n; (n = in.read(buf)) > 0;) { out.write(buf,0,n); tick(n); }
        ok = true;
      } finally { if (!ok) b.delete(); }
    }
    b.setLastModified(a.lastModified());
  }
  void remove(File f) throws IOException {
    if (f.isDirectory() && !Files.isSymbolicLink(f.toPath())) { File[] c = f.listFiles(); if (c != null) for (File x : c) remove(x); }
    if (!f.delete()) throw new IOException("O'chmadi: " + f.getName());
    if (counting && !f.isDirectory()) tick(1);
  }
  void move(File a, File b) throws IOException { if (!a.renameTo(b)) { copy(a,b); remove(a); } scan(a,b); }
  static File unique(File f) {
    String n = f.getName(); int p = f.isDirectory() ? -1 : n.lastIndexOf('.');
    String base = p > 0 ? n.substring(0,p) : n, e = p > 0 ? n.substring(p) : "";
    for (int i = 1; f.exists(); i++) f = new File(f.getParentFile(), base + " (" + i + ")" + e);
    return f;
  }
  void zip(ZipOutputStream z, File f, String name, File out) throws IOException {
    if (f.equals(out)) return;
    tick(0);
    if (f.isDirectory()) {
      z.putNextEntry(new ZipEntry(name + "/"));
      File[] c = f.listFiles(); if (c != null) for (File x : c) zip(z, x, name + "/" + x.getName(), out);
    } else { ZipEntry e = new ZipEntry(name); e.setTime(f.lastModified()); z.putNextEntry(e); Files.copy(f.toPath(), z); }
  }
  void unzip(File f) throws IOException {
    File out = unique(new File(f.getParentFile(), f.getName().replaceFirst("(?i)\\.zip$", "") + "_ochilgan"));
    try (ZipFile z = new ZipFile(f)) {
      for (ZipEntry e : Collections.list(z.entries())) {
        File t = new File(out, e.getName());
        if (!t.getCanonicalPath().startsWith(out.getCanonicalPath() + "/")) throw new IOException("Xavfli ZIP");
        if (e.isDirectory()) t.mkdirs();
        else { t.getParentFile().mkdirs(); try (InputStream in = z.getInputStream(e)) { Files.copy(in, t.toPath()); } }
      }
    }
  }

  void info(List<File> s) {
    bg(() -> {
      long[] r = new long[2]; for (File f : s) count(f,r);
      String t = "Fayllar: " + r[1] + "\nHajm: " + size(r[0]);
      if (s.size() == 1) {
        File f = s.get(0); t += "\nYo'l: " + f.getPath() + "\nO'zgartirilgan: " + date(f.lastModified());
        if (f.isFile()) {
          MessageDigest m = MessageDigest.getInstance("SHA-256"); byte[] b = new byte[65536];
          try (InputStream in = new FileInputStream(f)) { for (int n; (n = in.read(b)) > 0;) m.update(b,0,n); }
          t += "\nSHA-256: " + String.format("%064x", new java.math.BigInteger(1, m.digest()));
        }
      }
      return t;
    });
  }
  static void count(File f, long[] r) {
    if (f.isFile()) { r[0] += f.length(); r[1]++; }
    File[] c = f.listFiles(); if (c != null) for (File x : c) count(x,r);
  }
  void search(String q) {
    File from = dir;
    bg(() -> { List<File> r = new ArrayList<>(); find(from, q.toLowerCase(), r); found = r; gal = false; return null; });
  }
  void find(File d, String q, List<File> r) {
    File[] c = d.listFiles(); if (c != null) for (File f : c) {
      if (r.size() >= 1000) return;
      if (f.getName().equals(".Maxfiy") || (!hidden && f.getName().startsWith("."))) continue;
      if (f.getName().toLowerCase().contains(q)) r.add(f);
      if (f.isDirectory()) find(f,q,r);
    }
  }
  void edit(File f) {
    try {
      EditText e = new EditText(this); e.setText(new String(Files.readAllBytes(f.toPath()), "UTF-8"));
      new AlertDialog.Builder(this).setTitle(f.getName()).setView(e).setPositiveButton("Saqlash", (d,w) -> {
        try { Files.write(f.toPath(), e.getText().toString().getBytes("UTF-8")); } catch (IOException x) { msg(x.getMessage()); }
        load();
      }).setNegativeButton("Yopish", null).show();
    } catch (IOException x) { msg(x.getMessage()); }
  }
  Uri uri(File f) { return FileProvider.getUriForFile(this, "uz.aziz.fayl.fp", f); }
  static String mime(File f) { String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext(f)); return m == null ? "*/*" : m; }
  void open(File f) {
    if (f.isDirectory()) { go(f); return; }
    try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri(f), mime(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
    catch (Exception e) { msg("Ochadigan dastur topilmadi"); }
  }
  void share(List<File> s) {
    ArrayList<Uri> u = new ArrayList<>(); for (File f : s) if (f.isFile()) u.add(uri(f));
    if (u.isEmpty()) { msg("Fayl tanlang (papkani avval ZIP qiling)"); return; }
    Intent i = new Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    startActivity(Intent.createChooser(i, "Ulashish"));
  }
  void scan(File... f) { String[] p = new String[f.length]; for (int i = 0; i < f.length; i++) p[i] = f[i].getPath(); MediaScannerConnection.scanFile(this, p, null, null); }
  static String ext(File f) { String n = f.getName(); int p = n.lastIndexOf('.'); return p < 0 ? "" : n.substring(p+1).toLowerCase(); }
  static String date(long t) { return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(t)); }
  static String size(long b) {
    return b < 1024 ? b + " B" : b < 1<<20 ? b/1024 + " KB" : b < 1<<30 ? String.format("%.1f MB", b/1048576.0) : String.format("%.2f GB", b/1073741824.0);
  }
}
