package com.fv7.tools;

import android.view.View;
import android.view.ViewGroup;

import com.google.appinventor.components.annotations.DesignerComponent;
import com.google.appinventor.components.annotations.Options;
import com.google.appinventor.components.annotations.PropertyCategory;
import com.google.appinventor.components.annotations.SimpleEvent;
import com.google.appinventor.components.annotations.SimpleFunction;
import com.google.appinventor.components.annotations.SimpleObject;
import com.google.appinventor.components.annotations.SimpleProperty;
import com.fv7.tools.helpers.DynamicAlignment;
import com.fv7.tools.helpers.DynamicVerticalAlignment;
import com.fv7.tools.helpers.LayoutType;
import com.google.appinventor.components.common.ComponentCategory;
import com.google.appinventor.components.runtime.AndroidNonvisibleComponent;
import com.google.appinventor.components.runtime.AndroidViewComponent;
import com.google.appinventor.components.runtime.Component;
import com.google.appinventor.components.runtime.ComponentContainer;
import com.google.appinventor.components.runtime.HorizontalArrangement;
import com.google.appinventor.components.runtime.HorizontalScrollArrangement;
import com.google.appinventor.components.runtime.OnDestroyListener;
import com.google.appinventor.components.runtime.VerticalArrangement;
import com.google.appinventor.components.runtime.VerticalScrollArrangement;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tools_Layout V2: layout dinamis MIT ber-ID (Vertical/Horizontal/VerticalScroll/
 * HorizontalScroll), satu pintu CreateLayout, registry per arrangement.
 */
@DesignerComponent(
    version = 1,
    description = "Tools_Layout V2: bikin layout dinamis ber-ID di dalam layout yang "
        + "sudah ada atau buatan Tools_Dynamic/Tools_Layout, satu pintu "
        + "CreateLayout (arrangement + ukuran MIT + visible + warna latar + "
        + "align horizontal/vertikal). ID dikelola CreateUniqueIdLayout + "
        + "daftar per arrangement. Hapus layout ikut melepas isi dinamis di "
        + "dalamnya (cascading). Konvensi: Is = boolean ber-plug, Get/Create = "
        + "ber-plug, Set = statement; gagal via ErrorOccurred (UniqueId, "
        + "TypeLayout, Message).",
    category = ComponentCategory.EXTENSION,
    nonVisible = true,
    androidMinSdk = 21,
    iconName = "aiwebres/tools_layout.jpg",
    helpUrl = "https://github.com/VB-7/MiT-File_Manager")
@SimpleObject(external = true)
public class Tools_Layout extends AndroidNonvisibleComponent
    implements OnDestroyListener {

  private static final String[] TYPES = {
      "VerticalArrangement", "HorizontalArrangement",
      "VerticalScrollArrangement", "HorizontalScrollArrangement"
  };

  private static final Map<Integer, Component> layouts =
      new LinkedHashMap<Integer, Component>();
  private static final Map<Integer, String> layoutTypes =
      new LinkedHashMap<Integer, String>();
  private static final Object layoutLock = new Object();

  public Tools_Layout(ComponentContainer container) {
    super(container.$form());
  }

  private static String canonical(String name) {
    if (name == null) {
      return null;
    }
    String t = name.trim();
    for (int i = 0; i < TYPES.length; i = i + 1) {
      if (TYPES[i].equalsIgnoreCase(t)) {
        return TYPES[i];
      }
    }
    return null;
  }

  private void layErr(int id, String type, String message) {
    Shared.fire(this, "ErrorOccurred", Integer.valueOf(id),
        type == null ? "" : type,
        message == null ? "gagal" : message);
  }

  private static String typeOfId(int id) {
    synchronized (layoutLock) {
      String t = layoutTypes.get(Integer.valueOf(id));
      return t == null ? "" : t;
    }
  }

  private static Component findTypedLayout(String canon, int id) {
    if (canon == null) {
      return null;
    }
    synchronized (layoutLock) {
      Component c = layouts.get(Integer.valueOf(id));
      if (c == null) {
        return null;
      }
      String have = layoutTypes.get(Integer.valueOf(id));
      return canon.equals(have) ? c : null;
    }
  }

  private static List<Integer> idsOfType(String canon) {
    ArrayList<Integer> out = new ArrayList<Integer>();
    synchronized (layoutLock) {
      for (Map.Entry<Integer, String> en : layoutTypes.entrySet()) {
        if (canon.equals(en.getValue())) {
          out.add(en.getKey());
        }
      }
    }
    return out;
  }

  /** Lepas satu layout dinamis + isinya (cascading). Dipakai internal/komponen lain. */
  public static void clearStatic(int id) {
    Component c = null;
    synchronized (layoutLock) {
      c = layouts.remove(Integer.valueOf(id));
      layoutTypes.remove(Integer.valueOf(id));
    }
    View root = null;
    if (c instanceof AndroidViewComponent) {
      try {
        root = ((AndroidViewComponent) c).getView();
      } catch (Exception e) {
        android.util.Log.e("ToolsLayout", "ambil view layout gagal", e);
      }
    }
    if (root != null) {
      try {
        Tools_Dynamic.clearByView(root);
      } catch (Exception e) {
        android.util.Log.e("ToolsLayout", "cascade Dynamic gagal", e);
      }
      try {
        Tools_Image.clearByView(root);
      } catch (Exception e) {
        android.util.Log.e("ToolsLayout", "cascade Image gagal", e);
      }
      try {
        Tools_Sheet.clearByView(root);
      } catch (Exception e) {
        android.util.Log.e("ToolsLayout", "cascade Sheet gagal", e);
      }
      clearNestedByView(root, id);
    }
    detachView(c);
  }

  private static void detachView(Component c) {
    try {
      if (c instanceof AndroidViewComponent) {
        View v = ((AndroidViewComponent) c).getView();
        if (v != null && v.getParent() instanceof ViewGroup) {
          ((ViewGroup) v.getParent()).removeView(v);
        }
      }
    } catch (Exception e) {
      android.util.Log.e("ToolsLayout", "lepas view layout gagal", e);
    }
  }

  private static void clearNestedByView(View root, int exceptId) {
    if (root == null) {
      return;
    }
    ArrayList<Integer> gone = new ArrayList<Integer>();
    synchronized (layoutLock) {
      for (Map.Entry<Integer, Component> en : layouts.entrySet()) {
        if (en.getKey().intValue() == exceptId) {
          continue;
        }
        Component cc = en.getValue();
        if (cc instanceof AndroidViewComponent) {
          try {
            View v = ((AndroidViewComponent) cc).getView();
            if (v != null && v != root && isUnder(v, root)) {
              gone.add(en.getKey());
            }
          } catch (Exception e) {
            android.util.Log.e("ToolsLayout", "cek nested gagal", e);
          }
        }
      }
    }
    for (int i = 0; i < gone.size(); i = i + 1) {
      clearStatic(gone.get(i).intValue());
    }
  }

  /** Hapus semua layout dinamis yang view-nya ada di bawah root (untuk induk luar). */
  public static void clearByView(View root) {
    if (root == null) {
      return;
    }
    ArrayList<Integer> gone = new ArrayList<Integer>();
    synchronized (layoutLock) {
      for (Map.Entry<Integer, Component> en : layouts.entrySet()) {
        Component cc = en.getValue();
        if (cc instanceof AndroidViewComponent) {
          try {
            View v = ((AndroidViewComponent) cc).getView();
            if (v != null && (v == root || isUnder(v, root))) {
              gone.add(en.getKey());
            }
          } catch (Exception e) {
            android.util.Log.e("ToolsLayout", "cek clearByView gagal", e);
          }
        }
      }
    }
    for (int i = 0; i < gone.size(); i = i + 1) {
      clearStatic(gone.get(i).intValue());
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
      android.util.Log.e("ToolsLayout", "cek isUnder gagal", e);
    }
    return false;
  }

  private static Integer parseAlignH(String s) {
    if (s == null) {
      return null;
    }
    String t = s.trim().toLowerCase();
    if (t.equals("1") || t.equals("left") || t.equals("kiri")) {
      return Integer.valueOf(1);
    }
    if (t.equals("2") || t.equals("center") || t.equals("tengah")) {
      return Integer.valueOf(2);
    }
    if (t.equals("3") || t.equals("right") || t.equals("kanan")) {
      return Integer.valueOf(3);
    }
    return null;
  }

  private static Integer parseAlignV(String s) {
    if (s == null) {
      return null;
    }
    String t = s.trim().toLowerCase();
    if (t.equals("1") || t.equals("top") || t.equals("atas")) {
      return Integer.valueOf(1);
    }
    if (t.equals("2") || t.equals("center") || t.equals("tengah")) {
      return Integer.valueOf(2);
    }
    if (t.equals("3") || t.equals("bottom") || t.equals("bawah")) {
      return Integer.valueOf(3);
    }
    return null;
  }

  private static void applyProps(Component made, int width, int height,
      boolean visible, int backgroundColor, Integer alignH, Integer alignV) {
    if (made instanceof AndroidViewComponent) {
      ((AndroidViewComponent) made).Width(width);
      ((AndroidViewComponent) made).Height(height);
      ((AndroidViewComponent) made).Visible(visible);
    }
    if (made instanceof VerticalArrangement) {
      ((VerticalArrangement) made).BackgroundColor(backgroundColor);
      if (alignH != null) {
        ((VerticalArrangement) made).AlignHorizontal(alignH.intValue());
      }
      if (alignV != null) {
        ((VerticalArrangement) made).AlignVertical(alignV.intValue());
      }
    } else if (made instanceof HorizontalArrangement) {
      ((HorizontalArrangement) made).BackgroundColor(backgroundColor);
      if (alignH != null) {
        ((HorizontalArrangement) made).AlignHorizontal(alignH.intValue());
      }
      if (alignV != null) {
        ((HorizontalArrangement) made).AlignVertical(alignV.intValue());
      }
    } else if (made instanceof VerticalScrollArrangement) {
      ((VerticalScrollArrangement) made).BackgroundColor(backgroundColor);
      if (alignH != null) {
        ((VerticalScrollArrangement) made).AlignHorizontal(alignH.intValue());
      }
      if (alignV != null) {
        ((VerticalScrollArrangement) made).AlignVertical(alignV.intValue());
      }
    } else if (made instanceof HorizontalScrollArrangement) {
      ((HorizontalScrollArrangement) made).BackgroundColor(backgroundColor);
      if (alignH != null) {
        ((HorizontalScrollArrangement) made).AlignHorizontal(alignH.intValue());
      }
      if (alignV != null) {
        ((HorizontalScrollArrangement) made).AlignVertical(alignV.intValue());
      }
    }
  }

  // ================= 1. CREATE =================

  @SimpleFunction(description = "Satu pintu membuat layout dinamis ber-ID "
      + "(Vertical/Horizontal/VerticalScroll/HorizontalScroll Arrangement). "
      + "Width/Height angka MIT (-2 isi, -1 otomatis, positif pixel). Visible "
      + "false berarti GONE. AlignVertical tidak berpengaruh bila scrollable. "
      + "Sukses menembak LayoutCreated; gagal via ErrorOccurred.")
  public void CreateLayout(int id,
      @Options(LayoutType.class) String arrangement,
      AndroidViewComponent container, int width, int height,
      boolean visible, int backgroundColor,
      @Options(DynamicAlignment.class) String alignHorizontal,
      @Options(DynamicVerticalAlignment.class) String alignVertical) {
    String canon = canonical(arrangement);
    if (canon == null) {
      layErr(id, arrangement == null ? "" : arrangement.trim(),
          "arrangement tidak didukung: " + arrangement
              + " (pilih: VerticalArrangement, HorizontalArrangement, "
              + "VerticalScrollArrangement, HorizontalScrollArrangement)");
      return;
    }
    if (container == null || !(container instanceof ComponentContainer)) {
      layErr(id, canon, "container tidak valid (pakai Arrangement)");
      return;
    }
    if (id < 1) {
      layErr(id, canon, "id harus >= 1 (pakai CreateUniqueIdLayout)");
      return;
    }
    Integer ah = parseAlignH(alignHorizontal);
    Integer av = parseAlignV(alignVertical);
    if (ah == null || av == null) {
      layErr(id, canon, "align tidak dikenal (horizontal: " + alignHorizontal
          + ", vertikal: " + alignVertical + ")");
      return;
    }
    synchronized (layoutLock) {
      if (layouts.containsKey(Integer.valueOf(id))) {
        layErr(id, canon, "ID " + id + " masih ada (Remove dulu)");
        return;
      }
    }
    Component made;
    try {
      if ("HorizontalArrangement".equals(canon)) {
        made = new HorizontalArrangement((ComponentContainer) container);
      } else if ("VerticalScrollArrangement".equals(canon)) {
        made = new VerticalScrollArrangement((ComponentContainer) container);
      } else if ("HorizontalScrollArrangement".equals(canon)) {
        made = new HorizontalScrollArrangement((ComponentContainer) container);
      } else {
        made = new VerticalArrangement((ComponentContainer) container);
      }
    } catch (Exception e) {
      String m = e.getMessage();
      layErr(id, canon, m == null ? "gagal bikin layout"
          : "gagal bikin layout: " + m);
      return;
    }
    synchronized (layoutLock) {
      layouts.put(Integer.valueOf(id), made);
      layoutTypes.put(Integer.valueOf(id), canon);
    }
    try {
      applyProps(made, width, height, visible, backgroundColor, ah, av);
    } catch (Exception e) {
      synchronized (layoutLock) {
        layouts.remove(Integer.valueOf(id));
        layoutTypes.remove(Integer.valueOf(id));
      }
      detachView(made);
      String m = e.getMessage();
      layErr(id, canon, m == null ? "atur properti layout gagal"
          : "atur properti layout gagal: " + m);
      return;
    }
    LayoutCreated(id, canon, true, "");
  }

  // ================= 2-5, 13. ID per arrangement =================

  @SimpleFunction(description = "ID unik acak untuk layout dinamis (siap pakai ke "
      + "CreateLayout). Hasil tidak otomatis tersimpan.")
  public int CreateUniqueIdLayout() {
    return Ids.randomId();
  }

  @SimpleFunction(description = "ID unik acak yang dibandingkan dulu dengan daftar "
      + "ID tersimpan sesuai Arrangement; sama = ganti lagi. Hasil tidak "
      + "disimpan. Arrangement salah via ErrorOccurred dan hasil -1.")
  public int CreateSuggestedUniqueIdLayout(
      @Options(LayoutType.class) String arrangement) {
    String canon = canonical(arrangement);
    if (canon == null) {
      layErr(0, arrangement == null ? "" : arrangement.trim(),
          "arrangement tidak didukung: " + arrangement);
      return -1;
    }
    java.util.HashSet<Integer> taken =
        new java.util.HashSet<Integer>(idsOfType(canon));
    int id = Ids.randomId();
    while (taken.contains(Integer.valueOf(id))) {
      id = Ids.randomId();
    }
    return id;
  }

  @SimpleFunction(description = "ID pertama dari daftar sesuai Arrangement. "
      + "-1 bila kosong.")
  public int GetFirstUniqueIdLayout(
      @Options(LayoutType.class) String arrangement) {
    String canon = canonical(arrangement);
    if (canon == null) {
      layErr(0, arrangement == null ? "" : arrangement.trim(),
          "arrangement tidak didukung: " + arrangement);
      return -1;
    }
    List<Integer> ids = idsOfType(canon);
    return ids.isEmpty() ? -1 : ids.get(0).intValue();
  }

  @SimpleFunction(description = "Semua ID layout tersimpan sesuai Arrangement, "
      + "urut pembuatan. Kosong bila tidak ada.")
  public List<Integer> GetListUniqueIdsLayout(
      @Options(LayoutType.class) String arrangement) {
    String canon = canonical(arrangement);
    if (canon == null) {
      layErr(0, arrangement == null ? "" : arrangement.trim(),
          "arrangement tidak didukung: " + arrangement);
      return new ArrayList<Integer>();
    }
    return idsOfType(canon);
  }

  @SimpleFunction(description = "ID yang disimpan tepat sebelum UniqueId ini di "
      + "daftar Arrangement itu. -1 bila tidak ada.")
  public int GetPreviousUniqueIdLayout(int id,
      @Options(LayoutType.class) String arrangement) {
    String canon = canonical(arrangement);
    if (canon == null) {
      layErr(id, arrangement == null ? "" : arrangement.trim(),
          "arrangement tidak didukung: " + arrangement);
      return -1;
    }
    List<Integer> ids = idsOfType(canon);
    int idx = ids.indexOf(Integer.valueOf(id));
    return idx > 0 ? ids.get(idx - 1).intValue() : -1;
  }

  // ================= 6-7. REMOVE =================

  @SimpleFunction(description = "Hapus layout sesuai Arrangement dan ID (isi "
      + "dinamis di dalamnya ikut dilepas). Sukses menembak LayoutRemoved; "
      + "salah ID/tipe via ErrorOccurred.")
  public void RemoveLayout(int id,
      @Options(LayoutType.class) String arrangement) {
    String canon = canonical(arrangement);
    if (canon == null) {
      layErr(id, arrangement == null ? "" : arrangement.trim(),
          "arrangement tidak didukung: " + arrangement);
      return;
    }
    Component c = findTypedLayout(canon, id);
    if (c == null) {
      layErr(id, canon, "id tidak ada / tipe beda");
      return;
    }
    clearStatic(id);
    LayoutRemoved(id, canon, true, "");
  }

  @SimpleFunction(description = "Hapus seluruh layout beserta daftar ID sesuai "
      + "Arrangement (cascading). Hasil via event AllLayoutsRemoved.")
  public void RemoveAllLayout(
      @Options(LayoutType.class) String arrangement) {
    String canon = canonical(arrangement);
    if (canon == null) {
      layErr(0, arrangement == null ? "" : arrangement.trim(),
          "arrangement tidak didukung: " + arrangement);
      return;
    }
    List<Integer> ids = idsOfType(canon);
    for (int i = 0; i < ids.size(); i = i + 1) {
      clearStatic(ids.get(i).intValue());
    }
    AllLayoutsRemoved(canon, true, "");
  }

  // ================= 8. GET CONTAINER =================

  @SimpleFunction(description = "Layout ber-ID untuk dipasang ke soket container "
      + "komponen/layout lain. Tipe wajib cocok dengan Arrangement. Null bila "
      + "ID tidak ada / tipe beda (tanpa error).")
  public Object GetLayoutContainer(int id,
      @Options(LayoutType.class) String arrangement) {
    String canon = canonical(arrangement);
    if (canon == null) {
      return null;
    }
    return findTypedLayout(canon, id);
  }

  // ================= 9. SET =================

  @SimpleFunction(description = "Mengatur ulang layout ber-ID yang tipenya cocok: "
      + "Width/Height (angka MIT), Visible, BackgroundColor, AlignHorizontal, "
      + "AlignVertical (tidak berpengaruh bila scrollable). Gagal via ErrorOccurred.")
  public void SetLayout(int id,
      @Options(LayoutType.class) String arrangement,
      int width, int height, boolean visible, int backgroundColor,
      @Options(DynamicAlignment.class) String alignHorizontal,
      @Options(DynamicVerticalAlignment.class) String alignVertical) {
    String canon = canonical(arrangement);
    if (canon == null) {
      layErr(id, arrangement == null ? "" : arrangement.trim(),
          "arrangement tidak didukung: " + arrangement);
      return;
    }
    Component c = findTypedLayout(canon, id);
    if (c == null) {
      layErr(id, canon, "id tidak ada / tipe beda");
      return;
    }
    Integer ah = parseAlignH(alignHorizontal);
    Integer av = parseAlignV(alignVertical);
    if (ah == null || av == null) {
      layErr(id, canon, "align tidak dikenal (horizontal: " + alignHorizontal
          + ", vertikal: " + alignVertical + ")");
      return;
    }
    try {
      applyProps(c, width, height, visible, backgroundColor, ah, av);
    } catch (Exception e) {
      String m = e.getMessage();
      layErr(id, canon, m == null ? "atur properti layout gagal"
          : "atur properti layout gagal: " + m);
    }
  }

  // ================= 10-12. BACA =================

  @SimpleFunction(description = "Tinggi layout dalam angka MIT. 0 bila ID tidak "
      + "ada di tipe itu (tanpa error).")
  public int GetHeightLayout(int id,
      @Options(LayoutType.class) String arrangement) {
    String canon = canonical(arrangement);
    if (canon == null) {
      return 0;
    }
    Component c = findTypedLayout(canon, id);
    if (c instanceof AndroidViewComponent) {
      try {
        return ((AndroidViewComponent) c).Height();
      } catch (Exception e) {
        android.util.Log.e("ToolsLayout", "baca Height gagal", e);
      }
    }
    return 0;
  }

  @SimpleFunction(description = "Lebar layout dalam angka MIT. 0 bila ID tidak "
      + "ada di tipe itu (tanpa error).")
  public int GetWidthLayout(int id,
      @Options(LayoutType.class) String arrangement) {
    String canon = canonical(arrangement);
    if (canon == null) {
      return 0;
    }
    Component c = findTypedLayout(canon, id);
    if (c instanceof AndroidViewComponent) {
      try {
        return ((AndroidViewComponent) c).Width();
      } catch (Exception e) {
        android.util.Log.e("ToolsLayout", "baca Width gagal", e);
      }
    }
    return 0;
  }

  @SimpleFunction(description = "True bila layout ada, tipe cocok, dan sedang "
      + "tampil. False bila ID/arrangement salah atau sedang GONE.")
  public boolean IsLayoutVisible(int id,
      @Options(LayoutType.class) String arrangement) {
    String canon = canonical(arrangement);
    if (canon == null) {
      return false;
    }
    Component c = findTypedLayout(canon, id);
    if (c instanceof AndroidViewComponent) {
      try {
        View v = ((AndroidViewComponent) c).getView();
        return v != null && v.getVisibility() == View.VISIBLE;
      } catch (Exception e) {
        android.util.Log.e("ToolsLayout", "cek Visible gagal", e);
      }
    }
    return false;
  }

  // ================= 14. OP =================

  @SimpleProperty(description = "Nama operasi Layout (untuk if di ErrorOccurred: "
      + "bandingkan dengan TypeLayout).",
      category = PropertyCategory.BEHAVIOR)
  public String OpLayout() {
    return "Layout";
  }

  // ================= EVENTS =================

  @SimpleEvent(description = "Pendamping CreateLayout: UniqueId, ComponentType "
      + "yang dibuat, hasil Success, dan keterangan Message.")
  public void LayoutCreated(int uniqueId, String componentType,
      boolean success, String message) {
    Shared.fire(this, "LayoutCreated", Integer.valueOf(uniqueId),
        componentType, Boolean.valueOf(success), message);
  }

  @SimpleEvent(description = "Pendamping RemoveLayout: UniqueId, ComponentType "
      + "yang dilepas, hasil Success, dan keterangan Message.")
  public void LayoutRemoved(int uniqueId, String componentType,
      boolean success, String message) {
    Shared.fire(this, "LayoutRemoved", Integer.valueOf(uniqueId),
        componentType, Boolean.valueOf(success), message);
  }

  @SimpleEvent(description = "Pendamping RemoveAllLayout: Arrangement yang "
      + "dihapus, hasil Success, dan keterangan Message.")
  public void AllLayoutsRemoved(String arrangement, boolean success, String message) {
    Shared.fire(this, "AllLayoutsRemoved", arrangement,
        Boolean.valueOf(success), message);
  }

  @SimpleEvent(description = "Seluruh error Tools_Layout: UniqueId dan "
      + "TypeLayout terkait (0/kosong bila umum) beserta Message. "
      + "Pasangan tanda: OpLayout.")
  public void ErrorOccurred(int uniqueId, String typeLayout, String message) {
    Shared.fire(this, "ErrorOccurred", Integer.valueOf(uniqueId),
        typeLayout, message);
  }

  // ================= destroy =================

  public void onDestroy() {
    try {
      ArrayList<Integer> all;
      synchronized (layoutLock) {
        all = new ArrayList<Integer>(layouts.keySet());
      }
      for (int i = 0; i < all.size(); i = i + 1) {
        clearStatic(all.get(i).intValue());
      }
    } catch (Exception e) {
      android.util.Log.e("ToolsLayout", "onDestroy gagal", e);
    }
  }
}
