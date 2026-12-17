package com.fv7.tools;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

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
import com.google.appinventor.components.runtime.util.YailList;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

@DesignerComponent(
    version = 1,
    description = "Tools_Chart V2: grafik yang digambar sendiri di " +
        "atas Canvas Android (nol dependensi) dalam tiga jenis: line " +
        "(garis), bar (batang), dan pie (lingkaran bagian). Data " +
        "selalu sepasang list sejajar - Labels (String) dan Values " +
        "(Number) - dengan jumlah yang sama dan minimal satu; " +
        "ketidakcocokan atau data kosong ditolak lewat ErrorOccurred " +
        "dan gambar lama dipertahankan. Warna adalah int ARGB; bila " +
        "SetChartColors belum pernah dipanggil palet bawaan komponen " +
        "dipakai, dan warna yang kurang dari jumlah titik/sisi " +
        "diulang berputar. Sentuhan diketuk memilih data lewat " +
        "ChartPointClicked. Ukuran: -1 = match parent, -2 = wrap " +
        "content. Id bebas dari CreateUniqueId Tools_Base.",
    category = ComponentCategory.EXTENSION,
    nonVisible = true,
    androidMinSdk = 21,
    iconName = "aiwebres/tools_chart.jpg",
    helpUrl = "https://github.com/VB-7/MiT-File_Manager")
@SimpleObject(external = true)
public class Tools_Chart extends AndroidNonvisibleComponent {

  private static final String OP = "Chart";

  private final Context context;

  private static final Object lock = new Object();
  private static final HashMap<Integer, Holder> holders =
      new HashMap<Integer, Holder>();
  private static final ArrayList<Integer> order = new ArrayList<Integer>();

  private static final int[] DEFAULT_COLORS = new int[] {
      0xFF2196F3, 0xFFF44336, 0xFF4CAF50, 0xFFFFC107,
      0xFF9C27B0, 0xFFFF5722, 0xFF00BCD4, 0xFF795548 };

  private static final class Holder {
    int id;
    String type = "line";
    ChartView view = null;
    ViewGroup parent = null;
    ArrayList<String> labels = new ArrayList<String>();
    ArrayList<Double> values = new ArrayList<Double>();
    ArrayList<Integer> colors = new ArrayList<Integer>();
    String title = "";
    boolean showGrid = true;
  }

  public Tools_Chart(ComponentContainer container) {
    super(container.$form());
    this.context = container.$context();
  }

  private int dp(float v) {
    float d = context.getResources().getDisplayMetrics().density;
    return Math.max(1, Math.round(v * d));
  }

  private static View viewOfQuiet(AndroidViewComponent comp) {
    if (comp == null) {
      return null;
    }
    try {
      return comp.getView();
    } catch (Exception e) {
      return null;
    }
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

  private Holder holderOf(int uniqueId) {
    synchronized (lock) {
      return holders.get(Integer.valueOf(uniqueId));
    }
  }

  private static String cellString(Object x) {
    return x == null ? "" : String.valueOf(x);
  }

  private static ArrayList<String> parseLabels(Object labels) {
    ArrayList<String> out = new ArrayList<String>();
    if (labels instanceof YailList) {
      for (Object x : ((YailList) labels).toArray()) {
        out.add(cellString(x));
      }
    } else if (labels instanceof List) {
      for (Object x : (List<?>) labels) {
        out.add(cellString(x));
      }
    } else if (labels != null) {
      out.add(cellString(labels));
    }
    return out;
  }

  private static ArrayList<Double> parseValues(Object values) {
    ArrayList<Double> out = new ArrayList<Double>();
    if (values instanceof YailList) {
      for (Object x : ((YailList) values).toArray()) {
        out.add(toDouble(x));
      }
    } else if (values instanceof List) {
      for (Object x : (List<?>) values) {
        out.add(toDouble(x));
      }
    } else if (values != null) {
      out.add(toDouble(values));
    }
    return out;
  }

  private static Double toDouble(Object x) {
    if (x instanceof Number) {
      return Double.valueOf(((Number) x).doubleValue());
    }
    if (x == null) {
      return Double.valueOf(0);
    }
    try {
      return Double.valueOf(String.valueOf(x).trim());
    } catch (Exception e) {
      return null;
    }
  }

  private static ArrayList<Integer> parseColors(Object colors) {
    ArrayList<Integer> out = new ArrayList<Integer>();
    if (colors instanceof YailList) {
      for (Object x : ((YailList) colors).toArray()) {
        out.add(toColor(x));
      }
    } else if (colors instanceof List) {
      for (Object x : (List<?>) colors) {
        out.add(toColor(x));
      }
    } else if (colors != null) {
      out.add(toColor(colors));
    }
    return out;
  }

  private static Integer toColor(Object x) {
    if (x instanceof Number) {
      return Integer.valueOf(((Number) x).intValue());
    }
    if (x == null) {
      return Integer.valueOf(0);
    }
    try {
      return Integer.valueOf(Integer.parseInt(String.valueOf(x).trim()));
    } catch (Exception e) {
      return Integer.valueOf(0);
    }
  }

  private static int colorAt(ArrayList<Integer> colors, int i) {
    if (colors == null || colors.isEmpty()) {
      return DEFAULT_COLORS[i % DEFAULT_COLORS.length];
    }
    return colors.get(i % colors.size()).intValue();
  }

  private void firePointClicked(int uniqueId, int index, String label,
      double value) {
    ChartPointClicked(uniqueId, index, label, value);
  }


  private final class ChartView extends View {
    private final int chartId;
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sepPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float titleSize;
    private final float labelSize;

    private float[] px = null;
    private float[] py = null;
    private float[] bx0 = null;
    private float[] bx1 = null;
    private float[] by0 = null;
    private float[] by1 = null;
    private float pcx = 0;
    private float pcy = 0;
    private float prad = 0;
    private float[] sliceStart = null;
    private float[] sliceSweep = null;

    ChartView(Context ctx, int chartId) {
      super(ctx);
      this.chartId = chartId;
      titleSize = TypedValue.applyDimension(
          TypedValue.COMPLEX_UNIT_SP, 16,
          ctx.getResources().getDisplayMetrics());
      labelSize = TypedValue.applyDimension(
          TypedValue.COMPLEX_UNIT_SP, 11,
          ctx.getResources().getDisplayMetrics());
      titlePaint.setTextSize(titleSize);
      titlePaint.setFakeBoldText(true);
      titlePaint.setColor(0xFF212121);
      titlePaint.setTextAlign(Paint.Align.CENTER);
      labelPaint.setTextSize(labelSize);
      labelPaint.setColor(0xFF424242);
      labelPaint.setTextAlign(Paint.Align.CENTER);
      gridPaint.setColor(0xFFE0E0E0);
      gridPaint.setStrokeWidth(1f);
      axisPaint.setColor(0xFF9E9E9E);
      axisPaint.setStrokeWidth(Math.max(1f, dp(1)));
      fillPaint.setStyle(Paint.Style.FILL);
      linePaint.setStyle(Paint.Style.STROKE);
      linePaint.setStrokeCap(Paint.Cap.ROUND);
      linePaint.setStrokeJoin(Paint.Join.ROUND);
      sepPaint.setStyle(Paint.Style.STROKE);
      sepPaint.setColor(0xFFFFFFFF);
      sepPaint.setStrokeWidth(Math.max(1f, dp(1)));
    }

    private static float yFor(double v, double maxV, double range,
        float top, float plotH) {
      return (float) (top + (maxV - v) / range * plotH);
    }

    private String fitText(String s, float maxW) {
      if (s == null || s.length() == 0) {
        return "";
      }
      String t = s;
      while (t.length() > 1 && labelPaint.measureText(t) > maxW) {
        t = t.substring(0, t.length() - 1);
      }
      return t;
    }

    protected void onDraw(Canvas canvas) {
      Holder h = holderOf(chartId);
      if (h == null) {
        return;
      }
      ArrayList<String> labels;
      ArrayList<Double> values;
      ArrayList<Integer> colors;
      String title;
      boolean grid;
      String type;
      synchronized (lock) {
        labels = new ArrayList<String>(h.labels);
        values = new ArrayList<Double>(h.values);
        colors = new ArrayList<Integer>(h.colors);
        title = h.title;
        grid = h.showGrid;
        type = h.type;
      }
      px = null;
      py = null;
      bx0 = null;
      bx1 = null;
      by0 = null;
      by1 = null;
      sliceStart = null;
      sliceSweep = null;
      prad = 0;
      float w = getWidth();
      float ht = getHeight();
      if (w <= 0 || ht <= 0) {
        return;
      }
      float top = dp(8);
      if (title != null && title.length() > 0) {
        canvas.drawText(title, w / 2f, top + titleSize, titlePaint);
        top = top + titleSize + dp(8);
      }
      int n = Math.min(labels.size(), values.size());
      if (n <= 0) {
        return;
      }
      if ("pie".equals(type)) {
        drawPie(canvas, labels, values, colors, n, top, ht);
        return;
      }
      float left = dp(10);
      float right = w - dp(10);
      float bottom = ht - dp(24);
      if (right <= left || bottom <= top) {
        return;
      }
      double minV = 0;
      double maxV = 0;
      for (int i = 0; i < n; i = i + 1) {
        double v = values.get(i).doubleValue();
        if (v < minV) {
          minV = v;
        }
        if (v > maxV) {
          maxV = v;
        }
      }
      double range = maxV - minV;
      if (range <= 0) {
        range = 1;
      }
      float plotH = bottom - top;
      float plotW = right - left;
      if (grid) {
        gridPaint.setStyle(Paint.Style.STROKE);
        for (int k = 0; k <= 4; k = k + 1) {
          float gy = top + plotH * k / 4f;
          canvas.drawLine(left, gy, right, gy, gridPaint);
        }
      }
      float zeroY = yFor(0, maxV, range, top, plotH);
      canvas.drawLine(left, zeroY, right, zeroY, axisPaint);
      if ("bar".equals(type)) {
        drawBars(canvas, labels, values, colors, n, left, right, top,
            bottom, maxV, range, zeroY);
      } else {
        drawLine(canvas, labels, values, colors, n, left, right, top,
            bottom, maxV, range);
      }
    }

    private void drawBars(Canvas canvas, ArrayList<String> labels,
        ArrayList<Double> values, ArrayList<Integer> colors, int n,
        float left, float right, float top, float bottom, double maxV,
        double range, float zeroY) {
      float plotW = right - left;
      float plotH = bottom - top;
      float slotW = plotW / n;
      float barW = slotW * 0.62f;
      bx0 = new float[n];
      bx1 = new float[n];
      by0 = new float[n];
      by1 = new float[n];
      for (int i = 0; i < n; i = i + 1) {
        double v = values.get(i).doubleValue();
        float x0 = left + i * slotW + (slotW - barW) / 2f;
        float x1 = x0 + barW;
        float yv = yFor(v, maxV, range, top, plotH);
        float rt = Math.min(yv, zeroY);
        float rb = Math.max(yv, zeroY);
        if (rb - rt < dp(2)) {
          rb = rt + dp(2);
        }
        fillPaint.setColor(colorAt(colors, i));
        canvas.drawRect(x0, rt, x1, rb, fillPaint);
        bx0[i] = x0;
        bx1[i] = x1;
        by0[i] = rt;
        by1[i] = rb;
        String lab = fitText(labels.get(i), slotW * 0.96f);
        if (lab.length() > 0) {
          canvas.drawText(lab, x0 + barW / 2f,
              bottom + labelSize * 1.25f, labelPaint);
        }
      }
    }

    private void drawLine(Canvas canvas, ArrayList<String> labels,
        ArrayList<Double> values, ArrayList<Integer> colors, int n,
        float left, float right, float top, float bottom, double maxV,
        double range) {
      float plotW = right - left;
      float plotH = bottom - top;
      float slotW = plotW / n;
      px = new float[n];
      py = new float[n];
      for (int i = 0; i < n; i = i + 1) {
        px[i] = left + plotW * (i + 0.5f) / n;
        py[i] = yFor(values.get(i).doubleValue(), maxV, range, top, plotH);
      }
      linePaint.setStrokeWidth(Math.max(1f, dp(2)));
      for (int i = 1; i < n; i = i + 1) {
        linePaint.setColor(colorAt(colors, i - 1));
        canvas.drawLine(px[i - 1], py[i - 1], px[i], py[i], linePaint);
      }
      float r = Math.max(2f, dp(3.5f));
      for (int i = 0; i < n; i = i + 1) {
        fillPaint.setColor(colorAt(colors, i));
        canvas.drawCircle(px[i], py[i], r, fillPaint);
        String lab = fitText(labels.get(i), slotW * 0.96f);
        if (lab.length() > 0) {
          canvas.drawText(lab, px[i], bottom + labelSize * 1.25f,
              labelPaint);
        }
      }
    }

    private void drawPie(Canvas canvas, ArrayList<String> labels,
        ArrayList<Double> values, ArrayList<Integer> colors, int n,
        float top, float ht) {
      float w = getWidth();
      float sidePad = Math.min(dp(52), w * 0.22f);
      float availW = w - 2 * sidePad;
      float availH = ht - top - dp(8);
      float diameter = Math.min(availW, availH);
      if (diameter <= 0) {
        return;
      }
      pcx = w / 2f;
      pcy = top + availH / 2f;
      prad = diameter / 2f;
      double total = 0;
      for (int i = 0; i < n; i = i + 1) {
        double v = values.get(i).doubleValue();
        if (v > 0) {
          total = total + v;
        }
      }
      if (total <= 0) {
        return;
      }
      sliceStart = new float[n];
      sliceSweep = new float[n];
      RectF rect = new RectF(pcx - prad, pcy - prad, pcx + prad,
          pcy + prad);
      float start = -90f;
      for (int i = 0; i < n; i = i + 1) {
        double v = values.get(i).doubleValue();
        float sweep = v > 0 ? (float) (v / total * 360.0) : 0f;
        sliceStart[i] = start;
        sliceSweep[i] = sweep;
        if (sweep > 0) {
          fillPaint.setColor(colorAt(colors, i));
          canvas.drawArc(rect, start, sweep, true, fillPaint);
          canvas.drawArc(rect, start, sweep, true, sepPaint);
          double mid = Math.toRadians(start + sweep / 2f);
          float lx = (float) (pcx + (prad + dp(10)) * Math.cos(mid));
          float ly = (float) (pcy + (prad + dp(10)) * Math.sin(mid));
          if (lx < dp(6)) {
            lx = dp(6);
          }
          if (lx > w - dp(6)) {
            lx = w - dp(6);
          }
          String lab = fitText(labels.get(i), dp(84));
          if (lab.length() > 0) {
            canvas.drawText(lab, lx, ly + labelSize / 2f, labelPaint);
          }
        }
        start = start + sweep;
      }
    }

    public boolean onTouchEvent(MotionEvent e) {
      if (e.getAction() == MotionEvent.ACTION_DOWN) {
        hitTest(e.getX(), e.getY());
      }
      return true;
    }

    private void hitTest(float x, float y) {
      Holder h = holderOf(chartId);
      if (h == null) {
        return;
      }
      ArrayList<String> labels;
      ArrayList<Double> values;
      String type;
      synchronized (lock) {
        labels = new ArrayList<String>(h.labels);
        values = new ArrayList<Double>(h.values);
        type = h.type;
      }
      int n = Math.min(labels.size(), values.size());
      if (n <= 0) {
        return;
      }
      int idx = -1;
      if ("pie".equals(type)) {
        if (prad > 0 && sliceSweep != null) {
          float dx = x - pcx;
          float dy = y - pcy;
          float d2 = dx * dx + dy * dy;
          if (d2 <= prad * prad && d2 > 0) {
            double ang = Math.atan2(dy, dx) * 180.0 / Math.PI;
            double rel = ang + 90.0;
            while (rel < 0) {
              rel = rel + 360.0;
            }
            while (rel >= 360.0) {
              rel = rel - 360.0;
            }
            for (int i = 0; i < n && i < sliceSweep.length;
                i = i + 1) {
              double s0 = sliceStart[i] + 90.0;
              double sw = sliceSweep[i];
              if (sw > 0 && rel >= s0 && rel < s0 + sw) {
                idx = i;
                break;
              }
            }
          }
        }
      } else if ("bar".equals(type)) {
        if (bx0 != null) {
          for (int i = 0; i < n && i < bx0.length; i = i + 1) {
            if (x >= bx0[i] && x <= bx1[i] && y >= by0[i]
                && y <= by1[i]) {
              idx = i;
              break;
            }
          }
        }
      } else {
        if (px != null) {
          float touchR = dp(24);
          float best = touchR * touchR;
          for (int i = 0; i < n && i < px.length; i = i + 1) {
            float dx = x - px[i];
            float dy = y - py[i];
            float d2 = dx * dx + dy * dy;
            if (d2 <= best) {
              best = d2;
              idx = i;
            }
          }
        }
      }
      if (idx >= 0) {
        firePointClicked(chartId, idx + 1, labels.get(idx),
            values.get(idx).doubleValue());
      }
    }
  }


  // ================= buat/hapus grafik =================

  @SimpleFunction(description = "CALL: Membuat grafik kosong di " +
      "dalam Container seluas Height x Width (-1 = match parent, " +
      "-2 = wrap content). Soket ChartType diisi helper tetap " +
      "line/bar/pie yang nempel setelah blok ini (ChartLine, " +
      "ChartBar, ChartPie), atau teks yang sama bila diketik " +
      "langsung; nilai lain = ErrorOccurred. Container bukan " +
      "ViewGroup = ErrorOccurred dan UniqueId tidak terdaftar.")
  public void CreateChart(int uniqueId, AndroidViewComponent container,
      long height, long width, String chartType) {
    if (uniqueId < 1) {
      Shared.err(this, OP, uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    String type = chartType == null ? ""
        : chartType.trim().toLowerCase(java.util.Locale.US);
    if (!"line".equals(type) && !"bar".equals(type)
        && !"pie".equals(type)) {
      Shared.err(this, OP, uniqueId,
          "CreateChart: ChartType harus line/bar/pie, diterima: "
              + cellString(chartType));
      return;
    }
    synchronized (lock) {
      if (holders.containsKey(Integer.valueOf(uniqueId))) {
        Shared.err(this, OP, uniqueId, "ID " + uniqueId
            + " sudah terdaftar di keluarga Chart");
        return;
      }
    }
    View cv = viewOfQuiet(container);
    if (cv == null || !(cv instanceof ViewGroup)) {
      Shared.err(this, OP, uniqueId,
          "CreateChart: container bukan ViewGroup");
      return;
    }
    Holder h = new Holder();
    h.id = uniqueId;
    h.type = type;
    h.parent = (ViewGroup) cv;
    h.view = new ChartView(context, uniqueId);
    h.view.setLayoutParams(
        new ViewGroup.LayoutParams(sizeParam(width), sizeParam(height)));
    ((ViewGroup) cv).addView(h.view);
    synchronized (lock) {
      Integer key = Integer.valueOf(uniqueId);
      if (holders.containsKey(key)) {
        try {
          ((ViewGroup) cv).removeView(h.view);
        } catch (Exception e) {
          // abaikan
        }
        Shared.err(this, OP, uniqueId, "ID " + uniqueId
            + " sudah terdaftar di keluarga Chart");
        return;
      }
      holders.put(key, h);
      order.add(key);
    }
  }

  @SimpleProperty(description = "Helper tetap khusus soket " +
      "ChartType pada CreateChart: nilai \"line\".",
      category = PropertyCategory.BEHAVIOR)
  public String ChartLine() {
    return "line";
  }

  @SimpleProperty(description = "Helper tetap khusus soket " +
      "ChartType pada CreateChart: nilai \"bar\".",
      category = PropertyCategory.BEHAVIOR)
  public String ChartBar() {
    return "bar";
  }

  @SimpleProperty(description = "Helper tetap khusus soket " +
      "ChartType pada CreateChart: nilai \"pie\".",
      category = PropertyCategory.BEHAVIOR)
  public String ChartPie() {
    return "pie";
  }

  @SimpleFunction(description = "GET: Semua ID chart yang terdaftar.")
  public List<Integer> GetListChartIds() {
    synchronized (lock) {
      return new ArrayList<Integer>(order);
    }
  }

  @SimpleFunction(description = "GET: ID chart pertama; -1 bila " +
      "belum ada chart.")
  public int GetFirstChartId() {
    synchronized (lock) {
      return order.isEmpty() ? -1 : order.get(0).intValue();
    }
  }

  @SimpleFunction(description = "GET: ID chart yang terakhir dibuat " +
      "dan masih terdaftar; -1 bila tidak ada.")
  public int GetCurrentActiveChartId() {
    synchronized (lock) {
      return order.isEmpty() ? -1
          : order.get(order.size() - 1).intValue();
    }
  }

  @SimpleFunction(description = "GET: ID chart sebelum UniqueId " +
      "dalam urutan registrasi; -1 bila pertama atau tak terdaftar.")
  public int GetPreviousChartId(int uniqueId) {
    synchronized (lock) {
      int idx = order.indexOf(Integer.valueOf(uniqueId));
      return idx > 0 ? order.get(idx - 1).intValue() : -1;
    }
  }

  @SimpleFunction(description = "IS: True bila UniqueId adalah chart " +
      "yang masih terdaftar.")
  public boolean IsChartIdActive(int uniqueId) {
    return holderOf(uniqueId) != null;
  }

  @SimpleFunction(description = "SET: Menghapus view chart UniqueId " +
      "dari containernya, membuang data dan warnanya, dan " +
      "membatalkan registrasinya.")
  public void RemoveChartId(int uniqueId) {
    Holder h;
    synchronized (lock) {
      h = holders.remove(Integer.valueOf(uniqueId));
      order.remove(Integer.valueOf(uniqueId));
    }
    if (h != null && h.parent != null && h.view != null) {
      try {
        h.parent.removeView(h.view);
      } catch (Exception e) {
        // abaikan
      }
    }
  }

  // ================= data/warna/judul/grid =================

  @SimpleFunction(description = "CALL: Memasang data grafik UniqueId " +
      "dan menggambar ulang seketika. Labels dan Values wajib sama " +
      "panjang dan tak kosong; untuk pie semua nilai harus positif " +
      "(negatif atau semua nol ditolak). Langgar salah satu = " +
      "ErrorOccurred dan gambar lama dipertahankan. Nilai negatif " +
      "sah untuk line/bar, digambar di bawah sumbu nol.")
  public void SetChartData(int uniqueId, Object labels, Object values) {
    Holder h = holderOf(uniqueId);
    if (h == null) {
      Shared.err(this, OP, uniqueId,
          "SetChartData: chart tidak terdaftar");
      return;
    }
    ArrayList<String> labs = parseLabels(labels);
    ArrayList<Double> vals = parseValues(values);
    for (Double d : vals) {
      if (d == null || d.doubleValue() != d.doubleValue()
          || d.doubleValue() == Double.POSITIVE_INFINITY
          || d.doubleValue() == Double.NEGATIVE_INFINITY) {
        Shared.err(this, OP, uniqueId,
            "SetChartData: Values harus berisi angka berhingga");
        return;
      }
    }
    if (labs.size() != vals.size() || vals.isEmpty()) {
      Shared.err(this, OP, uniqueId,
          "SetChartData: Labels dan Values harus sama panjang dan " +
              "tidak kosong");
      return;
    }
    if ("pie".equals(h.type)) {
      double total = 0;
      for (Double d : vals) {
        double v = d.doubleValue();
        if (v < 0) {
          Shared.err(this, OP, uniqueId,
              "SetChartData: nilai pie tidak boleh negatif");
          return;
        }
        total = total + v;
      }
      if (total <= 0) {
        Shared.err(this, OP, uniqueId,
            "SetChartData: total nilai pie harus positif");
        return;
      }
    }
    synchronized (lock) {
      h.labels = labs;
      h.values = vals;
    }
    if (h.view != null) {
      h.view.invalidate();
    }
  }

  @SimpleFunction(description = "GET: List berisi dua list: " +
      "[Labels, Values] chart UniqueId saat ini; list kosong bila " +
      "belum pernah diberi data atau ID tak dikenal.")
  public Object GetChartData(int uniqueId) {
    YailList out = new YailList();
    Holder h = holderOf(uniqueId);
    if (h == null) {
      return out;
    }
    ArrayList<String> labs;
    ArrayList<Double> vals;
    synchronized (lock) {
      labs = new ArrayList<String>(h.labels);
      vals = new ArrayList<Double>(h.values);
    }
    if (vals.isEmpty()) {
      return out;
    }
    YailList labsY = new YailList();
    for (String s : labs) {
      labsY.add(s == null ? "" : s);
    }
    YailList valsY = new YailList();
    for (Double d : vals) {
      valsY.add(d);
    }
    out.add(labsY);
    out.add(valsY);
    return out;
  }

  @SimpleFunction(description = "SET: Palet warna chart UniqueId " +
      "(int ARGB); warna kurang dari jumlah titik/sisi diulang " +
      "berputar. List kosong = kembali ke palet bawaan komponen.")
  public void SetChartColors(int uniqueId, Object colors) {
    Holder h = holderOf(uniqueId);
    if (h == null) {
      Shared.err(this, OP, uniqueId,
          "SetChartColors: chart tidak terdaftar");
      return;
    }
    ArrayList<Integer> parsed = parseColors(colors);
    synchronized (lock) {
      h.colors = parsed;
    }
    if (h.view != null) {
      h.view.invalidate();
    }
  }

  @SimpleFunction(description = "GET: Palet warna yang dipasang pada " +
      "chart UniqueId; list kosong bila memakai palet bawaan atau ID " +
      "tak dikenal.")
  public List<Integer> GetChartColors(int uniqueId) {
    Holder h = holderOf(uniqueId);
    if (h == null) {
      return new ArrayList<Integer>();
    }
    synchronized (lock) {
      return new ArrayList<Integer>(h.colors);
    }
  }

  @SimpleFunction(description = "SET: Judul di puncak grafik " +
      "UniqueId; string kosong menyembunyikan judul.")
  public void SetChartTitle(int uniqueId, String title) {
    Holder h = holderOf(uniqueId);
    if (h == null) {
      Shared.err(this, OP, uniqueId,
          "SetChartTitle: chart tidak terdaftar");
      return;
    }
    synchronized (lock) {
      h.title = title == null ? "" : title;
    }
    if (h.view != null) {
      h.view.invalidate();
    }
  }

  @SimpleFunction(description = "GET: Judul chart UniqueId saat ini; " +
      "kosong bila tak ada judul atau ID tak dikenal.")
  public String GetChartTitle(int uniqueId) {
    Holder h = holderOf(uniqueId);
    if (h == null) {
      return "";
    }
    synchronized (lock) {
      return h.title == null ? "" : h.title;
    }
  }

  @SimpleFunction(description = "SET: Menampilkan/menyembunyikan " +
      "garis grid pada chart line/bar (bawaan: tampil). Pada chart " +
      "pie tidak berpengaruh.")
  public void SetChartShowGrid(int uniqueId, boolean show) {
    Holder h = holderOf(uniqueId);
    if (h == null) {
      Shared.err(this, OP, uniqueId,
          "SetChartShowGrid: chart tidak terdaftar");
      return;
    }
    synchronized (lock) {
      h.showGrid = show;
    }
    if (h.view != null) {
      h.view.invalidate();
    }
  }

  // ================= error + operasi =================

  @SimpleFunction(description = "GET: Pesan error terakhir operasi " +
      "ini (polling). Pasangan event: ErrorOccurred.")
  public String LastError(String operation) {
    return Shared.lastError(operation == null ? "" : operation);
  }

  @SimpleProperty(description = "Nama operasi Tools_Chart untuk if " +
      "di ErrorOccurred.",
      category = PropertyCategory.BEHAVIOR)
  public String OpChart() {
    return "Chart";
  }

  // ================= EVENTS =================

  @SimpleEvent(description = "Titik/sisi/batang ke-Index (1-based) " +
      "diketuk: ID + indeks + label + nilai datanya. Ketukan yang " +
      "tidak mengenai data apa pun tidak memicu event ini.")
  public void ChartPointClicked(int uniqueId, int index, String label,
      double value) {
    Shared.fire(this, "ChartPointClicked", Integer.valueOf(uniqueId),
        Integer.valueOf(index), label == null ? "" : label,
        Double.valueOf(value));
  }

  @SimpleEvent(description = "SATU-SATUNYA error Tools_Chart. " +
      "Component = OpChart untuk if. UniqueId = ID chart terkait " +
      "bila ada, 0 bila global. Pasangan get: LastError.")
  public void ErrorOccurred(String component, int uniqueId,
      String message) {
    Shared.fire(this, "ErrorOccurred",
        component == null ? "" : component, Integer.valueOf(uniqueId),
        message == null ? "" : message);
  }
}
