package uz.aziz.fayl;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.widget.RemoteViews;
import java.io.File;
import java.util.*;

public class Widget extends AppWidgetProvider {
  public void onUpdate(Context c, AppWidgetManager m, int[] ids) { update(c); }
  static void update(Context c) {
    List<String> f = new ArrayList<>(new TreeSet<>(c.getSharedPreferences("p", 0).getStringSet("fav", new HashSet<>())));
    RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
    int[] ids = {R.id.w0, R.id.w1, R.id.w2};
    for (int k = 0; k < 3; k++) {
      String p = k < f.size() ? f.get(k) : null;
      v.setTextViewText(ids[k], p != null ? "📁 " + new File(p).getName() : k == 0 ? "Fayl Menejeri" : "");
      Intent i = new Intent(c, MainActivity.class).putExtra("path", p).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
      v.setOnClickPendingIntent(ids[k], PendingIntent.getActivity(c, k, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
    }
    AppWidgetManager.getInstance(c).updateAppWidget(new ComponentName(c, Widget.class), v);
  }
}
