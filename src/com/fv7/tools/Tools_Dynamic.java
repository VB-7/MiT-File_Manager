package com.fv7.tools;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;

import com.google.appinventor.components.annotations.DesignerComponent;
import com.google.appinventor.components.annotations.Options;
import com.google.appinventor.components.annotations.PropertyCategory;
import com.google.appinventor.components.annotations.SimpleEvent;
import com.google.appinventor.components.annotations.SimpleFunction;
import com.google.appinventor.components.annotations.SimpleObject;
import com.google.appinventor.components.annotations.SimpleProperty;
import com.google.appinventor.components.common.ComponentCategory;
import com.google.appinventor.components.runtime.AndroidNonvisibleComponent;
import com.google.appinventor.components.runtime.AndroidViewComponent;
import com.google.appinventor.components.runtime.Component;
import com.google.appinventor.components.runtime.ComponentContainer;
import com.google.appinventor.components.runtime.OnDestroyListener;

import com.fv7.tools.helpers.DynamicAlignment;
import com.fv7.tools.helpers.DynamicComponentType;
import com.fv7.tools.helpers.DynamicTypeface;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tools_Dynamic V2: komponen dinamis MIT ber-ID, 4 tipe saja
 * (TextBox/Button/Switch/Label), satu pintu Create, event per tipe.
 * Registry = satu peta urut pembuatan; daftar per tipe disaring dari peta itu.
 */
@DesignerComponent(
    version = 1,
    description = "Tools_Dynamic V2: bikin komponen MIT dinamis ber-ID saat aplikasi "
        + "jalan (TextBox, Button, Switch, Label) ke dalam layout, satu pintu "
        + "CreateDynamicComponent, ubah lewat SetComponent dan blok per tipe, "
        + "event per tipe (Created/Removed/Clicked/SwitchChanged/TextBoxChanged/"
        + "GotFocus/LostFocus). ID dikelola CreateUniqueIdDynamic + daftar per tipe. "
        + "Konvensi: Is = boolean ber-plug, Get/Create = ber-plug, Set = statement; "
        + "gagal via ErrorOccurred (UniqueId, ComponentType, Message).",
    category = ComponentCategory.EXTENSION,
    nonVisible = true,
    androidMinSdk = 21,
    iconName = "aiwebres/tools_core.jpg",
    helpUrl = "https://github.com/VB-7/MiT-File_Manager")
@SimpleObject(external = true)
public class Tools_Dynamic extends AndroidNonvisibleComponent
    implements OnDestroyListener {

  private static final String BASE_PKG =
      "com.google.appinventor.components.runtime.";

  private static final String[] TYPES = {"TextBox", "Button", "Switch", "Label"};

  private static final Map<Integer, Component> comps =
      new LinkedHashMap<Integer, Component>();
  private static final Object compLock = new Object();

  public Tools_Dynamic(ComponentContainer container) {
    super(container.$form());
  }

  // ================= util tipe/registry =================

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

  private void dynErr(int id, String type, String message) {
    Shared.fire(this, "ErrorOccurred", Integer.valueOf(id),
        type == null ? "" : type,
        message == null ? "gagal" : message);
  }

  private static Component findComp(int id) {
    synchronized (compLock) {
      return comps.get(Integer.valueOf(id));
    }
  }

  private static String typeOf(Component c) {
    if (c == null) {
      return "";
    }
    try {
      return c.getClass().getSimpleName();
    } catch (Exception e) {
      return "";
    }
  }

  private static Component findTyped(int id, String canon) {
    Component c = findComp(id);
    if (c == null || canon == null || !canon.equals(typeOf(c))) {
      return null;
    }
    return c;
  }

  private static List<Integer> idsOfType(String canon) {
    ArrayList<Integer> out = new ArrayList<Integer>();
    synchronized (compLock) {
      for (Map.Entry<Integer, Component> en : comps.entrySet()) {
        if (canon.equals(typeOf(en.getValue()))) {
          out.add(en.getKey());
        }
      }
    }
    return out;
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
      android.util.Log.e("ToolsDynamic", "lepas view gagal", e);
    }
  }

  /** Lepas satu komponen dinamis dari registry + layout (tanpa event blok).
   *  Dipakai internal dan komponen lain yang perlu beres-beres. */
  public static void clearStatic(int id) {
    Component c;
    synchronized (compLock) {
      c = comps.remove(Integer.valueOf(id));
    }
    if (c != null) {
      detachView(c);
    }
  }

  /** Hapus semua komponen dinamis yang view-nya ada di dalam/di bawah root. */
  public static void clearByView(View root) {
    if (root == null) {
      return;
    }
    ArrayList<Integer> gone = new ArrayList<Integer>();
    synchronized (compLock) {
      for (Map.Entry<Integer, Component> en : comps.entrySet()) {
        Component c = en.getValue();
        if (c instanceof AndroidViewComponent) {
          try {
            View v = ((AndroidViewComponent) c).getView();
            if (v != null && (v == root || isUnder(v, root))) {
              gone.add(en.getKey());
            }
          } catch (Exception e) {
            android.util.Log.e("ToolsDynamic", "cek clearByView gagal", e);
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
      android.util.Log.e("ToolsDynamic", "cek isUnder gagal", e);
    }
    return false;
  }

  // ================= reflection properti (dari mesin V1) =================

  private static Object coerce(Class<?> target, Object value) {
    if (value == null) {
      return null;
    }
    try {
      if (target == String.class) {
        return value.toString();
      }
      if (target == boolean.class || target == Boolean.class) {
        if (value instanceof Boolean) {
          return value;
        }
        String str = value.toString().trim().toLowerCase();
        return Boolean.valueOf(str.equals("true") || str.equals("1"));
      }
      if (value instanceof Number) {
        Number n = (Number) value;
        if (target == int.class || target == Integer.class) {
          return Integer.valueOf(n.intValue());
        }
        if (target == long.class || target == Long.class) {
          return Long.valueOf(n.longValue());
        }
        if (target == float.class || target == Float.class) {
          return Float.valueOf(n.floatValue());
        }
        if (target == double.class || target == Double.class) {
          return Double.valueOf(n.doubleValue());
        }
      } else {
        String str = value.toString().trim();
        if (target == int.class || target == Integer.class) {
          return Integer.valueOf(Integer.parseInt(str));
        }
        if (target == long.class || target == Long.class) {
          return Long.valueOf(Long.parseLong(str));
        }
        if (target == float.class || target == Float.class) {
          return Float.valueOf(Float.parseFloat(str));
        }
        if (target == double.class || target == Double.class) {
          return Double.valueOf(Double.parseDouble(str));
        }
      }
      if (target.isInstance(value)) {
        return value;
      }
    } catch (Exception e) {
      return null;
    }
    return null;
  }

  private static Method findSetter(Class<?> cls, String name) {
    for (Method m : cls.getMethods()) {
      if (m.getName().equals(name) && m.getParameterTypes().length == 1) {
        return m;
      }
    }
    String want = "set" + name;
    for (Method m : cls.getMethods()) {
      if (m.getName().equalsIgnoreCase(want)
          && m.getParameterTypes().length == 1) {
        return m;
      }
    }
    return null;
  }

  private static Method findGetter(Class<?> cls, String name) {
    for (Method m : cls.getMethods()) {
      if (m.getName().equals(name) && m.getParameterTypes().length == 0
          && m.getReturnType() != void.class) {
        return m;
      }
    }
    String g = "get" + name;
    String b = "is" + name;
    for (Method m : cls.getMethods()) {
      if ((m.getName().equalsIgnoreCase(g) || m.getName().equalsIgnoreCase(b))
          && m.getParameterTypes().length == 0
          && m.getReturnType() != void.class) {
        return m;
      }
    }
    return null;
  }

  /** Terapkan satu properti. Kembali null bila sukses, pesan bila gagal. */
  private static String applyProp(Component comp, String name, Object value) {
    try {
      Method setter = findSetter(comp.getClass(), name);
      if (setter == null) {
        return "properti tidak ada: " + name;
      }
      Object arg = coerce(setter.getParameterTypes()[0], value);
      if (arg == null && value != null) {
        return "nilai tidak cocok untuk " + name;
      }
      setter.invoke(comp, arg);
      return null;
    } catch (InvocationTargetException e) {
      Throwable cause = e.getCause() == null ? e : e.getCause();
      String m = cause.getMessage();
      return m == null ? "set properti gagal: " + name
          : "set properti gagal: " + name + " - " + m;
    } catch (Exception e) {
      String m = e.getMessage();
      return m == null ? "set properti gagal: " + name
          : "set properti gagal: " + name + " - " + m;
    }
  }

  /** Terapkan properti dengan nama cadangan berurutan. Sukses = null. */
  private static String applyPropAny(Component comp, String[] names, Object value) {
    String lastErr = null;
    for (int i = 0; i < names.length; i = i + 1) {
      String e = applyProp(comp, names[i], value);
      if (e == null) {
        return null;
      }
      lastErr = e;
    }
    return lastErr == null ? "properti tidak ada" : lastErr;
  }

  private static Object getProp(Component comp, String name) {
    try {
      Method getter = findGetter(comp.getClass(), name);
      if (getter == null) {
        return null;
      }
      return getter.invoke(comp);
    } catch (Exception e) {
      return null;
    }
  }

  private static Object getPropAny(Component comp, String[] names) {
    for (int i = 0; i < names.length; i = i + 1) {
      Object v = getProp(comp, names[i]);
      if (v != null) {
        return v;
      }
    }
    return null;
  }

  private void applyOrErr(Component comp, int id, String canon,
      String[] names, Object value) {
    String e = applyPropAny(comp, names, value);
    if (e != null) {
      dynErr(id, canon, e);
    }
  }

  // ================= CREATED / REMOVED event helpers =================

  private void fireCreated(String canon, int id) {
    if ("Button".equals(canon)) {
      ButtonCreated(id, true, "");
    } else if ("Label".equals(canon)) {
      LabelCreated(id, true, "");
    } else if ("TextBox".equals(canon)) {
      TextBoxCreated(id, true, "");
    } else if ("Switch".equals(canon)) {
      SwitchCreated(id, true, "");
    }
  }

  private void fireRemoved(String canon, int id) {
    if ("Button".equals(canon)) {
      ButtonRemoved(id, true, "");
    } else if ("Label".equals(canon)) {
      LabelRemoved(id, true, "");
    } else if ("TextBox".equals(canon)) {
      TextBoxRemoved(id, true, "");
    } else if ("Switch".equals(canon)) {
      SwitchRemoved(id, true, "");
    }
  }

  private void attachListeners(final int id, String canon, Component comp) {
    try {
      if (!(comp instanceof AndroidViewComponent)) {
        return;
      }
      View v = ((AndroidViewComponent) comp).getView();
      if (v == null) {
        return;
      }
      if ("Button".equals(canon)) {
        v.setOnClickListener(new View.OnClickListener() {
          public void onClick(View view) {
            ButtonClicked(id);
          }
        });
        v.setOnLongClickListener(new View.OnLongClickListener() {
          public boolean onLongClick(View view) {
            ButtonLongClicked(id);
            return true;
          }
        });
      } else if ("Switch".equals(canon)) {
        if (v instanceof CompoundButton) {
          ((CompoundButton) v).setOnCheckedChangeListener(
              new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton b, boolean checked) {
                  SwitchChanged(id, checked);
                }
              });
        }
      } else if ("TextBox".equals(canon)) {
        if (v instanceof EditText) {
          EditText et = (EditText) v;
          et.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s2, int start, int count, int after) {
            }

            public void onTextChanged(CharSequence s2, int start, int before, int count) {
            }

            public void afterTextChanged(Editable s2) {
              TextBoxChanged(id, s2 == null ? "" : s2.toString());
            }
          });
          et.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View view, boolean hasFocus) {
              if (hasFocus) {
                TextBoxGotFocus(id);
              } else {
                TextBoxLostFocus(id);
              }
            }
          });
        }
      }
    } catch (Exception e) {
      android.util.Log.e("ToolsDynamic", "pasang listener gagal id " + id, e);
    }
  }

  private static String applyBasicProps(Component comp, int width, int height,
      boolean visible, int backgroundColor) {
    String e = applyProp(comp, "Width", Integer.valueOf(width));
    if (e != null) {
      return e;
    }
    e = applyProp(comp, "Height", Integer.valueOf(height));
    if (e != null) {
      return e;
    }
    e = applyProp(comp, "Visible", Boolean.valueOf(visible));
    if (e != null) {
      return e;
    }
    return applyProp(comp, "BackgroundColor", Integer.valueOf(backgroundColor));
  }

  // ================= 1. CREATE =================

  @SimpleFunction(description = "Satu pintu membuat komponen dinamis ber-ID "
      + "(TextBox/Button/Switch/Label; case-insensitive, teks bebas). "
      + "Width/Height angka MIT (-2 isi, -1 otomatis, positif pixel). "
      + "Visible false berarti GONE. Sukses menembak event Created per tipe; "
      + "gagal (tipe/container/id) via ErrorOccurred.")
  public void CreateDynamicComponent(int id,
      @Options(DynamicComponentType.class) String component,
      AndroidViewComponent container, int width, int height,
      boolean visible, int backgroundColor) {
    String canon = canonical(component);
    if (canon == null) {
      dynErr(id, component == null ? "" : component.trim(),
          "tipe tidak didukung: " + component
              + " (pilih: TextBox, Button, Switch, Label)");
      return;
    }
    if (container == null) {
      dynErr(id, canon, "container tidak valid");
      return;
    }
    if (id < 1) {
      dynErr(id, canon, "id harus >= 1 (pakai CreateUniqueIdDynamic)");
      return;
    }
    synchronized (compLock) {
      if (comps.containsKey(Integer.valueOf(id))) {
        dynErr(id, canon, "ID " + id + " masih ada (Remove dulu)");
        return;
      }
    }
    Component comp;
    try {
      Class<?> cls = Class.forName(BASE_PKG + canon);
      Constructor<?> ctor = cls.getConstructor(ComponentContainer.class);
      comp = (Component) ctor.newInstance(container);
    } catch (Exception e) {
      String m = e.getMessage();
      dynErr(id, canon, m == null ? "gagal bikin komponen"
          : "gagal bikin komponen: " + m);
      return;
    }
    String e = applyBasicProps(comp, width, height, visible, backgroundColor);
    if (e != null) {
      detachView(comp);
      dynErr(id, canon, e);
      return;
    }
    synchronized (compLock) {
      comps.put(Integer.valueOf(id), comp);
    }
    attachListeners(id, canon, comp);
    fireCreated(canon, id);
  }

  // ================= 2-5, 39. ID per tipe =================

  @SimpleFunction(description = "ID unik acak untuk komponen dinamis (siap pakai "
      + "ke CreateDynamicComponent). Hasil tidak otomatis tersimpan.")
  public int CreateUniqueIdDynamic() {
    return Ids.randomId();
  }

  @SimpleFunction(description = "ID unik acak yang dibandingkan dulu dengan daftar "
      + "ID tersimpan sesuai Component yang dipilih; sama = ganti lagi. "
      + "Hasil tidak disimpan. Tipe salah via ErrorOccurred dan hasil -1.")
  public int CreateSuggestedUniqueIdDynamic(
      @Options(DynamicComponentType.class) String component) {
    String canon = canonical(component);
    if (canon == null) {
      dynErr(0, component == null ? "" : component.trim(),
          "tipe tidak didukung: " + component);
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

  @SimpleFunction(description = "ID pertama dari daftar sesuai Component. "
      + "-1 bila kosong / tipe salah.")
  public int GetFirstUniqueIdDynamic(
      @Options(DynamicComponentType.class) String component) {
    String canon = canonical(component);
    if (canon == null) {
      dynErr(0, component == null ? "" : component.trim(),
          "tipe tidak didukung: " + component);
      return -1;
    }
    List<Integer> ids = idsOfType(canon);
    return ids.isEmpty() ? -1 : ids.get(0).intValue();
  }

  @SimpleFunction(description = "Semua ID tersimpan sesuai Component, urut "
      + "pembuatan (indeks 1 = pertama dibuat). Kosong bila tidak ada.")
  public List<Integer> GetListUniqueIdsDynamic(
      @Options(DynamicComponentType.class) String component) {
    String canon = canonical(component);
    if (canon == null) {
      dynErr(0, component == null ? "" : component.trim(),
          "tipe tidak didukung: " + component);
      return new ArrayList<Integer>();
    }
    return idsOfType(canon);
  }

  @SimpleFunction(description = "ID yang disimpan tepat sebelum UniqueId ini di "
      + "daftar Component itu. -1 bila tidak ada.")
  public int GetPreviousUniqueIdDynamic(int id,
      @Options(DynamicComponentType.class) String component) {
    String canon = canonical(component);
    if (canon == null) {
      dynErr(id, component == null ? "" : component.trim(),
          "tipe tidak didukung: " + component);
      return -1;
    }
    List<Integer> ids = idsOfType(canon);
    int idx = ids.indexOf(Integer.valueOf(id));
    return idx > 0 ? ids.get(idx - 1).intValue() : -1;
  }

  // ================= 6-7. REMOVE =================

  @SimpleFunction(description = "Hapus komponen sesuai Component dan ID. Sukses "
      + "menembak event Removed per tipe; salah ID/tipe via ErrorOccurred.")
  public void RemoveDynamicComponent(int id,
      @Options(DynamicComponentType.class) String component) {
    String canon = canonical(component);
    if (canon == null) {
      dynErr(id, component == null ? "" : component.trim(),
          "tipe tidak didukung: " + component);
      return;
    }
    Component comp = findTyped(id, canon);
    if (comp == null) {
      dynErr(id, canon, "id tidak ada / tipe beda");
      return;
    }
    synchronized (compLock) {
      comps.remove(Integer.valueOf(id));
    }
    detachView(comp);
    fireRemoved(canon, id);
  }

  @SimpleFunction(description = "Hapus seluruh komponen beserta daftar ID sesuai "
      + "Component yang dipilih. Hasil via event AllDynamicsRemoved.")
  public void RemoveAllDynamic(
      @Options(DynamicComponentType.class) String component) {
    String canon = canonical(component);
    if (canon == null) {
      dynErr(0, component == null ? "" : component.trim(),
          "tipe tidak didukung: " + component);
      return;
    }
    List<Integer> ids = idsOfType(canon);
    for (int i = 0; i < ids.size(); i = i + 1) {
      Component comp = findComp(ids.get(i).intValue());
      synchronized (compLock) {
        comps.remove(ids.get(i));
      }
      if (comp != null) {
        detachView(comp);
      }
    }
    AllDynamicsRemoved(canon, true, "");
  }

  // ================= 8. SET satu pintu =================

  @SimpleFunction(description = "Ubah komponen ber-ID yang tipenya cocok: "
      + "Width/Height (angka MIT), Visible, BackgroundColor. Satu pintu untuk "
      + "4 tipe. Gagal via ErrorOccurred.")
  public void SetComponent(int id,
      @Options(DynamicComponentType.class) String component,
      int width, int height, boolean visible, int backgroundColor) {
    String canon = canonical(component);
    if (canon == null) {
      dynErr(id, component == null ? "" : component.trim(),
          "tipe tidak didukung: " + component);
      return;
    }
    Component comp = findTyped(id, canon);
    if (comp == null) {
      dynErr(id, canon, "id tidak ada / tipe beda");
      return;
    }
    String e = applyBasicProps(comp, width, height, visible, backgroundColor);
    if (e != null) {
      dynErr(id, canon, e);
    }
  }

  // ================= 9-10. TEKS Button/Switch/Label =================

  @SimpleFunction(description = "Tulisan Button/Switch/Label ber-ID. Kosong bila "
      + "ID tidak ada / tipe beda (tanpa error). TextBox memakai GetTextBoxText.")
  public String GetComponentText(int id,
      @Options(DynamicComponentType.class) String component) {
    String canon = canonical(component);
    if (canon == null || "TextBox".equals(canon)) {
      return "";
    }
    Component comp = findTyped(id, canon);
    if (comp == null) {
      return "";
    }
    Object v = getProp(comp, "Text");
    return v == null ? "" : v.toString();
  }

  @SimpleFunction(description = "Menulis tulisan Button/Switch/Label ber-ID. "
      + "Salah ID/tipe via ErrorOccurred. TextBox memakai SetTextBoxText.")
  public void SetComponentText(int id,
      @Options(DynamicComponentType.class) String component, String text) {
    String canon = canonical(component);
    if (canon == null || "TextBox".equals(canon)) {
      dynErr(id, component == null ? "" : component.trim(),
          "tipe tidak didukung untuk teks komponen: " + component);
      return;
    }
    Component comp = findTyped(id, canon);
    if (comp == null) {
      dynErr(id, canon, "id tidak ada / tipe beda");
      return;
    }
    applyOrErr(comp, id, canon, new String[] {"Text"}, text);
  }

  // ================= 11-12. SWITCH =================

  @SimpleFunction(description = "Status on/off Switch dinamis. False bila ID "
      + "tidak ada / bukan Switch (tanpa error).")
  public boolean IsSwitchChecked(int id) {
    Component comp = findTyped(id, "Switch");
    if (comp == null) {
      return false;
    }
    Object v = getProp(comp, "Checked");
    return v instanceof Boolean && ((Boolean) v).booleanValue();
  }

  @SimpleFunction(description = "Mengatur status on/off Switch dinamis. "
      + "Bukan Switch/tidak ada via ErrorOccurred.")
  public void SetSwitchChecked(int id, boolean checked) {
    Component comp = findTyped(id, "Switch");
    if (comp == null) {
      dynErr(id, "Switch", "id tidak ada / bukan Switch");
      return;
    }
    applyOrErr(comp, id, "Switch", new String[] {"Checked"},
        Boolean.valueOf(checked));
  }

  // ================= 13-30,34-38. TEXTBOX =================

  private Component findTextBox(int id, boolean report) {
    Component comp = findTyped(id, "TextBox");
    if (comp == null && report) {
      dynErr(id, "TextBox", "id tidak ada / bukan TextBox");
    }
    return comp;
  }

  private static Double parseSize(Object size) {
    try {
      if (size instanceof Number) {
        return Double.valueOf(((Number) size).doubleValue());
      }
      if (size == null) {
        return null;
      }
      String str = size.toString().trim();
      if (str.length() == 0) {
        return null;
      }
      return Double.valueOf(Double.parseDouble(str));
    } catch (Exception e) {
      return null;
    }
  }

  @SimpleFunction(description = "Isi ketikan TextBox dinamis. Kosong bila ID "
      + "tidak ada / bukan TextBox (tanpa error).")
  public String GetTextBoxText(int id) {
    Component comp = findTextBox(id, false);
    if (comp == null) {
      return "";
    }
    Object v = getProp(comp, "Text");
    return v == null ? "" : v.toString();
  }

  @SimpleFunction(description = "Menulis isi TextBox dinamis. Bukan TextBox "
      + "via ErrorOccurred.")
  public void SetTextBoxText(int id, String text) {
    Component comp = findTextBox(id, true);
    if (comp == null) {
      return;
    }
    applyOrErr(comp, id, "TextBox", new String[] {"Text"}, text);
  }

  @SimpleFunction(description = "Teks bayangan hint TextBox. Kosong bila ID "
      + "tidak ada / bukan TextBox (tanpa error).")
  public String GetTextBoxHint(int id) {
    Component comp = findTextBox(id, false);
    if (comp == null) {
      return "";
    }
    Object v = getProp(comp, "Hint");
    return v == null ? "" : v.toString();
  }

  @SimpleFunction(description = "Menulis teks bayangan hint TextBox. "
      + "Bukan TextBox via ErrorOccurred.")
  public void SetTextBoxHint(int id, String hint) {
    Component comp = findTextBox(id, true);
    if (comp == null) {
      return;
    }
    applyOrErr(comp, id, "TextBox", new String[] {"Hint"}, hint);
  }

  @SimpleFunction(description = "Ukuran font isi TextBox (angka). 0 bila ID "
      + "tidak ada / bukan TextBox.")
  public double GetTextBoxTextSize(int id) {
    Component comp = findTextBox(id, false);
    if (comp == null) {
      return 0;
    }
    Object v = getProp(comp, "TextSize");
    return v instanceof Number ? ((Number) v).doubleValue() : 0;
  }

  @SimpleFunction(description = "Mengatur ukuran font isi TextBox. Hanya angka "
      + "> 0; teks alfabet/kosong/<=0 ditolak via ErrorOccurred dan ukuran "
      + "tidak diubah.")
  public void SetTextBoxTextSize(int id, Object size) {
    Component comp = findTextBox(id, true);
    if (comp == null) {
      return;
    }
    Double d = parseSize(size);
    if (d == null || d.doubleValue() <= 0) {
      dynErr(id, "TextBox", "ukuran font tidak valid: " + size);
      return;
    }
    applyOrErr(comp, id, "TextBox", new String[] {"TextSize"}, d);
  }

  @SimpleFunction(description = "Ukuran font hint TextBox (angka). 0 bila ID "
      + "tidak ada / bukan TextBox.")
  public double GetTextBoxHintSize(int id) {
    Component comp = findTextBox(id, false);
    if (comp == null) {
      return 0;
    }
    Object v = getPropAny(comp, new String[] {"HintSize", "HintFontSize"});
    return v instanceof Number ? ((Number) v).doubleValue() : 0;
  }

  @SimpleFunction(description = "Mengatur ukuran font hint TextBox. Hanya angka "
      + "> 0; teks alfabet/kosong/<=0 ditolak via ErrorOccurred dan ukuran "
      + "tidak diubah.")
  public void SetTextBoxHintSize(int id, Object size) {
    Component comp = findTextBox(id, true);
    if (comp == null) {
      return;
    }
    Double d = parseSize(size);
    if (d == null || d.doubleValue() <= 0) {
      dynErr(id, "TextBox", "ukuran hint tidak valid: " + size);
      return;
    }
    applyOrErr(comp, id, "TextBox",
        new String[] {"HintSize", "HintFontSize"}, d);
  }

  @SimpleFunction(description = "Warna font isi TextBox (blok warna MIT). 0 bila "
      + "ID tidak ada / bukan TextBox.")
  public int GetTextBoxTextColor(int id) {
    Component comp = findTextBox(id, false);
    if (comp == null) {
      return 0;
    }
    Object v = getProp(comp, "TextColor");
    return v instanceof Number ? ((Number) v).intValue() : 0;
  }

  @SimpleFunction(description = "Mengatur warna font isi TextBox (blok warna MIT).")
  public void SetTextBoxTextColor(int id, int color) {
    Component comp = findTextBox(id, true);
    if (comp == null) {
      return;
    }
    applyOrErr(comp, id, "TextBox", new String[] {"TextColor"},
        Integer.valueOf(color));
  }

  private static Integer parseAlignment(String s) {
    if (s == null) {
      return null;
    }
    String t = s.trim().toLowerCase();
    if (t.equals("1") || t.equals("left") || t.equals("kiri")) {
      return Integer.valueOf(0);
    }
    if (t.equals("2") || t.equals("center") || t.equals("tengah")) {
      return Integer.valueOf(1);
    }
    if (t.equals("3") || t.equals("right") || t.equals("kanan")) {
      return Integer.valueOf(2);
    }
    return null;
  }

  @SimpleFunction(description = "Posisi ketikan TextBox: 1 kiri, 2 tengah, "
      + "3 kanan. 0 bila ID tidak ada / bukan TextBox.")
  public int GetTextBoxAlignment(int id) {
    Component comp = findTextBox(id, false);
    if (comp == null) {
      return 0;
    }
    Object v = getProp(comp, "Alignment");
    if (!(v instanceof Number)) {
      return 0;
    }
    int raw = ((Number) v).intValue();
    if (raw == 0) {
      return 1;
    }
    if (raw == 1) {
      return 2;
    }
    if (raw == 2) {
      return 3;
    }
    return 0;
  }

  @SimpleFunction(description = "Mengatur posisi ketikan TextBox (Left/Kiri, "
      + "Center/Tengah, Right/Kanan, atau angka 1/2/3). Lainnya via ErrorOccurred.")
  public void SetTextBoxAlignment(int id,
      @Options(DynamicAlignment.class) String alignment) {
    Component comp = findTextBox(id, true);
    if (comp == null) {
      return;
    }
    Integer raw = parseAlignment(alignment);
    if (raw == null) {
      dynErr(id, "TextBox", "alignment tidak dikenal: " + alignment);
      return;
    }
    applyOrErr(comp, id, "TextBox", new String[] {"Alignment"}, raw);
  }

  @SimpleFunction(description = "True berarti tinggi mengikuti isi (paragraf). "
      + "False bila ID tidak ada / bukan TextBox.")
  public boolean IsTextBoxMultiLine(int id) {
    Component comp = findTextBox(id, false);
    if (comp == null) {
      return false;
    }
    Object v = getProp(comp, "MultiLine");
    return v instanceof Boolean && ((Boolean) v).booleanValue();
  }

  @SimpleFunction(description = "Mengatur tinggi mengikuti isi (true) atau satu "
      + "baris (false) pada TextBox.")
  public void SetTextBoxMultiLine(int id, boolean multiLine) {
    Component comp = findTextBox(id, true);
    if (comp == null) {
      return;
    }
    applyOrErr(comp, id, "TextBox", new String[] {"MultiLine"},
        Boolean.valueOf(multiLine));
  }

  @SimpleFunction(description = "Font isi dan hint TextBox. Default = bawaan MIT; "
      + "Custom memakai CustomPath (kosongkan bila tidak custom).")
  public void SetTextBoxTypeface(int id,
      @Options(DynamicTypeface.class) String typeface, String customPath) {
    Component comp = findTextBox(id, true);
    if (comp == null) {
      return;
    }
    if (typeface == null) {
      dynErr(id, "TextBox", "typeface kosong");
      return;
    }
    String t = typeface.trim().toLowerCase().replace(" ", "").replace("_", "");
    if (t.equals("custom")) {
      String path = customPath == null ? "" : customPath.trim();
      if (path.length() == 0) {
        dynErr(id, "TextBox", "CustomPath kosong untuk typeface Custom");
        return;
      }
      String e = applyPropAny(comp,
          new String[] {"CustomTypeface", "Typeface"}, path);
      if (e != null) {
        dynErr(id, "TextBox", e);
      }
      return;
    }
    int code;
    if (t.equals("default")) {
      code = 0;
    } else if (t.equals("sansserif")) {
      code = 1;
    } else if (t.equals("serif")) {
      code = 2;
    } else if (t.equals("monospace")) {
      code = 3;
    } else {
      dynErr(id, "TextBox", "typeface tidak dikenal: " + typeface);
      return;
    }
    String e = applyPropAny(comp,
        new String[] {"Typeface", "FontTypeface"}, Integer.valueOf(code));
    if (e != null) {
      dynErr(id, "TextBox", e);
    }
  }

  @SimpleFunction(description = "True berarti keyboard angka saja. False bila "
      + "ID tidak ada / bukan TextBox.")
  public boolean IsTextBoxNumbersOnly(int id) {
    Component comp = findTextBox(id, false);
    if (comp == null) {
      return false;
    }
    Object v = getProp(comp, "NumbersOnly");
    return v instanceof Boolean && ((Boolean) v).booleanValue();
  }

  @SimpleFunction(description = "Mengunci input angka saja (true) atau bebas "
      + "alfabet+angka (false) pada TextBox.")
  public void SetTextBoxNumbersOnly(int id, boolean numbersOnly) {
    Component comp = findTextBox(id, true);
    if (comp == null) {
      return;
    }
    applyOrErr(comp, id, "TextBox", new String[] {"NumbersOnly"},
        Boolean.valueOf(numbersOnly));
  }

  @SimpleFunction(description = "Jumlah karakter isi TextBox. 0 bila kosong / "
      + "ID tidak ada / bukan TextBox (tanpa error).")
  public int GetTextBoxTextLength(int id) {
    Component comp = findTextBox(id, false);
    if (comp == null) {
      return 0;
    }
    Object v = getProp(comp, "Text");
    return v == null ? 0 : v.toString().length();
  }

  @SimpleFunction(description = "Mengosongkan isi TextBox dinamis.")
  public void ClearTextBox(int id) {
    Component comp = findTextBox(id, true);
    if (comp == null) {
      return;
    }
    applyOrErr(comp, id, "TextBox", new String[] {"Text"}, "");
  }

  @SimpleFunction(description = "Batas maksimal karakter TextBox. 0 berarti "
      + "tanpa batas / ID tidak ada / bukan TextBox.")
  public int GetTextBoxMaxLength(int id) {
    Component comp = findTextBox(id, false);
    if (comp == null) {
      return 0;
    }
    Object v = getProp(comp, "MaxLength");
    return v instanceof Number ? ((Number) v).intValue() : 0;
  }

  @SimpleFunction(description = "Mengatur batas maksimal karakter TextBox. "
      + "0 berarti tanpa batas.")
  public void SetTextBoxMaxLength(int id, int length) {
    Component comp = findTextBox(id, true);
    if (comp == null) {
      return;
    }
    applyOrErr(comp, id, "TextBox", new String[] {"MaxLength"},
        Integer.valueOf(length));
  }

  @SimpleFunction(description = "True berarti mode password (isi disensor). "
      + "Diatur lewat SetTextBoxPassword setelah Create.")
  public boolean IsTextBoxPassword(int id) {
    Component comp = findTextBox(id, false);
    if (comp == null) {
      return false;
    }
    Object v = getProp(comp, "PasswordMode");
    return v instanceof Boolean && ((Boolean) v).booleanValue();
  }

  @SimpleFunction(description = "Menjadikan TextBox mode password (true) atau "
      + "teks biasa (false). Diatur setelah Create.")
  public void SetTextBoxPassword(int id, boolean password) {
    Component comp = findTextBox(id, true);
    if (comp == null) {
      return;
    }
    applyOrErr(comp, id, "TextBox", new String[] {"PasswordMode"},
        Boolean.valueOf(password));
  }

  // ================= 31-33. CEK KOMPONEN =================

  @SimpleFunction(description = "True bila komponen ada, tipenya cocok, dan "
      + "sedang tampil (bukan GONE).")
  public boolean IsComponentVisible(int id,
      @Options(DynamicComponentType.class) String component) {
    String canon = canonical(component);
    if (canon == null) {
      return false;
    }
    Component comp = findTyped(id, canon);
    if (comp == null) {
      return false;
    }
    Object v = getProp(comp, "Visible");
    return v instanceof Boolean && ((Boolean) v).booleanValue();
  }

  @SimpleFunction(description = "Lebar komponen dalam angka MIT. 0 bila ID "
      + "tidak ada / tipe beda (tanpa error).")
  public int GetComponentWidth(int id,
      @Options(DynamicComponentType.class) String component) {
    String canon = canonical(component);
    if (canon == null) {
      return 0;
    }
    Component comp = findTyped(id, canon);
    if (comp == null) {
      return 0;
    }
    Object v = getProp(comp, "Width");
    return v instanceof Number ? ((Number) v).intValue() : 0;
  }

  @SimpleFunction(description = "Tinggi komponen dalam angka MIT. 0 bila ID "
      + "tidak ada / tipe beda (tanpa error).")
  public int GetComponentHeight(int id,
      @Options(DynamicComponentType.class) String component) {
    String canon = canonical(component);
    if (canon == null) {
      return 0;
    }
    Component comp = findTyped(id, canon);
    if (comp == null) {
      return 0;
    }
    Object v = getProp(comp, "Height");
    return v instanceof Number ? ((Number) v).intValue() : 0;
  }

  // ================= 40. OP =================

  @SimpleProperty(description = "Nama operasi Dynamic (untuk if di ErrorOccurred: "
      + "bandingkan dengan ComponentType).",
      category = PropertyCategory.BEHAVIOR)
  public String OpDynamic() {
    return "Dynamic";
  }

  // ================= EVENTS =================

  @SimpleEvent(description = "Pendamping CreateDynamicComponent untuk Button: "
      + "ID, hasil Success, dan keterangan Message.")
  public void ButtonCreated(int uniqueId, boolean success, String message) {
    Shared.fire(this, "ButtonCreated", Integer.valueOf(uniqueId),
        Boolean.valueOf(success), message);
  }

  @SimpleEvent(description = "Pendamping CreateDynamicComponent untuk Label: "
      + "ID, hasil Success, dan keterangan Message.")
  public void LabelCreated(int uniqueId, boolean success, String message) {
    Shared.fire(this, "LabelCreated", Integer.valueOf(uniqueId),
        Boolean.valueOf(success), message);
  }

  @SimpleEvent(description = "Pendamping CreateDynamicComponent untuk TextBox: "
      + "ID, hasil Success, dan keterangan Message.")
  public void TextBoxCreated(int uniqueId, boolean success, String message) {
    Shared.fire(this, "TextBoxCreated", Integer.valueOf(uniqueId),
        Boolean.valueOf(success), message);
  }

  @SimpleEvent(description = "Pendamping CreateDynamicComponent untuk Switch: "
      + "ID, hasil Success, dan keterangan Message.")
  public void SwitchCreated(int uniqueId, boolean success, String message) {
    Shared.fire(this, "SwitchCreated", Integer.valueOf(uniqueId),
        Boolean.valueOf(success), message);
  }

  @SimpleEvent(description = "Pendamping RemoveDynamicComponent untuk Button: "
      + "ID, hasil Success, dan keterangan Message.")
  public void ButtonRemoved(int uniqueId, boolean success, String message) {
    Shared.fire(this, "ButtonRemoved", Integer.valueOf(uniqueId),
        Boolean.valueOf(success), message);
  }

  @SimpleEvent(description = "Pendamping RemoveDynamicComponent untuk Label: "
      + "ID, hasil Success, dan keterangan Message.")
  public void LabelRemoved(int uniqueId, boolean success, String message) {
    Shared.fire(this, "LabelRemoved", Integer.valueOf(uniqueId),
        Boolean.valueOf(success), message);
  }

  @SimpleEvent(description = "Pendamping RemoveDynamicComponent untuk TextBox: "
      + "ID, hasil Success, dan keterangan Message.")
  public void TextBoxRemoved(int uniqueId, boolean success, String message) {
    Shared.fire(this, "TextBoxRemoved", Integer.valueOf(uniqueId),
        Boolean.valueOf(success), message);
  }

  @SimpleEvent(description = "Pendamping RemoveDynamicComponent untuk Switch: "
      + "ID, hasil Success, dan keterangan Message.")
  public void SwitchRemoved(int uniqueId, boolean success, String message) {
    Shared.fire(this, "SwitchRemoved", Integer.valueOf(uniqueId),
        Boolean.valueOf(success), message);
  }

  @SimpleEvent(description = "Pendamping RemoveAllDynamic: Component yang "
      + "dihapus, hasil Success, dan keterangan Message.")
  public void AllDynamicsRemoved(String component, boolean success, String message) {
    Shared.fire(this, "AllDynamicsRemoved", component,
        Boolean.valueOf(success), message);
  }

  @SimpleEvent(description = "Button dinamis diklik: UniqueId.")
  public void ButtonClicked(int uniqueId) {
    Shared.fire(this, "ButtonClicked", Integer.valueOf(uniqueId));
  }

  @SimpleEvent(description = "Button dinamis ditahan-klik: UniqueId.")
  public void ButtonLongClicked(int uniqueId) {
    Shared.fire(this, "ButtonLongClicked", Integer.valueOf(uniqueId));
  }

  @SimpleEvent(description = "Status on/off Switch dinamis berubah: UniqueId "
      + "dan Checked. Satu-satunya penanda perubahan Switch.")
  public void SwitchChanged(int uniqueId, boolean checked) {
    Shared.fire(this, "SwitchChanged", Integer.valueOf(uniqueId),
        Boolean.valueOf(checked));
  }

  @SimpleEvent(description = "Isi TextBox dinamis berubah: UniqueId dan Text.")
  public void TextBoxChanged(int uniqueId, String text) {
    Shared.fire(this, "TextBoxChanged", Integer.valueOf(uniqueId), text);
  }

  @SimpleEvent(description = "Fokus TextBox dinamis lepas: UniqueId.")
  public void TextBoxLostFocus(int uniqueId) {
    Shared.fire(this, "TextBoxLostFocus", Integer.valueOf(uniqueId));
  }

  @SimpleEvent(description = "Fokus TextBox dinamis masuk: UniqueId.")
  public void TextBoxGotFocus(int uniqueId) {
    Shared.fire(this, "TextBoxGotFocus", Integer.valueOf(uniqueId));
  }

  @SimpleEvent(description = "Seluruh error Tools_Dynamic: UniqueId dan "
      + "ComponentType terkait (0/kosong bila umum) beserta Message. "
      + "Pasangan tanda: OpDynamic.")
  public void ErrorOccurred(int uniqueId, String componentType, String message) {
    Shared.fire(this, "ErrorOccurred", Integer.valueOf(uniqueId),
        componentType, message);
  }

  // ================= destroy =================

  public void onDestroy() {
    try {
      ArrayList<Integer> all;
      synchronized (compLock) {
        all = new ArrayList<Integer>(comps.keySet());
      }
      for (int i = 0; i < all.size(); i = i + 1) {
        clearStatic(all.get(i).intValue());
      }
    } catch (Exception e) {
      android.util.Log.e("ToolsDynamic", "onDestroy gagal", e);
    }
  }
}
