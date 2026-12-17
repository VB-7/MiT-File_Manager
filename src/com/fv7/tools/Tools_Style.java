package com.fv7.tools;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.util.Base64;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.animation.RotateAnimation;
import android.view.animation.ScaleAnimation;
import android.view.animation.TranslateAnimation;
import android.widget.TextView;

import com.google.appinventor.components.annotations.DesignerComponent;
import com.google.appinventor.components.annotations.PropertyCategory;
import com.google.appinventor.components.annotations.SimpleEvent;
import com.google.appinventor.components.annotations.SimpleFunction;
import com.google.appinventor.components.annotations.SimpleObject;
import com.google.appinventor.components.annotations.SimpleProperty;
import com.google.appinventor.components.annotations.UsesPermissions;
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
import java.util.WeakHashMap;

@DesignerComponent(
    version = 1,
    description = "Tools_Style V2: gaya universal lintas komponen. Setiap "
        + "blok gaya menerima Target (komponen apa pun yang terlihat) "
        + "sebagai soket pertama, jadi satu blok berlaku untuk semua "
        + "tools. Latar warna/gradien/border/radius/bentuk tersusun dalam "
        + "satu drawable (yang terakhir menang per properti); ripple "
        + "membungkus latar saat itu (pasang paling akhir). Getter hanya "
        + "untuk properti bernilai tunggal; setter yang tidak berlaku "
        + "pada jenis Target memicu ErrorOccurred, getter yang tidak "
        + "berlaku mengembalikan nilai netral. Pilihan tetap memakai "
        + "helper bertoken teks yang menempel setelah blok induknya "
        + "(Orientation/Shape/Visibility/Typeface/Direction) dan soketnya "
        + "juga menerima teks yang sama. Lottie dikelola di sini dengan "
        + "UniqueId generik. Satuan jarak piksel apa adanya.",
    category = ComponentCategory.EXTENSION,
    nonVisible = true,
    androidMinSdk = 21,
    iconName = "aiwebres/tools_style.jpg",
    helpUrl = "https://github.com/VB-7/MiT-File_Manager")
@SimpleObject(external = true)
@UsesPermissions({"android.permission.READ_EXTERNAL_STORAGE",
    "android.permission.INTERNET"})
public class Tools_Style extends AndroidNonvisibleComponent {

  private static final String OP = "Style";

  private final Context context;
  private final Activity activity;

  private static final Object lottieLock = new Object();
  private static final HashMap<Integer, LottieView> lottieViews =
      new HashMap<Integer, LottieView>();
  private static final ArrayList<Integer> lottieOrder =
      new ArrayList<Integer>();

  private static final WeakHashMap<View, String> typefacePresets =
      new WeakHashMap<View, String>();
  private static final WeakHashMap<View, String> runningAnims =
      new WeakHashMap<View, String>();

  public Tools_Style(ComponentContainer container) {
    super(container.$form());
    this.context = container.$context();
    this.activity = container.$context();
  }

  // ================= helper internal =================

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

  private View viewOf(AndroidViewComponent comp, String op) {
    if (comp == null) {
      Shared.err(this, OP, 0, op + ": komponen tidak valid");
      return null;
    }
    try {
      View v = comp.getView();
      if (v == null) {
        Shared.err(this, OP, 0, op + ": view tidak ada");
        return null;
      }
      return v;
    } catch (Exception e) {
      Shared.err(this, OP, 0, op + ": view tidak bisa diakses");
      return null;
    }
  }

  private TextView textViewOf(AndroidViewComponent comp, String op) {
    View v = viewOf(comp, op);
    if (v == null) {
      return null;
    }
    if (!(v instanceof TextView)) {
      Shared.err(this, OP, 0,
          op + ": khusus komponen teks (Label/TextBox/Button)");
      return null;
    }
    return (TextView) v;
  }

  private GradientDrawable currentBg(View v) {
    try {
      if (v.getBackground() instanceof GradientDrawable) {
        return (GradientDrawable) v.getBackground();
      }
    } catch (Exception e) {
      // abaikan
    }
    return new GradientDrawable();
  }

  private static String normToken(String s) {
    return s == null ? "" : s.trim().toLowerCase();
  }

  private static String errMsg(Exception e, String fallback) {
    String m = e == null ? null : e.getMessage();
    return m == null || m.length() == 0 ? fallback : m;
  }

  private GradientDrawable.Orientation gradientOrientation(String token) {
    String t = normToken(token);
    if ("left_right".equals(t)) {
      return GradientDrawable.Orientation.LEFT_RIGHT;
    }
    if ("right_left".equals(t)) {
      return GradientDrawable.Orientation.RIGHT_LEFT;
    }
    if ("top_bottom".equals(t)) {
      return GradientDrawable.Orientation.TOP_BOTTOM;
    }
    if ("bottom_top".equals(t)) {
      return GradientDrawable.Orientation.BOTTOM_TOP;
    }
    if ("tl_br".equals(t)) {
      return GradientDrawable.Orientation.TL_BR;
    }
    if ("tr_bl".equals(t)) {
      return GradientDrawable.Orientation.TR_BL;
    }
    if ("bl_tr".equals(t)) {
      return GradientDrawable.Orientation.BL_TR;
    }
    if ("br_tl".equals(t)) {
      return GradientDrawable.Orientation.BR_TL;
    }
    return null;
  }

  private Integer shapeOf(String token) {
    String t = normToken(token);
    if ("rectangle".equals(t)) {
      return Integer.valueOf(GradientDrawable.RECTANGLE);
    }
    if ("oval".equals(t)) {
      return Integer.valueOf(GradientDrawable.OVAL);
    }
    if ("line".equals(t)) {
      return Integer.valueOf(GradientDrawable.LINE);
    }
    if ("ring".equals(t)) {
      return Integer.valueOf(GradientDrawable.RING);
    }
    return null;
  }

  private Integer visibilityOf(String token) {
    String t = normToken(token);
    if ("visible".equals(t)) {
      return Integer.valueOf(View.VISIBLE);
    }
    if ("invisible".equals(t)) {
      return Integer.valueOf(View.INVISIBLE);
    }
    if ("gone".equals(t)) {
      return Integer.valueOf(View.GONE);
    }
    return null;
  }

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
      throw new Exception("sumber kosong");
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
      c.setRequestProperty("User-Agent", "MiT-FileManager");
      int code = c.getResponseCode();
      if (code < 200 || code >= 300) {
        try {
          c.disconnect();
        } catch (Exception e) {
          // abaikan
        }
        throw new Exception("HTTP " + code);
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
      if (!Shared.ensurePermission(form, activity,
          Shared.PERM_READ_STORAGE)) {
        throw new Exception("butuh izin baca storage");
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
    throw new Exception("sumber tidak ditemukan");
  }

  // ================= latar: warna/gambar/radius/border =================

  @SimpleFunction(description = "SET: Warna latar solid Target (int ARGB). "
      + "Latar bawaan diganti; bertarung dengan warna latar dinamis Core "
      + "— yang dipanggil terakhir menang.")
  public void SetBackgroundColor(AndroidViewComponent comp, int color) {
    View v = viewOf(comp, "BackgroundColor");
    if (v == null) {
      return;
    }
    try {
      GradientDrawable g = currentBg(v);
      g.setColor(color);
      v.setBackgroundDrawable(g);
    } catch (Exception e) {
      Shared.err(this, OP, 0, "BackgroundColor: " + errMsg(e, "gagal"));
    }
  }

  @SimpleFunction(description = "GET: Warna latar solid Target saat ini; "
      + "0 bila latar bukan warna solid/transparan.")
  public int GetBackgroundColor(AndroidViewComponent comp) {
    View v = viewOfQuiet(comp);
    if (v == null) {
      return 0;
    }
    try {
      Drawable bg = v.getBackground();
      if (bg instanceof GradientDrawable) {
        ColorStateList cs = ((GradientDrawable) bg).getColor();
        return cs == null ? 0 : cs.getDefaultColor();
      }
    } catch (Exception e) {
      // abaikan
    }
    return 0;
  }

  @SimpleFunction(description = "SET: Gambar latar Target dari sumber "
      + "universal (URL/path/asset/base64/file:// seperti Tools_Image). "
      + "Decode di luar UI thread; gagal muat = ErrorOccurred dan latar "
      + "lama dipertahankan.")
  public void SetBackgroundImage(AndroidViewComponent comp,
      final String source) {
    final View v = viewOf(comp, "BackgroundImage");
    if (v == null) {
      return;
    }
    final String s = Shared.clean(source == null ? "" : source);
    if (s.length() == 0) {
      Shared.err(this, OP, 0, "BackgroundImage: sumber kosong");
      return;
    }
    AsynchUtil.runAsynchronously(new Runnable() {
      public void run() {
        Bitmap bmp = null;
        try {
          byte[] data = loadSourceBytes(s);
          if (data == null || data.length == 0) {
            Shared.err(Tools_Style.this, OP, 0,
                "BackgroundImage: sumber tidak terbaca");
            return;
          }
          BitmapFactory.Options o = new BitmapFactory.Options();
          o.inJustDecodeBounds = true;
          BitmapFactory.decodeByteArray(data, 0, data.length, o);
          int sample = 1;
          while (((o.outWidth / sample) > 2048
              || (o.outHeight / sample) > 2048) && sample < 16) {
            sample = sample * 2;
          }
          BitmapFactory.Options o2 = new BitmapFactory.Options();
          o2.inSampleSize = sample;
          bmp = BitmapFactory.decodeByteArray(data, 0, data.length, o2);
        } catch (Exception e) {
          Shared.err(Tools_Style.this, OP, 0,
              "BackgroundImage: " + errMsg(e, "gagal dimuat"));
          return;
        }
        if (bmp == null) {
          Shared.err(Tools_Style.this, OP, 0,
              "BackgroundImage: bukan gambar yang valid");
          return;
        }
        final Bitmap fBmp = bmp;
        try {
          v.post(new Runnable() {
            public void run() {
              try {
                v.setBackgroundDrawable(new BitmapDrawable(
                    context.getResources(), fBmp));
              } catch (Exception e) {
                Shared.err(Tools_Style.this, OP, 0,
                    "BackgroundImage: gagal dipasang");
              }
            }
          });
        } catch (Exception e) {
          Shared.err(Tools_Style.this, OP, 0,
              "BackgroundImage: gagal dipasang");
        }
      }
    });
  }

  @SimpleFunction(description = "SET: Radius sudut latar Target (px). "
      + "Bekerja dengan latar warna/gradien/border bergaya Style; "
      + "diterapkan sebagai drawable sudut membulat.")
  public void SetCornerRadius(AndroidViewComponent comp, float radiusPx) {
    View v = viewOf(comp, "CornerRadius");
    if (v == null) {
      return;
    }
    try {
      GradientDrawable g = currentBg(v);
      g.setCornerRadius(Math.max(0, Math.round(radiusPx)));
      v.setBackgroundDrawable(g);
    } catch (Exception e) {
      Shared.err(this, OP, 0, "CornerRadius: " + errMsg(e, "gagal"));
    }
  }

  @SimpleFunction(description = "GET: Radius sudut latar saat ini (px); "
      + "0 bila tak ada.")
  public int GetCornerRadius(AndroidViewComponent comp) {
    View v = viewOfQuiet(comp);
    if (v == null) {
      return 0;
    }
    try {
      Drawable bg = v.getBackground();
      if (bg instanceof GradientDrawable) {
        float r = ((GradientDrawable) bg).getCornerRadius();
        return r <= 0 ? 0 : Math.round(r);
      }
    } catch (Exception e) {
      // abaikan
    }
    return 0;
  }

  @SimpleFunction(description = "SET: Garis tepi latar Target (warna "
      + "int ARGB + tebal px). WidthPx 0 = tanpa garis tepi.")
  public void SetBorder(AndroidViewComponent comp, int color,
      float widthPx) {
    View v = viewOf(comp, "Border");
    if (v == null) {
      return;
    }
    try {
      GradientDrawable g = currentBg(v);
      g.setStroke(Math.max(0, Math.round(widthPx)), color);
      v.setBackgroundDrawable(g);
    } catch (Exception e) {
      Shared.err(this, OP, 0, "Border: " + errMsg(e, "gagal"));
    }
  }

  // ================= latar: gradien =================

  @SimpleFunction(description = "SET: Latar gradien linear Target dari "
      + "daftar warna int ARGB (minimal 2). Soket Orientation diisi "
      + "helper OrientationLeftRight/dll atau teks yang sama "
      + "(left_right/right_left/top_bottom/bottom_top/tl_br/tr_bl/bl_tr/"
      + "br_tl); nilai lain = ErrorOccurred.")
  public void SetGradient(AndroidViewComponent comp, Object colors,
      String orientation) {
    View v = viewOf(comp, "Gradient");
    if (v == null) {
      return;
    }
    GradientDrawable.Orientation ori = gradientOrientation(orientation);
    if (ori == null) {
      Shared.err(this, OP, 0, "Gradient: Orientation tidak dikenal "
          + "(pakai OrientationLeftRight/dll)");
      return;
    }
    ArrayList<Integer> list = new ArrayList<Integer>();
    try {
      if (colors instanceof YailList) {
        for (Object x : ((YailList) colors).toArray()) {
          if (x instanceof Number) {
            list.add(Integer.valueOf(((Number) x).intValue()));
          } else if (x != null) {
            try {
              list.add(Integer.valueOf(
                  Integer.parseInt(x.toString().trim())));
            } catch (Exception e) {
              // abaikan item
            }
          }
        }
      } else if (colors instanceof List) {
        for (Object x : (List<?>) colors) {
          if (x instanceof Number) {
            list.add(Integer.valueOf(((Number) x).intValue()));
          }
        }
      } else if (colors instanceof Number) {
        list.add(Integer.valueOf(((Number) colors).intValue()));
      }
    } catch (Exception e) {
      // abaikan
    }
    if (list.size() < 2) {
      Shared.err(this, OP, 0, "Gradient: butuh minimal 2 warna");
      return;
    }
    try {
      GradientDrawable g = currentBg(v);
      int[] arr = new int[list.size()];
      for (int i = 0; i < list.size(); i = i + 1) {
        arr[i] = list.get(i).intValue();
      }
      g.setColors(arr);
      g.setOrientation(ori);
      v.setBackgroundDrawable(g);
    } catch (Exception e) {
      Shared.err(this, OP, 0, "Gradient: " + errMsg(e, "gagal"));
    }
  }

  @SimpleProperty(description = "Helper tetap soket Orientation pada "
      + "SetGradient: kiri ke kanan.",
      category = PropertyCategory.BEHAVIOR)
  public String OrientationLeftRight() {
    return "left_right";
  }

  @SimpleProperty(description = "Helper tetap soket Orientation pada "
      + "SetGradient: kanan ke kiri.",
      category = PropertyCategory.BEHAVIOR)
  public String OrientationRightLeft() {
    return "right_left";
  }

  @SimpleProperty(description = "Helper tetap soket Orientation pada "
      + "SetGradient: atas ke bawah.",
      category = PropertyCategory.BEHAVIOR)
  public String OrientationTopBottom() {
    return "top_bottom";
  }

  @SimpleProperty(description = "Helper tetap soket Orientation pada "
      + "SetGradient: bawah ke atas.",
      category = PropertyCategory.BEHAVIOR)
  public String OrientationBottomTop() {
    return "bottom_top";
  }

  @SimpleProperty(description = "Helper tetap soket Orientation pada "
      + "SetGradient: kiri-atas ke kanan-bawah.",
      category = PropertyCategory.BEHAVIOR)
  public String OrientationTlBr() {
    return "tl_br";
  }

  @SimpleProperty(description = "Helper tetap soket Orientation pada "
      + "SetGradient: kanan-atas ke kiri-bawah.",
      category = PropertyCategory.BEHAVIOR)
  public String OrientationTrBl() {
    return "tr_bl";
  }

  @SimpleProperty(description = "Helper tetap soket Orientation pada "
      + "SetGradient: kiri-bawah ke kanan-atas.",
      category = PropertyCategory.BEHAVIOR)
  public String OrientationBlTr() {
    return "bl_tr";
  }

  @SimpleProperty(description = "Helper tetap soket Orientation pada "
      + "SetGradient: kanan-bawah ke kiri-atas.",
      category = PropertyCategory.BEHAVIOR)
  public String OrientationBrTl() {
    return "br_tl";
  }

  @SimpleFunction(description = "SET: Latar gradien radial Target "
      + "(warna tengah ke warna tepi, radius px).")
  public void SetRadialGradient(AndroidViewComponent comp, int centerColor,
      int edgeColor, float radiusPx) {
    View v = viewOf(comp, "RadialGradient");
    if (v == null) {
      return;
    }
    try {
      GradientDrawable g = currentBg(v);
      g.setColors(new int[] { centerColor, edgeColor });
      g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
      g.setGradientRadius(Math.max(0, Math.round(radiusPx)));
      v.setBackgroundDrawable(g);
    } catch (Exception e) {
      Shared.err(this, OP, 0, "RadialGradient: " + errMsg(e, "gagal"));
    }
  }

  // ================= latar: bentuk/effects =================

  @SimpleFunction(description = "SET: Bentuk latar Target. Soket Shape "
      + "diisi helper ShapeRectangle/ShapeOval/ShapeLine/ShapeRing atau "
      + "teks yang sama; nilai lain = ErrorOccurred. Dipadukan dengan "
      + "warna/border/radius.")
  public void SetShape(AndroidViewComponent comp, String shape) {
    View v = viewOf(comp, "Shape");
    if (v == null) {
      return;
    }
    Integer s = shapeOf(shape);
    if (s == null) {
      Shared.err(this, OP, 0, "Shape: nilai tidak dikenal "
          + "(pakai ShapeRectangle/ShapeOval/ShapeLine/ShapeRing)");
      return;
    }
    try {
      GradientDrawable g = currentBg(v);
      g.setShape(s.intValue());
      v.setBackgroundDrawable(g);
    } catch (Exception e) {
      Shared.err(this, OP, 0, "Shape: " + errMsg(e, "gagal"));
    }
  }

  @SimpleProperty(description = "Helper tetap soket Shape pada "
      + "SetShape: persegi.",
      category = PropertyCategory.BEHAVIOR)
  public String ShapeRectangle() {
    return "rectangle";
  }

  @SimpleProperty(description = "Helper tetap soket Shape pada "
      + "SetShape: oval/lingkaran.",
      category = PropertyCategory.BEHAVIOR)
  public String ShapeOval() {
    return "oval";
  }

  @SimpleProperty(description = "Helper tetap soket Shape pada "
      + "SetShape: garis.",
      category = PropertyCategory.BEHAVIOR)
  public String ShapeLine() {
    return "line";
  }

  @SimpleProperty(description = "Helper tetap soket Shape pada "
      + "SetShape: cincin.",
      category = PropertyCategory.BEHAVIOR)
  public String ShapeRing() {
    return "ring";
  }

  @SimpleFunction(description = "SET: Memotong Target menjadi lingkaran "
      + "penuh (clipToOutline oval mengikuti ukuran Target).")
  public void SetCircular(AndroidViewComponent comp) {
    View v = viewOf(comp, "Circular");
    if (v == null) {
      return;
    }
    try {
      GradientDrawable g = currentBg(v);
      g.setShape(GradientDrawable.OVAL);
      v.setBackgroundDrawable(g);
    } catch (Exception e) {
      Shared.err(this, OP, 0, "Circular: " + errMsg(e, "gagal"));
    }
  }

  @SimpleFunction(description = "SET: Garis tepi melingkar Target "
      + "(warna int ARGB + tebal px), pendamping SetCircular.")
  public void SetCircularBorder(AndroidViewComponent comp, int color,
      float widthPx) {
    View v = viewOf(comp, "CircularBorder");
    if (v == null) {
      return;
    }
    try {
      GradientDrawable g = currentBg(v);
      g.setShape(GradientDrawable.OVAL);
      g.setStroke(Math.max(0, Math.round(widthPx)), color);
      v.setBackgroundDrawable(g);
    } catch (Exception e) {
      Shared.err(this, OP, 0, "CircularBorder: " + errMsg(e, "gagal"));
    }
  }

  @SimpleFunction(description = "SET: Efek sentuh beriak (ripple) Target "
      + "dengan warna int ARGB, terlihat saat ditekan. Membungkus latar "
      + "saat ini — pasang paling akhir.")
  public void SetRipple(AndroidViewComponent comp, int color) {
    View v = viewOf(comp, "Ripple");
    if (v == null) {
      return;
    }
    try {
      Drawable content = v.getBackground();
      ColorStateList cs = ColorStateList.valueOf(color);
      RippleDrawable r = new RippleDrawable(cs, content, null);
      v.setBackgroundDrawable(r);
      try {
        v.setClickable(true);
      } catch (Exception e) {
        // abaikan
      }
    } catch (Exception e) {
      Shared.err(this, OP, 0, "Ripple: " + errMsg(e, "gagal"));
    }
  }

  @SimpleFunction(description = "SET: Garis tepi putus-putus/garis "
      + "Target; Dashed=true memakai DashLengthPx/DashGapPx, false garis "
      + "penuh setebal WidthPx.")
  public void SetStroke(AndroidViewComponent comp, int color,
      float widthPx, boolean dashed, float dashLengthPx, float dashGapPx) {
    View v = viewOf(comp, "Stroke");
    if (v == null) {
      return;
    }
    try {
      GradientDrawable g = currentBg(v);
      if (dashed) {
        g.setStroke(Math.max(0, Math.round(widthPx)), color,
            Math.max(0, dashLengthPx), Math.max(0, dashGapPx));
      } else {
        g.setStroke(Math.max(0, Math.round(widthPx)), color);
      }
      v.setBackgroundDrawable(g);
    } catch (Exception e) {
      Shared.err(this, OP, 0, "Stroke: " + errMsg(e, "gagal"));
    }
  }


  // ================= visibilitas =================

  @SimpleFunction(description = "SET: Visibilitas Target. Soket "
      + "Visibility diisi helper VisibilityVisible/VisibilityInvisible/"
      + "VisibilityGone atau teks yang sama (visible/invisible/gone); "
      + "nilai lain = ErrorOccurred.")
  public void SetVisibility(AndroidViewComponent comp, String visibility) {
    View v = viewOf(comp, "Visibility");
    if (v == null) {
      return;
    }
    Integer vis = visibilityOf(visibility);
    if (vis == null) {
      Shared.err(this, OP, 0, "Visibility: nilai tidak dikenal "
          + "(pakai VisibilityVisible/VisibilityInvisible/VisibilityGone)");
      return;
    }
    try {
      v.setVisibility(vis.intValue());
    } catch (Exception e) {
      Shared.err(this, OP, 0, "Visibility: " + errMsg(e, "gagal"));
    }
  }

  @SimpleProperty(description = "Helper tetap soket Visibility pada "
      + "SetVisibility: tampak.",
      category = PropertyCategory.BEHAVIOR)
  public String VisibilityVisible() {
    return "visible";
  }

  @SimpleProperty(description = "Helper tetap soket Visibility pada "
      + "SetVisibility: tak terlihat, tetap menempati ruang.",
      category = PropertyCategory.BEHAVIOR)
  public String VisibilityInvisible() {
    return "invisible";
  }

  @SimpleProperty(description = "Helper tetap soket Visibility pada "
      + "SetVisibility: tak terlihat, tak menempati ruang.",
      category = PropertyCategory.BEHAVIOR)
  public String VisibilityGone() {
    return "gone";
  }

  @SimpleFunction(description = "GET: Visibilitas Target saat ini "
      + "sebagai teks token (visible/invisible/gone, sama dengan isi "
      + "soket SetVisibility); kosong bila Target tidak valid.")
  public String GetVisibility(AndroidViewComponent comp) {
    View v = viewOfQuiet(comp);
    if (v == null) {
      return "";
    }
    try {
      int vis = v.getVisibility();
      if (vis == View.INVISIBLE) {
        return "invisible";
      }
      if (vis == View.GONE) {
        return "gone";
      }
      return "visible";
    } catch (Exception e) {
      return "";
    }
  }

  // ================= rotasi/elevasi =================

  @SimpleFunction(description = "SET: Rotasi Target (derajat, searah "
      + "jarum jam).")
  public void SetRotation(AndroidViewComponent comp, float degrees) {
    View v = viewOf(comp, "Rotation");
    if (v == null) {
      return;
    }
    try {
      v.setRotation(degrees);
    } catch (Exception e) {
      Shared.err(this, OP, 0, "Rotation: " + errMsg(e, "gagal"));
    }
  }

  @SimpleFunction(description = "GET: Rotasi Target saat ini (derajat, "
      + "dibulatkan); 0 bila Target tidak valid.")
  public long GetRotation(AndroidViewComponent comp) {
    View v = viewOfQuiet(comp);
    if (v == null) {
      return 0;
    }
    try {
      return Math.round(v.getRotation());
    } catch (Exception e) {
      return 0;
    }
  }

  @SimpleFunction(description = "SET: Elevasi (bayangan terangkat) "
      + "Target dalam px.")
  public void SetElevation(AndroidViewComponent comp, float px) {
    View v = viewOf(comp, "Elevation");
    if (v == null) {
      return;
    }
    try {
      v.setElevation(Math.max(0, px));
    } catch (Exception e) {
      Shared.err(this, OP, 0, "Elevation: " + errMsg(e, "gagal"));
    }
  }

  @SimpleFunction(description = "GET: Elevasi Target saat ini (px, "
      + "dibulatkan); 0 bila Target tidak valid.")
  public long GetElevation(AndroidViewComponent comp) {
    View v = viewOfQuiet(comp);
    if (v == null) {
      return 0;
    }
    try {
      return Math.round(v.getElevation());
    } catch (Exception e) {
      return 0;
    }
  }

  // ================= padding/margin =================

  @SimpleFunction(description = "SET: Padding dalam Target (px per "
      + "sisi): LeftPx, TopPx, RightPx, BottomPx.")
  public void SetPadding(AndroidViewComponent comp, float leftPx,
      float topPx, float rightPx, float bottomPx) {
    View v = viewOf(comp, "Padding");
    if (v == null) {
      return;
    }
    try {
      v.setPadding(Math.round(leftPx), Math.round(topPx),
          Math.round(rightPx), Math.round(bottomPx));
    } catch (Exception e) {
      Shared.err(this, OP, 0, "Padding: " + errMsg(e, "gagal"));
    }
  }

  @SimpleFunction(description = "GET: List [Left, Top, Right, Bottom] "
      + "padding Target (px); list kosong bila Target tidak valid.")
  public List<Object> GetPadding(AndroidViewComponent comp) {
    ArrayList<Object> out = new ArrayList<Object>();
    View v = viewOfQuiet(comp);
    if (v == null) {
      return out;
    }
    try {
      out.add(Long.valueOf(v.getPaddingLeft()));
      out.add(Long.valueOf(v.getPaddingTop()));
      out.add(Long.valueOf(v.getPaddingRight()));
      out.add(Long.valueOf(v.getPaddingBottom()));
    } catch (Exception e) {
      out.clear();
    }
    return out;
  }

  @SimpleFunction(description = "SET: Margin luar Target (px per "
      + "sisi) lewat LayoutParams yang berlaku. Target tanpa "
      + "LayoutParams induk = ErrorOccurred.")
  public void SetMargin(AndroidViewComponent comp, float leftPx,
      float topPx, float rightPx, float bottomPx) {
    View v = viewOf(comp, "Margin");
    if (v == null) {
      return;
    }
    try {
      ViewGroup.LayoutParams lp = v.getLayoutParams();
      if (lp instanceof ViewGroup.MarginLayoutParams) {
        ((ViewGroup.MarginLayoutParams) lp).setMargins(
            Math.round(leftPx), Math.round(topPx), Math.round(rightPx),
            Math.round(bottomPx));
        v.requestLayout();
      } else {
        Shared.err(this, OP, 0, "Margin: induk tidak mendukung margin "
            + "(mis. TableArrangement)");
      }
    } catch (Exception e) {
      Shared.err(this, OP, 0, "Margin: " + errMsg(e, "gagal"));
    }
  }

  @SimpleFunction(description = "GET: List [Left, Top, Right, Bottom] "
      + "margin Target (px); list kosong bila tanpa LayoutParams.")
  public List<Object> GetMargin(AndroidViewComponent comp) {
    ArrayList<Object> out = new ArrayList<Object>();
    View v = viewOfQuiet(comp);
    if (v == null) {
      return out;
    }
    try {
      ViewGroup.LayoutParams lp = v.getLayoutParams();
      if (lp instanceof ViewGroup.MarginLayoutParams) {
        ViewGroup.MarginLayoutParams mlp =
            (ViewGroup.MarginLayoutParams) lp;
        out.add(Long.valueOf(mlp.leftMargin));
        out.add(Long.valueOf(mlp.topMargin));
        out.add(Long.valueOf(mlp.rightMargin));
        out.add(Long.valueOf(mlp.bottomMargin));
      }
    } catch (Exception e) {
      out.clear();
    }
    return out;
  }

  // ================= opasitas =================

  @SimpleFunction(description = "SET: Opasitas Target 0-100 "
      + "(100 = penuh).")
  public void SetOpacity(AndroidViewComponent comp, int percent) {
    View v = viewOf(comp, "Opacity");
    if (v == null) {
      return;
    }
    try {
      int p = Math.max(0, Math.min(100, percent));
      v.setAlpha(p / 100.0f);
    } catch (Exception e) {
      Shared.err(this, OP, 0, "Opacity: " + errMsg(e, "gagal"));
    }
  }

  @SimpleFunction(description = "GET: Opasitas Target saat ini "
      + "(0-100); 0 bila Target tidak valid.")
  public long GetOpacity(AndroidViewComponent comp) {
    View v = viewOfQuiet(comp);
    if (v == null) {
      return 0;
    }
    try {
      return Math.round(v.getAlpha() * 100.0f);
    } catch (Exception e) {
      return 0;
    }
  }

  // ================= teks =================

  @SimpleFunction(description = "SET: Warna teks Target (int ARGB). "
      + "Hanya komponen teks; selain itu ErrorOccurred.")
  public void SetTextColor(AndroidViewComponent comp, int color) {
    TextView tv = textViewOf(comp, "TextColor");
    if (tv == null) {
      return;
    }
    try {
      tv.setTextColor(color);
    } catch (Exception e) {
      Shared.err(this, OP, 0, "TextColor: " + errMsg(e, "gagal"));
    }
  }

  @SimpleFunction(description = "GET: Warna teks Target; 0 bila bukan "
      + "komponen teks.")
  public int GetTextColor(AndroidViewComponent comp) {
    View v = viewOfQuiet(comp);
    if (!(v instanceof TextView)) {
      return 0;
    }
    try {
      return ((TextView) v).getCurrentTextColor();
    } catch (Exception e) {
      return 0;
    }
  }

  @SimpleFunction(description = "SET: Ukuran teks Target dalam px "
      + "mentah. Hanya komponen teks; selain itu ErrorOccurred.")
  public void SetTextSize(AndroidViewComponent comp, float sizePx) {
    TextView tv = textViewOf(comp, "TextSize");
    if (tv == null) {
      return;
    }
    try {
      tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(0, sizePx));
    } catch (Exception e) {
      Shared.err(this, OP, 0, "TextSize: " + errMsg(e, "gagal"));
    }
  }

  @SimpleFunction(description = "GET: Ukuran teks Target (px, "
      + "dibulatkan); 0 bila bukan komponen teks.")
  public long GetTextSize(AndroidViewComponent comp) {
    View v = viewOfQuiet(comp);
    if (!(v instanceof TextView)) {
      return 0;
    }
    try {
      return Math.round(((TextView) v).getTextSize());
    } catch (Exception e) {
      return 0;
    }
  }

  private Typeface typefaceOf(String token) {
    String t = normToken(token);
    if ("default".equals(t)) {
      return Typeface.DEFAULT;
    }
    if ("default_bold".equals(t)) {
      return Typeface.create(Typeface.DEFAULT, Typeface.BOLD);
    }
    if ("sans_serif".equals(t)) {
      return Typeface.create("sans-serif", Typeface.NORMAL);
    }
    if ("serif".equals(t)) {
      return Typeface.create("serif", Typeface.NORMAL);
    }
    if ("monospace".equals(t)) {
      return Typeface.create("monospace", Typeface.NORMAL);
    }
    if ("cursive".equals(t)) {
      return Typeface.create("cursive", Typeface.NORMAL);
    }
    return null;
  }

  @SimpleFunction(description = "SET: Jenis huruf teks Target. Soket "
      + "Typeface diisi helper TypefaceDefault/dll atau teks yang sama "
      + "(default/default_bold/sans_serif/serif/monospace/cursive). "
      + "Hanya komponen teks; selain itu ErrorOccurred.")
  public void SetTextTypeface(AndroidViewComponent comp, String typeface) {
    TextView tv = textViewOf(comp, "TextTypeface");
    if (tv == null) {
      return;
    }
    Typeface tf = typefaceOf(typeface);
    if (tf == null) {
      Shared.err(this, OP, 0, "TextTypeface: nilai tidak dikenal "
          + "(pakai TypefaceDefault/dll)");
      return;
    }
    try {
      tv.setTypeface(tf);
      synchronized (typefacePresets) {
        typefacePresets.put(tv, normToken(typeface));
      }
    } catch (Exception e) {
      Shared.err(this, OP, 0, "TextTypeface: " + errMsg(e, "gagal"));
    }
  }

  @SimpleProperty(description = "Helper tetap soket Typeface pada "
      + "SetTextTypeface: default.",
      category = PropertyCategory.BEHAVIOR)
  public String TypefaceDefault() {
    return "default";
  }

  @SimpleProperty(description = "Helper tetap soket Typeface pada "
      + "SetTextTypeface: default tebal.",
      category = PropertyCategory.BEHAVIOR)
  public String TypefaceDefaultBold() {
    return "default_bold";
  }

  @SimpleProperty(description = "Helper tetap soket Typeface pada "
      + "SetTextTypeface: sans-serif.",
      category = PropertyCategory.BEHAVIOR)
  public String TypefaceSansSerif() {
    return "sans_serif";
  }

  @SimpleProperty(description = "Helper tetap soket Typeface pada "
      + "SetTextTypeface: serif.",
      category = PropertyCategory.BEHAVIOR)
  public String TypefaceSerif() {
    return "serif";
  }

  @SimpleProperty(description = "Helper tetap soket Typeface pada "
      + "SetTextTypeface: monospace.",
      category = PropertyCategory.BEHAVIOR)
  public String TypefaceMonospace() {
    return "monospace";
  }

  @SimpleProperty(description = "Helper tetap soket Typeface pada "
      + "SetTextTypeface: cursive.",
      category = PropertyCategory.BEHAVIOR)
  public String TypefaceCursive() {
    return "cursive";
  }

  @SimpleFunction(description = "GET: Nama preset jenis huruf yang "
      + "terakhir dipasang Style pada Target; kosong bila belum "
      + "pernah atau bukan komponen teks.")
  public String GetTextTypeface(AndroidViewComponent comp) {
    View v = viewOfQuiet(comp);
    if (!(v instanceof TextView)) {
      return "";
    }
    synchronized (typefacePresets) {
      String hit = typefacePresets.get(v);
      return hit == null ? "" : hit;
    }
  }

  @SimpleFunction(description = "SET: Isi teks Target. Hanya "
      + "komponen teks; selain itu ErrorOccurred.")
  public void SetText(AndroidViewComponent comp, String text) {
    TextView tv = textViewOf(comp, "Text");
    if (tv == null) {
      return;
    }
    try {
      tv.setText(text == null ? "" : text);
    } catch (Exception e) {
      Shared.err(this, OP, 0, "Text: " + errMsg(e, "gagal"));
    }
  }

  @SimpleFunction(description = "GET: Isi teks Target; kosong bila "
      + "bukan komponen teks.")
  public String GetText(AndroidViewComponent comp) {
    View v = viewOfQuiet(comp);
    if (!(v instanceof TextView)) {
      return "";
    }
    try {
      CharSequence cs = ((TextView) v).getText();
      return cs == null ? "" : cs.toString();
    } catch (Exception e) {
      return "";
    }
  }

  @SimpleFunction(description = "SET: Spasi baris (px, tambahan "
      + "terhadap bawaan) dan spasi antarhuruf Target. Hanya komponen "
      + "teks; selain itu ErrorOccurred.")
  public void SetTextSpace(AndroidViewComponent comp, float lineSpacePx,
      float letterSpace) {
    TextView tv = textViewOf(comp, "TextSpace");
    if (tv == null) {
      return;
    }
    try {
      tv.setLineSpacing(Math.max(0, lineSpacePx), 1.0f);
      try {
        tv.setLetterSpacing(letterSpace);
      } catch (Exception e) {
        // abaikan (API lama)
      }
    } catch (Exception e) {
      Shared.err(this, OP, 0, "TextSpace: " + errMsg(e, "gagal"));
    }
  }

  // ================= enabled =================

  @SimpleFunction(description = "SET: Mengaktifkan/menonaktifkan "
      + "Target (nonaktif = tak dapat disentuh dan tampak redup sesuai "
      + "jenisnya).")
  public void SetEnabled(AndroidViewComponent comp, boolean enabled) {
    View v = viewOf(comp, "Enabled");
    if (v == null) {
      return;
    }
    try {
      v.setEnabled(enabled);
    } catch (Exception e) {
      Shared.err(this, OP, 0, "Enabled: " + errMsg(e, "gagal"));
    }
  }

  @SimpleFunction(description = "IS: True bila Target aktif.")
  public boolean IsEnabled(AndroidViewComponent comp) {
    View v = viewOfQuiet(comp);
    if (v == null) {
      return false;
    }
    try {
      return v.isEnabled();
    } catch (Exception e) {
      return false;
    }
  }


  // ================= animasi =================

  private void play(final AndroidViewComponent comp, final View v,
      final Animation a, final int durationMs, final String op,
      final String type) {
    if (v == null) {
      return;
    }
    try {
      if (durationMs > 0) {
        a.setDuration(durationMs);
      }
      String prevType = null;
      synchronized (runningAnims) {
        prevType = runningAnims.get(v);
        if (type != null && !"".equals(type)) {
          runningAnims.put(v, type);
        }
      }
      if (prevType != null) {
        AnimationEnded(comp, prevType);
      }
      if (type != null && !"".equals(type)) {
        try {
          a.setAnimationListener(new Animation.AnimationListener() {
            public void onAnimationStart(Animation an) {
              AnimationStarted(comp, type);
            }
            public void onAnimationEnd(Animation an) {
              synchronized (runningAnims) {
                if (type.equals(runningAnims.get(v))) {
                  runningAnims.remove(v);
                }
              }
              AnimationEnded(comp, type);
            }
            public void onAnimationRepeat(Animation an) {
              // abaikan
            }
          });
        } catch (Exception e) {
          // abaikan
        }
      }
      try {
        v.post(new Runnable() {
          public void run() {
            try {
              v.startAnimation(a);
            } catch (Exception e) {
              Shared.err(Tools_Style.this, OP, 0, "animasi gagal");
            }
          }
        });
      } catch (Exception e) {
        v.startAnimation(a);
      }
    } catch (Exception e) {
      Shared.err(this, OP, 0, op + " gagal");
    }
  }

  @SimpleFunction(description = "CALL: Animasi opacity Target dari "
      + "StartPercent ke EndPercent selama DurationMillis ms. Setelah "
      + "selesai, opasitas berakhir pada EndPercent. Hasil lewat event "
      + "AnimationStarted/AnimationEnded.")
  public void AnimateFade(AndroidViewComponent comp, int durationMs,
      int startPercent, int endPercent) {
    View v = viewOf(comp, "Fade");
    if (v == null) {
      return;
    }
    float s = Math.max(0, Math.min(100, startPercent)) / 100.0f;
    float e = Math.max(0, Math.min(100, endPercent)) / 100.0f;
    AlphaAnimation a = new AlphaAnimation(s, e);
    a.setFillAfter(true);
    play(comp, v, a, durationMs, "fade", "fade");
  }

  @SimpleFunction(description = "CALL: Animasi Target meluncur masuk "
      + "dari Direction selama DurationMillis ms, berakhir pada posisi "
      + "semula. Soket Direction diisi helper SlideInFromLeft/dll atau "
      + "teks yang sama (left/right/top/bottom); nilai lain = "
      + "ErrorOccurred.")
  public void AnimateSlideIn(AndroidViewComponent comp, int durationMs,
      String direction) {
    View v = viewOf(comp, "SlideIn");
    if (v == null) {
      return;
    }
    String d = normToken(direction);
    Animation a;
    if ("left".equals(d)) {
      a = new TranslateAnimation(Animation.RELATIVE_TO_SELF, -1.0f,
          Animation.RELATIVE_TO_SELF, 0.0f, Animation.RELATIVE_TO_SELF, 0.0f,
          Animation.RELATIVE_TO_SELF, 0.0f);
    } else if ("right".equals(d)) {
      a = new TranslateAnimation(Animation.RELATIVE_TO_SELF, 1.0f,
          Animation.RELATIVE_TO_SELF, 0.0f, Animation.RELATIVE_TO_SELF, 0.0f,
          Animation.RELATIVE_TO_SELF, 0.0f);
    } else if ("top".equals(d)) {
      a = new TranslateAnimation(Animation.RELATIVE_TO_SELF, 0.0f,
          Animation.RELATIVE_TO_SELF, 0.0f, Animation.RELATIVE_TO_SELF, -1.0f,
          Animation.RELATIVE_TO_SELF, 0.0f);
    } else if ("bottom".equals(d)) {
      a = new TranslateAnimation(Animation.RELATIVE_TO_SELF, 0.0f,
          Animation.RELATIVE_TO_SELF, 0.0f, Animation.RELATIVE_TO_SELF, 1.0f,
          Animation.RELATIVE_TO_SELF, 0.0f);
    } else {
      Shared.err(this, OP, 0, "SlideIn: Direction harus "
          + "left/right/top/bottom (pakai SlideInFromLeft/dll)");
      return;
    }
    play(comp, v, a, durationMs, "slidein", "slide");
  }

  @SimpleProperty(description = "Helper tetap soket Direction pada "
      + "AnimateSlideIn: dari kiri.",
      category = PropertyCategory.BEHAVIOR)
  public String SlideInFromLeft() {
    return "left";
  }

  @SimpleProperty(description = "Helper tetap soket Direction pada "
      + "AnimateSlideIn: dari kanan.",
      category = PropertyCategory.BEHAVIOR)
  public String SlideInFromRight() {
    return "right";
  }

  @SimpleProperty(description = "Helper tetap soket Direction pada "
      + "AnimateSlideIn: dari atas.",
      category = PropertyCategory.BEHAVIOR)
  public String SlideInFromTop() {
    return "top";
  }

  @SimpleProperty(description = "Helper tetap soket Direction pada "
      + "AnimateSlideIn: dari bawah.",
      category = PropertyCategory.BEHAVIOR)
  public String SlideInFromBottom() {
    return "bottom";
  }

  @SimpleFunction(description = "CALL: Animasi skala Target ke "
      + "ToXPercent/ToYPercent dari ukuran semula selama "
      + "DurationMillis ms; ukuran akhir adalah persentase tujuan "
      + "terhadap semula.")
  public void AnimateScale(AndroidViewComponent comp, int durationMs,
      int toXPercent, int toYPercent) {
    View v = viewOf(comp, "Scale");
    if (v == null) {
      return;
    }
    float fx = v.getScaleX();
    float fy = v.getScaleY();
    float tx = Math.max(0, toXPercent) / 100.0f;
    float ty = Math.max(0, toYPercent) / 100.0f;
    ScaleAnimation a = new ScaleAnimation(fx, tx, fy, ty,
        Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
    a.setFillAfter(true);
    play(comp, v, a, durationMs, "scale", "scale");
  }

  @SimpleFunction(description = "CALL: Animasi rotasi Target sebesar "
      + "Degrees selama DurationMillis ms dari rotasi saat ini.")
  public void AnimateRotation(AndroidViewComponent comp, int durationMs,
      float degrees) {
    View v = viewOf(comp, "RotationAnim");
    if (v == null) {
      return;
    }
    float from = v.getRotation();
    RotateAnimation a = new RotateAnimation(from, from + degrees,
        Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f);
    a.setFillAfter(true);
    play(comp, v, a, durationMs, "rotation", "rotate");
  }

  @SimpleFunction(description = "IS: True bila salah satu animasi "
      + "Style sedang berjalan pada Target.")
  public boolean IsAnimationRunning(AndroidViewComponent comp) {
    View v = viewOfQuiet(comp);
    if (v == null) {
      return false;
    }
    try {
      Animation a = v.getAnimation();
      return a != null && a.hasStarted() && !a.hasEnded();
    } catch (Exception e) {
      return false;
    }
  }

  @SimpleFunction(description = "SET: Mengembalikan gaya Target ke "
      + "keadaan netral: latar efek Style dihapus (termasuk "
      + "gradien/border/ripple/radius/bentuk), padding dan margin 0, "
      + "opacity 100, rotasi 0, elevasi 0, animasi berjalan dibatalkan. "
      + "Isi dan properti teks tidak diubah.")
  public void SetClearStyle(AndroidViewComponent comp) {
    View v = viewOf(comp, "ClearStyle");
    if (v == null) {
      return;
    }
    try {
      String runningType = null;
      synchronized (runningAnims) {
        runningType = runningAnims.remove(v);
      }
      try {
        v.clearAnimation();
      } catch (Exception e) {
        // abaikan
      }
      if (runningType != null) {
        AnimationEnded(comp, runningType);
      }
      try {
        v.setBackgroundDrawable(null);
      } catch (Exception e) {
        // abaikan
      }
      v.setPadding(0, 0, 0, 0);
      try {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
          ((ViewGroup.MarginLayoutParams) lp).setMargins(0, 0, 0, 0);
          v.requestLayout();
        }
      } catch (Exception e) {
        // abaikan
      }
      v.setAlpha(1.0f);
      v.setRotation(0.0f);
      v.setScaleX(1.0f);
      v.setScaleY(1.0f);
      v.setTranslationX(0.0f);
      v.setTranslationY(0.0f);
      v.setElevation(0.0f);
    } catch (Exception e) {
      Shared.err(this, OP, 0, "ClearStyle: " + errMsg(e, "gagal"));
    }
  }

  // ================= Lottie =================

  private LottieView lottieOf(int uniqueId) {
    synchronized (lottieLock) {
      return lottieViews.get(Integer.valueOf(uniqueId));
    }
  }

  @SimpleFunction(description = "CALL: Membuat view animasi Lottie di "
      + "dalam Container dengan sumber universal (URL/path/asset/"
      + "base64 JSON Lottie). Loop=true mengulang tanpa henti; Speed "
      + "adalah laju putar (1 = normal). Container bukan ViewGroup = "
      + "ErrorOccurred. View mulai bermain otomatis setelah dimuat; "
      + "gagal muat = ErrorOccurred dan UniqueId tidak terdaftar.")
  public void CreateLottie(int uniqueId, AndroidViewComponent container,
      String source, boolean loop, double speed) {
    if (uniqueId < 1) {
      Shared.err(this, OP, uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    View cv = viewOfQuiet(container);
    if (cv == null) {
      Shared.err(this, OP, uniqueId, "CreateLottie: container tidak valid");
      return;
    }
    if (!(cv instanceof ViewGroup)) {
      Shared.err(this, OP, uniqueId,
          "CreateLottie: container bukan ViewGroup");
      return;
    }
    final ViewGroup parent = (ViewGroup) cv;
    final String src = Shared.clean(source == null ? "" : source);
    if (src.length() == 0) {
      Shared.err(this, OP, uniqueId, "CreateLottie: sumber kosong");
      return;
    }
    final int fId = uniqueId;
    final boolean fLoop = loop;
    final double fSpeed = speed;
    AsynchUtil.runAsynchronously(new Runnable() {
      public void run() {
        LottieView.Comp comp = null;
        String failMsg = null;
        try {
          byte[] data = loadSourceBytes(src);
          if (data == null || data.length == 0) {
            failMsg = "sumber tidak terbaca";
          } else {
            String json = new String(data, "UTF-8").trim();
            comp = LottieView.parse(json);
          }
        } catch (Exception e) {
          failMsg = errMsg(e, "Lottie gagal dimuat");
        }
        if (comp == null) {
          Shared.err(Tools_Style.this, OP, fId,
              failMsg == null ? "Lottie gagal dimuat" : failMsg);
          return;
        }
        final LottieView.Comp fComp = comp;
        try {
          parent.post(new Runnable() {
            public void run() {
              try {
                LottieView lv = new LottieView(context);
                lv.setComp(fComp);
                lv.setLoopSpeed(fLoop, fSpeed);
                lv.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
                LottieView old = null;
                synchronized (lottieLock) {
                  old = lottieViews.get(Integer.valueOf(fId));
                }
                if (old != null) {
                  try {
                    if (old.getParent() instanceof ViewGroup) {
                      ((ViewGroup) old.getParent()).removeView(old);
                    }
                  } catch (Exception e) {
                    // abaikan
                  }
                  old.release();
                }
                parent.addView(lv);
                synchronized (lottieLock) {
                  if (!lottieViews.containsKey(Integer.valueOf(fId))) {
                    lottieOrder.add(Integer.valueOf(fId));
                  }
                  lottieViews.put(Integer.valueOf(fId), lv);
                }
                lv.setPlaying(true);
              } catch (Exception e) {
                Shared.err(Tools_Style.this, OP, fId,
                    "CreateLottie: " + errMsg(e, "gagal dibuat"));
              }
            }
          });
        } catch (Exception e) {
          Shared.err(Tools_Style.this, OP, fId,
              "CreateLottie: " + errMsg(e, "gagal dibuat"));
        }
      }
    });
  }

  @SimpleFunction(description = "SET: Memainkan/menjedakan view "
      + "Lottie UniqueId.")
  public void SetLottiePlaying(int uniqueId, boolean playing) {
    LottieView lv = lottieOf(uniqueId);
    if (lv == null) {
      return;
    }
    try {
      lv.setPlaying(playing);
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "GET: Progres animasi Lottie "
      + "UniqueId (0-100); -1 bila ID tak dikenal.")
  public long GetLottieProgress(int uniqueId) {
    LottieView lv = lottieOf(uniqueId);
    if (lv == null) {
      return -1;
    }
    try {
      return lv.progressPercent();
    } catch (Exception e) {
      return -1;
    }
  }

  @SimpleFunction(description = "SET: Melompatkan animasi Lottie "
      + "UniqueId ke Progress (0-100) dan menahan di posisi itu sampai "
      + "SetLottiePlaying(true).")
  public void SetLottieProgress(int uniqueId, long progress) {
    LottieView lv = lottieOf(uniqueId);
    if (lv == null) {
      return;
    }
    try {
      lv.setProgressPercent((int) progress);
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "SET: Menghapus view Lottie UniqueId "
      + "dari containernya dan membatalkan registrasinya.")
  public void RemoveLottie(int uniqueId) {
    LottieView lv;
    synchronized (lottieLock) {
      lv = lottieViews.remove(Integer.valueOf(uniqueId));
      lottieOrder.remove(Integer.valueOf(uniqueId));
    }
    if (lv == null) {
      return;
    }
    try {
      lv.release();
    } catch (Exception e) {
      // abaikan
    }
    try {
      if (lv.getParent() instanceof ViewGroup) {
        ((ViewGroup) lv.getParent()).removeView(lv);
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "GET: Semua ID view Lottie yang "
      + "terdaftar.")
  public List<Integer> GetListLottieIds() {
    synchronized (lottieLock) {
      return new ArrayList<Integer>(lottieOrder);
    }
  }

  @SimpleFunction(description = "IS: True bila UniqueId adalah view "
      + "Lottie yang masih terdaftar.")
  public boolean IsLottieIdActive(int uniqueId) {
    synchronized (lottieLock) {
      return lottieViews.containsKey(Integer.valueOf(uniqueId));
    }
  }

  // ================= error + operasi =================

  @SimpleFunction(description = "GET: Pesan error terakhir operasi "
      + "ini (polling). Pasangan event: ErrorOccurred.")
  public String LastError(String operation) {
    return Shared.lastError(operation == null ? "" : operation);
  }

  @SimpleProperty(description = "Nama operasi Style untuk if di "
      + "ErrorOccurred.",
      category = PropertyCategory.BEHAVIOR)
  public String OpStyle() {
    return "Style";
  }

  // ================= EVENTS =================

  @SimpleEvent(description = "Animasi pada Target mulai: jenisnya "
      + "fade/slide/scale/rotate.")
  public void AnimationStarted(AndroidViewComponent comp, String animationType) {
    Shared.fire(this, "AnimationStarted", comp,
        animationType == null ? "" : animationType);
  }

  @SimpleEvent(description = "Animasi pada Target selesai (atau "
      + "dibatalkan oleh animasi baru pada Target yang sama).")
  public void AnimationEnded(AndroidViewComponent comp, String animationType) {
    Shared.fire(this, "AnimationEnded", comp,
        animationType == null ? "" : animationType);
  }

  @SimpleEvent(description = "SATU-SATUNYA error Tools_Style. "
      + "Component = OpStyle untuk if. UniqueId = ID Lottie terkait "
      + "bila ada, 0 untuk kegagalan gaya umum. Pasangan get: "
      + "LastError.")
  public void ErrorOccurred(String component, int id, String message) {
    Shared.fire(this, "ErrorOccurred",
        component == null ? "" : component, Integer.valueOf(id),
        message == null ? "" : message);
  }
}
