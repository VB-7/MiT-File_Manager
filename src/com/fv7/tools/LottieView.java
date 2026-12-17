package com.fv7.tools;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pemutar Lottie subset (package-private) untuk Tools_Style V2.
 * Engine ini ditulis sendiri agar agar nol dependensi vendored masuk .aix:
 * mendukung layer shape/solid/null/precomp dasar, bentuk rect/ellipse/
 * star/polygon/path, fill/stroke/dash/trim/repeater dasar, dan
 * keyframe numerik+path dengan easing bezier. Mask, matte, teks,
 * gambar, dan expression tidak didukung (layer bersangkutan dilewati).
 */
final class LottieView extends View {

  static final class Comp {
    double w;
    double h;
    double ip;
    double op;
    double fr = 30;
    final ArrayList<Layer> layers = new ArrayList<Layer>();
    HashMap<String, Comp> assets = new HashMap<String, Comp>();
  }

  static final class Layer {
    int ty;
    double ip;
    double op;
    double st;
    JSONObject ks;
    JSONArray shapes;
    String refId = "";
    double w;
    double h;
    float[] solidRgb;
  }

  static final class Xform {
    float tx;
    float ty;
    float ax;
    float ay;
    float rotDeg;
    float sx = 1;
    float sy = 1;
    float alpha = 1;
  }

  static final class PathVal {
    float[] v;
    float[] i;
    float[] o;
    boolean closed;
  }

  private static final class Parser {
    final HashMap<String, JSONObject> assetRoots =
        new HashMap<String, JSONObject>();
    final HashMap<String, Comp> parsedAssets =
        new HashMap<String, Comp>();

    Comp parseRoot(JSONObject root) throws Exception {
      JSONArray assets = root.optJSONArray("assets");
      if (assets != null) {
        for (int i = 0; i < assets.length(); i = i + 1) {
          JSONObject a = assets.optJSONObject(i);
          if (a != null && a.has("id")) {
            assetRoots.put(a.optString("id"), a);
          }
        }
      }
      for (Map.Entry<String, JSONObject> e : assetRoots.entrySet()) {
        parsedAssets.put(e.getKey(), parseComp(e.getValue()));
      }
      Comp c = parseComp(root);
      c.assets = parsedAssets;
      return c;
    }

    Comp parseComp(JSONObject o) throws Exception {
      Comp c = new Comp();
      c.assets = parsedAssets;
      c.w = o.optDouble("w", 0);
      c.h = o.optDouble("h", 0);
      c.ip = o.optDouble("ip", 0);
      c.op = o.optDouble("op", 0);
      c.fr = o.optDouble("fr", 30);
      JSONArray layers = o.optJSONArray("layers");
      if (layers != null) {
        for (int i = 0; i < layers.length(); i = i + 1) {
          JSONObject lo = layers.optJSONObject(i);
          if (lo == null) {
            continue;
          }
          Layer l = new Layer();
          l.ty = lo.optInt("ty", 4);
          l.ip = lo.optDouble("ip", 0);
          l.op = lo.optDouble("op", 0);
          l.st = lo.optDouble("st", 0);
          l.ks = lo.optJSONObject("ks");
          l.w = lo.optDouble("w", 0);
          l.h = lo.optDouble("h", 0);
          if (l.ty == 4) {
            l.shapes = lo.optJSONArray("shapes");
          } else if (l.ty == 0) {
            l.refId = lo.optString("refId", "");
          } else if (l.ty == 1) {
            l.solidRgb = parseHexColor(lo.optString("sc", ""));
          }
          c.layers.add(l);
        }
      }
      return c;
    }
  }

  static float[] parseHexColor(String sc) {
    try {
      String s = sc == null ? "" : sc.trim();
      if (s.startsWith("#")) {
        s = s.substring(1);
      }
      if (s.length() != 6) {
        return null;
      }
      int r = Integer.parseInt(s.substring(0, 2), 16);
      int g = Integer.parseInt(s.substring(2, 4), 16);
      int b = Integer.parseInt(s.substring(4, 6), 16);
      return new float[] { r / 255.0f, g / 255.0f, b / 255.0f };
    } catch (Exception e) {
      return null;
    }
  }

  static Comp parse(String json) throws Exception {
    JSONObject root = new JSONObject(json);
    return new Parser().parseRoot(root);
  }

  // ================= evaluasi nilai/keyframe =================

  static float[] flattenNums(JSONArray arr) {
    if (arr == null) {
      return null;
    }
    ArrayList<Float> out = new ArrayList<Float>();
    collectNums(arr, out);
    if (out.isEmpty()) {
      return null;
    }
    float[] r = new float[out.size()];
    for (int i = 0; i < out.size(); i = i + 1) {
      r[i] = out.get(i).floatValue();
    }
    return r;
  }

  private static void collectNums(JSONArray arr, ArrayList<Float> out) {
    for (int i = 0; i < arr.length(); i = i + 1) {
      Object o = arr.opt(i);
      if (o instanceof Number) {
        out.add(Float.valueOf(((Number) o).floatValue()));
      } else if (o instanceof JSONArray) {
        collectNums((JSONArray) o, out);
      }
    }
  }

  static double firstNum(JSONArray arr, double def) {
    if (arr != null) {
      Object o = arr.opt(0);
      if (o instanceof Number) {
        return ((Number) o).doubleValue();
      }
    }
    return def;
  }

  static boolean isKeyframeArray(JSONArray arr) {
    if (arr == null || arr.length() == 0) {
      return false;
    }
    Object f = arr.opt(0);
    return f instanceof JSONObject && ((JSONObject) f).has("t");
  }

  /** Indeks awal segmen untuk frame; -1 sebelum keyframe pertama,
   *  -2 sesudah keyframe terakhir, -3 bila bukan array keyframe. */
  static int segmentIndex(JSONArray arr, double frame) {
    if (!isKeyframeArray(arr)) {
      return -3;
    }
    int n = arr.length();
    JSONObject first = arr.optJSONObject(0);
    JSONObject last = arr.optJSONObject(n - 1);
    if (first == null || last == null) {
      return -3;
    }
    if (frame < first.optDouble("t", 0)) {
      return -1;
    }
    if (frame >= last.optDouble("t", 0)) {
      return -2;
    }
    for (int i = 0; i < n - 1; i = i + 1) {
      JSONObject a = arr.optJSONObject(i);
      JSONObject b = arr.optJSONObject(i + 1);
      if (a == null || b == null) {
        continue;
      }
      double ta = a.optDouble("t", 0);
      double tb = b.optDouble("t", ta);
      if (frame >= ta && frame < tb) {
        return i;
      }
    }
    return -2;
  }

  static double bezierY(double x1, double y1, double x2, double y2,
      double x) {
    if (x <= 0) {
      return 0;
    }
    if (x >= 1) {
      return 1;
    }
    double t = x;
    for (int it = 0; it < 8; it = it + 1) {
      double cx = 3 * (1 - t) * (1 - t) * t * x1
          + 3 * (1 - t) * t * t * x2 + t * t * t;
      double dx = 3 * (1 - t) * (1 - t) * x1
          + 6 * (1 - t) * t * (x2 - x1) + 3 * t * t * (1 - x2);
      double err = cx - x;
      if (Math.abs(err) < 0.0001) {
        break;
      }
      if (Math.abs(dx) < 0.000001) {
        break;
      }
      t = t - err / dx;
      if (t < 0) {
        t = 0;
      }
      if (t > 1) {
        t = 1;
      }
    }
    double cy = 3 * (1 - t) * (1 - t) * t * y1
        + 3 * (1 - t) * t * t * y2 + t * t * t;
    return cy;
  }

  static double easeU(JSONObject a, JSONObject b, double u) {
    JSONObject o = a.optJSONObject("o");
    JSONObject in = b.optJSONObject("i");
    if (o == null || in == null) {
      return u;
    }
    double x1 = firstNum(o.optJSONArray("x"), 0);
    double y1 = firstNum(o.optJSONArray("y"), 0);
    double x2 = firstNum(in.optJSONArray("x"), 1);
    double y2 = firstNum(in.optJSONArray("y"), 1);
    return bezierY(x1, y1, x2, y2, u);
  }

  static float[] evalArray(Object k, double frame, float[] def) {
    if (k == null) {
      return def;
    }
    if (k instanceof Number) {
      return new float[] { ((Number) k).floatValue() };
    }
    if (!(k instanceof JSONArray)) {
      return def;
    }
    JSONArray arr = (JSONArray) k;
    if (arr.length() == 0) {
      return def;
    }
    int seg = segmentIndex(arr, frame);
    if (seg == -3) {
      float[] flat = flattenNums(arr);
      return flat != null ? flat : def;
    }
    if (seg == -1) {
      JSONObject f = arr.optJSONObject(0);
      float[] s = f == null ? null : flattenNums(f.optJSONArray("s"));
      return s != null ? s : def;
    }
    if (seg == -2) {
      JSONObject l = arr.optJSONObject(arr.length() - 1);
      float[] s = l == null ? null : flattenNums(l.optJSONArray("s"));
      return s != null ? s : def;
    }
    JSONObject a = arr.optJSONObject(seg);
    JSONObject b = arr.optJSONObject(seg + 1);
    if (a == null) {
      return def;
    }
    float[] sa = flattenNums(a.optJSONArray("s"));
    if (sa == null) {
      return def;
    }
    if (a.optInt("h", 0) == 1 || b == null) {
      return sa;
    }
    float[] ea = flattenNums(a.optJSONArray("e"));
    float[] sb = ea != null ? ea : flattenNums(b.optJSONArray("s"));
    if (sb == null) {
      return sa;
    }
    double ta = a.optDouble("t", 0);
    double tb = b.optDouble("t", ta);
    double u = tb > ta ? (frame - ta) / (tb - ta) : 0;
    u = easeU(a, b, u);
    float[] out = new float[sa.length];
    for (int j = 0; j < sa.length; j = j + 1) {
      float end = j < sb.length ? sb[j] : sa[j];
      out[j] = (float) (sa[j] + (end - sa[j]) * u);
    }
    return out;
  }

  static float[] propArray(JSONObject parent, String name, double frame,
      float[] def) {
    if (parent == null) {
      return def;
    }
    JSONObject p = parent.optJSONObject(name);
    if (p == null) {
      return def;
    }
    return evalArray(p.opt("k"), frame, def);
  }

  static float propScalar(JSONObject parent, String name, double frame,
      float def) {
    float[] a = propArray(parent, name, frame, null);
    return a == null || a.length == 0 ? def : a[0];
  }

  static Xform evalXform(JSONObject ks, double frame) {
    Xform x = new Xform();
    if (ks == null) {
      return x;
    }
    float[] p = propArray(ks, "p", frame, null);
    if (p != null && p.length >= 2) {
      x.tx = p[0];
      x.ty = p[1];
    }
    float[] a = propArray(ks, "a", frame, null);
    if (a != null && a.length >= 2) {
      x.ax = a[0];
      x.ay = a[1];
    }
    x.rotDeg = propScalar(ks, "r", frame, 0);
    float[] s = propArray(ks, "s", frame, null);
    if (s != null && s.length >= 1) {
      x.sx = s[0] / 100.0f;
      x.sy = (s.length > 1 ? s[1] : s[0]) / 100.0f;
    }
    x.alpha = propScalar(ks, "o", frame, 100) / 100.0f;
    return x;
  }

  static Matrix matrixOf(Xform x) {
    Matrix m = new Matrix();
    m.setTranslate(-x.ax, -x.ay);
    m.postScale(x.sx, x.sy);
    m.postRotate(x.rotDeg);
    m.postTranslate(x.tx, x.ty);
    return m;
  }

  // ================= path =================

  static float pvAt(float[] arr, int idx) {
    return arr != null && idx >= 0 && idx < arr.length ? arr[idx] : 0;
  }

  static PathVal pathFromObj(JSONObject po) {
    if (po == null) {
      return null;
    }
    PathVal pv = new PathVal();
    pv.v = flattenNums(po.optJSONArray("v"));
    pv.i = flattenNums(po.optJSONArray("i"));
    pv.o = flattenNums(po.optJSONArray("o"));
    pv.closed = po.optBoolean("c", false);
    return pv.v == null || pv.v.length < 2 ? null : pv;
  }

  static PathVal lerpPath(PathVal a, PathVal b, double u) {
    if (a == null) {
      return b;
    }
    if (b == null || b.v == null || a.v == null
        || b.v.length != a.v.length) {
      return a;
    }
    PathVal r = new PathVal();
    r.closed = a.closed;
    r.v = lerpArr(a.v, b.v, u);
    r.i = lerpArr(a.i, b.i, u);
    r.o = lerpArr(a.o, b.o, u);
    return r;
  }

  static float[] lerpArr(float[] a, float[] b, double u) {
    if (a == null) {
      return null;
    }
    float[] out = new float[a.length];
    for (int i = 0; i < a.length; i = i + 1) {
      float end = b != null && i < b.length ? b[i] : a[i];
      out[i] = (float) (a[i] + (end - a[i]) * u);
    }
    return out;
  }

  static PathVal evalPath(Object k, double frame) {
    if (k == null) {
      return null;
    }
    if (k instanceof JSONObject) {
      return pathFromObj((JSONObject) k);
    }
    if (!(k instanceof JSONArray)) {
      return null;
    }
    JSONArray arr = (JSONArray) k;
    if (arr.length() == 0) {
      return null;
    }
    Object f = arr.opt(0);
    if (!(f instanceof JSONObject)) {
      return null;
    }
    JSONObject fo = (JSONObject) f;
    if (!fo.has("t")) {
      return pathFromObj(fo);
    }
    int seg = segmentIndex(arr, frame);
    if (seg == -1) {
      JSONArray s = fo.optJSONArray("s");
      return s == null ? null : pathObjAt(s, 0);
    }
    if (seg == -2) {
      JSONObject l = arr.optJSONObject(arr.length() - 1);
      JSONArray s = l == null ? null : l.optJSONArray("s");
      return s == null ? null : pathObjAt(s, 0);
    }
    JSONObject a = arr.optJSONObject(seg);
    JSONObject b = arr.optJSONObject(seg + 1);
    if (a == null) {
      return null;
    }
    PathVal pa = pathObjAt(a.optJSONArray("s"), 0);
    if (a.optInt("h", 0) == 1 || b == null) {
      return pa;
    }
    PathVal pb = pathObjAt(a.optJSONArray("e"), 0);
    if (pb == null) {
      pb = pathObjAt(b.optJSONArray("s"), 0);
    }
    double ta = a.optDouble("t", 0);
    double tb = b.optDouble("t", ta);
    double u = tb > ta ? (frame - ta) / (tb - ta) : 0;
    u = easeU(a, b, u);
    return lerpPath(pa, pb, u);
  }

  static PathVal pathObjAt(JSONArray arr, int idx) {
    if (arr == null) {
      return null;
    }
    Object o = arr.opt(idx);
    return o instanceof JSONObject ? pathFromObj((JSONObject) o) : null;
  }

  static Path buildPath(PathVal pv) {
    Path path = new Path();
    if (pv == null || pv.v == null) {
      return path;
    }
    int n = pv.v.length / 2;
    if (n == 0) {
      return path;
    }
    path.moveTo(pv.v[0], pv.v[1]);
    int segs = pv.closed ? n : n - 1;
    for (int j = 0; j < segs; j = j + 1) {
      int cur = j;
      int nxt = (j + 1) % n;
      float c1x = pv.v[cur * 2] + pvAt(pv.o, cur * 2);
      float c1y = pv.v[cur * 2 + 1] + pvAt(pv.o, cur * 2 + 1);
      float c2x = pv.v[nxt * 2] + pvAt(pv.i, nxt * 2);
      float c2y = pv.v[nxt * 2 + 1] + pvAt(pv.i, nxt * 2 + 1);
      path.cubicTo(c1x, c1y, c2x, c2y, pv.v[nxt * 2], pv.v[nxt * 2 + 1]);
    }
    if (pv.closed) {
      path.close();
    }
    return path;
  }


  // ================= rendering bentuk =================

  static int clamp255(float v01) {
    int v = Math.round(v01 * 255.0f);
    if (v < 0) {
      return 0;
    }
    return v > 255 ? 255 : v;
  }

  static Paint withAlpha(Paint p, float factor) {
    if (p == null) {
      return null;
    }
    if (factor >= 0.999f) {
      return p;
    }
    Paint np = new Paint(p);
    int a = Math.round(p.getAlpha() * Math.max(0, factor));
    np.setAlpha(a);
    return np;
  }

  static Paint makeFillPaint(JSONObject item, double frame, float alpha) {
    float[] c = propArray(item, "c", frame, null);
    if (c == null || c.length < 3) {
      return null;
    }
    float a = c.length > 3 ? c[3] : 1.0f;
    float op = propScalar(item, "r", frame, 100) / 100.0f;
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    p.setStyle(Paint.Style.FILL);
    p.setColor(Color.argb(clamp255(a * alpha * op), clamp255(c[0]),
        clamp255(c[1]), clamp255(c[2])));
    return p;
  }

  static Paint makeStrokePaint(JSONObject item, double frame, float alpha) {
    float[] c = propArray(item, "c", frame, null);
    if (c == null || c.length < 3) {
      return null;
    }
    float a = c.length > 3 ? c[3] : 1.0f;
    float op = propScalar(item, "o", frame, 100) / 100.0f;
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    p.setStyle(Paint.Style.STROKE);
    p.setColor(Color.argb(clamp255(a * alpha * op), clamp255(c[0]),
        clamp255(c[1]), clamp255(c[2])));
    p.setStrokeWidth(Math.max(0, propScalar(item, "w", frame, 1)));
    int lc = item.optInt("lc", 1);
    p.setStrokeCap(lc == 2 ? Paint.Cap.ROUND
        : lc == 3 ? Paint.Cap.SQUARE : Paint.Cap.BUTT);
    int lj = item.optInt("lj", 1);
    p.setStrokeJoin(lj == 2 ? Paint.Join.ROUND
        : lj == 3 ? Paint.Join.BEVEL : Paint.Join.MITER);
    try {
      p.setStrokeMiter(Math.max(1, propScalar(item, "ml", frame, 4)));
    } catch (Exception e) {
      // abaikan
    }
    try {
      JSONArray d = item.optJSONArray("d");
      if (d != null) {
        float dash = -1;
        float gap = -1;
        for (int i = 0; i < d.length(); i = i + 1) {
          JSONObject seg = d.optJSONObject(i);
          if (seg == null) {
            continue;
          }
          String nm = seg.optString("n", "");
          JSONObject v = seg.optJSONObject("v");
          float val = v == null ? -1
              : evalArray(v.opt("k"), frame, new float[] { -1 })[0];
          if ("d".equals(nm)) {
            dash = val;
          } else if ("g".equals(nm)) {
            gap = val;
          }
        }
        if (dash > 0 && gap > 0) {
          p.setPathEffect(new DashPathEffect(new float[] { dash, gap }, 0));
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    return p;
  }

  static Path shapePath(JSONObject item, double frame) {
    Path path = new Path();
    try {
      String ty = item.optString("ty", "");
      if ("sh".equals(ty)) {
        JSONObject ks = item.optJSONObject("ks");
        PathVal pv = ks == null ? null : evalPath(ks.opt("k"), frame);
        return buildPath(pv);
      } else if ("rc".equals(ty)) {
        float[] p = propArray(item, "p", frame, new float[] { 0, 0 });
        float[] s = propArray(item, "s", frame, new float[] { 0, 0 });
        float r = Math.max(0, propScalar(item, "r", frame, 0));
        float hw = (s.length > 0 ? s[0] : 0) / 2.0f;
        float hh = (s.length > 1 ? s[1] : 0) / 2.0f;
        float cx = p.length > 0 ? p[0] : 0;
        float cy = p.length > 1 ? p[1] : 0;
        path.addRoundRect(new RectF(cx - hw, cy - hh, cx + hw, cy + hh),
            r, r, Path.Direction.CW);
        return path;
      } else if ("el".equals(ty)) {
        float[] p = propArray(item, "p", frame, new float[] { 0, 0 });
        float[] s = propArray(item, "s", frame, new float[] { 0, 0 });
        float hw = (s.length > 0 ? s[0] : 0) / 2.0f;
        float hh = (s.length > 1 ? s[1] : 0) / 2.0f;
        float cx = p.length > 0 ? p[0] : 0;
        float cy = p.length > 1 ? p[1] : 0;
        path.addOval(new RectF(cx - hw, cy - hh, cx + hw, cy + hh),
            Path.Direction.CW);
        return path;
      } else if ("sr".equals(ty)) {
        int sy = item.optInt("sy", 2);
        float[] p = propArray(item, "p", frame, new float[] { 0, 0 });
        int count = Math.max(3,
            Math.round(propScalar(item, "pt", frame, 5)));
        float outer = propScalar(item, "r", frame, 0);
        float inner = propScalar(item, "ir", frame, outer);
        float rot = propScalar(item, "or", frame, 0);
        float cx = p.length > 0 ? p[0] : 0;
        float cy = p.length > 1 ? p[1] : 0;
        boolean star = sy == 1;
        int verts = star ? count * 2 : count;
        for (int i = 0; i < verts; i = i + 1) {
          double stepDeg = star ? 180.0 / count : 360.0 / count;
          double ang = Math.toRadians(-90 + rot + i * stepDeg);
          float rad = star && i % 2 == 1 ? inner : outer;
          float x = cx + (float) (Math.cos(ang) * rad);
          float y = cy + (float) (Math.sin(ang) * rad);
          if (i == 0) {
            path.moveTo(x, y);
          } else {
            path.lineTo(x, y);
          }
        }
        path.close();
        return path;
      }
    } catch (Exception e) {
      return path;
    }
    return path;
  }

  static Path trimPath(Path src, float sPct, float ePct, float oPct) {
    try {
      PathMeasure pm = new PathMeasure(src, false);
      float len = pm.getLength();
      if (len <= 0) {
        return src;
      }
      float spanPct = ePct - sPct;
      if (spanPct >= 100) {
        return src;
      }
      if (spanPct < 0) {
        spanPct = 0;
      }
      float startPct = (sPct + oPct) % 100;
      if (startPct < 0) {
        startPct = startPct + 100;
      }
      float start = startPct / 100.0f * len;
      float span = spanPct / 100.0f * len;
      Path out = new Path();
      appendSegmentRange(src, start, start + span, out);
      if (start + span > len) {
        appendSegmentRange(src, 0, start + span - len, out);
      }
      return out;
    } catch (Exception e) {
      return src;
    }
  }

  private static void appendSegmentRange(Path src, float from, float to,
      Path out) {
    PathMeasure pm = new PathMeasure(src, false);
    float offset = 0;
    do {
      float segLen = pm.getLength();
      float a = Math.max(from - offset, 0);
      float b = Math.min(to - offset, segLen);
      if (b > a) {
        Path seg = new Path();
        pm.getSegment(a, b, seg, true);
        out.addPath(seg);
      }
      offset = offset + segLen;
    } while (pm.nextContour());
  }

  void renderItems(Canvas canvas, JSONArray items, double frame,
      float alpha, Matrix parent) {
    if (items == null) {
      return;
    }
    JSONObject trObj = null;
    JSONObject rpObj = null;
    for (int i = 0; i < items.length(); i = i + 1) {
      JSONObject it = items.optJSONObject(i);
      if (it == null) {
        continue;
      }
      String ty = it.optString("ty", "");
      if ("tr".equals(ty)) {
        trObj = it;
      } else if ("rp".equals(ty)) {
        rpObj = it;
      }
    }
    Matrix gm = parent;
    if (trObj != null) {
      Matrix tm = matrixOf(evalXform(trObj, frame));
      gm = new Matrix(parent);
      gm.preConcat(tm);
    }
    ArrayList<Path> paths = new ArrayList<Path>();
    Paint fill = null;
    Paint stroke = null;
    boolean hasTrim = false;
    float trimS = 0;
    float trimE = 100;
    float trimO = 0;
    for (int i = 0; i < items.length(); i = i + 1) {
      JSONObject it = items.optJSONObject(i);
      if (it == null) {
        continue;
      }
      String ty = it.optString("ty", "");
      if ("gr".equals(ty)) {
        renderItems(canvas, it.optJSONArray("it"), frame, alpha, gm);
      } else if ("sh".equals(ty) || "rc".equals(ty) || "el".equals(ty)
          || "sr".equals(ty)) {
        Path p = shapePath(it, frame);
        if (p != null) {
          paths.add(p);
        }
      } else if ("fl".equals(ty)) {
        Paint fp = makeFillPaint(it, frame, alpha);
        if (fp != null) {
          fill = fp;
        }
      } else if ("st".equals(ty)) {
        Paint sp = makeStrokePaint(it, frame, alpha);
        if (sp != null) {
          stroke = sp;
        }
      } else if ("tm".equals(ty)) {
        hasTrim = true;
        trimS = propScalar(it, "s", frame, 0);
        trimE = propScalar(it, "e", frame, 100);
        trimO = propScalar(it, "o", frame, 0);
      }
    }
    if (fill == null && stroke == null) {
      return;
    }
    int copies = 1;
    Matrix rpOff = null;
    float rpAlpha = 1;
    if (rpObj != null) {
      copies = Math.max(1,
          Math.round(propScalar(rpObj, "c", frame, 1)));
      JSONObject oObj = rpObj.optJSONObject("o");
      if (oObj != null) {
        Xform ox = evalXform(oObj, frame);
        rpAlpha = ox.alpha;
        rpOff = matrixOf(ox);
      }
    }
    Matrix cum = new Matrix();
    for (int copy = 0; copy < copies; copy = copy + 1) {
      float f = (float) Math.pow(Math.max(0, rpAlpha), copy);
      Paint fp = withAlpha(fill, f);
      Paint sp = withAlpha(stroke, f);
      for (int pi = 0; pi < paths.size(); pi = pi + 1) {
        Path p = paths.get(pi);
        Path tp = hasTrim ? trimPath(p, trimS, trimE, trimO) : p;
        Path q = new Path(tp);
        if (rpOff != null && copy > 0) {
          q.transform(cum);
        }
        q.transform(gm);
        if (fp != null) {
          canvas.drawPath(q, fp);
        }
        if (sp != null) {
          canvas.drawPath(q, sp);
        }
      }
      if (rpOff != null) {
        Matrix next = new Matrix(rpOff);
        next.preConcat(cum);
        cum = next;
      }
    }
  }

  void drawLayer(Canvas canvas, Layer l, double frame, Comp root) {
    if (l == null) {
      return;
    }
    if (frame < l.ip || frame >= l.op) {
      return;
    }
    Xform x = evalXform(l.ks, frame);
    float alpha = x.alpha;
    if (alpha < 0) {
      alpha = 0;
    }
    if (alpha > 1) {
      alpha = 1;
    }
    canvas.save();
    canvas.concat(matrixOf(x));
    try {
      if (l.ty == 4) {
        renderItems(canvas, l.shapes, frame, alpha, new Matrix());
      } else if (l.ty == 1) {
        if (l.solidRgb != null && l.w > 0 && l.h > 0) {
          Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
          p.setStyle(Paint.Style.FILL);
          p.setColor(Color.argb(clamp255(alpha),
              clamp255(l.solidRgb[0]), clamp255(l.solidRgb[1]),
              clamp255(l.solidRgb[2])));
          canvas.drawRect(0, 0, (float) l.w, (float) l.h, p);
        }
      } else if (l.ty == 0) {
        Comp sub = root == null || root.assets == null ? null
            : root.assets.get(l.refId);
        if (sub != null) {
          double subFrame = frame - l.st;
          canvas.save();
          if (l.w > 0 && sub.w > 0 && l.h > 0 && sub.h > 0) {
            canvas.scale((float) (l.w / sub.w), (float) (l.h / sub.h));
          }
          for (int i = 0; i < sub.layers.size(); i = i + 1) {
            drawLayer(canvas, sub.layers.get(i), subFrame, sub);
          }
          canvas.restore();
        }
      }
    } catch (Exception e) {
      // abaikan layer rusak
    }
    canvas.restore();
  }


  // ================= pemutaran =================

  private Comp comp = null;
  private double framePos = 0;
  private boolean playing = false;
  private boolean loop = true;
  private double speed = 1.0;
  private final Handler handler = new Handler(Looper.getMainLooper());
  private long lastMs = 0;

  private final Runnable ticker = new Runnable() {
    public void run() {
      step();
    }
  };

  public LottieView(Context context) {
    super(context);
    setWillNotDraw(false);
  }

  void setComp(Comp c) {
    comp = c;
    framePos = c == null ? 0 : c.ip;
    invalidate();
  }

  void setLoopSpeed(boolean loopFlag, double speedFactor) {
    loop = loopFlag;
    speed = speedFactor <= 0 ? 1.0 : speedFactor;
  }

  void setPlaying(boolean p) {
    playing = p;
    handler.removeCallbacks(ticker);
    if (p && comp != null) {
      lastMs = System.currentTimeMillis();
      handler.postDelayed(ticker, 16);
    }
    invalidate();
  }

  boolean isPlayingNow() {
    return playing;
  }

  int progressPercent() {
    if (comp == null) {
      return -1;
    }
    double span = comp.op - comp.ip;
    if (span <= 0) {
      return 0;
    }
    int pc = (int) Math.round((framePos - comp.ip) / span * 100.0);
    if (pc < 0) {
      return 0;
    }
    return pc > 100 ? 100 : pc;
  }

  void setProgressPercent(int pc) {
    if (comp == null) {
      return;
    }
    int c = pc < 0 ? 0 : pc > 100 ? 100 : pc;
    double span = comp.op - comp.ip;
    framePos = comp.ip + span * c / 100.0;
    playing = false;
    handler.removeCallbacks(ticker);
    invalidate();
  }

  void release() {
    playing = false;
    handler.removeCallbacks(ticker);
  }

  private void step() {
    if (comp == null || !playing) {
      return;
    }
    long now = System.currentTimeMillis();
    long dt = now - lastMs;
    lastMs = now;
    double adv = dt / 1000.0 * comp.fr * speed;
    framePos = framePos + adv;
    double span = comp.op - comp.ip;
    if (span > 0 && framePos >= comp.op) {
      if (loop) {
        framePos = comp.ip + (framePos - comp.ip) % span;
      } else {
        framePos = comp.op;
        playing = false;
        invalidate();
        return;
      }
    }
    invalidate();
    if (playing) {
      handler.postDelayed(ticker, 16);
    }
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    Comp c = comp;
    if (c == null || c.w <= 0 || c.h <= 0) {
      return;
    }
    float vw = getWidth();
    float vh = getHeight();
    if (vw <= 0 || vh <= 0) {
      return;
    }
    float scale = Math.min(vw / (float) c.w, vh / (float) c.h);
    canvas.save();
    canvas.translate((vw - (float) c.w * scale) / 2.0f,
        (vh - (float) c.h * scale) / 2.0f);
    canvas.scale(scale, scale);
    try {
      for (int i = 0; i < c.layers.size(); i = i + 1) {
        drawLayer(canvas, c.layers.get(i), framePos, c);
      }
    } catch (Exception e) {
      // abaikan frame rusak
    }
    canvas.restore();
  }

  @Override
  protected void onAttachedToWindow() {
    super.onAttachedToWindow();
    if (playing && comp != null) {
      lastMs = System.currentTimeMillis();
      handler.removeCallbacks(ticker);
      handler.postDelayed(ticker, 16);
    }
  }

  @Override
  protected void onDetachedFromWindow() {
    handler.removeCallbacks(ticker);
    super.onDetachedFromWindow();
  }
}
