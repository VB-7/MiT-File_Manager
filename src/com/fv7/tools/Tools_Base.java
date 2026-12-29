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
import com.fv7.tools.helpers.TimeFormat;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

@DesignerComponent(
    version = 3,
    description = "Tools_Base V2 (lembaran baru, semua tool mulai versi 1): fondasi "
        + "semua Tools - id acak murni (CreateUniqueId/CreateSuggestedUniqueId), "
        + "util Tag untuk id komponen luar (RegisterUniqueTagId, GetUniqueTagId, "
        + "GetSuggestedUniqueTagId, daftar/cek/hapus tag), util dasar (JSON "
        + "JsonEncode/JsonDecode; URI GetUriEncoded/GetUriDecoded; waktu "
        + "GetFormattedTime/GetSystemTime/ConvertTime; ukuran ConvertBytes/ConvertFileSize; "
        + "GetMimeType), hub izin generik (RequestPermission(s), IsPermissionGranted, "
        + "GetGrantedPermissions, GetDeniedPermissions, event GotPermission), "
        + "GetToolsVersion/GetWhatsNew, OpJson/OpId/OpPermission, LastError, ErrorOccurred. "
        + "Konvensi: Is = boolean ber-plug, Get/Create = ber-plug, Set = statement.",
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


  // ================= ID TAG (util komponen LUAR) =================

  @SimpleFunction(description = "BUAT: id unik ACAK 1000..999999999 di tag ini, langsung disimpan. "
      + "Input: tag (nama kelompok). Hasil: number id. Sekali jalan tanpa banding (tabrakan "
      + "antar-acak praktis mustahil; manual 1..999 aman). Untuk kepastian beda dari isi tag, "
      + "pakai CreateSuggestedUniqueTagId. Beda dengan RegisterUniqueTagId yang mencatat id dari luar.")
  public int GetUniqueTagId(String tag) {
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
  public int GetSuggestedUniqueTagId(String tag) {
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


  // ================= JSON =================

  @SimpleFunction(description = "Encode nilai built-in MIT (boolean, angka, teks, list, dictionary) jadi teks JSON. Padanan Web.JsonObjectEncode di MIT App Inventor. Gagal = \"\" + ErrorOccurred (cek LastError(\"Json\")).")
  public String JsonEncode(Object value) {
    try {
      return JsonUtil.encodeJsonObject(value);
    } catch (Exception e) {
      String m = e.getMessage();
      Shared.err(this, "Json", 0, m == null ? "encode gagal" : m);
      return "";
    }
  }

  @SimpleFunction(description = "Decode teks JSON jadi nilai MIT: objek JSON menjadi dictionary (padanan Web.JsonTextDecodeWithDictionaries, bukan list-of-pairs Web.JsonTextDecode). Gagal = \"\" + error (cek LastError(\"Json\"); pola guard: if hasil = "
      + "\"\" berarti gagal).")
  public Object JsonDecode(String json) {
    try {
      return JsonUtil.getObjectFromJson(json == null ? "" : json, true);
    } catch (Exception e) {
      String m = e.getMessage();
      Shared.err(this, "Json", 0, m == null ? "decode gagal" : m);
      return "";
    }
  }

  // ================= URI =================

  @SimpleFunction(description = "Encode teks untuk URL (spasi jadi %20).")
  public String GetUriEncoded(String text) {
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
  public String GetUriDecoded(String text) {
    try {
      return URLDecoder.decode(text == null ? "" : text, "UTF-8");
    } catch (Exception e) {
      return text == null ? "" : text;
    }
  }

  // ================= FORMAT =================

  @SimpleFunction(description = "Ubah milidetik (Number/teks angka) jadi teks waktu sesuai Format. "
      + "Soket Format sudah terisi helper merah TimeFormat yang nempel di soket ini: "
      + "Jam:Menit:Detik (h:mm:ss), Menit:Detik (total menit:ss), Jam:Menit (h:mm), "
      + "Jam, Menit, Detik (angka total); teks yang sama tetap diterima bila diketik "
      + "langsung. Format tak dikenal memakai Menit:Detik.")
  public String GetFormattedTime(Object millis,
      @Options(TimeFormat.class) String format) {
    long ms = 0;
    try {
      if (millis instanceof Number) {
        ms = ((Number) millis).longValue();
      } else if (millis != null) {
        ms = (long) Double.parseDouble(String.valueOf(millis).trim());
      }
    } catch (Exception e) {
      ms = 0;
    }
    if (ms < 0) {
      ms = 0;
    }
    long totalSec = ms / 1000;
    long sec = totalSec % 60;
    long totalMin = totalSec / 60;
    long min = totalMin % 60;
    long hr = totalMin / 60;
    String f = format == null ? "" : format.trim();
    if (f.equals("Jam:Menit:Detik")) {
      return hr + ":" + pad2(min) + ":" + pad2(sec);
    } else if (f.equals("Jam:Menit")) {
      return hr + ":" + pad2(min);
    } else if (f.equals("Jam")) {
      return String.valueOf(hr);
    } else if (f.equals("Menit")) {
      return String.valueOf(totalMin);
    } else if (f.equals("Detik")) {
      return String.valueOf(totalSec);
    }
    return totalMin + ":" + pad2(sec);
  }

  private static String pad2(long v) {
    return v < 10 ? "0" + v : String.valueOf(v);
  }

  @SimpleFunction(description = "Ubah byte menjadi Number sesuai Unit (basis 1024: B/KB/MB/GB; "
      + "satuan teks lain yang dikenal ikut diterima). Contoh: ConvertBytes(1048576, MB) = 1. "
      + "Unit tak dikenal = -1.")
  public double ConvertBytes(double bytes,
      @Options(SizeUnit.class) String unit) {
    int idx = Shared.sizeUnitIndex(unit);
    if (idx < 0) {
      return -1;
    }
    double div = 1;
    for (int i = 0; i < idx; i = i + 1) {
      div = div * 1024.0;
    }
    return bytes / div;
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
    return 4;
  }

  @SimpleFunction(description = "BACA: catatan update paket Tools (dibaca lewat blok, "
      + "karena panel info extension tidak bisa diubah manual).")
  public String GetWhatsNew() {
    return "V43 (paket V2 ke-4, 2026-12-29): BREAKING - Tools_Base GetJsonText->JsonEncode, "
        + "GetJsonValue->JsonDecode (blok lama merah, pasang ulang). Sistem JsonDecode "
        + "kini menghasilkan dictionary MIT untuk objek JSON (JsonUtil.getObjectFromJson(json,true) "
        + "= Web.JsonTextDecodeWithDictionaries; sebelumnya list-of-pairs), JsonEncode memakai "
        + "JsonUtil.encodeJsonObject (= Web.JsonObjectEncode). Tools_File BARU: "
        + "GetContentUriFromPath(path) mengubah path lokal menjadi content URI untuk "
        + "UploadFile Tools_Webview dan sejenisnya. "
        + "V42 (paket V2 ke-3, 2026-12-18): BREAKING - semua pilihan tetap kini helper merah "
        + "@Options yang sudah nempel di soket induknya di SEMUA tools; 63 blok helper "
        + "properti lama dihapus (Tools_Style Orientation*/Shape*/Visibility*/"
        + "Typeface*/SlideInFrom*; Tools_Sheet Gravity*/SlideFrom*Animation/"
        + "NoAnimation/NotificationImportance*/NotificationStyle*; Tools_Chart "
        + "ChartLine/ChartBar/ChartPie; Tools_File TypeImage..TypeUnknown; "
        + "Tools_Webview OrientationAuto/OrientationPortrait/OrientationLandscape/"
        + "TypeHost/TypeRule/TypeCosmetic/TypeWhitelist/TypeAuto). Proyek yang "
        + "memakainya: isi ulang soket induk dari dropdown @Options (token sama) "
        + "atau ketik teks token yang sama seperti dulu. Dim pada SetSheetStyle "
        + "kini desimal 0.0-1.0 langkah 0.1 (dulu persen bulat 0-100; contoh lama "
        + "60 sekarang ditulis 0.6). Setter properti BlockAds diganti blok ungu "
        + "SetAdBlockMode (true = mode AdBlock aktif); properti baca BlockAds tetap. "
        + "V41 (paket V2 ke-2): Tools_Audio dan Tools_Video kini BENAR-BENAR "
        + "memasang pack codec (verifikasi SHA-1, ekstrak .so + classes.dex, "
        + "muat library urut dependency, engine FFmpegKit/LibVLC) - format "
        + "eksotik audio ditranscode ke WAV, video eksotik diputar LibVLC. "
        + "Nama/urutan blok lama TIDAK berubah; Is*PackReady kini berarti "
        + "pack terpasang dan termuat. "
        + "V2 2026-12-17 (lembaran baru, semua tool mulai versi 1): "
        + "RENAME (breaking, blok lama merah - pasang ulang): JsonEncode->GetJsonText; "
        + "JsonDecode->GetJsonValue; UriEncode->GetUriEncoded; UriDecode->GetUriDecoded; "
        + "CreateUniqueTagId->GetUniqueTagId; CreateSuggestedUniqueTagId->GetSuggestedUniqueTagId. "
        + "BARU: GetFormattedTime(millis, format) menggantikan FormatTime - pilihan "
        + "Jam:Menit:Detik/Menit:Detik/Jam:Menit/Jam/Menit/Detik, millis boleh Number atau teks angka. "
        + "BERUBAH: ConvertBytes kini Number (bytes, unit), dulu teks. "
        + "DIHAPUS dari Base: ForceReleaseId, ClearTag, helper Permission* (pakai teks izin/platform). "
        + "ErrorOccurred + OpJson/OpId/OpPermission + LastError dipertahankan. "
        + "PAKET V2 (breaking): Tools_Core di-RENAME menjadi Tools_Dynamic; "
        + "Tools_PdfView DIGABUNG ke Tools_Pdf (komponen PdfView hilang); "
        + "Tools_AdBlock bukan lagi komponen palet (mesinnya dipakai Tools_Webview); blok manual Webview kini satu pintu AddManualAdBlock (Type Host/Rule/Cosmetic/Whitelist/Auto) menggantikan AddManualRule/AddManualRules/AddAdBlockHosts. "
        + "BARU: Tools_Dynamic, Tools_Chart, Tools_Data, Tools_List, Tools_Net. "
        + "Proyek V1: pasang ulang blok yang berganti nama/komponen.";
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
