package com.fv7.tools;

import android.app.Activity;
import android.content.Context;

import com.google.appinventor.components.annotations.DesignerComponent;
import com.google.appinventor.components.annotations.Options;
import com.google.appinventor.components.annotations.PropertyCategory;
import com.google.appinventor.components.annotations.SimpleEvent;
import com.google.appinventor.components.annotations.SimpleFunction;
import com.google.appinventor.components.annotations.SimpleObject;
import com.google.appinventor.components.annotations.SimpleProperty;
import com.google.appinventor.components.annotations.UsesPermissions;
import com.google.appinventor.components.common.ComponentCategory;
import com.google.appinventor.components.runtime.AndroidNonvisibleComponent;
import com.google.appinventor.components.runtime.ComponentContainer;
import com.google.appinventor.components.runtime.EventDispatcher;
import com.google.appinventor.components.runtime.PermissionResultHandler;
import com.google.appinventor.components.runtime.util.YailList;
import com.google.appinventor.components.runtime.util.JsonUtil;

import com.fv7.tools.helpers.SizeUnit;
import com.fv7.tools.helpers.TimeUnit;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

@DesignerComponent(
    version = 31,
    description = "Fondasi Tools: id pool global + util Tag untuk id komponen "
        + "LUAR (auto-konversi teks angka: \"5\" = 5) + util dasar (JSON, URI, "
        + "waktu, byte, mime). Butuh id acak murni? CreateUniqueId (acak "
        + "1000..999999999, tanpa simpan) / CreateSuggestedUniqueId (acak + "
        + "banding list UniqueIds). Id komponen luar? RegisterUniqueTagId (catat, "
        + "tag dulu) / CreateUniqueTagId (buatkan acak + simpan) / "
        + "CreateSuggestedUniqueTagId (acak + banding isi tag + simpan). "
        + "Id per tipe (Download/Image/dll) ada "
        + "di komponen pemiliknya masing-masing, bukan di sini. Konvensi "
        + "awalan: Is = boolean (colok ke if), Call = async + hasil lewat "
        + "event, Set = tanpa feedback, Get = nilai balik sinkron. Izin generik "
        + "(manual + luar): RequestPermission(s) + IsPermissionGranted + "
        + "GetGranted/DeniedPermissions + 10 Pilihan izin + GotPermission.",
    category = ComponentCategory.EXTENSION,
    nonVisible = true,
    androidMinSdk = 21,
    iconName = "aiwebres/tools_base.jpg",
    helpUrl = "https://github.com/VB-7/MiT-File_Manager")
@SimpleObject(external = true)
@UsesPermissions({"android.permission.READ_EXTERNAL_STORAGE",
    "android.permission.WRITE_EXTERNAL_STORAGE",
    "android.permission.MANAGE_EXTERNAL_STORAGE",
    "android.permission.CAMERA",
    "android.permission.RECORD_AUDIO",
    "android.permission.POST_NOTIFICATIONS",
    "android.permission.READ_MEDIA_IMAGES",
    "android.permission.READ_MEDIA_VIDEO",
    "android.permission.READ_MEDIA_AUDIO",
    "android.permission.ACCESS_FINE_LOCATION",
    "android.permission.ACCESS_COARSE_LOCATION"})
public class Tools_Base extends AndroidNonvisibleComponent {

  private final Context context;
  private final Activity activity;

  public Tools_Base(ComponentContainer container) {
    super(container.$form());
    this.context = container.$context();
    this.activity = container.$context();
  }

  // ================= ID POOL (global) =================

  @SimpleFunction(description = "BUAT: id unik ACAK 1000..999999999, MURNI (tidak disimpan, "
      + "tidak direservasi). Input: tidak ada. Hasil: number — langsung dicolok ke blok "
      + "pemiliknya; angka SAMA dengan id tersimpan di tempat lain mungkin saja keluar "
      + "(acak murni). Manual 1..999 (blok math) AMAN tak bertabrakan (mulai dari 1000).")
  public int CreateUniqueId() {
    return Ids.randomId();
  }

  @SimpleFunction(description = "BUAT: id unik ACAK 1000..999999999 yang dibandingkan dulu "
      + "dengan list. Input: UniqueIds (list number, mis. [123, 321]; string '123' ikut "
      + "dibandingkan, teks acak diabaikan tanpa error). Hasil: number — dijamin beda dari "
      + "semua isi list (sama = ganti lagi; beda = return; list kosong = langsung return). "
      + "Tidak disimpan. Beda dengan CreateUniqueId yang sekali jalan tanpa banding.")
  public int CreateSuggestedUniqueId(YailList uniqueIds) {
    HashSet<Integer> taken = new HashSet<Integer>();
    if (uniqueIds != null) {
      Object[] arr = uniqueIds.toArray();
      for (int i = 0; i < arr.length; i = i + 1) {
        int n = TagIds.toId(arr[i]);
        if (n >= 1000) {
          taken.add(Integer.valueOf(n));
        }
      }
    }
    if (taken.isEmpty()) {
      return Ids.randomId();
    }
    int id = Ids.randomId();
    while (taken.contains(Integer.valueOf(id))) {
      id = Ids.randomId();
    }
    return id;
  }

  @SimpleFunction(description = "SET: lepas paksa id yang macet (ruang UGD). "
      + "Resep urut: Cancel/Stop/Remove pemiliknya DULU, ForceReleaseId "
      + "TERAKHIR. Id macet bila cancel tidak melepas / crash di tengah. "
      + "Tanpa feedback.")
  public void ForceReleaseId(int id) {
    Ids.release(id);
  }

  // ================= ID TAG (util komponen LUAR) =================

  @SimpleFunction(description = "BUAT: id unik ACAK 1000..999999999 di tag ini, langsung disimpan. "
      + "Input: tag (nama kelompok). Hasil: number id. Sekali jalan tanpa banding (tabrakan "
      + "antar-acak praktis mustahil; manual 1..999 aman). Untuk kepastian beda dari isi tag, "
      + "pakai CreateSuggestedUniqueTagId. Beda dengan RegisterUniqueTagId yang mencatat id dari luar.")
  public int CreateUniqueTagId(String tag) {
    String t = tag == null ? "" : tag.trim();
    if (t.length() == 0) {
      Shared.err(this, "Id", 0, "tag kosong");
      return -1;
    }
    int id = Ids.randomId();
    TagIds.save(Integer.valueOf(id), t);
    return id;
  }

  @SimpleFunction(description = "BUAT: id unik ACAK 1000..999999999 yang dibandingkan dulu "
      + "dengan isi tag ini, lalu otomatis disimpan bila bukan duplikat. Input: tag. "
      + "Hasil: number id (sama = ganti lagi; beda = return + simpan; isi tag kosong = "
      + "langsung return + simpan). Tanpa input list — pembandingnya isi tag itu sendiri.")
  public int CreateSuggestedUniqueTagId(String tag) {
    String t = tag == null ? "" : tag.trim();
    if (t.length() == 0) {
      Shared.err(this, "Id", 0, "tag kosong");
      return -1;
    }
    List<Integer> cur = TagIds.list(t);
    int id = Ids.randomId();
    if (!cur.isEmpty()) {
      HashSet<Integer> taken = new HashSet<Integer>(cur);
      while (taken.contains(Integer.valueOf(id))) {
        id = Ids.randomId();
      }
    }
    TagIds.save(Integer.valueOf(id), t);
    return id;
  }

  @SimpleFunction(description = "CALL: catat id komponen LUAR ke tag ini (mis. WebView "
      + "pihak ketiga). Input: tag, UniqueId (number ATAU teks angka: '5' = 5). "
      + "Hasil: tanpa return; id duplikat tersimpan DITIMPA (posisi pindah ke terakhir). "
      + "Gagal (tag kosong / id bukan angka) via ErrorOccurred.")
  public void RegisterUniqueTagId(String tag, Object uniqueId) {
    String t = tag == null ? "" : tag.trim();
    int id = TagIds.toId(uniqueId);
    if (t.length() == 0 || id < 0) {
      Shared.err(this, "Id", 0, "tag kosong / id bukan angka");
      return;
    }
    TagIds.save(Integer.valueOf(id), t);
  }

  @SimpleFunction(description = "Semua id di tag ini (Number semua, URUT MENYIMPAN, index 1 = pertama disimpan).")
  public List<Integer> GetTagIds(String tag) {
    return TagIds.list(tag);
  }

  @SimpleFunction(description = "Id pada nomor urut index di tag ini (1 = pertama disimpan). -1 bila tag kosong / index di luar. Cth: GetTagIds "
      + "lalu GetTagIdAt(tag, 2) = id kedua.")
  public int GetTagIdAt(String tag, int index) {
    return TagIds.at(tag, index);
  }

  @SimpleFunction(description = "Id index 1 = PERTAMA DISIMPAN di tag ini. -1 bila kosong.")
  public int GetFirstTagId(String tag) {
    return TagIds.first(tag);
  }

  @SimpleFunction(description = "Id TERAKHIR DISIMPAN di tag ini. -1 bila kosong.")
  public int GetLastTagId(String tag) {
    return TagIds.last(tag);
  }

  @SimpleFunction(description = "Id yang disimpan TEPAT SEBELUM id ini di tag itu. id boleh Number / teks angka. -1 bila tidak ada.")
  public int GetPreviousTagId(Object id, String tag) {
    return TagIds.previous(id, tag);
  }

  @SimpleFunction(description = "True bila id ini tercatat di tag itu (teks angka ikut cocok: \"5\" = 5).")
  public boolean IsTagIdSaved(Object id, String tag) {
    return TagIds.contains(id, tag);
  }

  @SimpleFunction(description = "True bila tag ini ADA (masih menyimpan id). Beda dengan IsTagIdSaved yang cek id di dalam satu tag.")
  public boolean IsTagIdExists(String tag) {
    return TagIds.tagExists(tag);
  }

  @SimpleFunction(description = "Jumlah id tercatat di tag ini.")
  public int GetTagIdCount(String tag) {
    return TagIds.count(tag);
  }

  @SimpleFunction(description = "Hapus satu id dari tag (hanya lepas catatan, komponen luar tidak diusik). Tag yang kosong ikut dibuang. Id "
      + "yang memang tidak tercatat = idempoten, TAPI tetap lapor via ErrorOccurred (\"tidak tercatat\") agar salah "
      + "ketik tag ketahuan; bukan diam.")
  public void RemoveTagId(Object id, String tag) {
    boolean gone = TagIds.remove(id, tag);
    if (!gone) {
      Shared.err(this, "Id", 0, "id tidak tercatat di tag itu");
    }
  }

  @SimpleProperty(description = "SET: hapus SELURUH isi satu tag. Tanpa feedback.")
  public void ClearTag(String tag) {
    TagIds.clear(tag);
  }

  @SimpleFunction(description = "Semua nama tag yang masih punya isi (URUT DIBUAT).")
  public List<String> GetAllTags() {
    return TagIds.allTags();
  }


  // ================= IZIN GENERIK (manual + luar) =================

  private void fireOnUi(final Runnable r) {
    try {
      form.runOnUiThread(r);
    } catch (Exception e) {
      try {
        activity.runOnUiThread(r);
      } catch (Exception e2) {
        // abaikan
      }
    }
  }

  private boolean grantedNow(String permission) {
    String p = Shared.clean(permission);
    if (p.length() == 0) {
      return false;
    }
    try {
      int sdk = android.os.Build.VERSION.SDK_INT;
      String eff = Shared.effectivePermission(p, sdk);
      if (eff == null) {
        return true;
      }
      if (Shared.isStoragePerm(eff) && sdk >= 30) {
        return android.os.Environment.isExternalStorageManager();
      }
      if (sdk >= 23) {
        return activity.checkSelfPermission(eff)
            == android.content.pm.PackageManager.PERMISSION_GRANTED;
      }
    } catch (Exception e) {
      return false;
    }
    return true;
  }

  private void requestOne(final String p) {
    if (p.length() == 0) {
      Shared.err(this, "Permission", 0, "izin kosong");
      fireOnUi(new Runnable() {
        public void run() {
          GotPermission(false, "", "izin kosong", false);
        }
      });
      return;
    }
    boolean granted = false;
    try {
      granted = grantedNow(p);
    } catch (Exception e) {
      granted = false;
    }
    if (granted) {
      fireOnUi(new Runnable() {
        public void run() {
          GotPermission(true, p, "", false);
        }
      });
      return;
    }
    int sdk = android.os.Build.VERSION.SDK_INT;
    final String eff = Shared.effectivePermission(p, sdk);
    if (eff == null) {
      fireOnUi(new Runnable() {
        public void run() {
          GotPermission(true, p, "tak perlu diminta di OS ini", false);
        }
      });
      return;
    }
    if (Shared.isStoragePerm(eff) && sdk >= 30) {
      Shared.err(this, "Permission", 0, "Android 11+: butuh "
          + "akses semua file - membuka Settings");
      Shared.openAllFilesSettings(activity);
      fireOnUi(new Runnable() {
        public void run() {
          GotPermission(false, p, "Android 11+: aktifkan akses semua file "
              + "di Setelan aplikasi", false);
        }
      });
      return;
    }
    try {
      form.askPermission(eff, new PermissionResultHandler() {
        public void HandlePermissionResponse(String perm, boolean granted) {
          final boolean g = granted;
          fireOnUi(new Runnable() {
            public void run() {
              if (g) {
                GotPermission(true, p, "", false);
                return;
              }
              boolean perm2 = false;
              try {
                if (android.os.Build.VERSION.SDK_INT >= 23) {
                  perm2 = !activity.shouldShowRequestPermissionRationale(eff);
                }
              } catch (Exception e) {
                perm2 = false;
              }
              if (perm2) {
                Shared.err(Tools_Base.this, "Permission", 0,
                    "izin ditolak permanen: " + p);
                GotPermission(false, p, "izin ditolak permanen: " + p
                    + " - aktifkan manual di Setelan aplikasi", true);
              } else {
                Shared.err(Tools_Base.this, "Permission", 0,
                    "izin ditolak user: " + p);
                GotPermission(false, p, "izin ditolak user: " + p, false);
              }
            }
          });
        }
      });
    } catch (Exception e) {
      String m = e.getMessage();
      final String msg = m == null ? "minta izin gagal" : m;
      Shared.err(this, "Permission", 0, msg);
      fireOnUi(new Runnable() {
        public void run() {
          GotPermission(false, p, msg, false);
        }
      });
    }
  }

  @SimpleFunction(description = "CALL: SATU PINTU minta 1 izin apa pun (manual + luar: teks / blok Permission... / 1 entri list permission "
      + "event lain). Pintar OS: sudah granted = langsung GotPermission(true) tanpa dialog; storage Android 11+ belum = "
      + "OTOMATIS buka Settings + GotPermission(false + pesan); lainnya = dialog izin (end-user yang mutusin "
      + "allow/deny) + GotPermission. permanentlyDenied=false = user menolak (boleh tanya lagi); true = permanen "
      + "(aktifkan manual di Setelan). Tanpa return.")
  public void RequestPermission(final String permission) {
    requestOne(Shared.clean(permission));
  }

  @SimpleFunction(description = "CALL: minta BANYAK izin sekaligus (list; contoh langsung colok list permission dari event luar). GotPermission "
      + "ditembak PER IZIN (satu bentuk hasil). Entri kosong dilewati.")
  public void RequestPermissions(final YailList permissions) {
    if (permissions == null) {
      return;
    }
    Object[] arr = permissions.toArray();
    for (int i = 0; i < arr.length; i = i + 1) {
      Object o = arr[i];
      String p = Shared.clean(o == null ? "" : String.valueOf(o));
      if (p.length() == 0) {
        continue;
      }
      requestOne(p);
    }
  }

  @SimpleFunction(description = "True bila 1 izin ini sudah granted (teks ATAU blok Permission...). Storage Android 11+ = cek akses semua file. "
      + "Android 6 ke bawah selalu true (izin sejak install).")
  public boolean IsPermissionGranted(String permission) {
    return grantedNow(permission);
  }

  @SimpleFunction(description = "Daftar izin dari list yang SUDAH granted (untuk global/var/alur). Kosong = tak ada yang beres.")
  public List<String> GetGrantedPermissions(YailList permissions) {
    ArrayList<String> out = new ArrayList<String>();
    if (permissions == null) {
      return out;
    }
    Object[] arr = permissions.toArray();
    for (int i = 0; i < arr.length; i = i + 1) {
      Object o = arr[i];
      String p = Shared.clean(o == null ? "" : String.valueOf(o));
      if (p.length() == 0) {
        continue;
      }
      if (grantedNow(p)) {
        out.add(p);
      }
    }
    return out;
  }

  @SimpleFunction(description = "Daftar izin dari list yang BELUM granted / ditolak (untuk global/var/alur). Kosong = semua beres.")
  public List<String> GetDeniedPermissions(YailList permissions) {
    ArrayList<String> out = new ArrayList<String>();
    if (permissions == null) {
      return out;
    }
    Object[] arr = permissions.toArray();
    for (int i = 0; i < arr.length; i = i + 1) {
      Object o = arr[i];
      String p = Shared.clean(o == null ? "" : String.valueOf(o));
      if (p.length() == 0) {
        continue;
      }
      if (!grantedNow(p)) {
        out.add(p);
      }
    }
    return out;
  }

  @SimpleEvent(description = "Hasil RequestPermission(s) Base (HANYA untuk izin yang diminta via Base - tidak menembak untuk izin tools "
      + "lain): success + izin + pesan + permanentlyDenied. success=true = beres (lanjut). false + "
      + "permanentlyDenied=false = user menolak (boleh tanya lagi) ATAU kasus sistem (storage 11+ / input salah - baca "
      + "message). false + true = permanen (aktifkan manual di Setelan).")
  public void GotPermission(boolean success, String permission,
      String message, boolean permanentlyDenied) {
    Shared.fire(this, "GotPermission", Boolean.valueOf(success), permission,
        message, Boolean.valueOf(permanentlyDenied));
  }

  @SimpleProperty(description = "Pilihan read-only: izin kamera (CADANGAN - belum ada bloknya). Colok ke RequestPermission(s) / "
      + "IsPermissionGranted di sini (tanpa ketik string).",
      category = PropertyCategory.BEHAVIOR)
  public String PermissionCamera() {
    return "android.permission.CAMERA";
  }

  @SimpleProperty(description = "Pilihan read-only: izin mikrofon, rekam suara (CADANGAN - belum ada bloknya). Colok ke RequestPermission(s) / "
      + "IsPermissionGranted di sini.",
      category = PropertyCategory.BEHAVIOR)
  public String PermissionMicrophone() {
    return "android.permission.RECORD_AUDIO";
  }

  @SimpleProperty(description = "Pilihan read-only: izin baca storage. Colok ke RequestPermission(s) / IsPermissionGranted di sini.",
      category = PropertyCategory.BEHAVIOR)
  public String PermissionReadStorage() {
    return "android.permission.READ_EXTERNAL_STORAGE";
  }

  @SimpleProperty(description = "Pilihan read-only: izin tulis storage. Colok ke RequestPermission(s) / IsPermissionGranted di sini.",
      category = PropertyCategory.BEHAVIOR)
  public String PermissionWriteStorage() {
    return "android.permission.WRITE_EXTERNAL_STORAGE";
  }

  @SimpleProperty(description = "Pilihan read-only: izin notifikasi (Android 13+). Colok ke RequestPermission(s) / IsPermissionGranted di sini.",
      category = PropertyCategory.BEHAVIOR)
  public String PermissionNotifications() {
    return "android.permission.POST_NOTIFICATIONS";
  }

  @SimpleProperty(description = "Pilihan read-only: izin baca gambar (Android 13+). Colok ke RequestPermission(s) / IsPermissionGranted di "
      + "sini.",
      category = PropertyCategory.BEHAVIOR)
  public String PermissionReadImages() {
    return "android.permission.READ_MEDIA_IMAGES";
  }

  @SimpleProperty(description = "Pilihan read-only: izin baca video (Android 13+). Colok ke RequestPermission(s) / IsPermissionGranted di sini.",
      category = PropertyCategory.BEHAVIOR)
  public String PermissionReadVideo() {
    return "android.permission.READ_MEDIA_VIDEO";
  }

  @SimpleProperty(description = "Pilihan read-only: izin baca audio (Android 13+). Colok ke RequestPermission(s) / IsPermissionGranted di sini.",
      category = PropertyCategory.BEHAVIOR)
  public String PermissionReadAudio() {
    return "android.permission.READ_MEDIA_AUDIO";
  }

  @SimpleProperty(description = "Pilihan read-only: izin lokasi akurat (CADANGAN - belum ada bloknya). Colok ke RequestPermission(s) / "
      + "IsPermissionGranted di sini.",
      category = PropertyCategory.BEHAVIOR)
  public String PermissionLocationFine() {
    return "android.permission.ACCESS_FINE_LOCATION";
  }

  @SimpleProperty(description = "Pilihan read-only: izin lokasi kasar (CADANGAN - belum ada bloknya). Colok ke RequestPermission(s) / "
      + "IsPermissionGranted di sini.",
      category = PropertyCategory.BEHAVIOR)
  public String PermissionLocationCoarse() {
    return "android.permission.ACCESS_COARSE_LOCATION";
  }

  // ================= JSON =================

  @SimpleFunction(description = "Encode list/dictionary/teks/angka/boolean jadi JSON.")
  public String JsonEncode(Object value) {
    try {
      return JsonUtil.getJsonRepresentation(value);
    } catch (Exception e) {
      String m = e.getMessage();
      Shared.err(this, "Json", 0, m == null ? "encode gagal" : m);
      return "";
    }
  }

  @SimpleFunction(description = "Decode teks JSON jadi dictionary/list. Gagal = \"\" + error (cek LastError(\"Json\"); pola guard: if hasil = "
      + "\"\" berarti gagal).")
  public Object JsonDecode(String json) {
    try {
      return JsonUtil.getObjectFromJson(json == null ? "" : json);
    } catch (Exception e) {
      String m = e.getMessage();
      Shared.err(this, "Json", 0, m == null ? "decode gagal" : m);
      return "";
    }
  }

  // ================= URI =================

  @SimpleFunction(description = "Encode teks untuk URL (spasi jadi %20).")
  public String UriEncode(String text) {
    try {
      String s = URLEncoder.encode(text == null ? "" : text, "UTF-8");
      StringBuilder sb = new StringBuilder();
      for (int i = 0; i < s.length(); i = i + 1) {
        char ch = s.charAt(i);
        if (ch == '+') {
          sb.append("%20");
        } else {
          sb.append(ch);
        }
      }
      return sb.toString();
    } catch (Exception e) {
      return text == null ? "" : text;
    }
  }

  @SimpleFunction(description = "Decode teks URL-encoded.")
  public String UriDecode(String text) {
    try {
      return URLDecoder.decode(text == null ? "" : text, "UTF-8");
    } catch (Exception e) {
      return text == null ? "" : text;
    }
  }

  // ================= FORMAT =================

  @SimpleFunction(description = "Ubah milidetik jadi teks jam (m:ss / h:mm:ss) untuk Label.")
  public String FormatTime(int millis) {
    return Shared.formatTime(millis);
  }

  @SimpleFunction(description = "Ubah angka byte jadi teks (B/KB/MB/GB).")
  public String ConvertBytes(long bytes) {
    return Shared.convertBytes(bytes);
  }

  @SimpleFunction(description = "Daftar satuan ukuran yang diterima blok ukuran (urut kecil-besar: B..YB). Colok ke Spinner.Elements untuk UI "
      + "converter.")
  public YailList GetSizeUnits() {
    ArrayList<String> l = new ArrayList<String>();
    for (int i = 0; i < Shared.SIZE_UNITS.length; i = i + 1) {
      l.add(Shared.SIZE_UNITS[i]);
    }
    return YailList.makeList(l);
  }

  @SimpleFunction(description = "Konversi ukuran antar satuan (basis 1024). URUTAN: nilai, dari, ke. Cth: ConvertFileSize(1, GB, MB) = 1024. "
      + "Hasil dibulatkan 2 desimal. Satuan tak dikenal = -1. Soket terima teks UI (Spinner.Selection).")
  public double ConvertFileSize(double value,
      @Options(SizeUnit.class) String fromUnit,
      @Options(SizeUnit.class) String toUnit) {
    int fi = Shared.sizeUnitIndex(fromUnit);
    int ti = Shared.sizeUnitIndex(toUnit);
    if (fi < 0 || ti < 0) {
      return -1;
    }
    return Shared.convertSizeValue(value, fi, ti);
  }

  @SimpleFunction(description = "Daftar satuan waktu yang diterima blok waktu (urut kecil-besar: Millisecond..Year). Colok ke Spinner.Elements "
      + "untuk UI converter.")
  public YailList GetTimeUnits() {
    ArrayList<String> l = new ArrayList<String>();
    for (int i = 0; i < Shared.TIME_UNITS.length; i = i + 1) {
      l.add(Shared.TIME_UNITS[i]);
    }
    return YailList.makeList(l);
  }

  @SimpleFunction(description = "Konversi waktu antar satuan (durasi TETAP, bukan kalender Gregorian: Month selalu = 30 hari, Year selalu = 365 "
      + "hari). URUTAN: nilai, dari, ke (SAMA dengan ConvertFileSize). Cth: ConvertTime(1000, Millisecond, Second) = 1. "
      + "Basis: 1000ms=1detik, 60detik=1menit, 60menit=1jam, 24jam=1hari, 30hari=1bulan, 365hari=1tahun. Terima alias "
      + "Indonesia (milidetik/detik/menit/jam/hari/bulan/tahun, ms/dtk/mnt/bln/thn) atau Inggris/singkat. Satuan tak "
      + "dikenal = -1. Langsung number, tanpa event.")
  public double ConvertTime(
      double value,
      @Options(TimeUnit.class) String fromUnit,
      @Options(TimeUnit.class) String toUnit) {
    int fi = Shared.timeUnitIndex(fromUnit);
    int ti = Shared.timeUnitIndex(toUnit);
    if (fi < 0 || ti < 0) {
      return -1;
    }
    return Shared.convertTimeValue(value, fi, ti);
  }

  @SimpleFunction(description = "Waktu sistem sekarang (millis epoch, 13 digit). Langsung number, tanpa event. Sama isi dengan NowMillis di "
      + "Tools_Task. Cth: Time_Now = GetSystemTime (= millis); selisih = GetSystemTime - awal lalu "
      + "ConvertTime(selisih, Millisecond, Second).")
  public long GetSystemTime() {
    return System.currentTimeMillis();
  }

  @SimpleFunction(description = "Tebak mime dari nama file/ekstensi. Tidak perlu file-nya ada.")
  public String GetMimeType(String fileName) {
    return Shared.mimeFor(fileName);
  }

  @SimpleFunction(description = "Versi paket Tools (sama untuk semua Tools_* dalam satu .aix: wajib SAMA semua per rilis; beda = bug kemasan).")
  public int GetToolsVersion() {
    return 33;
  }

  @SimpleFunction(description = "BACA: catatan update paket Tools (dibaca lewat blok, "
      + "karena panel info extension tidak bisa diubah manual).")
  public String GetWhatsNew() {
    return "v39 2026-12-04: GABUNGAN (isi v38 yang tertunda ikut mendarat — daftar rename unifikasi lihat entri v38 di bawah): "
        + "SOKET PINDAH (breaking, blok lama merah — pasang ulang + colok ulang): ConvertTime (dari,ke,nilai)->(nilai,dari,ke) SAMA dgn ConvertFileSize; "
        + "AnimateSlideIn (comp,direction,duration)->(comp,duration,direction); Download (url,fileName,folder,id)->(id,url,fileName,folder). "
        + "REVAMP ID (breaking): SuggestId DIHAPUS (pakai CreateUniqueId/CreateSuggestedUniqueId); CreateTagId->CreateUniqueTagId; "
        + "RegisterTagId(id,tag)->RegisterUniqueTagId(tag,id) (nama + urutan soket ganti); ToolsVersion->GetToolsVersion; "
        + "baru CreateSuggestedUniqueId (banding list, tanpa simpan) + CreateSuggestedUniqueTagId (banding isi tag + simpan). "
        + "GetBusyIds/GetSuggestedId batal mendarat (ditambah lalu dihapus revamp, tak pernah rilis). "
        + "Versi naik: AdBlock 15, Audio 28, Base 31, Core 24, Downloader 30, File 32, Image 30, Layout 25, PdfView 4, Sheet 29, Style 27, Task 29, Webview 15. "
        + "v38 2026-12-03: UNIFIKASI NAMA (breaking, blok lama merah — "
        + "pasang ulang yang di-rename): Webview V-besar (CreateWebViewId dkk) + "
        + "Clear*->SetClear* + hapus ZoomBy/AllowGeolocationAccess + ConsoleMessage "
        + "id-dulu + BlobFileDownloaded(success,path,message) + CookiesRemoved "
        + "success + OpWebView/WebViewShown/WebViewRemoved/ContentHeight->"
        + "GetContentHeight + baru ProceedSslErrorRequest/ShortcutCreated (+event); "
        + "File CopyOrMoveFile/BatchFiles + GetFileType + GetDuplicateFileCount; "
        + "Task SetClearTaskExtras/SetHideOngoingNotification + BatchStarted/"
        + "Finished; Downloader BatchStarted/Finished; Sheet CreateSimpleSheet/"
        + "SetCancelNotification; AdBlock SetClearManualRules (+cermin Webview); "
        + "Base GetBusyIds/GetSuggestedId/GetToolsVersion; Style ResetEffects; "
        + "PdfView GetZoomPercent/SetZoomPercent + ErrorOccurred/LastError/"
        + "OpPdfView; Image Slider/ScrollNext-Previous jadi ungu. Non-breaking: "
        + "deskripsi basi dibetulkan + klarifikasi. Versi naik: AdBlock 14, "
        + "Base 30, Downloader 29, File 31, Image 29, PdfView 3, Sheet 28, "
        + "Style 26, Task 28, Webview 14. "
        + "v37 2026-12-03: Image +CreateImageScroll (scroll bebas) + slider flick "
        + "VelocityTracker; AdBlock partisi per fungsi (Host 3/Rule 17/White 2/"
        + "Cosmetic 4; UBOAnnoyances dibuang dari dropdown+default; Semua = "
        + "per-tipe) + bawaan 27->26. Versi naik: Image 28, Webview 13, "
        + "AdBlock 13. "
        + "v36 2026-12-01: ID KEBAL (logika dasar: id = alamat blok; aktif "
        + "sejak registrasi, nonaktif HANYA via blok penghapus/Remove; "
        + "selesai/error/pause/stop/cancel/dismiss TIDAK lagi menonaktifkan). "
        + "Audio/Video/Task/Downloader/Sheet: id selesai/error tetap aktif, "
        + "putar/ulang id yang sama langsung bisa tanpa Remove dulu "
        + "(Video: blokir Play ulang hanya saat masih bunyi). "
        + "Versi naik: Audio 27, Downloader 28, Sheet 27, Task 27, Video 27. "
        + "v35 2026-11-30: ANTI-CACHE + BLOK UNGU (breaking: 33 blok hijau "
        + "jadi ungu, blok lama merah — pasang ulang). 33 blok perintah ber-id "
        + "hijau (@SimpleProperty) jadi ungu (@SimpleFunction): Audio/Video "
        + "Pause/Resume/Stop/Forward/Backward; Downloader Cancel/Pause/Resume; "
        + "Task Pause/Resume/ClearTaskExtras/HideOngoingNotification/CancelAlarm; "
        + "Sheet CancelNotification; Image ResetZoom; PdfView NextPage/PrevPage; "
        + "Webview GoBack/GoForward/Reload/Stop/DismissJsAlert/WebView/"
        + "ClearFormData/ClearInternalHistory/Pause/Resume; Base ForceReleaseId. "
        + "Get*/Is* (259 blok) tetap biru bisa dicolok. File lokal tidak lagi "
        + "disalin ke cache (baca/tulis langsung di path; copy/move terima "
        + "content://; Audio/Video putar content:// langsung; Pdf/PdfView buka "
        + "content:// langsung; Image URL satu salinan per URL; Base64ToPicture "
        + "dibatasi 20 terbaru). Versi naik: Audio 26, Base 29, Downloader 27, "
        + "File 30, Image 27, Pdf 2, PdfView 2, Sheet 26, Task 26, Video 26, "
        + "Webview 12. "
        + "v34 2026-11-28: Base 28 (ConvertTime/GetTimeUnits/GetSystemTime); "
        + "AdBlock 12; File 29 (GotFileSize 6-param); Webview 11 "
        + "(GetSslCertificate->RequestSslCertificate, nama Call* dihapus). "
        + "v33 2026-11-27: KOMPONEN BARU Tools_Pdf v1 + Tools_PdfView v1 "
        + "(16 komponen). Pdf: teks per halaman/semua + judul/penulis/ukuran "
        + "halaman + render PNG/JPG (parser murni-Java). PdfView ber-id: "
        + "CreatePdfView + swipe/navigasi + zoom + 4 event opsional. BREAKING "
        + "File (v27->v28): salin/pindah 5->2 (CopyOrMovedFile + "
        + "CopyOrMovedBatchFiles + dialog duplikat) + FileSize->GetFileSize/"
        + "RequestFileSize/GotFileSize + helper SizeUnit; Base (v26->v27): "
        + "GetSizeUnits + ConvertFileSize; Downloader (v25->v26): torrent "
        + "otomatis; Webview (v9->v10) + AdBlock (v10->v11): mesin statik. "
        + "Blok lama yang dihapus harus pasang ulang. "
        + "v23 2026-11-21: REDESAIN IZIN (breaking, blok lama merah): Base = hub "
        + "generik (RequestPermission(s) + IsPermissionGranted + "
        + "GetGranted/DeniedPermissions + 10 Pilihan izin + GotPermission); File = "
        + "SetStoragePermission; Sheet = SetNotificationPermission; Task = "
        + "SetExactAlarmPermission; Call lama + helper File dihapus; GotPermission "
        + "4-param (permanentlyDenied = user vs permanen); operasi File/Compress/"
        + "Downloader/Image/Style gate mandiri. "
        + "v22 2026-11-20: File +GetFileHash(path, algorithm) hash isi "
        + "(MD5/SHA-1/SHA-224/SHA-256/SHA-384/SHA-512) + Helper merah Type "
        + "(dropdown; soket terima merah/teks manual) + IsDuplicateFileOrDirectory "
        + "jadi cek nama PERSIS (counter _N/(N) hanya untuk hitungan Many) + "
        + "sapuan kata: Helper = blok merah. "
        + "v21 2026-11-20: BREAKING nilai ukuran: SEMUA soket dp->pixel "
        + "mentah (Style 9 blok + Sheet + slider; angka dp lama kali ~2-3). "
        + "Image: slider setara ListView (create +width/height/fit; SetSliderSize/"
        + "Fit/Spacing/Selected/Visible; Get Width/Height/Fit/Spacing/Visible/"
        + "Selected/Image/Failed/Preload; lazy SetSliderPreload OTOMATIS + ingat "
        + "posisi SetSliderRememberPosition; IsImageLoading; SliderCreated pakai "
        + "sliderId; batas Exif dicatat; cache URL 80MB). Downloader "
        + "+GetDownloadAttempts. Sheet +GetSheetHeight + beda daftar/Aktif. File "
        + "GetFileName rujuk GuessFileName. Fasad LastError gabungan 12 "
        + "pemilik. RENCANA: reserves kamera/mic/lokasi jadi blok nyata; 6 uji "
        + "HP (pemilik). "
        + "v20 2026-11-20: RILIS BREAKING (pengguna tunggal = pemilik; "
        + "proyek lama wajib pasang ulang blok yang di-rename). HAPUS: 72 "
        + "cermin per-tipe Tools_Base (diet 99->31 blok); IsAudioPlaying/"
        + "IsVideoPlaying; GetPendingTaskIds; Downloader.GetFileName (pakai "
        + "GuessFileName); SaveTagId->RegisterTagId; ReleaseId->"
        + "SetForceReleaseId; ClearTag/ClearVars/ClearTaskExtras->SetClearTag/"
        + "SetClearVars/SetClearTaskExtras; File GetPermission->"
        + "RequestPermission; CallSetAlarm/CallSetRepeatingAlarm->"
        + "ScheduleAlarm/ScheduleRepeatingAlarm (+ScheduleDailyAt); "
        + "Sheet SetShowToast/SetShowNotification->ShowToast/"
        + "SetNotification (+event ToastShown/NotificationShown); "
        + "RegisterSheet pecah: RegisterSheet(id,content)+SetSheetStyle (+"
        + "ShowSimpleSheet, CreateNotificationId); Layout GetLayout(id)+"
        + "GetLayoutAs(type,id), param layout->type di 9 blok (+IsLayoutGone, "
        + "LayoutRemoved, SetClearLayoutsIn); Style SetStroke urutan baru "
        + "(comp,color,widthDp,dashed,dashLen,dashGap) + Orientation*/"
        + "Direction* + background KHUSUS lokal/asset (BUKAN URL); "
        + "Compress ListZipContents->GetZipEntries + percent 0-100 + cancel "
        + "hapus ZIP sebagian; File success jadi #1 di 10 event + "
        + "IsCopyOrMoveBusy + CopyFile/MoveFile + AppendFile + GetLastModified/"
        + "IsFileReadable; Core Set* diam->lapor ErrorOccurred + "
        + "InvokeDynamic->InvokeDynamic + GetDynamicType/16 Type*/"
        + "IsDynamicVisible; Image slider TANPA batas jumlah + cache URL 50MB "
        + "MD5 (+SetClearImageCache) + IsSliderAutoPlay/GetSliderInterval/"
        + "GetImageCount; Task IsTaskPaused/GetTaskElapsed/GetTaskRemaining + "
        + "AlarmsRestored; Audio/Video IsAudioPaused/IsVideoPaused + "
        + "SetForward/Backward*By + volume/loop/speed per-id + 4 designer "
        + "props; Downloader IsDownloadPaused + Get* + RetryDownload. "
        + "ALIAS pindah (tetap jalan): tipe file 'vidio'->video. RENCANA v21: "
        + "paket migrasi event besar (CoreClicked dkk); reserves kamera/mic/"
        + "lokasi di File (dicadangkan 2026-11-20) jadi blok nyata. "
        + "v19: Image ShowImage +width/height/fit, slider +paths, +"
        + "SetImageSource; fasad satu pintu. "
        + "v18 2026-11-18: 3 blok duplikat 1-input "
        + "(IsDuplicateFileOrDirectory boolean, GetManyDuplicateFileOr-"
        + "Directory number, GetListDuplicateFileOrDirectory list; keluarga "
        + "counter _N/(N), 1 folder tanpa subfolder; + IsTagIdExists(tag); "
        + "+ SetLayoutVisible/IsLayoutExists/IsLayoutVisible (tipe+id wajib "
        + "cocok); + GetLayout/SetLayoutSize/BackgroundColor/Alignment/"
        + "GetLayoutWidth/Height; create layout +lebar/tinggi/visible/warna; "
        + "Core create Button/Label/TextBox/Image +lebar/tinggi + "
        + "SetDynamicSize/Visible/Text/TextColor/BackgroundColor + "
        + "GetDynamicWidth/Height; Image +SetImageSize/Visible/Fit + "
        + "GetImageWidth/Height +IsImageVisible (BREAKING: proyek lama yang "
        + "pakai create di atas wajib pasang ulang bloknya); + Tools_All_in_One "
        + "(fasad 460 blok 12 tools + ikon, event dicerminkan via bus)). "
        + "v17 2026-11-17: Download 4 pintu (http/data:/content:/file:); "
        + "GuessFileName + FileNameGuessed; versi anotasi 17 + catatan "
        + "update per komponen. v16: gate izin otomatis 16 operasi storage; "
        + "IsAllFilesAccessGranted/OpenAllFilesAccessSettings; "
        + "Is/CallEnsure*Permission + 10 blok Permission; "
        + "MANAGE_EXTERNAL_STORAGE. v15: aturan Is/Call/Set final. "
        + "v14: direktori Android + notifikasi download. v13: hapus scope, "
        + "root /storage/emulated/0.";
  }

  // ================= OP + ERROR =================

  @SimpleProperty(description = "Nama operasi Json (untuk if di ErrorOccurred).",
      category = PropertyCategory.BEHAVIOR)
  public String OpJson() {
    return "Json";
  }

  @SimpleProperty(description = "Nama operasi Id (untuk if di ErrorOccurred).",
      category = PropertyCategory.BEHAVIOR)
  public String OpId() {
    return "Id";
  }

  @SimpleProperty(description = "Nama operasi Permission (untuk if di ErrorOccurred).",
      category = PropertyCategory.BEHAVIOR)
  public String OpPermission() {
    return "Permission";
  }

  @SimpleFunction(description = "Fallback polling untuk event ErrorOccurred: pesan error terakhir operasi ini (colok OpId/OpJson, kosong bila "
      + "belum ada). Cth: JsonDecode gagal -> LastError(OpJson) berisi sebabnya.")
  public String LastError(String operation) {
    return Shared.lastError(operation);
  }

  @SimpleEvent(description = "SATU-SATUNYA error Tools_Base. component = nama operasi (bandingkan dengan blok OpId/OpJson/OpPermission; cth: "
      + "if component = OpJson berarti error JSON). id = id terkait (0 bila umum).")
  public void ErrorOccurred(String component, int id, String message) {
    Shared.fire(this, "ErrorOccurred",
        component, Integer.valueOf(id), message);
  }
}
