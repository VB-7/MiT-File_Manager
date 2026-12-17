package com.fv7.tools;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.appinventor.components.annotations.DesignerComponent;
import com.google.appinventor.components.annotations.PropertyCategory;
import com.google.appinventor.components.annotations.SimpleEvent;
import com.google.appinventor.components.annotations.SimpleFunction;
import com.google.appinventor.components.annotations.SimpleObject;
import com.google.appinventor.components.annotations.SimpleProperty;
import com.google.appinventor.components.common.ComponentCategory;
import com.google.appinventor.components.runtime.AndroidNonvisibleComponent;
import com.google.appinventor.components.runtime.AndroidViewComponent;
import com.google.appinventor.components.runtime.ComponentContainer;
import com.google.appinventor.components.runtime.util.AsynchUtil;
import com.google.appinventor.components.runtime.util.YailList;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

@DesignerComponent(
    version = 1,
    description = "Tools_List V2: daftar virtual yang dapat digulir "
        + "untuk ribuan baris tanpa membentuk ribuan view sekaligus; "
        + "hanya baris tampak (plus cadangan) yang hidup dan baris "
        + "yang keluar layar didaur ulang. Tiap baris berbentuk list "
        + "[ImageSource, Title, Subtitle]; ImageSource adalah sumber "
        + "universal seperti Tools_Image atau kosong untuk tanpa "
        + "thumbnail. Semua indeks baris 1-based. Data hanya hidup "
        + "di memori selama proses. Ukuran daftar: -1 = match parent, "
        + "-2 = wrap content. Id bebas dari CreateUniqueId Tools_Base.",
    category = ComponentCategory.EXTENSION,
    nonVisible = true,
    androidMinSdk = 21,
    iconName = "aiwebres/tools_list.jpg",
    helpUrl = "https://github.com/VB-7/MiT-File_Manager")
@SimpleObject(external = true)
public class Tools_List extends AndroidNonvisibleComponent {

  private static final String OP = "List";

  private final Context context;

  private static final Object lock = new Object();
  private static final HashMap<Integer, ListHolder> holders =
      new HashMap<Integer, ListHolder>();
  private static final ArrayList<Integer> order = new ArrayList<Integer>();
  private static final HashMap<String, Bitmap> bmpCache =
      new HashMap<String, Bitmap>();

  private static final class ListHolder {
    int id;
    ScrollView scroll;
    FrameLayout inner;
    final ArrayList<String[]> rows = new ArrayList<String[]>();
    int[] heights = new int[0];
    int rowHeightPx = 0;
    final ArrayList<RowView> pool = new ArrayList<RowView>();
    ViewTreeObserver.OnScrollChangedListener scrollListener = null;
    boolean refreshing = false;
    ListHolder(int id) {
      this.id = id;
    }
  }

  private final class RowView extends LinearLayout {
    ListHolder holder;
    int boundIndex = -1;
    String boundSource = "";
    final ImageView thumb;
    final TextView titleTv;
    final TextView subTv;

    RowView(ListHolder h) {
      super(context);
      holder = h;
      setOrientation(LinearLayout.HORIZONTAL);
      int pad = dp(12);
      setPadding(pad, dp(10), pad, dp(10));
      setBackgroundColor(0xFFFFFFFF);
      thumb = new ImageView(context);
      int th = dp(56);
      LinearLayout.LayoutParams tp =
          new LinearLayout.LayoutParams(th, th);
      tp.rightMargin = dp(12);
      thumb.setLayoutParams(tp);
      thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
      thumb.setVisibility(View.GONE);
      addView(thumb);
      LinearLayout texts = new LinearLayout(context);
      texts.setOrientation(LinearLayout.VERTICAL);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
          LayoutParams.WRAP_CONTENT, 1.0f);
      texts.setLayoutParams(lp);
      titleTv = new TextView(context);
      titleTv.setTextSize(16);
      titleTv.setTextColor(0xFF212121);
      texts.addView(titleTv);
      subTv = new TextView(context);
      subTv.setTextSize(13);
      subTv.setTextColor(0xFF757575);
      texts.addView(subTv);
      addView(texts);
      setClickable(true);
      setOnClickListener(new OnClickListener() {
        public void onClick(View v) {
          fireRowClick(false);
        }
      });
      setOnLongClickListener(new OnLongClickListener() {
        public boolean onLongClick(View v) {
          fireRowClick(true);
          return true;
        }
      });
    }

    void fireRowClick(boolean longClick) {
      ListHolder h = holder;
      if (h == null || boundIndex < 0 || boundIndex >= h.rows.size()) {
        return;
      }
      YailList copy = rowToYail(h.rows.get(boundIndex));
      if (longClick) {
        ListItemLongClicked(h.id, boundIndex + 1, copy);
      } else {
        ListItemClicked(h.id, boundIndex + 1, copy);
      }
    }
  }

  public Tools_List(ComponentContainer container) {
    super(container.$form());
    this.context = container.$context();
  }

  private int dp(float v) {
    float d = context.getResources().getDisplayMetrics().density;
    return Math.max(1, Math.round(v * d));
  }

  private View viewOfQuiet(AndroidViewComponent comp) {
    if (comp == null) {
      return null;
    }
    try {
      return comp.getView();
    } catch (Exception e) {
      return null;
    }
  }

  private static String errMsg(Exception e, String fallback) {
    String m = e == null ? null : e.getMessage();
    return m == null || m.length() == 0 ? fallback : m;
  }

  private static int sizeParam(long v) {
    if (v == -1) {
      return ViewGroup.LayoutParams.MATCH_PARENT;
    }
    if (v < 0) {
      return ViewGroup.LayoutParams.WRAP_CONTENT;
    }
    return v > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) v;
  }

  private ListHolder holderOf(int id) {
    synchronized (lock) {
      return holders.get(Integer.valueOf(id));
    }
  }

  private static YailList rowToYail(String[] row) {
    YailList out = new YailList();
    for (int i = 0; i < 3; i = i + 1) {
      String s = row != null && i < row.length ? row[i] : "";
      out.add(s == null ? "" : s);
    }
    return out;
  }

  private static String cellString(Object x) {
    return x == null ? "" : String.valueOf(x);
  }

  private static String[] parseRow(Object row) {
    String[] out = new String[] { "", "", "" };
    if (row instanceof YailList) {
      Object[] cells = ((YailList) row).toArray();
      for (int i = 0; i < 3 && i < cells.length; i = i + 1) {
        out[i] = cellString(cells[i]);
      }
    } else if (row instanceof List) {
      List<?> cells = (List<?>) row;
      for (int i = 0; i < 3 && i < cells.size(); i = i + 1) {
        out[i] = cellString(cells.get(i));
      }
    } else if (row != null) {
      out[1] = cellString(row);
    }
    return out;
  }

  private static ArrayList<String[]> parseRows(Object rows) {
    ArrayList<String[]> out = new ArrayList<String[]>();
    if (rows instanceof YailList) {
      for (Object r : ((YailList) rows).toArray()) {
        out.add(parseRow(r));
      }
    } else if (rows instanceof List) {
      for (Object r : (List<?>) rows) {
        out.add(parseRow(r));
      }
    } else if (rows != null) {
      out.add(parseRow(rows));
    }
    return out;
  }

  // ================= sumber gambar baris =================

  private static void closeQuiet(InputStream in) {
    try {
      if (in != null) {
        in.close();
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  private byte[] loadSourceBytes(String source) throws Exception {
    String s = Shared.clean(source == null ? "" : source);
    if (s.length() == 0) {
      return null;
    }
    if (Shared.isAssetPath(s)) {
      InputStream in = context.getAssets().open(Shared.assetName(s));
      try {
        return Shared.readAll(in);
      } finally {
        closeQuiet(in);
      }
    }
    if (s.startsWith("file://")) {
      s = s.substring(7);
    }
    if (Shared.isRemotePath(s)) {
      HttpURLConnection c =
          (HttpURLConnection) new URL(s).openConnection();
      c.setInstanceFollowRedirects(true);
      c.setConnectTimeout(15000);
      c.setReadTimeout(30000);
      int code = c.getResponseCode();
      if (code < 200 || code >= 300) {
        try {
          c.disconnect();
        } catch (Exception e) {
          // abaikan
        }
        return null;
      }
      InputStream in = c.getInputStream();
      try {
        return Shared.readAll(in);
      } finally {
        closeQuiet(in);
        try {
          c.disconnect();
        } catch (Exception e) {
          // abaikan
        }
      }
    }
    File f = Shared.resolveRooted(s);
    if (f != null && f.exists() && f.isFile()) {
      if (!Shared.ensurePermission(form, activityOf(),
          Shared.PERM_READ_STORAGE)) {
        return null;
      }
      InputStream in = new FileInputStream(f);
      try {
        return Shared.readAll(in);
      } finally {
        closeQuiet(in);
      }
    }
    try {
      byte[] decoded = Base64.decode(s, Base64.DEFAULT);
      if (decoded != null && decoded.length > 0) {
        return decoded;
      }
    } catch (Exception e) {
      // bukan base64
    }
    return null;
  }

  private android.app.Activity activityOf() {
    return (android.app.Activity) context;
  }

  private static Bitmap decodeSampled(byte[] data) {
    try {
      BitmapFactory.Options o = new BitmapFactory.Options();
      o.inJustDecodeBounds = true;
      BitmapFactory.decodeByteArray(data, 0, data.length, o);
      int sample = 1;
      while (((o.outWidth / sample) > 256
          || (o.outHeight / sample) > 256) && sample < 16) {
        sample = sample * 2;
      }
      BitmapFactory.Options o2 = new BitmapFactory.Options();
      o2.inSampleSize = sample;
      return BitmapFactory.decodeByteArray(data, 0, data.length, o2);
    } catch (Exception e) {
      return null;
    }
  }

  private void startImageLoad(final RowView rv, final String src) {
    AsynchUtil.runAsynchronously(new Runnable() {
      public void run() {
        Bitmap bmp = null;
        try {
          byte[] data = loadSourceBytes(src);
          if (data != null && data.length > 0) {
            bmp = decodeSampled(data);
          }
        } catch (Exception e) {
          bmp = null;
        }
        if (bmp == null) {
          return;
        }
        synchronized (bmpCache) {
          if (bmpCache.size() > 200) {
            bmpCache.clear();
          }
          bmpCache.put(src, bmp);
        }
        final Bitmap fBmp = bmp;
        try {
          rv.post(new Runnable() {
            public void run() {
              if (src.equals(rv.boundSource) && rv.boundIndex >= 0) {
                rv.thumb.setImageBitmap(fBmp);
              }
            }
          });
        } catch (Exception e) {
          // abaikan
        }
      }
    });
  }

  // ================= buat/hapus daftar =================

  @SimpleFunction(description = "CALL: Membuat daftar virtual di "
      + "dalam Container seluas Height x Width (-1 = match parent, "
      + "-2 = wrap content). Container bukan ViewGroup = "
      + "ErrorOccurred dan UniqueId tidak terdaftar.")
  public void CreateList(int uniqueId, AndroidViewComponent container,
      long height, long width) {
    if (uniqueId < 1) {
      Shared.err(this, OP, uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    synchronized (lock) {
      if (holders.containsKey(Integer.valueOf(uniqueId))) {
        Shared.err(this, OP, uniqueId, "ID " + uniqueId
            + " sudah terdaftar di keluarga List");
        return;
      }
    }
    View cv = viewOfQuiet(container);
    if (cv == null || !(cv instanceof ViewGroup)) {
      Shared.err(this, OP, uniqueId,
          "CreateList: container bukan ViewGroup");
      return;
    }
    final ListHolder h = new ListHolder(uniqueId);
    ScrollView sv = new ScrollView(context);
    FrameLayout inner = new FrameLayout(context);
    inner.setLayoutParams(new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, 0));
    sv.addView(inner);
    sv.setLayoutParams(new ViewGroup.LayoutParams(
        sizeParam(width), sizeParam(height)));
    h.scroll = sv;
    h.inner = inner;
    h.scrollListener = new ViewTreeObserver.OnScrollChangedListener() {
      public void onScrollChanged() {
        refreshWindow(h);
      }
    };
    sv.getViewTreeObserver().addOnScrollChangedListener(h.scrollListener);
    ((ViewGroup) cv).addView(sv);
    synchronized (lock) {
      Integer key = Integer.valueOf(uniqueId);
      if (holders.containsKey(key)) {
        try {
          ((ViewGroup) cv).removeView(sv);
        } catch (Exception e) {
          // abaikan
        }
        Shared.err(this, OP, uniqueId, "ID " + uniqueId
            + " sudah terdaftar di keluarga List");
        return;
      }
      holders.put(key, h);
      order.add(key);
    }
    sv.post(new Runnable() {
      public void run() {
        refreshWindow(h);
      }
    });
  }

  @SimpleFunction(description = "GET: Semua ID daftar yang terdaftar.")
  public List<Integer> GetListIds() {
    synchronized (lock) {
      return new ArrayList<Integer>(order);
    }
  }

  @SimpleFunction(description = "GET: ID daftar pertama; -1 bila "
      + "belum ada daftar.")
  public int GetFirstListId() {
    synchronized (lock) {
      return order.isEmpty() ? -1 : order.get(0).intValue();
    }
  }

  @SimpleFunction(description = "GET: ID daftar yang terakhir dibuat "
      + "dan masih terdaftar; -1 bila tidak ada.")
  public int GetCurrentActiveListId() {
    synchronized (lock) {
      return order.isEmpty() ? -1
          : order.get(order.size() - 1).intValue();
    }
  }

  @SimpleFunction(description = "GET: ID daftar sebelum UniqueId "
      + "dalam urutan registrasi; -1 bila pertama atau tak terdaftar.")
  public int GetPreviousListId(int uniqueId) {
    synchronized (lock) {
      int idx = order.indexOf(Integer.valueOf(uniqueId));
      return idx <= 0 ? -1 : order.get(idx - 1).intValue();
    }
  }

  @SimpleFunction(description = "IS: True bila UniqueId adalah "
      + "daftar yang masih terdaftar.")
  public boolean IsListIdActive(int uniqueId) {
    return holderOf(uniqueId) != null;
  }

  @SimpleFunction(description = "SET: Menghapus view daftar UniqueId "
      + "dari containernya, membuang seluruh datanya, dan "
      + "membatalkan registrasinya.")
  public void RemoveListId(int uniqueId) {
    ListHolder h;
    synchronized (lock) {
      Integer key = Integer.valueOf(uniqueId);
      h = holders.remove(key);
      order.remove(key);
    }
    if (h == null) {
      return;
    }
    try {
      if (h.scrollListener != null) {
        h.scroll.getViewTreeObserver()
            .removeOnScrollChangedListener(h.scrollListener);
      }
    } catch (Exception e) {
      // abaikan
    }
    try {
      if (h.scroll.getParent() instanceof ViewGroup) {
        ((ViewGroup) h.scroll.getParent()).removeView(h.scroll);
      }
    } catch (Exception e) {
      // abaikan
    }
    h.rows.clear();
    h.pool.clear();
    h.heights = new int[0];
  }


  // ================= mesin jendela virtual =================

  private int estimateHeight(ListHolder h) {
    return h.rowHeightPx > 0 ? h.rowHeightPx : dp(76);
  }

  private void rebuildHeights(ListHolder h) {
    int n = h.rows.size();
    int[] nh = new int[n];
    int est = estimateHeight(h);
    for (int i = 0; i < n; i = i + 1) {
      nh[i] = est;
    }
    h.heights = nh;
  }

  private void ensureHeights(ListHolder h) {
    if (h.heights == null || h.heights.length != h.rows.size()) {
      rebuildHeights(h);
    }
  }

  private static int[] prefix(int[] heights) {
    int[] cum = new int[heights.length + 1];
    for (int i = 0; i < heights.length; i = i + 1) {
      cum[i + 1] = cum[i] + heights[i];
    }
    return cum;
  }

  private static int indexAtOffset(int[] cum, int y) {
    int n = cum.length - 1;
    if (n <= 0 || y <= 0) {
      return 0;
    }
    int lo = 0;
    int hi = n - 1;
    while (lo < hi) {
      int mid = (lo + hi + 1) / 2;
      if (cum[mid] <= y) {
        lo = mid;
      } else {
        hi = mid - 1;
      }
    }
    return lo;
  }

  private RowView takeRow(ListHolder h) {
    if (!h.pool.isEmpty()) {
      return h.pool.remove(h.pool.size() - 1);
    }
    return new RowView(h);
  }

  private RowView findBound(ListHolder h, int idx) {
    for (int i = 0; i < h.inner.getChildCount(); i = i + 1) {
      View c = h.inner.getChildAt(i);
      if (c instanceof RowView
          && ((RowView) c).boundIndex == idx) {
        return (RowView) c;
      }
    }
    return null;
  }

  private void recycleAll(ListHolder h) {
    for (int i = h.inner.getChildCount() - 1; i >= 0; i = i - 1) {
      View c = h.inner.getChildAt(i);
      h.inner.removeViewAt(i);
      if (c instanceof RowView) {
        RowView rv = (RowView) c;
        rv.boundIndex = -1;
        rv.boundSource = "";
        h.pool.add(rv);
      }
    }
  }

  private void invalidateRow(ListHolder h, int idx) {
    RowView rv = findBound(h, idx);
    if (rv != null) {
      h.inner.removeView(rv);
      rv.boundIndex = -1;
      rv.boundSource = "";
      h.pool.add(rv);
    }
  }

  private void bindRow(ListHolder h, RowView rv, int idx) {
    String[] row = h.rows.get(idx);
    rv.boundIndex = idx;
    rv.boundSource = row[0];
    rv.titleTv.setText(row[1]);
    rv.subTv.setText(row[2]);
    rv.subTv.setVisibility(row[2].length() == 0 ? View.GONE
        : View.VISIBLE);
    if (row[0].length() == 0) {
      rv.thumb.setVisibility(View.GONE);
      rv.thumb.setImageBitmap(null);
    } else {
      rv.thumb.setVisibility(View.VISIBLE);
      Bitmap cached;
      synchronized (bmpCache) {
        cached = bmpCache.get(row[0]);
      }
      if (cached != null) {
        rv.thumb.setImageBitmap(cached);
      } else {
        rv.thumb.setImageBitmap(null);
        startImageLoad(rv, row[0]);
      }
    }
  }

  private int measureRowHeight(ListHolder h, RowView rv, int idx,
      int widthPx) {
    if (h.rowHeightPx > 0) {
      return h.rowHeightPx;
    }
    int wSpec = View.MeasureSpec.makeMeasureSpec(
        Math.max(1, widthPx), View.MeasureSpec.EXACTLY);
    int hSpec = View.MeasureSpec.makeMeasureSpec(0,
        View.MeasureSpec.UNSPECIFIED);
    try {
      rv.measure(wSpec, hSpec);
      int mh = rv.getMeasuredHeight();
      return mh > 0 ? mh : estimateHeight(h);
    } catch (Exception e) {
      return estimateHeight(h);
    }
  }

  private void refreshWindow(ListHolder h) {
    if (h == null || h.refreshing) {
      return;
    }
    h.refreshing = true;
    try {
      int count = h.rows.size();
      ensureHeights(h);
      int[] cum = prefix(h.heights);
      int viewportH = h.scroll.getHeight();
      if (viewportH <= 0) {
        viewportH = dp(480);
      }
      int sy = Math.max(0, h.scroll.getScrollY());
      int first = indexAtOffset(cum, sy);
      int start = Math.max(0, first - 4);
      int end = first;
      while (end < count && cum[end] < sy + viewportH + dp(160)) {
        end = end + 1;
      }
      if (count > 0 && end <= first) {
        end = Math.min(count, first + 1);
      }
      int endExcl = Math.min(count, end + 4);
      int widthPx = h.scroll.getWidth();
      if (widthPx <= 0) {
        widthPx = context.getResources().getDisplayMetrics().widthPixels;
      }
      for (int i = h.inner.getChildCount() - 1; i >= 0; i = i - 1) {
        View child = h.inner.getChildAt(i);
        if (child instanceof RowView) {
          RowView rv = (RowView) child;
          if (rv.boundIndex < start || rv.boundIndex >= endExcl) {
            h.inner.removeViewAt(i);
            rv.boundIndex = -1;
            rv.boundSource = "";
            h.pool.add(rv);
          }
        }
      }
      for (int idx = start; idx < endExcl; idx = idx + 1) {
        RowView rv = findBound(h, idx);
        if (rv == null) {
          rv = takeRow(h);
          bindRow(h, rv, idx);
          h.heights[idx] = measureRowHeight(h, rv, idx, widthPx);
          FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT, h.heights[idx]);
          rv.setLayoutParams(lp);
          h.inner.addView(rv);
        }
      }
      int[] cum2 = prefix(h.heights);
      for (int idx = start; idx < endExcl; idx = idx + 1) {
        RowView rv = findBound(h, idx);
        if (rv == null) {
          continue;
        }
        FrameLayout.LayoutParams lp =
            (FrameLayout.LayoutParams) rv.getLayoutParams();
        if (lp == null) {
          lp = new FrameLayout.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT, h.heights[idx]);
          rv.setLayoutParams(lp);
          continue;
        }
        boolean changed = false;
        if (lp.topMargin != cum2[idx]) {
          lp.topMargin = cum2[idx];
          changed = true;
        }
        if (lp.height != h.heights[idx]) {
          lp.height = h.heights[idx];
          changed = true;
        }
        if (changed) {
          rv.setLayoutParams(lp);
        }
      }
      int total = cum2[count];
      FrameLayout.LayoutParams ilp =
          (FrameLayout.LayoutParams) h.inner.getLayoutParams();
      if (ilp == null) {
        ilp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, total);
        h.inner.setLayoutParams(ilp);
      } else if (ilp.height != total) {
        ilp.height = total;
        h.inner.setLayoutParams(ilp);
      }
    } finally {
      h.refreshing = false;
    }
  }


  // ================= data daftar =================

  @SimpleFunction(description = "CALL: Mengganti seluruh data daftar "
      + "UniqueId dengan Rows (list of rows berformat [ImageSource, "
      + "Title, Subtitle]). Nilai kurang dari tiga dianggap kosong, "
      + "lebih dari tiga diabaikan. Setelah diterapkan, "
      + "ListDataChanged terpicu.")
  public void SetListData(int uniqueId, Object rows) {
    ListHolder h = holderOf(uniqueId);
    if (h == null) {
      Shared.err(this, OP, uniqueId, "daftar tidak terdaftar");
      return;
    }
    ArrayList<String[]> parsed = parseRows(rows);
    h.rows.clear();
    h.rows.addAll(parsed);
    rebuildHeights(h);
    recycleAll(h);
    refreshWindow(h);
    ListDataChanged(uniqueId, h.rows.size());
  }

  @SimpleFunction(description = "GET: Seluruh baris daftar UniqueId "
      + "saat ini (list of rows); list kosong bila daftar kosong "
      + "atau ID tak dikenal.")
  public Object GetListData(int uniqueId) {
    YailList outer = new YailList();
    ListHolder h = holderOf(uniqueId);
    if (h == null) {
      return outer;
    }
    for (String[] row : h.rows) {
      outer.add(rowToYail(row));
    }
    return outer;
  }

  @SimpleFunction(description = "SET: Tinggi tetap tiap baris (px). "
      + "0 = tinggi mengikuti isi baris (wrap).")
  public void SetListRowHeight(int uniqueId, long height) {
    ListHolder h = holderOf(uniqueId);
    if (h == null) {
      return;
    }
    long v = height < 0 ? 0 : height;
    h.rowHeightPx = v > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) v;
    rebuildHeights(h);
    recycleAll(h);
    refreshWindow(h);
  }

  @SimpleFunction(description = "GET: Tinggi baris daftar UniqueId "
      + "saat ini (0 = wrap).")
  public long GetListRowHeight(int uniqueId) {
    ListHolder h = holderOf(uniqueId);
    return h == null ? 0 : h.rowHeightPx;
  }

  @SimpleFunction(description = "GET: Jumlah baris daftar UniqueId; "
      + "0 bila kosong atau ID tak dikenal.")
  public long GetListItemCount(int uniqueId) {
    ListHolder h = holderOf(uniqueId);
    return h == null ? 0 : h.rows.size();
  }

  @SimpleFunction(description = "GET: Baris ke-Index (1-based) daftar "
      + "UniqueId sebagai list [ImageSource, Title, Subtitle]; list "
      + "kosong bila index di luar jangkauan.")
  public Object GetListItem(int uniqueId, long index) {
    ListHolder h = holderOf(uniqueId);
    if (h == null || index < 1 || index > h.rows.size()) {
      return new YailList();
    }
    return rowToYail(h.rows.get((int) index - 1));
  }

  @SimpleFunction(description = "SET: Mengganti baris ke-Index "
      + "(1-based) dengan Row berformat [ImageSource, Title, "
      + "Subtitle]. Index di luar jangkauan = ErrorOccurred "
      + "(tidak menambah diam-diam; untuk menambah pakai "
      + "AddListItem).")
  public void SetListItem(int uniqueId, long index, Object row) {
    ListHolder h = holderOf(uniqueId);
    if (h == null) {
      Shared.err(this, OP, uniqueId, "daftar tidak terdaftar");
      return;
    }
    if (index < 1 || index > h.rows.size()) {
      Shared.err(this, OP, uniqueId, "SetListItem: index di luar jangkauan");
      return;
    }
    int idx = (int) index - 1;
    h.rows.set(idx, parseRow(row));
    ensureHeights(h);
    h.heights[idx] = estimateHeight(h);
    invalidateRow(h, idx);
    refreshWindow(h);
    ListDataChanged(uniqueId, h.rows.size());
  }

  @SimpleFunction(description = "CALL: Menambahkan satu baris "
      + "[ImageSource, Title, Subtitle] di akhir daftar UniqueId. "
      + "Hasil lewat event ListDataChanged.")
  public void AddListItem(int uniqueId, Object row) {
    ListHolder h = holderOf(uniqueId);
    if (h == null) {
      return;
    }
    h.rows.add(parseRow(row));
    int n = h.rows.size();
    int[] nh = new int[n];
    int oldLen = h.heights == null ? 0 : h.heights.length;
    for (int i = 0; i < n; i = i + 1) {
      nh[i] = i < oldLen ? h.heights[i] : estimateHeight(h);
    }
    h.heights = nh;
    refreshWindow(h);
    ListDataChanged(uniqueId, h.rows.size());
  }

  @SimpleFunction(description = "SET: Menghapus baris ke-Index "
      + "(1-based); baris setelahnya naik. Index di luar jangkauan "
      + "= ErrorOccurred.")
  public void RemoveListItem(int uniqueId, long index) {
    ListHolder h = holderOf(uniqueId);
    if (h == null) {
      Shared.err(this, OP, uniqueId, "daftar tidak terdaftar");
      return;
    }
    if (index < 1 || index > h.rows.size()) {
      Shared.err(this, OP, uniqueId,
          "RemoveListItem: index di luar jangkauan");
      return;
    }
    h.rows.remove((int) index - 1);
    rebuildHeights(h);
    recycleAll(h);
    refreshWindow(h);
    ListDataChanged(uniqueId, h.rows.size());
  }

  @SimpleFunction(description = "SET: Mengosongkan seluruh data "
      + "daftar UniqueId (view daftar tetap ada). Hasil lewat "
      + "event ListDataChanged.")
  public void SetClearListData(int uniqueId) {
    ListHolder h = holderOf(uniqueId);
    if (h == null) {
      return;
    }
    h.rows.clear();
    rebuildHeights(h);
    recycleAll(h);
    refreshWindow(h);
    ListDataChanged(uniqueId, 0);
  }

  // ================= gulir =================

  @SimpleFunction(description = "CALL: Menggulir daftar UniqueId "
      + "sehingga baris ke-Index (1-based) berada di puncak yang "
      + "terlihat. Index di luar jangkauan di-clamp ke baris "
      + "pertama/terakhir terdekat.")
  public void ScrollToListItem(int uniqueId, long index) {
    ListHolder h = holderOf(uniqueId);
    if (h == null || h.rows.isEmpty()) {
      return;
    }
    long clamped = index;
    if (clamped < 1) {
      clamped = 1;
    }
    if (clamped > h.rows.size()) {
      clamped = h.rows.size();
    }
    ensureHeights(h);
    int[] cum = prefix(h.heights);
    int y = cum[(int) clamped - 1];
    try {
      h.scroll.scrollTo(0, y);
    } catch (Exception e) {
      // abaikan
    }
    refreshWindow(h);
  }

  @SimpleFunction(description = "GET: Indeks 1-based baris pertama "
      + "yang sedang terlihat pada daftar UniqueId; 0 bila daftar "
      + "kosong atau ID tak dikenal.")
  public long GetListScrollIndex(int uniqueId) {
    ListHolder h = holderOf(uniqueId);
    if (h == null || h.rows.isEmpty()) {
      return 0;
    }
    ensureHeights(h);
    int[] cum = prefix(h.heights);
    int idx = indexAtOffset(cum, Math.max(0, h.scroll.getScrollY()));
    return idx + 1;
  }

  // ================= error + operasi =================

  @SimpleFunction(description = "GET: Pesan error terakhir operasi "
      + "ini (polling). Pasangan event: ErrorOccurred.")
  public String LastError(String operation) {
    return Shared.lastError(operation == null ? "" : operation);
  }

  @SimpleProperty(description = "Nama operasi Tools_List untuk if di "
      + "ErrorOccurred.",
      category = PropertyCategory.BEHAVIOR)
  public String OpList() {
    return "List";
  }

  // ================= EVENTS =================

  @SimpleEvent(description = "Data daftar berubah (muat-ulang penuh "
      + "maupun tambah/ubah/hapus satu baris): ID + jumlah baris "
      + "terkini. Terpicu oleh SetListData, AddListItem, "
      + "SetListItem, RemoveListItem, dan SetClearListData.")
  public void ListDataChanged(int uniqueId, int count) {
    Shared.fire(this, "ListDataChanged", Integer.valueOf(uniqueId),
        Integer.valueOf(count));
  }

  @SimpleEvent(description = "Baris ke-Index diketuk: ID + indeks "
      + "(1-based) + salinan barisnya.")
  public void ListItemClicked(int uniqueId, int index, Object row) {
    Shared.fire(this, "ListItemClicked", Integer.valueOf(uniqueId),
        Integer.valueOf(index), row);
  }

  @SimpleEvent(description = "Baris ke-Index ditekan lama: ID + "
      + "indeks (1-based) + salinan barisnya.")
  public void ListItemLongClicked(int uniqueId, int index, Object row) {
    Shared.fire(this, "ListItemLongClicked", Integer.valueOf(uniqueId),
        Integer.valueOf(index), row);
  }

  @SimpleEvent(description = "SATU-SATUNYA error Tools_List. "
      + "Component = OpList untuk if. UniqueId = ID daftar terkait "
      + "bila ada, 0 bila global. Pasangan get: LastError.")
  public void ErrorOccurred(String component, int uniqueId,
      String message) {
    Shared.fire(this, "ErrorOccurred",
        component == null ? "" : component, Integer.valueOf(uniqueId),
        message == null ? "" : message);
  }
}
