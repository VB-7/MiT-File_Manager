package com.fv7.tools;

import android.app.Activity;
import android.app.Dialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.service.notification.StatusBarNotification;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.google.appinventor.components.annotations.DesignerComponent;
import com.google.appinventor.components.annotations.PropertyCategory;
import com.google.appinventor.components.annotations.SimpleEvent;
import com.google.appinventor.components.annotations.SimpleFunction;
import com.google.appinventor.components.annotations.SimpleObject;
import com.google.appinventor.components.annotations.SimpleProperty;
import com.google.appinventor.components.annotations.UsesPermissions;
import com.google.appinventor.components.annotations.UsesBroadcastReceivers;
import com.google.appinventor.components.annotations.androidmanifest.ActionElement;
import com.google.appinventor.components.annotations.androidmanifest.IntentFilterElement;
import com.google.appinventor.components.annotations.androidmanifest.ReceiverElement;
import com.google.appinventor.components.common.ComponentCategory;
import com.google.appinventor.components.runtime.AndroidNonvisibleComponent;
import com.google.appinventor.components.runtime.AndroidViewComponent;
import com.google.appinventor.components.runtime.ComponentContainer;
import com.google.appinventor.components.runtime.EventDispatcher;
import com.google.appinventor.components.runtime.OnDestroyListener;
import com.google.appinventor.components.runtime.PermissionResultHandler;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@DesignerComponent(
    version = 1,
    description = "Tools_Sheet V2: tiga keluarga dalam satu " +
        "komponen. (1) Custom sheet: pengguna membuat container " +
        "lebih dulu (mis. Tools_Layout beserta isinya), lalu " +
        "mendaftarkannya dengan RegisterSheet dan mengaturnya " +
        "dengan SetSheetStyle; sheet mengambil container jadi itu " +
        "dan menampilkannya apa adanya dalam dialog. Gravity dan " +
        "AnimationType memakai helper tetap khusus soketnya " +
        "(GravityBottom dan kawan; SlideFromBottomAnimation dan " +
        "kawan; bawaan slide_from_bottom), atau teks yang sama bila " +
        "diketik langsung. Width/Height: -1 match parent, -2 wrap " +
        "content. (2) Notifikasi NotificationCenter proper API " +
        "26+: ChannelId adalah String; ShowNotification pada " +
        "channel yang belum dibuat ditolak lewat ErrorOccurred. " +
        "Gaya big_text/big_picture dan sampai 2 tombol aksi " +
        "disimpan per ID dan berlaku pada penayangan berikutnya " +
        "(penayangan ulang seketika bila sedang tampil). (3) Toast " +
        "teks biasa. Id bebas dari CreateUniqueId Tools_Base.",
    category = ComponentCategory.EXTENSION,
    nonVisible = true,
    androidMinSdk = 21,
    iconName = "aiwebres/tools_sheet.jpg",
    helpUrl = "https://github.com/VB-7/MiT-File_Manager")
@SimpleObject(external = true)
@UsesPermissions({"android.permission.POST_NOTIFICATIONS"})
@UsesBroadcastReceivers(receivers = {
    @ReceiverElement(name = "com.fv7.tools.NotificationActionReceiver",
        exported = "false",
        intentFilters = {
            @IntentFilterElement(actionElements = {
                @ActionElement(
                    name = "com.fv7.tools.NOTIF_ACTION") }) }) })
public class Tools_Sheet extends AndroidNonvisibleComponent
    implements OnDestroyListener {

  private static final String DEFAULT_CHANNEL_ID = "tools_sheet_default";

  private final Activity activity;
  private final Context context;
  private final float density;

  private static final class Sheet {
    Dialog dialog;
    View content;
    ViewGroup parent;
    int index;
    ViewGroup.LayoutParams lp;
    boolean silent;
    boolean removing = false;
    int gravity;
    String animType;
    long animMs;
    boolean swipe;
    long widthPx = -1;
    long heightPx = -2;
    int dimPercent = 60;
    boolean cancelable = true;
  }

  private static final class NotifHolder {
    String channelId = "";
    String title = "";
    String content = "";
    boolean ongoing = false;
    boolean autoCancel = true;
    String style = "normal";
    String bigText = "";
    String imageSource = "";
    ArrayList<String> actionTitles = new ArrayList<String>();
    ArrayList<String> actionData = new ArrayList<String>();
    boolean progress = false;
    int percent = 0;
  }

  private static final Map<Integer, Sheet> sheets =
      new HashMap<Integer, Sheet>();
  private static final ArrayList<Integer> sheetOrder =
      new ArrayList<Integer>();
  private static final Map<Integer, NotifHolder> notifHolders =
      new HashMap<Integer, NotifHolder>();
  private static final Object sheetLock = new Object();
  private static volatile Tools_Sheet liveInstance = null;
  private static ExecutorService notifExec = null;

  public static Tools_Sheet liveInstance() {
    return liveInstance;
  }

  private static ExecutorService notifExecutor() {
    synchronized (sheetLock) {
      if (notifExec == null) {
        notifExec = Executors.newSingleThreadExecutor();
      }
      return notifExec;
    }
  }

  private NotifHolder holderFor(int uniqueId) {
    synchronized (sheetLock) {
      NotifHolder h = notifHolders.get(Integer.valueOf(uniqueId));
      if (h == null) {
        h = new NotifHolder();
        notifHolders.put(Integer.valueOf(uniqueId), h);
      }
      return h;
    }
  }

  private NotificationManager mgr() {
    try {
      return (NotificationManager) context.getSystemService(
          Context.NOTIFICATION_SERVICE);
    } catch (Exception e) {
      return null;
    }
  }

  public Tools_Sheet(ComponentContainer container) {
    super(container.$form());
    this.activity = container.$context();
    this.context = container.$context();
    float d = 1.0f;
    try {
      d = context.getResources().getDisplayMetrics().density;
    } catch (Exception e) {
      // abaikan
    }
    this.density = d <= 0 ? 1.0f : d;
    liveInstance = this;
  }

  private int dp(float v) {
    return Math.round(v * density);
  }

  private static void restore(Sheet s) {
    try {
      if (s.content != null && s.parent != null) {
        if (s.content.getParent() instanceof ViewGroup) {
          ((ViewGroup) s.content.getParent()).removeView(s.content);
        }
        ViewGroup.LayoutParams use = s.lp;
        if (use == null) {
          use = new ViewGroup.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT,
              ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        if (s.index >= 0 && s.index <= s.parent.getChildCount()) {
          s.parent.addView(s.content, s.index, use);
        } else {
          s.parent.addView(s.content, use);
        }
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  private static void forget(int id) {
    synchronized (sheetLock) {
      sheets.remove(Integer.valueOf(id));
      sheetOrder.remove(Integer.valueOf(id));
    }
  }

  @SimpleFunction(description = "CALL: Mendaftarkan container " +
      "yang sudah dibuat pengguna sebagai sheet UniqueId dengan " +
      "gaya bawaan (gravity bottom, lebar match parent, tinggi " +
      "wrap, peredupan 60%, animasi slide_from_bottom 300ms, dapat " +
      "dibatalkan, geser-untuk-tutup aktif). Container diambil apa " +
      "adanya — sheet tidak membuat atau menyusun isi apa pun, ia " +
      "menampilkan container itu sendiri. UniqueId yang sudah " +
      "terdaftar ditolak.")
  public void RegisterSheet(final int id, final AndroidViewComponent content) {
    doRegister(id, content, 80, -1, -2, 60, "slide_bottom", 300, true, true);
  }

  @SimpleFunction(description = "SET: Mengatur gaya sheet UniqueId. " +
      "Gravity diisi helper tetap bottom/top/left/right/center " +
      "(GravityBottom dan kawan, nempel setelah blok ini), atau " +
      "teks yang sama bila diketik langsung; nilai lain = " +
      "ErrorOccurred. WidthPx/HeightPx: px, atau -1 = match " +
      "parent, -2 = wrap content. DimPercent: peredupan latar " +
      "0-100. AnimationType diisi helper tetap slide_from_bottom/" +
      "slide_from_top/slide_from_left/slide_from_right/none " +
      "(SlideFromBottomAnimation dan kawan), atau teks yang sama; " +
      "nilai lain = ErrorOccurred. AnimationDurationMs <= 0 = " +
      "300 (bawaan). Cancelable=false = tombol kembali dan " +
      "ketukan luar tidak menutup. SwipeToDismiss=true = geser " +
      "menutup sheet.")
  public void SetSheetStyle(final int uniqueId, String gravity,
      long widthPx, long heightPx, long dimPercent, String animationType,
      long animationDurationMs, final boolean cancelable,
      final boolean swipeToDismiss) {
    final Sheet s = need(uniqueId, "SetSheetStyle");
    if (s == null) {
      return;
    }
    int g = gravityOf(gravity);
    if (g < 0) {
      Shared.err(this, "Sheet", uniqueId,
          "SetSheetStyle: Gravity harus bottom/top/left/right/" +
              "center, diterima: " + (gravity == null ? "" : gravity));
      return;
    }
    String at = animOf(animationType);
    if (at == null) {
      Shared.err(this, "Sheet", uniqueId,
          "SetSheetStyle: AnimationType harus slide_from_bottom/" +
              "slide_from_top/slide_from_left/slide_from_right/none" +
              ", diterima: " + (animationType == null ? "" : animationType));
      return;
    }
    s.gravity = g;
    s.animType = at;
    s.animMs = animationDurationMs > 0 ? animationDurationMs : 300;
    s.swipe = swipeToDismiss;
    s.widthPx = widthPx;
    s.heightPx = heightPx;
    s.dimPercent = (int) Math.max(0, Math.min(100, dimPercent));
    s.cancelable = cancelable;
    applyWindowStyle(s);
  }

  private static int gravityOf(String token) {
    String t = token == null ? ""
        : token.trim().toLowerCase(java.util.Locale.US);
    if ("bottom".equals(t)) {
      return 80;
    }
    if ("top".equals(t)) {
      return 48;
    }
    if ("left".equals(t)) {
      return 3;
    }
    if ("right".equals(t)) {
      return 5;
    }
    if ("center".equals(t)) {
      return 17;
    }
    return -1;
  }

  private static String animOf(String token) {
    String t = token == null ? ""
        : token.trim().toLowerCase(java.util.Locale.US);
    if ("slide_from_bottom".equals(t)) {
      return "slide_bottom";
    }
    if ("slide_from_top".equals(t)) {
      return "slide_top";
    }
    if ("slide_from_left".equals(t)) {
      return "slide_left";
    }
    if ("slide_from_right".equals(t)) {
      return "slide_right";
    }
    if ("none".equals(t)) {
      return "none";
    }
    return null;
  }

  private static int winSize(long v) {
    if (v == -1) {
      return WindowManager.LayoutParams.MATCH_PARENT;
    }
    if (v <= 0) {
      return WindowManager.LayoutParams.WRAP_CONTENT;
    }
    return v > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) v;
  }

  private void applyWindowStyleNow(final Sheet s) {
    try {
      Dialog d = s.dialog;
      if (d == null) {
        return;
      }
      d.setCancelable(s.cancelable);
      d.setCanceledOnTouchOutside(s.cancelable);
      Window w = d.getWindow();
      if (w != null) {
        w.setGravity(s.gravity);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        WindowManager.LayoutParams lp = w.getAttributes();
        lp.width = winSize(s.widthPx);
        lp.height = winSize(s.heightPx);
        lp.dimAmount = s.dimPercent / 100.0f;
        w.setAttributes(lp);
        try {
          w.setBackgroundDrawableResource(android.R.color.transparent);
        } catch (Exception e) {
          // abaikan
        }
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  private void applyWindowStyle(final Sheet s) {
    try {
      activity.runOnUiThread(new Runnable() {
        public void run() {
          applyWindowStyleNow(s);
        }
      });
    } catch (Exception e) {
      applyWindowStyleNow(s);
    }
  }

  /** Daftarkan sheet dengan gaya eksplisit (dipakai RegisterSheet). */
  private void doRegister(final int id, final AndroidViewComponent content,
      final int gravity, final long widthPx, final long heightPx,
      final long dimPercent, final String animationType,
      final long animationDurationMs, final boolean cancelable,
      final boolean swipeToDismiss) {
    if (content == null) {
      Shared.err(this, "Sheet", id, "konten tidak valid");
      return;
    }
    if (id < 1) {
      Shared.err(this, "Sheet", id,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    synchronized (sheetLock) {
      if (sheets.containsKey(Integer.valueOf(id))) {
        Shared.err(this, "Sheet", id, "ID " + id + " sudah terdaftar " +
            "(RemoveSheetId dulu)");
        return;
      }
    }
    final int g;
    if (gravity == 48 || gravity == 17 || gravity == 3 || gravity == 5) {
      g = gravity;
    } else {
      g = 80;
    }
    String at = animationType == null ? "" : animationType.trim().toLowerCase();
    if (!"slide_top".equals(at) && !"slide_left".equals(at)
        && !"slide_right".equals(at) && !"fade".equals(at)
        && !"none".equals(at)) {
      at = "slide_bottom";
    }
    final String fAt = at;
    final long fMs = animationDurationMs > 0 ? animationDurationMs : 300;
    try {
      final View v;
      try {
        v = content.getView();
      } catch (Exception e) {
        Shared.err(this, "Sheet", id, "view konten tidak ada");
        return;
      }
      if (v == null) {
        Shared.err(this, "Sheet", id, "view konten tidak ada");
        return;
      }
      final Sheet s = new Sheet();
      s.content = v;
      s.silent = false;
      s.gravity = g;
      s.animType = fAt;
      s.animMs = fMs;
      s.swipe = swipeToDismiss;
      s.widthPx = widthPx;
      s.heightPx = heightPx;
      s.dimPercent = (int) Math.max(0, Math.min(100, dimPercent));
      s.cancelable = cancelable;
      try {
        if (v.getParent() instanceof ViewGroup) {
          s.parent = (ViewGroup) v.getParent();
          s.index = s.parent.indexOfChild(v);
          s.lp = v.getLayoutParams();
        }
      } catch (Exception e) {
        // abaikan
      }
      final Dialog d = new Dialog(activity);
      try {
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
      } catch (Exception e) {
        // abaikan
      }
      s.dialog = d;
      d.setCancelable(cancelable);
      d.setCanceledOnTouchOutside(cancelable);
      d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
        public void onDismiss(android.content.DialogInterface di) {
          try {
            restore(s);
          } catch (Exception e) {
            // abaikan
          }
          if (s.removing) {
            SheetHidden(id);
            forget(id);
          } else if (s.silent) {
            forget(id);
          } else {
            SheetHidden(id);
          }
        }
      });
      applyWindowStyle(s);
      synchronized (sheetLock) {
        if (sheets.containsKey(Integer.valueOf(id))) {
          Shared.err(this, "Sheet", id, "ID " + id + " sudah terdaftar " +
              "(RemoveSheetId dulu)");
          return;
        }
        sheets.put(Integer.valueOf(id), s);
        sheetOrder.add(Integer.valueOf(id));
      }
    } catch (Exception e) {
      String m = e.getMessage();
      Shared.err(this, "Sheet", id,
          m == null ? "register gagal" : "register gagal: " + m);
    }
  }

  private Sheet need(int id, String op) {
    Sheet s;
    synchronized (sheetLock) {
      s = sheets.get(Integer.valueOf(id));
    }
    if (s == null) {
      Shared.err(this, "Sheet", id, op + ": id belum diregister");
      return null;
    }
    return s;
  }

  private void slideIn(final Sheet s, final View v, final Runnable after) {
    final Runnable fin = after == null ? new Runnable() {
      public void run() {
      }
    } : after;
    try {
      v.post(new Runnable() {
        public void run() {
          try {
            if ("none".equals(s.animType)) {
              fin.run();
              return;
            }
            if ("fade".equals(s.animType)) {
              v.setAlpha(0.0f);
              v.animate().alpha(1.0f).setDuration(s.animMs)
                  .withEndAction(fin).start();
              return;
            }
            int w = v.getWidth();
            int h = v.getHeight();
            if (w <= 0) {
              w = dp(300);
            }
            if (h <= 0) {
              h = dp(300);
            }
            if ("slide_top".equals(s.animType)) {
              v.setTranslationY(-h);
            } else if ("slide_left".equals(s.animType)) {
              v.setTranslationX(-w);
            } else if ("slide_right".equals(s.animType)) {
              v.setTranslationX(w);
            } else {
              v.setTranslationY(h);
            }
            v.animate().translationX(0).translationY(0)
                .setDuration(s.animMs).withEndAction(fin).start();
          } catch (Exception e) {
            fin.run();
          }
        }
      });
    } catch (Exception e) {
      fin.run();
    }
  }

  private void slideOut(final Sheet s, final View v, final Runnable after) {
    try {
      if (s.dialog == null || !s.dialog.isShowing()
          || "none".equals(s.animType)) {
        after.run();
        return;
      }
      if ("fade".equals(s.animType)) {
        v.animate().alpha(0.0f).setDuration(Math.min(s.animMs, 200))
            .withEndAction(after).start();
        return;
      }
      int w = v.getWidth();
      int h = v.getHeight();
      if (w <= 0) {
        w = dp(300);
      }
      if (h <= 0) {
        h = dp(300);
      }
      float tx = 0;
      float ty = 0;
      if ("slide_top".equals(s.animType)) {
        ty = -h;
      } else if ("slide_left".equals(s.animType)) {
        tx = -w;
      } else if ("slide_right".equals(s.animType)) {
        tx = w;
      } else {
        ty = h;
      }
      final float fTx = tx;
      final float fTy = ty;
      v.post(new Runnable() {
        public void run() {
          try {
            v.animate().translationX(fTx).translationY(fTy)
                .setDuration(Math.min(s.animMs, 200)).withEndAction(after)
                .start();
          } catch (Exception e) {
            after.run();
          }
        }
      });
    } catch (Exception e) {
      after.run();
    }
  }

  private void wireSwipe(final int id, final Sheet s, final View box) {
    if (!s.swipe) {
      return;
    }
    try {
      box.setOnTouchListener(new View.OnTouchListener() {
        float dx = 0;
        float dy = 0;
        boolean track = false;
        public boolean onTouch(View vv, MotionEvent e) {
          int a = e.getActionMasked();
          if (a == MotionEvent.ACTION_DOWN) {
            dx = e.getRawX();
            dy = e.getRawY();
            track = true;
          } else if (a == MotionEvent.ACTION_UP && track) {
            track = false;
            try {
              float ddx = e.getRawX() - dx;
              float ddy = e.getRawY() - dy;
              int w = box.getWidth();
              int h = box.getHeight();
              boolean go = false;
              if (s.gravity == 48) {
                go = -ddy > h / 3.0f;
              } else if (s.gravity == 3) {
                go = -ddx > w / 3.0f;
              } else if (s.gravity == 5) {
                go = ddx > w / 3.0f;
              } else if (s.gravity == 17) {
                go = Math.abs(ddx) + Math.abs(ddy) > Math.max(w, h) / 2.0f;
              } else {
                go = ddy > h / 3.0f;
              }
              if (go) {
                DismissSheet(id);
                return true;
              }
            } catch (Exception ex) {
              // abaikan
            }
          } else if (a == MotionEvent.ACTION_CANCEL) {
            track = false;
          }
          return false;
        }
      });
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "CALL: Menampilkan sheet UniqueId " +
      "sesuai gayanya. ID tak terdaftar = ErrorOccurred. Hasil " +
      "lewat SheetShown setelah animasi masuk selesai. Sheet yang " +
      "sudah tampil tidak ditampilkan ulang.")
  public void ShowSheet(final int id) {
    final Sheet s = need(id, "ShowSheet");
    if (s == null) {
      return;
    }
    try {
      if (s.dialog != null && s.dialog.isShowing()) {
        return;
      }
    } catch (Exception e) {
      // abaikan
    }
    try {
      activity.runOnUiThread(new Runnable() {
        public void run() {
          try {
            if (s.dialog == null || s.dialog.isShowing()) {
              return;
            }
            applyWindowStyleNow(s);
            if (s.content.getParent() instanceof ViewGroup) {
              ((ViewGroup) s.content.getParent()).removeView(s.content);
            }
            FrameLayout box = new FrameLayout(activity);
            box.addView(s.content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
            s.dialog.setContentView(box);
            s.dialog.show();
            wireSwipe(id, s, box);
            slideIn(s, box, new Runnable() {
              public void run() {
                SheetShown(id);
              }
            });
          } catch (Exception e) {
            String m = e.getMessage();
            Shared.err(Tools_Sheet.this, "Sheet", id,
                m == null ? "show gagal" : "show gagal: " + m);
          }
        }
      });
    } catch (Exception e) {
      String m = e.getMessage();
      Shared.err(this, "Sheet", id, m == null ? "show gagal" : m);
    }
  }

  @SimpleFunction(description = "SET: Menutup sheet UniqueId yang " +
      "sedang tampil; registrasi tetap ada sehingga dapat " +
      "ditampilkan lagi dengan ShowSheet. Sheet yang tidak sedang " +
      "tampil: no-op senyap (tanpa SheetHidden).")
  public void DismissSheet(final int id) {
    final Sheet s = need(id, "DismissSheet");
    if (s == null) {
      return;
    }
    try {
      activity.runOnUiThread(new Runnable() {
        public void run() {
          try {
            if (s.dialog == null || !s.dialog.isShowing()) {
              return;
            }
            View dec = null;
            try {
              Window w = s.dialog.getWindow();
              dec = w == null ? null : w.getDecorView();
            } catch (Exception e) {
              // abaikan
            }
            final Runnable fin = new Runnable() {
              public void run() {
                try {
                  s.dialog.dismiss();
                } catch (Exception e) {
                  // abaikan
                }
              }
            };
            if (dec != null) {
              slideOut(s, dec, fin);
            } else {
              fin.run();
            }
          } catch (Exception e) {
            String m = e.getMessage();
            Shared.err(Tools_Sheet.this, "Sheet", id,
                m == null ? "dismiss gagal" : "dismiss gagal: " + m);
          }
        }
      });
    } catch (Exception e) {
      String m = e.getMessage();
      Shared.err(this, "Sheet", id, m == null ? "dismiss gagal" : m);
    }
  }

  @SimpleFunction(description = "True bila sheet ber-id sedang tampil. Kontras: "
      + "baru Register tapi belum Show -> IsSheetIdActive=true, IsSheetShowing=false.")
  public boolean IsSheetShowing(int id) {
    Sheet s;
    synchronized (sheetLock) {
      s = sheets.get(Integer.valueOf(id));
    }
    if (s == null || s.dialog == null) {
      return false;
    }
    try {
      return s.dialog.isShowing();
    } catch (Exception e) {
      return false;
    }
  }

  /** Tutup diam-diam + lepas id. Dipakai Tools_Base dan cascade. */
  public static void clearStatic(int id) {
    final Sheet s;
    synchronized (sheetLock) {
      s = sheets.get(Integer.valueOf(id));
    }
    if (s == null) {
      return;
    }
    s.silent = true;
    try {
      if (s.dialog != null && s.dialog.isShowing()) {
        s.dialog.dismiss();
      } else {
        restore(s);
        forget(id);
      }
    } catch (Exception e) {
      restore(s);
      forget(id);
    }
  }

  @SimpleFunction(description = "SET: Menutup sheet UniqueId bila " +
      "sedang tampil (SheetHidden terpicu) lalu membatalkan " +
      "registrasinya. Containernya dilepas dari dialog, tidak " +
      "dihancurkan, dan dapat didaftarkan ulang. ID tak terdaftar: " +
      "diam.")
  public void RemoveSheetId(final int id) {
    final Sheet s;
    synchronized (sheetLock) {
      s = sheets.get(Integer.valueOf(id));
    }
    if (s == null) {
      return;
    }
    s.removing = true;
    s.silent = false;
    try {
      activity.runOnUiThread(new Runnable() {
        public void run() {
          try {
            if (s.dialog != null && s.dialog.isShowing()) {
              s.dialog.dismiss();
            } else {
              restore(s);
              forget(id);
            }
          } catch (Exception e) {
            restore(s);
            forget(id);
          }
        }
      });
    } catch (Exception e) {
      restore(s);
      forget(id);
    }
  }

  // ================= TOAST =================

  @SimpleFunction(description = "CALL: tampilkan toast (pesan singkat bawah layar). "
      + "longDuration = tampil lebih lama. Sukses menembak ToastShown; gagal via "
      + "ErrorOccurred. Toast TIDAK butuh izin notifikasi.")
  public void ShowToast(final String message, final boolean longDuration) {
    final String m = message == null ? "" : message;
    try {
      activity.runOnUiThread(new Runnable() {
        public void run() {
          try {
            Toast.makeText(activity, m, longDuration ? Toast.LENGTH_LONG
                : Toast.LENGTH_SHORT).show();
            ToastShown();
          } catch (Exception e) {
            String em = e.getMessage();
            Shared.err(Tools_Sheet.this, "Toast", 0,
                em == null ? "toast gagal" : em);
          }
        }
      });
    } catch (Exception e) {
      String em = e.getMessage();
      Shared.err(this, "Toast", 0, em == null ? "toast gagal" : em);
    }
  }

  // ================= NOTIFIKASI =================

  @SimpleFunction(description = "CALL: Membuat channel notifikasi " +
      "ChannelId (persisten di sistem). Soket Importance diisi " +
      "helper tetap none/min/low/default/high yang nempel setelah " +
      "blok ini (NotificationImportanceNone dan kawan), atau teks " +
      "yang sama bila diketik langsung; nilai lain = " +
      "ErrorOccurred. Channel yang sudah ada: hanya Name yang " +
      "diperbarui (importance adalah ketetapan platform setelah " +
      "pembuatan dan tidak dapat diubah dari blok ini).")
  public void CreateNotificationChannel(String channelId, String name,
      String importance) {
    if (channelId == null || channelId.length() == 0) {
      Shared.err(this, "Notification", 0,
          "CreateNotificationChannel: ChannelId kosong");
      return;
    }
    Integer imp = importanceOf(importance);
    if (imp == null) {
      Shared.err(this, "Notification", 0,
          "CreateNotificationChannel: Importance harus none/min/" +
              "low/default/high, diterima: " +
              (importance == null ? "" : importance));
      return;
    }
    if (Build.VERSION.SDK_INT < 26) {
      return;
    }
    NotificationManager nm = mgr();
    if (nm == null) {
      Shared.err(this, "Notification", 0,
          "CreateNotificationChannel: layanan notifikasi tidak ada");
      return;
    }
    try {
      NotificationChannel existing = nm.getNotificationChannel(channelId);
      if (existing != null) {
        existing.setName(name == null ? channelId : name);
        nm.createNotificationChannel(existing);
      } else {
        nm.createNotificationChannel(new NotificationChannel(channelId,
            name == null ? channelId : name, imp.intValue()));
      }
    } catch (Exception e) {
      String m = e.getMessage();
      Shared.err(this, "Notification", 0,
          m == null ? "buat channel gagal" : m);
    }
  }

  private static Integer importanceOf(String token) {
    String t = token == null ? ""
        : token.trim().toLowerCase(java.util.Locale.US);
    if ("none".equals(t)) {
      return Integer.valueOf(NotificationManager.IMPORTANCE_NONE);
    }
    if ("min".equals(t)) {
      return Integer.valueOf(NotificationManager.IMPORTANCE_MIN);
    }
    if ("low".equals(t)) {
      return Integer.valueOf(NotificationManager.IMPORTANCE_LOW);
    }
    if ("default".equals(t)) {
      return Integer.valueOf(NotificationManager.IMPORTANCE_DEFAULT);
    }
    if ("high".equals(t)) {
      return Integer.valueOf(NotificationManager.IMPORTANCE_HIGH);
    }
    return null;
  }

  @SimpleProperty(description = "Helper tetap khusus soket " +
      "Importance pada CreateNotificationChannel: nilai " +
      "\"none\" (notifikasi channel ini tidak pernah tampil).",
      category = PropertyCategory.BEHAVIOR)
  public String NotificationImportanceNone() {
    return "none";
  }

  @SimpleProperty(description = "Helper tetap khusus soket " +
      "Importance pada CreateNotificationChannel: nilai \"min\".",
      category = PropertyCategory.BEHAVIOR)
  public String NotificationImportanceMin() {
    return "min";
  }

  @SimpleProperty(description = "Helper tetap khusus soket " +
      "Importance pada CreateNotificationChannel: nilai \"low\".",
      category = PropertyCategory.BEHAVIOR)
  public String NotificationImportanceLow() {
    return "low";
  }

  @SimpleProperty(description = "Helper tetap khusus soket " +
      "Importance pada CreateNotificationChannel: nilai " +
      "\"default\" (bawaan).",
      category = PropertyCategory.BEHAVIOR)
  public String NotificationImportanceDefault() {
    return "default";
  }

  @SimpleProperty(description = "Helper tetap khusus soket " +
      "Importance pada CreateNotificationChannel: nilai " +
      "\"high\" (dapat heads-up).",
      category = PropertyCategory.BEHAVIOR)
  public String NotificationImportanceHigh() {
    return "high";
  }

  @SimpleFunction(description = "SET: Menghapus channel ChannelId " +
      "dan semua notifikasinya dari sistem.")
  public void DeleteNotificationChannel(String channelId) {
    if (channelId == null || channelId.length() == 0) {
      return;
    }
    if (Build.VERSION.SDK_INT < 26) {
      return;
    }
    try {
      NotificationManager nm = mgr();
      if (nm != null) {
        nm.deleteNotificationChannel(channelId);
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "CALL: Menayangkan notifikasi " +
      "UniqueId pada ChannelId. Ongoing=true = tidak dapat " +
      "digeser hilang pengguna; AutoCancel=true = hilang sendiri " +
      "saat diketuk. ChannelId yang belum dibuat = ErrorOccurred " +
      "dan tidak ada yang ditayangkan (Android bawaan akan " +
      "membuangnya diam-diam; V2 menolak dengan nyaring). " +
      "UniqueId yang sama dengan notifikasi yang sedang tampil " +
      "mengganti isinya. Hasil lewat NotificationShown.")
  public void ShowNotification(int uniqueId, String channelId,
      String title, String content, boolean ongoing,
      boolean autoCancel) {
    if (uniqueId < 1) {
      Shared.err(this, "Notification", uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    String ch = channelId == null ? "" : channelId;
    if (Build.VERSION.SDK_INT >= 26) {
      NotificationManager nm = mgr();
      if (nm == null || ch.length() == 0
          || nm.getNotificationChannel(ch) == null) {
        Shared.err(this, "Notification", uniqueId,
            "ShowNotification: channel notifikasi belum dibuat: " + ch);
        return;
      }
    }
    NotifHolder h = holderFor(uniqueId);
    synchronized (sheetLock) {
      h.channelId = ch;
      h.title = title == null ? "" : title;
      h.content = content == null ? "" : content;
      h.ongoing = ongoing;
      h.autoCancel = autoCancel;
      h.progress = false;
    }
    showHolder(uniqueId, true);
  }

  @SimpleFunction(description = "SET: Gaya pesan notifikasi " +
      "UniqueId. Soket Style diisi helper tetap normal/big_text/" +
      "big_picture (NotificationStyleNormal dan kawan), atau teks " +
      "yang sama bila diketik langsung; nilai lain = " +
      "ErrorOccurred. big_text memakai teks panjang BigText " +
      "menggantikan Content saat diperluas, big_picture memakai " +
      "gambar besar ImageSource (sumber universal seperti " +
      "Tools_Image). Berlaku mulai penayangan berikutnya; bila " +
      "notifikasi UniqueId sedang tampil, ia ditayangkan ulang " +
      "seketika dengan gaya baru. Gaya yang tak dipakai " +
      "mengabaikan isi soketnya.")
  public void SetNotificationStyle(int uniqueId, String style,
      String bigText, String imageSource) {
    if (uniqueId < 1) {
      Shared.err(this, "Notification", uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    String st = style == null ? ""
        : style.trim().toLowerCase(java.util.Locale.US);
    if (!"normal".equals(st) && !"big_text".equals(st)
        && !"big_picture".equals(st)) {
      Shared.err(this, "Notification", uniqueId,
          "SetNotificationStyle: Style harus normal/big_text/" +
              "big_picture, diterima: " + (style == null ? "" : style));
      return;
    }
    NotifHolder h = holderFor(uniqueId);
    synchronized (sheetLock) {
      h.style = st;
      h.bigText = bigText == null ? "" : bigText;
      h.imageSource = imageSource == null ? "" : imageSource;
    }
    if (isShowingSys(uniqueId)) {
      showHolder(uniqueId, true);
    }
  }

  @SimpleProperty(description = "Helper tetap khusus soket Style " +
      "pada SetNotificationStyle: nilai \"normal\" (bawaan).",
      category = PropertyCategory.BEHAVIOR)
  public String NotificationStyleNormal() {
    return "normal";
  }

  @SimpleProperty(description = "Helper tetap khusus soket Style " +
      "pada SetNotificationStyle: nilai \"big_text\".",
      category = PropertyCategory.BEHAVIOR)
  public String NotificationStyleBigText() {
    return "big_text";
  }

  @SimpleProperty(description = "Helper tetap khusus soket Style " +
      "pada SetNotificationStyle: nilai \"big_picture\".",
      category = PropertyCategory.BEHAVIOR)
  public String NotificationStyleBigPicture() {
    return "big_picture";
  }

  @SimpleFunction(description = "SET: Memasang sampai 2 tombol aksi " +
      "(maksimum V2) pada notifikasi UniqueId — tombol bersifat " +
      "opsional: tanpa blok ini notifikasi tampil tanpa tombol. " +
      "Nama tombol (dan muatannya) sepenuhnya buatan pengguna " +
      "lewat soket Titles/Data. Daftar lebih dari 2 = " +
      "ErrorOccurred dan pemasangan aksi sebelumnya " +
      "dipertahankan. Titles dan Data adalah list sejajar " +
      "(jumlah sama): Titles adalah label tombol, Data adalah " +
      "muatan teks bebas yang diterima event " +
      "NotificationActionClicked. Ketukan tombol mana pun juga " +
      "menutup notifikasi itu. Berlaku mulai penayangan " +
      "berikutnya; bila sedang tampil, ditayangkan ulang seketika.")
  public void SetNotificationActions(int uniqueId, Object titles,
      Object data) {
    if (uniqueId < 1) {
      Shared.err(this, "Notification", uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    ArrayList<String> ts = parseStringList(titles);
    ArrayList<String> ds = parseStringList(data);
    if (ts.size() != ds.size()) {
      Shared.err(this, "Notification", uniqueId,
          "SetNotificationActions: Titles dan Data harus sama " +
              "panjang");
      return;
    }
    if (ts.size() > 2) {
      Shared.err(this, "Notification", uniqueId,
          "SetNotificationActions: maksimal 2 tombol aksi");
      return;
    }
    NotifHolder h = holderFor(uniqueId);
    synchronized (sheetLock) {
      h.actionTitles = ts;
      h.actionData = ds;
    }
    if (isShowingSys(uniqueId)) {
      showHolder(uniqueId, true);
    }
  }

  @SimpleFunction(description = "CALL: Menayangkan/memperbarui " +
      "notifikasi progres UniqueId (pengganti isi notifikasi ID " +
      "itu, channel mengikuti ShowNotification bila pernah " +
      "dipanggil, atau channel bawaan dari ShowNotification " +
      "terakhir ID itu). Percent 0-100 = determinate; -1 = tak " +
      "tentu (indeterminate berputar). Progres selalu ongoing " +
      "sampai dibatalkan dengan SetCancelNotification atau " +
      "diganti ShowNotification biasa.")
  public void SetNotificationProgress(int uniqueId, long percent,
      String title, String content) {
    if (uniqueId < 1) {
      Shared.err(this, "Notification", uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    NotifHolder h = holderFor(uniqueId);
    boolean needChannel;
    synchronized (sheetLock) {
      h.title = title == null ? "" : title;
      h.content = content == null ? "" : content;
      h.progress = true;
      h.percent = percent < 0 ? -1
          : (percent > 100 ? 100 : (int) percent);
      needChannel = h.channelId == null || h.channelId.length() == 0;
      if (needChannel) {
        h.channelId = DEFAULT_CHANNEL_ID;
      }
    }
    if (needChannel) {
      ensureDefaultChannel();
    }
    showHolder(uniqueId, true);
  }

  @SimpleFunction(description = "SET: Membatalkan notifikasi " +
      "UniqueId. ID yang tidak tampil adalah no-op senyap.")
  public void SetCancelNotification(int uniqueId) {
    try {
      NotificationManager nm = mgr();
      if (nm != null) {
        nm.cancel(uniqueId);
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "SET: Membatalkan semua notifikasi " +
      "aktif aplikasi ini.")
  public void SetCancelAllNotifications() {
    try {
      NotificationManager nm = mgr();
      if (nm != null) {
        nm.cancelAll();
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "IS: True bila notifikasi UniqueId " +
      "sedang aktif di sistem (termasuk yang digeser-hilang " +
      "pengguna sudah tidak aktif).")
  public boolean IsNotificationShowing(int uniqueId) {
    return isShowingSys(uniqueId);
  }

  @SimpleFunction(description = "GET: ID notifikasi yang sedang " +
      "aktif menurut sistem (bukan sekadar yang pernah " +
      "ditayangkan).")
  public List<Integer> GetListNotificationIds() {
    ArrayList<Integer> out = new ArrayList<Integer>();
    try {
      NotificationManager nm = mgr();
      if (nm != null && Build.VERSION.SDK_INT >= 23) {
        StatusBarNotification[] act = nm.getActiveNotifications();
        if (act != null) {
          for (int i = 0; i < act.length; i = i + 1) {
            out.add(Integer.valueOf(act[i].getId()));
          }
        }
        return out;
      }
    } catch (Exception e) {
      // abaikan
    }
    synchronized (sheetLock) {
      out.addAll(notifHolders.keySet());
    }
    return out;
  }

  @SimpleFunction(description = "CALL: Meminta izin " +
      "POST_NOTIFICATIONS (diperlukan untuk menayangkan notifikasi " +
      "sejak Android 13). Tanpa izin, penayangan ditolak sistem; " +
      "keadaan izin dapat ditanya kapan pun lewat " +
      "IsNotificationPermissionGranted. Hasil lewat GotPermission.")
  public void SetNotificationPermission() {
    final String perm = "android.permission.POST_NOTIFICATIONS";
    int sdk = Build.VERSION.SDK_INT;
    if (sdk < 33) {
      GotPermission(true, perm, false,
          "tidak perlu diminta pada versi Android ini");
      return;
    }
    boolean granted = false;
    try {
      granted = activity.checkSelfPermission(perm)
          == android.content.pm.PackageManager.PERMISSION_GRANTED;
    } catch (Exception e) {
      granted = false;
    }
    if (granted) {
      GotPermission(true, perm, false, "");
      return;
    }
    try {
      form.askPermission(perm, new PermissionResultHandler() {
        public void HandlePermissionResponse(String p, boolean granted) {
          final boolean g = granted;
          final String pp = p;
          activity.runOnUiThread(new Runnable() {
            public void run() {
              if (g) {
                Tools_Sheet.this.GotPermission(true, pp, false, "");
                return;
              }
              boolean permDenied = false;
              try {
                if (Build.VERSION.SDK_INT >= 23) {
                  permDenied = !activity.shouldShowRequestPermissionRationale(pp);
                }
              } catch (Exception e) {
                permDenied = false;
              }
              if (permDenied) {
                String msg = "izin ditolak permanen: " + pp;
                Shared.err(Tools_Sheet.this, "Notification", 0, msg);
                Tools_Sheet.this.GotPermission(false, pp, true,
                    msg + " - aktifkan manual di Setelan aplikasi");
              } else {
                String msg = "izin ditolak user: " + pp;
                Shared.err(Tools_Sheet.this, "Notification", 0, msg);
                Tools_Sheet.this.GotPermission(false, pp, false, msg);
              }
            }
          });
        }
      });
    } catch (Exception e) {
      String m = e.getMessage();
      final String msg = m == null ? "minta izin gagal" : m;
      Shared.err(this, "Notification", 0, msg);
      GotPermission(false, perm, false, msg);
    }
  }

  @SimpleFunction(description = "IS: True bila izin notifikasi sedang " +
      "diberikan (pada versi Android sebelum 13 selalu true).")
  public boolean IsNotificationPermissionGranted() {
    if (Build.VERSION.SDK_INT < 33) {
      return true;
    }
    try {
      return activity.checkSelfPermission(
          "android.permission.POST_NOTIFICATIONS")
          == android.content.pm.PackageManager.PERMISSION_GRANTED;
    } catch (Exception e) {
      return false;
    }
  }

  private void ensureDefaultChannel() {
    if (Build.VERSION.SDK_INT < 26) {
      return;
    }
    try {
      NotificationManager nm = mgr();
      if (nm != null && nm.getNotificationChannel(DEFAULT_CHANNEL_ID) == null) {
        nm.createNotificationChannel(new NotificationChannel(
            DEFAULT_CHANNEL_ID, "Tools",
            NotificationManager.IMPORTANCE_DEFAULT));
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  private static ArrayList<String> parseStringList(Object x) {
    ArrayList<String> out = new ArrayList<String>();
    if (x instanceof com.google.appinventor.components.runtime.util.YailList) {
      for (Object o : ((com.google.appinventor.components.runtime.util.YailList) x).toArray()) {
        out.add(o == null ? "" : String.valueOf(o));
      }
    } else if (x instanceof List) {
      for (Object o : (List<?>) x) {
        out.add(o == null ? "" : String.valueOf(o));
      }
    } else if (x != null) {
      out.add(String.valueOf(x));
    }
    return out;
  }

  private boolean isShowingSys(int uniqueId) {
    try {
      NotificationManager nm = mgr();
      if (nm == null || Build.VERSION.SDK_INT < 23) {
        return false;
      }
      StatusBarNotification[] act = nm.getActiveNotifications();
      if (act == null) {
        return false;
      }
      for (int i = 0; i < act.length; i = i + 1) {
        if (act[i].getId() == uniqueId) {
          return true;
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    return false;
  }

  private void showHolder(final int id, final boolean fireEvent) {
    final NotifHolder h;
    synchronized (sheetLock) {
      h = notifHolders.get(Integer.valueOf(id));
    }
    if (h == null) {
      return;
    }
    try {
      notifExecutor().execute(new Runnable() {
        public void run() {
          try {
            NotifHolder snap;
            synchronized (sheetLock) {
              snap = new NotifHolder();
              snap.channelId = h.channelId;
              snap.title = h.title;
              snap.content = h.content;
              snap.ongoing = h.ongoing;
              snap.autoCancel = h.autoCancel;
              snap.style = h.style;
              snap.bigText = h.bigText;
              snap.imageSource = h.imageSource;
              snap.actionTitles = new ArrayList<String>(h.actionTitles);
              snap.actionData = new ArrayList<String>(h.actionData);
              snap.progress = h.progress;
              snap.percent = h.percent;
            }
            Notification n = buildNotification(id, snap);
            if (n == null) {
              return;
            }
            NotificationManager nm = mgr();
            if (nm == null) {
              Shared.err(Tools_Sheet.this, "Notification", id,
                  "layanan notifikasi tidak ada");
              return;
            }
            nm.notify(id, n);
            if (fireEvent) {
              NotificationShown(id);
            }
          } catch (SecurityException se) {
            Shared.err(Tools_Sheet.this, "Notification", id,
                "izin notifikasi belum diberikan");
          } catch (Exception e) {
            String m = e.getMessage();
            Shared.err(Tools_Sheet.this, "Notification", id,
                m == null ? "notifikasi gagal ditayangkan" : m);
          }
        }
      });
    } catch (Exception e) {
      String m = e.getMessage();
      Shared.err(this, "Notification", id,
          m == null ? "notifikasi gagal ditayangkan" : m);
    }
  }

  private Notification buildNotification(int id, NotifHolder h) {
    NotificationManager nm = mgr();
    if (nm == null) {
      Shared.err(this, "Notification", id,
          "layanan notifikasi tidak ada");
      return null;
    }
    String ch = h.channelId == null ? "" : h.channelId;
    Notification.Builder b;
    if (Build.VERSION.SDK_INT >= 26) {
      if (ch.length() == 0 || nm.getNotificationChannel(ch) == null) {
        Shared.err(this, "Notification", id,
            "channel notifikasi belum dibuat: " + ch);
        return null;
      }
      b = new Notification.Builder(activity, ch);
    } else {
      b = new Notification.Builder(activity);
    }
    int icon = android.R.drawable.ic_dialog_info;
    try {
      int appIcon = context.getApplicationInfo().icon;
      if (appIcon != 0) {
        icon = appIcon;
      }
    } catch (Exception e) {
      // pakai bawaan
    }
    b.setSmallIcon(icon);
    b.setContentTitle(h.title == null ? "" : h.title);
    b.setContentText(h.content == null ? "" : h.content);
    b.setOngoing(h.progress ? true : h.ongoing);
    b.setAutoCancel(h.progress ? false : h.autoCancel);
    if (h.progress) {
      if (h.percent < 0) {
        b.setProgress(0, 0, true);
      } else {
        b.setProgress(100, Math.min(100, h.percent), false);
      }
    }
    try {
      if ("big_text".equals(h.style)) {
        String bt = h.bigText != null && h.bigText.length() > 0
            ? h.bigText : h.content;
        b.setStyle(new Notification.BigTextStyle()
            .bigText(bt == null ? "" : bt));
      } else if ("big_picture".equals(h.style)) {
        Bitmap bmp = loadBitmap(h.imageSource);
        if (bmp != null) {
          b.setStyle(new Notification.BigPictureStyle().bigPicture(bmp));
        }
      }
    } catch (Exception e) {
      // gaya gagal: tampil normal
    }
    try {
      for (int i = 0; i < h.actionTitles.size(); i = i + 1) {
        Intent ai = new Intent(NotificationActionReceiver.ACTION);
        ai.setPackage(context.getPackageName());
        ai.putExtra(NotificationActionReceiver.EXTRA_UID, id);
        ai.putExtra(NotificationActionReceiver.EXTRA_INDEX, i + 1);
        ai.putExtra(NotificationActionReceiver.EXTRA_TITLE,
            h.actionTitles.get(i));
        ai.putExtra(NotificationActionReceiver.EXTRA_DATA,
            i < h.actionData.size() ? h.actionData.get(i) : "");
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
          flags = flags | PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pi = PendingIntent.getBroadcast(activity,
            id * 10 + i, ai, flags);
        b.addAction(new Notification.Action.Builder(icon,
            h.actionTitles.get(i), pi).build());
      }
    } catch (Exception e) {
      // aksi gagal sebagian: tampil tanpa aksi tambahan
    }
    try {
      Intent launch = context.getPackageManager()
          .getLaunchIntentForPackage(context.getPackageName());
      if (launch != null) {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
          flags = flags | PendingIntent.FLAG_IMMUTABLE;
        }
        b.setContentIntent(PendingIntent.getActivity(activity, id,
            launch, flags));
      }
    } catch (Exception e) {
      // tanpa tap-action utama
    }
    return b.build();
  }

  private Bitmap loadBitmap(String source) {
    try {
      if (source == null || source.trim().length() == 0) {
        return null;
      }
      String src = source.trim();
      if (src.startsWith("file://")) {
        src = src.substring(7);
      }
      byte[] data = null;
      if (Shared.isRemotePath(src)) {
        HttpURLConnection c = (HttpURLConnection) new URL(src)
            .openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        InputStream in = c.getInputStream();
        try {
          data = Shared.readAll(in);
        } finally {
          try {
            in.close();
          } catch (Exception e) {
            // abaikan
          }
        }
        c.disconnect();
      } else if (Shared.isAssetPath(src)) {
        File f = Shared.assetToCache(context, src);
        if (f != null && f.exists()) {
          data = readFileQuiet(f);
        }
      } else if (Shared.isAbsoluteDevicePath(src)) {
        data = readFileQuiet(new File(src));
      } else {
        try {
          data = android.util.Base64.decode(
              src.replaceAll("\\s", ""), android.util.Base64.DEFAULT);
        } catch (Exception e) {
          data = null;
        }
      }
      if (data == null || data.length == 0) {
        return null;
      }
      BitmapFactory.Options o = new BitmapFactory.Options();
      o.inJustDecodeBounds = true;
      BitmapFactory.decodeByteArray(data, 0, data.length, o);
      int sample = 1;
      while (o.outWidth / (sample * 2) >= 1024
          && o.outHeight / (sample * 2) >= 1024) {
        sample = sample * 2;
      }
      o.inJustDecodeBounds = false;
      o.inSampleSize = sample;
      return BitmapFactory.decodeByteArray(data, 0, data.length, o);
    } catch (Exception e) {
      return null;
    }
  }

  private static byte[] readFileQuiet(File f) {
    InputStream in = null;
    try {
      in = new FileInputStream(f);
      return Shared.readAll(in);
    } catch (Exception e) {
      return null;
    } finally {
      if (in != null) {
        try {
          in.close();
        } catch (Exception e) {
          // abaikan
        }
      }
    }
  }

  @SimpleProperty(description = "Helper tetap khusus soket Gravity " +
      "pada SetSheetStyle: nilai \"bottom\" (bawaan).",
      category = PropertyCategory.BEHAVIOR)
  public String GravityBottom() {
    return "bottom";
  }

  @SimpleProperty(description = "Helper tetap khusus soket Gravity " +
      "pada SetSheetStyle: nilai \"top\".",
      category = PropertyCategory.BEHAVIOR)
  public String GravityTop() {
    return "top";
  }

  @SimpleProperty(description = "Helper tetap khusus soket Gravity " +
      "pada SetSheetStyle: nilai \"left\".",
      category = PropertyCategory.BEHAVIOR)
  public String GravityLeft() {
    return "left";
  }

  @SimpleProperty(description = "Helper tetap khusus soket Gravity " +
      "pada SetSheetStyle: nilai \"right\".",
      category = PropertyCategory.BEHAVIOR)
  public String GravityRight() {
    return "right";
  }

  @SimpleProperty(description = "Helper tetap khusus soket Gravity " +
      "pada SetSheetStyle: nilai \"center\".",
      category = PropertyCategory.BEHAVIOR)
  public String GravityCenter() {
    return "center";
  }

  @SimpleProperty(description = "Helper tetap khusus soket " +
      "AnimationType pada SetSheetStyle: nilai " +
      "\"slide_from_bottom\" (bawaan).",
      category = PropertyCategory.BEHAVIOR)
  public String SlideFromBottomAnimation() {
    return "slide_from_bottom";
  }

  @SimpleProperty(description = "Helper tetap khusus soket " +
      "AnimationType pada SetSheetStyle: nilai " +
      "\"slide_from_top\".",
      category = PropertyCategory.BEHAVIOR)
  public String SlideFromTopAnimation() {
    return "slide_from_top";
  }

  @SimpleProperty(description = "Helper tetap khusus soket " +
      "AnimationType pada SetSheetStyle: nilai " +
      "\"slide_from_left\".",
      category = PropertyCategory.BEHAVIOR)
  public String SlideFromLeftAnimation() {
    return "slide_from_left";
  }

  @SimpleProperty(description = "Helper tetap khusus soket " +
      "AnimationType pada SetSheetStyle: nilai " +
      "\"slide_from_right\".",
      category = PropertyCategory.BEHAVIOR)
  public String SlideFromRightAnimation() {
    return "slide_from_right";
  }

  @SimpleProperty(description = "Helper tetap khusus soket " +
      "AnimationType pada SetSheetStyle: nilai \"none\" " +
      "(tampil/tutup tanpa animasi).",
      category = PropertyCategory.BEHAVIOR)
  public String NoAnimation() {
    return "none";
  }

  // ================= ID =================

  @SimpleFunction(description = "GET: Semua ID sheet yang terdaftar.")
  public List<Integer> GetListSheetIds() {
    synchronized (sheetLock) {
      return new ArrayList<Integer>(sheetOrder);
    }
  }

  @SimpleFunction(description = "GET: ID sheet pertama; -1 bila belum " +
      "ada yang terdaftar.")
  public int GetFirstSheetId() {
    synchronized (sheetLock) {
      return sheetOrder.isEmpty() ? -1 : sheetOrder.get(0).intValue();
    }
  }

  @SimpleFunction(description = "GET: ID sheet yang terakhir " +
      "didaftarkan dan masih terdaftar; -1 bila tidak ada.")
  public int GetCurrentActiveSheetId() {
    synchronized (sheetLock) {
      return sheetOrder.isEmpty() ? -1
          : sheetOrder.get(sheetOrder.size() - 1).intValue();
    }
  }

  @SimpleFunction(description = "GET: ID sheet sebelum UniqueId dalam " +
      "urutan registrasi; -1 bila pertama atau tak terdaftar.")
  public int GetPreviousSheetId(int uniqueId) {
    synchronized (sheetLock) {
      int idx = sheetOrder.indexOf(Integer.valueOf(uniqueId));
      return idx > 0 ? sheetOrder.get(idx - 1).intValue() : -1;
    }
  }

  @SimpleFunction(description = "IS: True bila UniqueId adalah sheet " +
      "yang masih terdaftar (tampil atau tidak).")
  public boolean IsSheetIdActive(int uniqueId) {
    synchronized (sheetLock) {
      return sheets.containsKey(Integer.valueOf(uniqueId));
    }
  }

  @SimpleFunction(description = "SET: Menutup semua sheet yang tampil " +
      "dan membatalkan seluruh registrasi sheet. Sheet yang tampil " +
      "menembak SheetHidden.")
  public void SetClearSheets() {
    ArrayList<Integer> all;
    synchronized (sheetLock) {
      all = new ArrayList<Integer>(sheetOrder);
    }
    for (int i = 0; i < all.size(); i = i + 1) {
      RemoveSheetId(all.get(i).intValue());
    }
  }

  @SimpleFunction(description = "GET: Tinggi sheet UniqueId. Saat " +
      "tampil: tinggi terukur dalam px. Saat tidak tampil: nilai " +
      "konfigurasi HeightPx apa adanya (-1/-2/piksel). ID tak " +
      "dikenal = 0.")
  public int GetSheetHeight(int id) {
    Sheet s;
    synchronized (sheetLock) {
      s = sheets.get(Integer.valueOf(id));
    }
    if (s == null) {
      return 0;
    }
    try {
      if (s.dialog != null && s.dialog.isShowing()) {
        try {
          View dec = s.dialog.getWindow() == null ? null
              : s.dialog.getWindow().getDecorView();
          if (dec != null && dec.getHeight() > 0) {
            return dec.getHeight();
          }
        } catch (Exception e) {
          // abaikan
        }
        if (s.content != null && s.content.getHeight() > 0) {
          return s.content.getHeight();
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    long h = s.heightPx;
    return h > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) h;
  }

  @SimpleFunction(description = "Fallback polling untuk event ErrorOccurred: "
      + "pesan error terakhir operasi ini (colok OpSheet/OpToast/OpNotification; "
      + "kosong bila belum ada).")
  public String LastError(String operation) {
    return Shared.lastError(operation == null ? "" : operation);
  }

  /** Tutup diam-diam semua sheet yang kontennya ada di bawah root. */
  public static void clearByView(View root) {
    if (root == null) {
      return;
    }
    ArrayList<Integer> gone = new ArrayList<Integer>();
    synchronized (sheetLock) {
      for (Map.Entry<Integer, Sheet> en : sheets.entrySet()) {
        try {
          View v = en.getValue().content;
          if (v != null && (v == root || isUnder(v, root))) {
            gone.add(en.getKey());
          }
        } catch (Exception e) {
          // abaikan
        }
      }
    }
    for (int i = 0; i < gone.size(); i = i + 1) {
      int sid = gone.get(i).intValue();
      Sheet s;
      synchronized (sheetLock) {
        s = sheets.get(Integer.valueOf(sid));
      }
      if (s != null) {
        s.silent = true;
        try {
          if (s.dialog != null && s.dialog.isShowing()) {
            s.dialog.dismiss();
          } else {
            restore(s);
            forget(sid);
          }
        } catch (Exception e) {
          restore(s);
          forget(sid);
        }
      }
    }
  }

  private static boolean isUnder(View v, View root) {
    try {
      Object p = v.getParent();
      while (p instanceof View) {
        if (p == root) {
          return true;
        }
        p = ((View) p).getParent();
      }
    } catch (Exception e) {
      // abaikan
    }
    return false;
  }

  // ================= EVENTS =================

  @SimpleEvent(description = "Sheet tertutup dengan cara apa pun " +
      "(DismissSheet, ketukan luar bila cancelable, geser bila " +
      "swipe aktif, atau RemoveSheetId/SetClearSheets): ID. " +
      "Registrasi tetap ada kecuali lewat RemoveSheetId/" +
      "SetClearSheets.")
  public void SheetHidden(int id) {
    Shared.fire(this, "SheetHidden", Integer.valueOf(id));
  }

  @SimpleEvent(description = "Sheet selesai tampil (animasi masuk " +
      "selesai): ID.")
  public void SheetShown(int id) {
    Shared.fire(this, "SheetShown", Integer.valueOf(id));
  }

  @SimpleEvent(description = "Toast telah diminta tampil oleh " +
      "ShowToast.")
  public void ToastShown() {
    Shared.fire(this, "ToastShown");
  }

  @SimpleEvent(description = "Notifikasi UniqueId telah " +
      "ditayangkan (termasuk penayangan ulang isi).")
  public void NotificationShown(int id) {
    Shared.fire(this, "NotificationShown", Integer.valueOf(id));
  }

  @SimpleEvent(description = "Tombol aksi ke-Index (1-based) pada " +
      "notifikasi UniqueId diketuk: ID + indeks + label tombol + " +
      "muatan Data pasangannya. Ketukan tombol juga menutup " +
      "notifikasi itu.")
  public void NotificationActionClicked(int uniqueId, int index,
      String title, String data) {
    Shared.fire(this, "NotificationActionClicked",
        Integer.valueOf(uniqueId), Integer.valueOf(index),
        title == null ? "" : title, data == null ? "" : data);
  }

  void fireNotificationAction(int uniqueId, int index, String title,
      String data) {
    NotificationActionClicked(uniqueId, index, title, data);
  }

  @SimpleEvent(description = "Jawaban permintaan izin " +
      "(permission-result). Success=true hanya bila diizinkan.")
  public void GotPermission(boolean success, String permission,
      boolean permanentlyDenied, String message) {
    Shared.fire(this, "GotPermission", Boolean.valueOf(success),
        permission == null ? "" : permission,
        Boolean.valueOf(permanentlyDenied),
        message == null ? "" : message);
  }

  @SimpleEvent(description = "SATU-SATUNYA error Tools_Sheet. " +
      "Component = OpSheet/OpNotification/OpToast untuk if. " +
      "UniqueId = ID terkait bila ada, 0 bila global (toast, izin, " +
      "channel). Pasangan get: LastError.")
  public void ErrorOccurred(String component, int uniqueId,
      String message) {
    Shared.fire(this, "ErrorOccurred",
        component == null ? "" : component, Integer.valueOf(uniqueId),
        message == null ? "" : message);
  }

  // ================= OP =================

  @SimpleProperty(description = "Nama operasi Sheet (untuk if di "
      + "ErrorOccurred: cth if component = OpSheet berarti error sheet).",
      category = PropertyCategory.BEHAVIOR)
  public String OpSheet() {
    return "Sheet";
  }

  @SimpleProperty(description = "Nama operasi Toast (untuk if di "
      + "ErrorOccurred: cth if component = OpToast berarti error toast).",
      category = PropertyCategory.BEHAVIOR)
  public String OpToast() {
    return "Toast";
  }

  @SimpleProperty(description = "Nama operasi Notification (untuk if di "
      + "ErrorOccurred: cth if component = OpNotification berarti error notifikasi).",
      category = PropertyCategory.BEHAVIOR)
  public String OpNotification() {
    return "Notification";
  }

  // ================= destroy =================

  public void onDestroy() {
    if (liveInstance == this) {
      liveInstance = null;
    }
    try {
      ArrayList<Integer> all;
      synchronized (sheetLock) {
        all = new ArrayList<Integer>(sheets.keySet());
      }
      for (int i = 0; i < all.size(); i = i + 1) {
        int sid = all.get(i).intValue();
        Sheet s;
        synchronized (sheetLock) {
          s = sheets.get(Integer.valueOf(sid));
        }
        if (s != null) {
          s.silent = true;
          try {
            if (s.dialog != null && s.dialog.isShowing()) {
              s.dialog.dismiss();
            } else {
              restore(s);
              forget(sid);
            }
          } catch (Exception e) {
            restore(s);
            forget(sid);
          }
        }
      }
    } catch (Exception e) {
      // abaikan
    }
  }
}
