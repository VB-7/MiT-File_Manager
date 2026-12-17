package com.fv7.tools;

import android.app.Activity;
import android.content.Context;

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
import com.google.appinventor.components.runtime.EventDispatcher;
import com.google.appinventor.components.runtime.util.AsynchUtil;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PushbackInputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.FileHeader;
import net.lingala.zip4j.model.ZipParameters;
import net.lingala.zip4j.model.enums.AesKeyStrength;
import net.lingala.zip4j.model.enums.CompressionMethod;
import net.lingala.zip4j.model.enums.EncryptionMethod;

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZFile;
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;

@DesignerComponent(
    version = 1,
    description = "Tools_Compress V2: satu pintu arsip. Buat ZIP/TAR/TAR.GZ/GZ/7z, "
        + "ekstrak semua format itu plus RAR (buka saja, lewat paket runtime yang "
        + "diunduh aplikasi), intip daftar isi, dan deteksi jenis berkas dari "
        + "magic-bytes isinya (bukan dari nama). Password berlaku untuk ZIP, 7z, "
        + "dan RAR; format TAR/GZIP mengabaikannya. Pembuatan RAR tidak pernah "
        + "didukung (format proprietor). Satu proses arsip berjalan per saat. "
        + "Hasil kerja dilaporkan lewat event Started/ProgressChanged/Finished "
        + "per operasi; kegagalan juga lewat ErrorOccurred (satu-satunya error).",
    category = ComponentCategory.EXTENSION,
    nonVisible = true,
    androidMinSdk = 21,
    iconName = "aiwebres/tools_compress.jpg",
    helpUrl = "https://github.com/VB-7/MiT-File_Manager")
@SimpleObject(external = true)
@UsesPermissions({"android.permission.INTERNET",
    "android.permission.READ_EXTERNAL_STORAGE",
    "android.permission.WRITE_EXTERNAL_STORAGE",
    "android.permission.MANAGE_EXTERNAL_STORAGE"})
public class Tools_Compress extends AndroidNonvisibleComponent {

  private final Context context;
  private final Activity activity;
  private volatile boolean cancelFlag = false;

  private static final String SLOT_ARCHIVE = "archive";
  private static final String SLOT_PKG = "compresspkg";
  private static final String PKG_URL =
      "https://raw.githubusercontent.com/VB-7/MiT-File_Manager/main/codec/rar-runtime.zip";

  public Tools_Compress(ComponentContainer container) {
    super(container.$form());
    this.context = container.$context();
    this.activity = container.$context();
  }

  private static final class PlanEntry {
    File file;
    String entry;
    boolean dir;
  }

  private static final class Peeked {
    InputStream in;
    boolean tar;
  }

  // ================= helper umum =================

  private List<String> toStrList(Object o) {
    ArrayList<String> out = new ArrayList<String>();
    try {
      if (o == null) {
        return out;
      }
      if (o instanceof List) {
        List<?> l = (List<?>) o;
        for (int i = 0; i < l.size(); i = i + 1) {
          Object x = l.get(i);
          if (x != null) {
            out.add(x.toString());
          }
        }
      } else {
        out.add(o.toString());
      }
    } catch (Exception e) {
      // abaikan
    }
    return out;
  }

  private int pct(int idx, int total) {
    if (total <= 0) {
      return 100;
    }
    int p = (idx * 100) / total;
    return p > 100 ? 100 : p;
  }

  private String canonicalPath(File f) {
    try {
      return f.getCanonicalPath();
    } catch (Exception e) {
      return f.getAbsolutePath();
    }
  }

  private File resolveSource(String p, ArrayList<File> temps) {
    if (p == null || p.length() == 0) {
      return null;
    }
    File f = Shared.resolveRooted(p);
    if (f == null && Shared.isAssetPath(p)) {
      File t = Shared.assetToCache(context, p);
      if (t != null) {
        temps.add(t);
        f = t;
      }
    }
    return f;
  }

  private void deleteTemps(ArrayList<File> temps) {
    if (temps == null) {
      return;
    }
    for (int i = 0; i < temps.size(); i = i + 1) {
      try {
        File t = temps.get(i);
        if (t != null && t.exists()) {
          t.delete();
        }
      } catch (Exception e) {
        // abaikan
      }
    }
  }

  private void deleteRecursive(File f) {
    if (f == null) {
      return;
    }
    try {
      if (f.isDirectory()) {
        File[] kids = f.listFiles();
        if (kids != null) {
          for (int i = 0; i < kids.length; i = i + 1) {
            deleteRecursive(kids[i]);
          }
        }
      }
      f.delete();
    } catch (Exception e) {
      // abaikan
    }
  }

  private String kindOf(File f) {
    String kind = Shared.detectKind(f);
    if (kind.equals("unknown") && Shared.looksLikeTar(f)) {
      return "tar";
    }
    return kind;
  }

  private boolean isApk(File f) {
    java.util.zip.ZipFile zf = null;
    try {
      zf = new java.util.zip.ZipFile(f);
      Enumeration<? extends java.util.zip.ZipEntry> en = zf.entries();
      while (en.hasMoreElements()) {
        if ("AndroidManifest.xml".equals(en.nextElement().getName())) {
          return true;
        }
      }
    } catch (Exception e) {
      // abaikan: dianggap zip biasa
    } finally {
      if (zf != null) {
        try {
          zf.close();
        } catch (Exception e) {
          // abaikan
        }
      }
    }
    return false;
  }

  private boolean isPasswordError(Exception e) {
    if (e == null) {
      return false;
    }
    String cn = e.getClass().getName().toLowerCase();
    if (cn.contains("password")) {
      return true;
    }
    String m = e.getMessage();
    return m != null && m.toLowerCase().contains("password");
  }

  private String errMsg(Exception e, String fallback) {
    String m = e == null ? null : e.getMessage();
    return m == null || m.length() == 0 ? fallback : m;
  }

  private String gzBaseName(String name) {
    String n = name == null ? "" : name;
    String low = n.toLowerCase();
    if (low.endsWith(".gz")) {
      n = n.substring(0, n.length() - 3);
    } else if (low.endsWith(".tgz")) {
      n = n.substring(0, n.length() - 4);
    }
    return n.length() == 0 ? "hasil" : n;
  }

  private File resolveUnder(File root, String entry) {
    try {
      String rel = entry == null ? "" : entry.replace('\\', '/');
      while (rel.startsWith("/")) {
        rel = rel.substring(1);
      }
      if (rel.length() == 0) {
        return null;
      }
      File t = new File(root, rel);
      String rc = canonicalPath(root);
      String tc = canonicalPath(t);
      if (!tc.equals(rc) && !tc.startsWith(rc + File.separator)) {
        return null;
      }
      return t;
    } catch (Exception e) {
      return null;
    }
  }

  private boolean copyStream(InputStream in, OutputStream out) throws IOException {
    byte[] buf = new byte[32768];
    int r;
    while ((r = in.read(buf)) != -1) {
      if (cancelFlag) {
        return false;
      }
      out.write(buf, 0, r);
    }
    return true;
  }

  private boolean copyStream(InputStream in, SevenZOutputFile out) throws IOException {
    byte[] buf = new byte[32768];
    int r;
    while ((r = in.read(buf)) != -1) {
      if (cancelFlag) {
        return false;
      }
      out.write(buf, 0, r);
    }
    return true;
  }

  private boolean isTarHeader(byte[] h, int n) {
    if (n < 512) {
      return false;
    }
    if (h[257] == 'u' && h[258] == 's' && h[259] == 't' && h[260] == 'a'
        && h[261] == 'r') {
      return true;
    }
    long sum = 0;
    for (int i = 0; i < 512; i = i + 1) {
      if (i >= 148 && i < 156) {
        sum = sum + 32;
      } else {
        sum = sum + (h[i] & 0xFF);
      }
    }
    long stored = 0;
    boolean started = false;
    for (int i = 148; i < 156; i = i + 1) {
      int c = h[i] & 0xFF;
      if (c == 0 || c == ' ') {
        if (started) {
          break;
        }
        continue;
      }
      if (c < '0' || c > '7') {
        return false;
      }
      started = true;
      stored = stored * 8 + (c - '0');
    }
    return started && stored == sum;
  }

  private Peeked peekGz(File f) throws IOException {
    PushbackInputStream pb = new PushbackInputStream(
        new GZIPInputStream(new BufferedInputStream(new FileInputStream(f))), 512);
    byte[] h = new byte[512];
    int n = 0;
    while (n < 512) {
      int r = pb.read(h, n, 512 - n);
      if (r < 0) {
        break;
      }
      n = n + r;
    }
    Peeked pk = new Peeked();
    pk.tar = isTarHeader(h, n);
    pb.unread(h, 0, n);
    pk.in = pb;
    return pk;
  }

  private ZipFile openZip4j(File f, String pwd) throws IOException {
    if (pwd == null || pwd.length() == 0) {
      return new ZipFile(f);
    }
    return new ZipFile(f, pwd.toCharArray());
  }

  private SevenZFile openSevenZ(File f, String pwd) throws IOException {
    if (pwd == null || pwd.length() == 0) {
      return new SevenZFile(f);
    }
    try {
      return new SevenZFile(f, pwd.toCharArray());
    } catch (Exception e) {
      return new SevenZFile(f);
    }
  }

  private void listZip(File f, String pwd, ArrayList<String> out) throws IOException {
    ZipFile zf = null;
    try {
      zf = openZip4j(f, pwd);
      List<FileHeader> headers = zf.getFileHeaders();
      FileHeader firstEnc = null;
      for (int i = 0; i < headers.size(); i = i + 1) {
        FileHeader h = headers.get(i);
        if (h.isEncrypted() && firstEnc == null) {
          firstEnc = h;
        }
      }
      if (firstEnc != null) {
        if (pwd == null || pwd.length() == 0) {
          throw new IOException("arsip berpassword, password tidak diberikan");
        }
        InputStream in = null;
        try {
          in = zf.getInputStream(firstEnc);
          byte[] one = new byte[1];
          in.read(one);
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
      for (int i = 0; i < headers.size(); i = i + 1) {
        out.add(headers.get(i).getFileName());
      }
    } finally {
      if (zf != null) {
        try {
          zf.close();
        } catch (Exception e) {
          // abaikan
        }
      }
    }
  }

  private void listTarStream(InputStream raw, ArrayList<String> out) throws IOException {
    TarArchiveInputStream tis = new TarArchiveInputStream(
        new BufferedInputStream(raw));
    try {
      TarArchiveEntry en;
      while ((en = tis.getNextTarEntry()) != null) {
        out.add(en.getName());
      }
    } finally {
      try {
        tis.close();
      } catch (Exception e) {
        // abaikan
      }
    }
  }

  private void list7z(File f, String pwd, ArrayList<String> out) throws IOException {
    SevenZFile sf = openSevenZ(f, pwd);
    try {
      for (SevenZArchiveEntry en : sf.getEntries()) {
        out.add(en.getName());
      }
    } finally {
      try {
        sf.close();
      } catch (Exception e) {
        // abaikan
      }
    }
  }

  // ================= event di UI thread =================

  private void fireStartedC(final int total, final String dest) {
    try {
      form.runOnUiThread(new Runnable() {
        public void run() {
          CompressStarted(total, dest);
        }
      });
    } catch (Exception e) {
      // abaikan
    }
  }

  private void fireProgressC(final int idx, final int total,
      final String name, final int percent) {
    try {
      form.runOnUiThread(new Runnable() {
        public void run() {
          CompressProgressChanged(idx, total, name, percent);
        }
      });
    } catch (Exception e) {
      // abaikan
    }
  }

  private void fireFinishedC(final boolean ok, final String dest,
      final int done, final int fail, final String msg) {
    try {
      form.runOnUiThread(new Runnable() {
        public void run() {
          CompressFinished(ok, dest, done, fail, msg);
        }
      });
    } catch (Exception e) {
      // abaikan
    }
  }

  private void fireStartedE(final String arcName, final int total, final String dest) {
    try {
      form.runOnUiThread(new Runnable() {
        public void run() {
          ExtractStarted(arcName, total, dest);
        }
      });
    } catch (Exception e) {
      // abaikan
    }
  }

  private void fireProgressE(final int idx, final int total,
      final String name, final int percent) {
    try {
      form.runOnUiThread(new Runnable() {
        public void run() {
          ExtractProgressChanged(idx, total, name, percent);
        }
      });
    } catch (Exception e) {
      // abaikan
    }
  }

  private void fireFinishedE(final boolean ok, final String dest,
      final int done, final int fail, final String msg) {
    try {
      form.runOnUiThread(new Runnable() {
        public void run() {
          ExtractFinished(ok, dest, done, fail, msg);
        }
      });
    } catch (Exception e) {
      // abaikan
    }
  }

  // ================= BLOK: deteksi & intip isi =================

  @SimpleFunction(description = "GET: jenis berkas dari magic-bytes ISINYA "
      + "(bukan ekstensi nama): rar, 7z, gz, bz2, xz, tar, apk, pdf, png, jpg, "
      + "gif, mp3, mp4, zip, atau unknown. Instan tanpa membaca seluruh isi; "
      + "apk dideteksi dari adanya AndroidManifest.xml di dalam ZIP.")
  public String GetArchiveType(String path) {
    ArrayList<File> temps = new ArrayList<File>();
    try {
      File f = resolveSource(path, temps);
      if (f == null || !f.exists() || f.isDirectory()) {
        Shared.err(this, "Compress", 0, "file tidak ada");
        return "unknown";
      }
      String kind = Shared.detectKind(f);
      if (kind.equals("zip")) {
        return isApk(f) ? "apk" : "zip";
      }
      if (kind.equals("unknown") && Shared.looksLikeTar(f)) {
        return "tar";
      }
      return kind;
    } catch (Exception e) {
      Shared.err(this, "Compress", 0, errMsg(e, "deteksi gagal"));
      return "unknown";
    } finally {
      deleteTemps(temps);
    }
  }

  @SimpleFunction(description = "GET: daftar nama entri arsip pada Source "
      + "(zip/tar/tar.gz/gz/7z; rar hanya bila paket runtime siap). "
      + "Password kosong = tanpa password. Password salah atau kosong pada "
      + "arsip berpassword = list kosong + ErrorOccurred. Bukan arsip yang "
      + "dapat dibuka = list kosong + ErrorOccurred.")
  public List<String> GetArchiveEntries(String source, String password) {
    ArrayList<String> out = new ArrayList<String>();
    ArrayList<File> temps = new ArrayList<File>();
    String pwd = password == null ? "" : password;
    try {
      File f = resolveSource(source, temps);
      if (f == null || !f.exists() || f.isDirectory()) {
        Shared.err(this, "Extract", 0, "file tidak ada");
        return out;
      }
      String kind = kindOf(f);
      if (kind.equals("zip")) {
        listZip(f, pwd, out);
      } else if (kind.equals("tar")) {
        listTarStream(new FileInputStream(f), out);
      } else if (kind.equals("gz")) {
        Peeked pk = peekGz(f);
        if (pk.tar) {
          listTarStream(pk.in, out);
        } else {
          try {
            pk.in.close();
          } catch (Exception e) {
            // abaikan
          }
          out.add(gzBaseName(f.getName()));
        }
      } else if (kind.equals("7z")) {
        list7z(f, pwd, out);
      } else if (kind.equals("rar")) {
        if (!IsCompressPackageReady()) {
          Shared.err(this, "Extract", 0, rarNotReadyMsg());
        } else {
          List<String> r = rarList(f, pwd);
          if (r == null) {
            Shared.err(this, "Extract", 0,
                "paket RAR tidak dapat membaca daftar isi arsip ini");
          } else {
            out.addAll(r);
          }
        }
      } else {
        Shared.err(this, "Extract", 0,
            "bukan arsip yang dapat dibuka (" + kind + ")");
      }
    } catch (Exception e) {
      String m = isPasswordError(e)
          ? "password salah atau tidak diberikan" : errMsg(e, "arsip tidak dapat dibaca");
      Shared.err(this, "Extract", 0, m);
      out.clear();
    } finally {
      deleteTemps(temps);
    }
    return out;
  }

  // ================= BLOK: buat arsip =================

  @SimpleFunction(description = "CALL: membuat arsip dari daftar Paths "
      + "(berkas/folder; folder direkam rekursif dengan path relatifnya). "
      + "Format mengikuti ekstensi DestPath: .zip, .tar, .tgz/.tar.gz, .gz "
      + "(hanya satu berkas), .7z; .rar selalu ditolak. DestPath yang sudah "
      + "ada ditimpa. Password terisi hanya dipakai ZIP/7z. Validasi awal "
      + "sebelum menulis apa pun: jalur hilang, nama entri ganda, dan "
      + "DestPath di dalam sumber menggagalkan seluruh pembuatan. Folder "
      + "induk DestPath dibuat otomatis. Hasil lewat CompressStarted/"
      + "CompressProgressChanged/CompressFinished.")
  public void CreateArchive(final Object paths, final String destPath,
      final String password) {
    final String destStr = destPath == null ? "" : destPath;
    if (!Shared.claimSlot(SLOT_ARCHIVE)) {
      Shared.err(this, "Compress", 0, "masih ada proses arsip berjalan");
      CompressFinished(false, destStr, 0, 0, "masih ada proses arsip berjalan");
      return;
    }
    final List<String> list = toStrList(paths);
    if (list.isEmpty()) {
      Shared.releaseSlot(SLOT_ARCHIVE);
      Shared.err(this, "Compress", 0, "list kosong");
      CompressFinished(false, destStr, 0, 0, "list kosong");
      return;
    }
    final File dst = Shared.resolveRooted(destPath);
    if (dst == null) {
      Shared.releaseSlot(SLOT_ARCHIVE);
      Shared.err(this, "Compress", 0, "tujuan arsip tidak valid (Asset?)");
      CompressFinished(false, destStr, 0, 0, "tujuan arsip tidak valid");
      return;
    }
    final String pwd = password == null ? "" : password;
    cancelFlag = false;
    AsynchUtil.runAsynchronously(new Runnable() {
      public void run() {
        ArrayList<File> temps = new ArrayList<File>();
        try {
          if (!Shared.ensurePermission(form, activity, Shared.PERM_WRITE_STORAGE)) {
            String permMsg = "izin belum granted (Android 11+: aktifkan 'Akses semua file')";
            Shared.err(Tools_Compress.this, "Compress", 0, permMsg);
            fireFinishedC(false, dst.getAbsolutePath(), 0, 0, permMsg);
            return;
          }
          runCreate(list, dst, pwd, temps);
        } finally {
          deleteTemps(temps);
          Shared.releaseSlot(SLOT_ARCHIVE);
        }
      }
    });
  }

  private void failCreate(File dst, String msg) {
    Shared.err(this, "Compress", 0, msg);
    fireFinishedC(false, dst.getAbsolutePath(), 0, 0, msg);
  }

  private String addEntryToPlan(ArrayList<PlanEntry> plan,
      HashMap<String, String> owner, File file, String entry,
      boolean dir) {
    if (owner.containsKey(entry)) {
      return "nama entri ganda di arsip: " + entry;
    }
    owner.put(entry, canonicalPath(file));
    PlanEntry pe = new PlanEntry();
    pe.file = file;
    pe.entry = entry;
    pe.dir = dir;
    plan.add(pe);
    return null;
  }

  private String addFolderToPlan(File folder, String rel,
      ArrayList<PlanEntry> plan, HashMap<String, String> owner) {
    String m = addEntryToPlan(plan, owner, folder, rel, true);
    if (m != null) {
      return m;
    }
    File[] kids = folder.listFiles();
    if (kids == null) {
      return null;
    }
    Arrays.sort(kids);
    for (int i = 0; i < kids.length; i = i + 1) {
      File kid = kids[i];
      String childRel = rel + "/" + kid.getName();
      if (kid.isDirectory()) {
        m = addFolderToPlan(kid, childRel, plan, owner);
      } else {
        m = addEntryToPlan(plan, owner, kid, childRel, false);
      }
      if (m != null) {
        return m;
      }
    }
    return null;
  }

  private ZipParameters makeZipParams(String pwd) {
    ZipParameters zp = new ZipParameters();
    zp.setCompressionMethod(CompressionMethod.DEFLATE);
    if (pwd != null && pwd.length() > 0) {
      zp.setEncryptFiles(true);
      zp.setEncryptionMethod(EncryptionMethod.AES);
      zp.setAesKeyStrength(AesKeyStrength.KEY_STRENGTH_256);
    }
    return zp;
  }

  private void deleteQuiet(File f) {
    try {
      if (f != null && f.exists()) {
        f.delete();
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  private void runCreate(List<String> list, File dst, String pwd,
      ArrayList<File> temps) {
    String dstAbs = dst.getAbsolutePath();
    String low = dst.getName().toLowerCase();
    String fmt;
    if (low.endsWith(".tar.gz") || low.endsWith(".tgz")) {
      fmt = "tgz";
    } else if (low.endsWith(".zip")) {
      fmt = "zip";
    } else if (low.endsWith(".tar")) {
      fmt = "tar";
    } else if (low.endsWith(".gz")) {
      fmt = "gz";
    } else if (low.endsWith(".7z")) {
      fmt = "7z";
    } else if (low.endsWith(".rar")) {
      failCreate(dst, "pembuatan RAR tidak didukung (format proprietor); "
          + "RAR hanya dapat dibuka");
      return;
    } else {
      failCreate(dst, "ekstensi tujuan tidak didukung: " + dst.getName()
          + " (pakai .zip/.tar/.tgz/.tar.gz/.gz/.7z)");
      return;
    }
    // Rencana + validasi awal (sebelum menulis apa pun).
    ArrayList<PlanEntry> plan = new ArrayList<PlanEntry>();
    HashMap<String, String> owner = new HashMap<String, String>();
    LinkedHashSet<String> seenCanon = new LinkedHashSet<String>();
    String dstCanon = canonicalPath(dst);
    String failMsg = null;
    for (int li = 0; li < list.size() && failMsg == null; li = li + 1) {
      String pathStr = list.get(li);
      File src = resolveSource(pathStr, temps);
      if (src == null || !src.exists()) {
        failMsg = "jalur tidak ada: " + pathStr;
        break;
      }
      String canon = canonicalPath(src);
      if (!seenCanon.add(canon)) {
        continue;
      }
      if (dstCanon.equals(canon)) {
        failMsg = "tujuan arsip sama dengan salah satu sumber: " + pathStr;
        break;
      }
      if (src.isDirectory()) {
        if (dstCanon.startsWith(canon + File.separator)) {
          failMsg = "tujuan arsip berada di dalam folder sumber: " + pathStr;
          break;
        }
        failMsg = addFolderToPlan(src, src.getName(), plan, owner);
      } else {
        failMsg = addEntryToPlan(plan, owner, src, src.getName(), false);
      }
    }
    if (failMsg != null) {
      failCreate(dst, failMsg);
      return;
    }
    int fileCount = 0;
    boolean hasDir = false;
    for (int i = 0; i < plan.size(); i = i + 1) {
      if (plan.get(i).dir) {
        hasDir = true;
      } else {
        fileCount = fileCount + 1;
      }
    }
    if (fmt.equals("gz")) {
      if (hasDir) {
        failCreate(dst, "format .gz hanya menerima satu berkas (folder ditolak)");
        return;
      }
      if (fileCount != 1) {
        failCreate(dst, "format .gz hanya menerima satu berkas");
        return;
      }
    }
    if (plan.isEmpty()) {
      failCreate(dst, "tidak ada yang dapat diarsipkan");
      return;
    }
    File parent = dst.getParentFile();
    if (parent != null) {
      parent.mkdirs();
    }
    int done = 0;
    int fail = 0;
    boolean cancelled = false;
    boolean catastrophic = false;
    String catMsg = "gagal membuat arsip";
    fireStartedC(fileCount, dstAbs);
    if (fmt.equals("zip")) {
      ZipFile zf = null;
      try {
        if (dst.exists()) {
          dst.delete();
        }
        zf = pwd.length() == 0 ? new ZipFile(dst)
            : new ZipFile(dst, pwd.toCharArray());
        int fIdx = 0;
        for (int i = 0; i < plan.size(); i = i + 1) {
          if (cancelFlag) {
            cancelled = true;
            break;
          }
          PlanEntry pe = plan.get(i);
          try {
            ZipParameters zp = makeZipParams(pwd);
            zp.setFileNameInZip(pe.dir ? pe.entry + "/" : pe.entry);
            if (pe.dir) {
              ByteArrayInputStream empty = new ByteArrayInputStream(new byte[0]);
              try {
                zf.addStream(empty, zp);
              } finally {
                try {
                  empty.close();
                } catch (Exception e) {
                  // abaikan
                }
              }
            } else {
              fIdx = fIdx + 1;
              fireProgressC(fIdx, fileCount, pe.entry, pct(fIdx, fileCount));
              if (cancelFlag) {
                cancelled = true;
                break;
              }
              zf.addFile(pe.file, zp);
              done = done + 1;
            }
          } catch (Exception e) {
            fail = fail + 1;
            Shared.err(this, "Compress", 0,
                "gagal menambah entri " + pe.entry + ": " + errMsg(e, "gagal"));
          }
        }
      } catch (Exception e) {
        catastrophic = true;
        catMsg = errMsg(e, "gagal membuat ZIP");
      } finally {
        if (zf != null) {
          try {
            zf.close();
          } catch (Exception e) {
            if (!cancelled && !catastrophic) {
              catastrophic = true;
              catMsg = errMsg(e, "gagal menutup ZIP");
            }
          }
        }
      }
    } else if (fmt.equals("tar") || fmt.equals("tgz")) {
      TarArchiveOutputStream tos = null;
      try {
        OutputStream out = new BufferedOutputStream(new FileOutputStream(dst));
        if (fmt.equals("tgz")) {
          out = new GZIPOutputStream(out);
        }
        tos = new TarArchiveOutputStream(out);
        tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
        int fIdx = 0;
        for (int i = 0; i < plan.size(); i = i + 1) {
          if (cancelFlag) {
            cancelled = true;
            break;
          }
          PlanEntry pe = plan.get(i);
          boolean entryDone = false;
          try {
            String en = pe.dir ? pe.entry + "/" : pe.entry;
            TarArchiveEntry te = new TarArchiveEntry(pe.file, en);
            tos.putArchiveEntry(te);
            if (pe.dir) {
              tos.closeArchiveEntry();
              entryDone = true;
            } else {
              fIdx = fIdx + 1;
              fireProgressC(fIdx, fileCount, pe.entry, pct(fIdx, fileCount));
              if (cancelFlag) {
                cancelled = true;
              } else {
                FileInputStream fis = new FileInputStream(pe.file);
                boolean okc;
                try {
                  okc = copyStream(fis, tos);
                } finally {
                  try {
                    fis.close();
                  } catch (Exception e) {
                    // abaikan
                  }
                }
                tos.closeArchiveEntry();
                entryDone = true;
                if (okc) {
                  done = done + 1;
                } else {
                  cancelled = true;
                }
              }
            }
          } catch (Exception e) {
            fail = fail + 1;
            Shared.err(this, "Compress", 0,
                "gagal menambah entri " + pe.entry + ": " + errMsg(e, "gagal"));
            try {
              tos.closeArchiveEntry();
            } catch (Exception e2) {
              // abaikan
            }
          }
          if (cancelled) {
            break;
          }
        }
      } catch (Exception e) {
        catastrophic = true;
        catMsg = errMsg(e, "gagal membuat arsip tar");
      } finally {
        if (tos != null) {
          try {
            tos.close();
          } catch (Exception e) {
            if (!cancelled && !catastrophic) {
              catastrophic = true;
              catMsg = errMsg(e, "gagal menutup arsip tar");
            }
          }
        }
      }
    } else if (fmt.equals("gz")) {
      PlanEntry pe = null;
      for (int i = 0; i < plan.size(); i = i + 1) {
        if (!plan.get(i).dir) {
          pe = plan.get(i);
        }
      }
      GZIPOutputStream gz = null;
      try {
        fireProgressC(1, 1, pe.entry, 100);
        gz = new GZIPOutputStream(new BufferedOutputStream(
            new FileOutputStream(dst)));
        FileInputStream fis = new FileInputStream(pe.file);
        boolean okc;
        try {
          okc = copyStream(fis, gz);
        } finally {
          try {
            fis.close();
          } catch (Exception e) {
            // abaikan
          }
        }
        if (okc) {
          done = 1;
        } else {
          cancelled = true;
        }
      } catch (Exception e) {
        catastrophic = true;
        catMsg = errMsg(e, "gagal membuat gz");
      } finally {
        if (gz != null) {
          try {
            gz.close();
          } catch (Exception e) {
            if (!cancelled && !catastrophic) {
              catastrophic = true;
              catMsg = errMsg(e, "gagal menutup gz");
            }
          }
        }
      }
    } else {
      SevenZOutputFile o7 = null;
      try {
        o7 = pwd.length() == 0 ? new SevenZOutputFile(dst)
            : new SevenZOutputFile(dst, pwd.toCharArray());
        int fIdx = 0;
        for (int i = 0; i < plan.size(); i = i + 1) {
          if (cancelFlag) {
            cancelled = true;
            break;
          }
          PlanEntry pe = plan.get(i);
          try {
            SevenZArchiveEntry en = new SevenZArchiveEntry();
            en.setName(pe.dir ? pe.entry + "/" : pe.entry);
            en.setDirectory(pe.dir);
            if (!pe.dir) {
              en.setSize(pe.file.length());
            }
            en.setLastModifiedDate(new Date(pe.file.lastModified()));
            o7.putArchiveEntry(en);
            if (pe.dir) {
              o7.closeArchiveEntry();
            } else {
              fIdx = fIdx + 1;
              fireProgressC(fIdx, fileCount, pe.entry, pct(fIdx, fileCount));
              if (cancelFlag) {
                cancelled = true;
                try {
                  o7.closeArchiveEntry();
                } catch (Exception e) {
                  // abaikan
                }
                break;
              }
              FileInputStream fis = new FileInputStream(pe.file);
              boolean okc;
              try {
                okc = copyStream(fis, o7);
              } finally {
                try {
                  fis.close();
                } catch (Exception e) {
                  // abaikan
                }
              }
              o7.closeArchiveEntry();
              if (okc) {
                done = done + 1;
              } else {
                cancelled = true;
                break;
              }
            }
          } catch (Exception e) {
            fail = fail + 1;
            Shared.err(this, "Compress", 0,
                "gagal menambah entri " + pe.entry + ": " + errMsg(e, "gagal"));
            try {
              o7.closeArchiveEntry();
            } catch (Exception e2) {
              // abaikan
            }
          }
        }
        if (!cancelled) {
          try {
            o7.finish();
          } catch (Exception e) {
            catastrophic = true;
            catMsg = errMsg(e, "gagal menyelesaikan 7z");
          }
        }
      } catch (Exception e) {
        catastrophic = true;
        catMsg = errMsg(e, "gagal membuat 7z");
      } finally {
        if (o7 != null) {
          try {
            o7.close();
          } catch (Exception e) {
            if (!cancelled && !catastrophic) {
              catastrophic = true;
              catMsg = errMsg(e, "gagal menutup 7z");
            }
          }
        }
      }
    }
    if (cancelled) {
      deleteQuiet(dst);
      fireFinishedC(false, dstAbs, done, fail, "Dibatalkan");
      return;
    }
    if (catastrophic) {
      Shared.err(this, "Compress", 0, catMsg);
      deleteQuiet(dst);
      fireFinishedC(false, dstAbs, done, fail, catMsg);
      return;
    }
    boolean success = fail == 0;
    String msg = success ? "OK"
        : "selesai dengan kegagalan: " + done + " ok, " + fail + " gagal";
    if (fail > 0) {
      Shared.err(this, "Compress", 0,
          "gagal membuat arsip: " + fail + " entri gagal diproses");
    }
    fireFinishedC(success, dstAbs, done, fail, msg);
  }

  // ================= BLOK: ekstrak arsip =================

  @SimpleFunction(description = "CALL: mengekstrak arsip Source ke DestFolder "
      + "(jenis dibaca dari magic-bytes isi, bukan nama). DestFolder dibuat "
      + "bila belum ada; bila sudah ada digabung dan nama yang sama ditimpa. "
      + "Didukung: zip (password), tar, tar.gz/tgz, gz (satu berkas), 7z "
      + "(password), rar (hanya bila paket runtime siap). Entri berpath "
      + "keluar DestFolder tidak ditulis keluar. Hasil lewat ExtractStarted/"
      + "ExtractProgressChanged/ExtractFinished.")
  public void ExtractArchive(final String source, final String destFolder,
      final String password) {
    final String destStr = destFolder == null ? "" : destFolder;
    if (!Shared.claimSlot(SLOT_ARCHIVE)) {
      Shared.err(this, "Extract", 0, "masih ada proses arsip berjalan");
      ExtractFinished(false, destStr, 0, 0, "masih ada proses arsip berjalan");
      return;
    }
    final ArrayList<File> temps = new ArrayList<File>();
    final File src = resolveSource(source, temps);
    if (src == null || !src.exists() || src.isDirectory()) {
      deleteTemps(temps);
      Shared.releaseSlot(SLOT_ARCHIVE);
      Shared.err(this, "Extract", 0, "berkas arsip tidak ada");
      ExtractFinished(false, destStr, 0, 0, "berkas arsip tidak ada");
      return;
    }
    if (destFolder == null || Shared.clean(destFolder).length() == 0) {
      deleteTemps(temps);
      Shared.releaseSlot(SLOT_ARCHIVE);
      Shared.err(this, "Extract", 0, "folder tujuan kosong");
      ExtractFinished(false, destStr, 0, 0, "folder tujuan kosong");
      return;
    }
    final File dir = Shared.resolveRooted(destFolder);
    if (dir == null) {
      deleteTemps(temps);
      Shared.releaseSlot(SLOT_ARCHIVE);
      Shared.err(this, "Extract", 0, "folder tujuan tidak valid (Asset?)");
      ExtractFinished(false, destStr, 0, 0, "folder tujuan tidak valid");
      return;
    }
    if (!dir.exists()) {
      dir.mkdirs();
    }
    final String pwd = password == null ? "" : password;
    cancelFlag = false;
    AsynchUtil.runAsynchronously(new Runnable() {
      public void run() {
        try {
          if (!Shared.ensurePermission(form, activity, Shared.PERM_WRITE_STORAGE)) {
            String permMsg = "izin belum granted (Android 11+: aktifkan 'Akses semua file')";
            Shared.err(Tools_Compress.this, "Extract", 0, permMsg);
            fireFinishedE(false, dir.getAbsolutePath(), 0, 0, permMsg);
            return;
          }
          runExtract(src, dir, pwd);
        } finally {
          deleteTemps(temps);
          Shared.releaseSlot(SLOT_ARCHIVE);
        }
      }
    });
  }

  private void runExtract(File src, File dir, String pwd) {
    String dirAbs = dir.getAbsolutePath();
    String kind = kindOf(src);
    try {
      if (kind.equals("zip")) {
        extractZip(src, dir, pwd);
      } else if (kind.equals("tar")) {
        extractTarFile(src, dir, false);
      } else if (kind.equals("gz")) {
        Peeked pk = peekGz(src);
        if (pk.tar) {
          try {
            pk.in.close();
          } catch (Exception e) {
            // abaikan
          }
          extractTarFile(src, dir, true);
        } else {
          extractGzSingle(pk.in, src, dir);
        }
      } else if (kind.equals("7z")) {
        extract7z(src, dir, pwd);
      } else if (kind.equals("rar")) {
        if (!IsCompressPackageReady()) {
          String m = rarNotReadyMsg();
          Shared.err(this, "Extract", 0, m);
          fireFinishedE(false, dirAbs, 0, 0, m);
          return;
        }
        extractRar(src, dir, pwd);
      } else {
        String m = "format tidak didukung untuk ekstrak: " + kind;
        Shared.err(this, "Extract", 0, m);
        fireFinishedE(false, dirAbs, 0, 0, m);
      }
    } catch (Exception e) {
      String m = isPasswordError(e)
          ? "password salah atau tidak diberikan" : errMsg(e, "ekstrak gagal");
      Shared.err(this, "Extract", 0, m);
      fireFinishedE(false, dirAbs, 0, 0, m);
    }
  }

  private void extractZip(File src, File dir, String pwd) {
    String dirAbs = dir.getAbsolutePath();
    int done = 0;
    int fail = 0;
    boolean cancelled = false;
    boolean pwdAbort = false;
    String pwdMsg = "password salah atau tidak diberikan";
    ZipFile zf = null;
    try {
      zf = openZip4j(src, pwd);
      List<FileHeader> headers = zf.getFileHeaders();
      int total = headers.size();
      fireStartedE(src.getName(), total, dirAbs);
      String srcCanon = canonicalPath(src);
      for (int i = 0; i < headers.size(); i = i + 1) {
        if (cancelFlag) {
          cancelled = true;
          break;
        }
        FileHeader h = headers.get(i);
        String raw = h.getFileName();
        String name = raw.replace('\\', '/');
        int idx = i + 1;
        File target = resolveUnder(dir, name);
        if (target == null) {
          fail = fail + 1;
          fireProgressE(idx, total, raw, pct(idx, total));
          continue;
        }
        boolean isDir = h.isDirectory() || name.endsWith("/");
        if (isDir) {
          try {
            target.mkdirs();
            done = done + 1;
          } catch (Exception e) {
            fail = fail + 1;
          }
          fireProgressE(idx, total, raw, pct(idx, total));
          continue;
        }
        if (canonicalPath(target).equals(srcCanon)) {
          fail = fail + 1;
          fireProgressE(idx, total, raw, pct(idx, total));
          continue;
        }
        File parent = target.getParentFile();
        if (parent != null) {
          parent.mkdirs();
        }
        InputStream in = null;
        OutputStream out = null;
        boolean entryOk = false;
        try {
          in = zf.getInputStream(h);
          out = new BufferedOutputStream(new FileOutputStream(target));
          entryOk = copyStream(in, out);
          if (!entryOk) {
            cancelled = true;
          }
        } catch (Exception e) {
          if (isPasswordError(e)) {
            pwdAbort = true;
          } else {
            fail = fail + 1;
            Shared.err(this, "Extract", 0,
                "gagal ekstrak entri " + raw + ": " + errMsg(e, "gagal"));
          }
        } finally {
          if (out != null) {
            try {
              out.close();
            } catch (Exception e) {
              // abaikan
            }
          }
          if (in != null) {
            try {
              in.close();
            } catch (Exception e) {
              // abaikan
            }
          }
        }
        if (pwdAbort) {
          deleteQuiet(target);
          break;
        }
        if (cancelled) {
          break;
        }
        if (entryOk) {
          done = done + 1;
        }
        fireProgressE(idx, total, raw, pct(idx, total));
      }
    } catch (Exception e) {
      if (isPasswordError(e)) {
        pwdAbort = true;
      } else {
        Shared.err(this, "Extract", 0, errMsg(e, "ekstrak ZIP gagal"));
        fireFinishedE(false, dirAbs, done, fail, errMsg(e, "ekstrak ZIP gagal"));
        return;
      }
    } finally {
      if (zf != null) {
        try {
          zf.close();
        } catch (Exception e) {
          // abaikan
        }
      }
    }
    if (cancelled) {
      fireFinishedE(false, dirAbs, done, fail, "Dibatalkan");
      return;
    }
    if (pwdAbort) {
      Shared.err(this, "Extract", 0, pwdMsg);
      fireFinishedE(false, dirAbs, done, fail, pwdMsg);
      return;
    }
    boolean success = fail == 0;
    String msg = success ? "OK"
        : "selesai dengan kegagalan: " + done + " ok, " + fail + " gagal";
    fireFinishedE(success, dirAbs, done, fail, msg);
  }

  private InputStream openTarStream(File src, boolean gz) throws IOException {
    InputStream in = new BufferedInputStream(new FileInputStream(src));
    if (gz) {
      in = new GZIPInputStream(in);
    }
    return in;
  }

  private void extractTarFile(File src, File dir, boolean gz) {
    String dirAbs = dir.getAbsolutePath();
    ArrayList<String> names = new ArrayList<String>();
    try {
      TarArchiveInputStream tis = new TarArchiveInputStream(openTarStream(src, gz));
      try {
        TarArchiveEntry en;
        while ((en = tis.getNextTarEntry()) != null) {
          names.add(en.getName());
        }
      } finally {
        try {
          tis.close();
        } catch (Exception e) {
          // abaikan
        }
      }
    } catch (Exception e) {
      String m = errMsg(e, "arsip tar tidak dapat dibaca");
      Shared.err(this, "Extract", 0, m);
      fireFinishedE(false, dirAbs, 0, 0, m);
      return;
    }
    int total = names.size();
    fireStartedE(src.getName(), total, dirAbs);
    int done = 0;
    int fail = 0;
    boolean cancelled = false;
    TarArchiveInputStream tis = null;
    try {
      tis = new TarArchiveInputStream(openTarStream(src, gz));
      String srcCanon = canonicalPath(src);
      TarArchiveEntry en;
      int idx = 0;
      while ((en = tis.getNextTarEntry()) != null) {
        idx = idx + 1;
        if (cancelFlag) {
          cancelled = true;
          break;
        }
        String raw = en.getName();
        String name = raw.replace('\\', '/');
        File target = resolveUnder(dir, name);
        if (target == null) {
          fail = fail + 1;
          fireProgressE(idx, total, raw, pct(idx, total));
          continue;
        }
        boolean isDir = en.isDirectory() || name.endsWith("/");
        if (isDir) {
          try {
            target.mkdirs();
            done = done + 1;
          } catch (Exception e) {
            fail = fail + 1;
          }
          fireProgressE(idx, total, raw, pct(idx, total));
          continue;
        }
        if (canonicalPath(target).equals(srcCanon)) {
          fail = fail + 1;
          fireProgressE(idx, total, raw, pct(idx, total));
          continue;
        }
        File parent = target.getParentFile();
        if (parent != null) {
          parent.mkdirs();
        }
        OutputStream out = null;
        boolean entryOk = false;
        try {
          out = new BufferedOutputStream(new FileOutputStream(target));
          entryOk = copyStream(tis, out);
          if (!entryOk) {
            cancelled = true;
          }
        } catch (Exception e) {
          fail = fail + 1;
          Shared.err(this, "Extract", 0,
              "gagal ekstrak entri " + raw + ": " + errMsg(e, "gagal"));
        } finally {
          if (out != null) {
            try {
              out.close();
            } catch (Exception e) {
              // abaikan
            }
          }
        }
        if (cancelled) {
          break;
        }
        if (entryOk) {
          done = done + 1;
        }
        fireProgressE(idx, total, raw, pct(idx, total));
      }
    } catch (Exception e) {
      Shared.err(this, "Extract", 0, errMsg(e, "ekstrak tar gagal"));
      fireFinishedE(false, dirAbs, done, fail, errMsg(e, "ekstrak tar gagal"));
      return;
    } finally {
      if (tis != null) {
        try {
          tis.close();
        } catch (Exception e) {
          // abaikan
        }
      }
    }
    if (cancelled) {
      fireFinishedE(false, dirAbs, done, fail, "Dibatalkan");
      return;
    }
    boolean success = fail == 0;
    String msg = success ? "OK"
        : "selesai dengan kegagalan: " + done + " ok, " + fail + " gagal";
    fireFinishedE(success, dirAbs, done, fail, msg);
  }

  private void extractGzSingle(InputStream in, File src, File dir) {
    String dirAbs = dir.getAbsolutePath();
    String targetName = gzBaseName(src.getName());
    fireStartedE(src.getName(), 1, dirAbs);
    File target = resolveUnder(dir, targetName);
    if (target == null) {
      Shared.err(this, "Extract", 0, "nama hasil ekstrak tidak valid");
      fireFinishedE(false, dirAbs, 0, 0, "nama hasil ekstrak tidak valid");
      try {
        in.close();
      } catch (Exception e) {
        // abaikan
      }
      return;
    }
    if (canonicalPath(target).equals(canonicalPath(src))) {
      Shared.err(this, "Extract", 0, "hasil ekstrak sama dengan berkas sumber");
      fireFinishedE(false, dirAbs, 0, 0, "hasil ekstrak sama dengan berkas sumber");
      try {
        in.close();
      } catch (Exception e) {
        // abaikan
      }
      return;
    }
    fireProgressE(1, 1, targetName, 100);
    OutputStream out = null;
    boolean ok = false;
    boolean cancelled = false;
    try {
      File parent = target.getParentFile();
      if (parent != null) {
        parent.mkdirs();
      }
      out = new BufferedOutputStream(new FileOutputStream(target));
      ok = copyStream(in, out);
      if (!ok) {
        cancelled = true;
      }
    } catch (Exception e) {
      String m = errMsg(e, "ekstrak gz gagal");
      Shared.err(this, "Extract", 0, m);
      fireFinishedE(false, dirAbs, 0, 1, m);
      return;
    } finally {
      if (out != null) {
        try {
          out.close();
        } catch (Exception e) {
          // abaikan
        }
      }
      try {
        in.close();
      } catch (Exception e) {
        // abaikan
      }
    }
    if (cancelled) {
      fireFinishedE(false, dirAbs, 0, 0, "Dibatalkan");
      return;
    }
    fireFinishedE(true, dirAbs, 1, 0, "OK");
  }

  private void extract7z(File src, File dir, String pwd) {
    String dirAbs = dir.getAbsolutePath();
    int done = 0;
    int fail = 0;
    boolean cancelled = false;
    boolean pwdAbort = false;
    String pwdMsg = "password salah atau tidak diberikan";
    SevenZFile sf = null;
    try {
      sf = openSevenZ(src, pwd);
      ArrayList<SevenZArchiveEntry> entries = new ArrayList<SevenZArchiveEntry>();
      for (SevenZArchiveEntry en : sf.getEntries()) {
        entries.add(en);
      }
      int total = entries.size();
      fireStartedE(src.getName(), total, dirAbs);
      String srcCanon = canonicalPath(src);
      for (int i = 0; i < entries.size(); i = i + 1) {
        if (cancelFlag) {
          cancelled = true;
          break;
        }
        SevenZArchiveEntry en = entries.get(i);
        String raw = en.getName();
        String name = raw.replace('\\', '/');
        int idx = i + 1;
        File target = resolveUnder(dir, name);
        if (target == null) {
          fail = fail + 1;
          fireProgressE(idx, total, raw, pct(idx, total));
          continue;
        }
        boolean isDir = en.isDirectory() || name.endsWith("/");
        if (isDir) {
          try {
            target.mkdirs();
            done = done + 1;
          } catch (Exception e) {
            fail = fail + 1;
          }
          fireProgressE(idx, total, raw, pct(idx, total));
          continue;
        }
        if (canonicalPath(target).equals(srcCanon)) {
          fail = fail + 1;
          fireProgressE(idx, total, raw, pct(idx, total));
          continue;
        }
        File parent = target.getParentFile();
        if (parent != null) {
          parent.mkdirs();
        }
        InputStream in = null;
        OutputStream out = null;
        boolean entryOk = false;
        try {
          in = sf.getInputStream(en);
          out = new BufferedOutputStream(new FileOutputStream(target));
          entryOk = copyStream(in, out);
          if (!entryOk) {
            cancelled = true;
          }
        } catch (Exception e) {
          if (isPasswordError(e)) {
            pwdAbort = true;
          } else {
            fail = fail + 1;
            Shared.err(this, "Extract", 0,
                "gagal ekstrak entri " + raw + ": " + errMsg(e, "gagal"));
          }
        } finally {
          if (out != null) {
            try {
              out.close();
            } catch (Exception e) {
              // abaikan
            }
          }
          if (in != null) {
            try {
              in.close();
            } catch (Exception e) {
              // abaikan
            }
          }
        }
        if (pwdAbort) {
          deleteQuiet(target);
          break;
        }
        if (cancelled) {
          break;
        }
        if (entryOk) {
          done = done + 1;
        }
        fireProgressE(idx, total, raw, pct(idx, total));
      }
    } catch (Exception e) {
      if (isPasswordError(e)) {
        pwdAbort = true;
      } else {
        Shared.err(this, "Extract", 0, errMsg(e, "ekstrak 7z gagal"));
        fireFinishedE(false, dirAbs, done, fail, errMsg(e, "ekstrak 7z gagal"));
        return;
      }
    } finally {
      if (sf != null) {
        try {
          sf.close();
        } catch (Exception e) {
          // abaikan
        }
      }
    }
    if (cancelled) {
      fireFinishedE(false, dirAbs, done, fail, "Dibatalkan");
      return;
    }
    if (pwdAbort) {
      Shared.err(this, "Extract", 0, pwdMsg);
      fireFinishedE(false, dirAbs, done, fail, pwdMsg);
      return;
    }
    boolean success = fail == 0;
    String msg = success ? "OK"
        : "selesai dengan kegagalan: " + done + " ok, " + fail + " gagal";
    fireFinishedE(success, dirAbs, done, fail, msg);
  }

  // ================= BLOK: batal & sibuk =================

  @SimpleFunction(description = "SET: membatalkan proses arsip yang sedang "
      + "berjalan (buat atau ekstrak). Arsip hasil pembuatan sebagian "
      + "dihapus; berkas hasil ekstrak yang sudah jadi tetap ada. Umpan "
      + "balik lewat Finished Success=false.")
  public void SetCancelArchive() {
    if (Shared.slotBusy(SLOT_ARCHIVE)) {
      cancelFlag = true;
    }
  }

  @SimpleFunction(description = "IS: True bila pembuatan atau ekstrak arsip "
      + "sedang berjalan.")
  public boolean IsArchiveBusy() {
    return Shared.slotBusy(SLOT_ARCHIVE);
  }

  // ================= BLOK: paket runtime RAR =================

  private File pkgDir() {
    return new File(new File(context.getFilesDir(), "codec"), "compress-pkg");
  }

  private File rarDexFile() {
    return new File(pkgDir(), "classes.dex");
  }

  private String rarNotReadyMsg() {
    return "paket runtime RAR belum siap - unduh dulu via DownloadCompressPackage";
  }

  @SimpleFunction(description = "IS: True bila paket runtime pembuka RAR "
      + "sudah terunduh, terverifikasi, dan siap dimuat.")
  public boolean IsCompressPackageReady() {
    try {
      File d = rarDexFile();
      return d.exists() && d.length() > 0;
    } catch (Exception e) {
      return false;
    }
  }

  private void firePkgFinished(final boolean ok, final String msg) {
    try {
      form.runOnUiThread(new Runnable() {
        public void run() {
          CompressPackageFinished(ok, msg);
        }
      });
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "CALL: mengunduh paket runtime pembuka RAR "
      + "dari sumber resmi, memverifikasi isinya (classes.dex ada dan tidak "
      + "kosong), dan menyimpannya di penyimpanan privat internal aplikasi. "
      + "Hasil lewat CompressPackageStarted/CompressPackageFinished.")
  public void DownloadCompressPackage() {
    if (!Shared.claimSlot(SLOT_PKG)) {
      Shared.err(this, "Package", 0, "masih ada unduhan paket berjalan");
      CompressPackageFinished(false, "masih ada unduhan paket berjalan");
      return;
    }
    CompressPackageStarted();
    AsynchUtil.runAsynchronously(new Runnable() {
      public void run() {
        String failMsg = null;
        try {
          File dir = pkgDir();
          if (!dir.exists()) {
            dir.mkdirs();
          }
          File zipTmp = new File(dir, "rar-runtime.zip.part");
          HttpURLConnection conn = null;
          try {
            conn = (HttpURLConnection) new URL(PKG_URL).openConnection();
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(60000);
            conn.setInstanceFollowRedirects(true);
            int code = conn.getResponseCode();
            if (code != 200) {
              failMsg = "HTTP " + code + " saat mengunduh paket RAR";
            } else {
              InputStream in = conn.getInputStream();
              OutputStream out = new BufferedOutputStream(
                  new FileOutputStream(zipTmp));
              try {
                byte[] buf = new byte[32768];
                int r;
                while ((r = in.read(buf)) != -1) {
                  out.write(buf, 0, r);
                }
              } finally {
                try {
                  in.close();
                } catch (Exception e) {
                  // abaikan
                }
                try {
                  out.close();
                } catch (Exception e) {
                  // abaikan
                }
              }
              java.util.zip.ZipFile zf = null;
              try {
                zf = new java.util.zip.ZipFile(zipTmp);
                java.util.zip.ZipEntry de = zf.getEntry("classes.dex");
                if (de == null) {
                  failMsg = "paket RAR tidak berisi classes.dex";
                } else {
                  InputStream din = zf.getInputStream(de);
                  File dexTmp = new File(dir, "classes.dex.tmp");
                  OutputStream dout = new BufferedOutputStream(
                      new FileOutputStream(dexTmp));
                  try {
                    byte[] buf = new byte[32768];
                    int r;
                    while ((r = din.read(buf)) != -1) {
                      dout.write(buf, 0, r);
                    }
                  } finally {
                    try {
                      din.close();
                    } catch (Exception e) {
                      // abaikan
                    }
                    try {
                      dout.close();
                    } catch (Exception e) {
                      // abaikan
                    }
                  }
                  if (dexTmp.length() == 0) {
                    failMsg = "classes.dex di dalam paket kosong";
                    dexTmp.delete();
                  } else {
                    File dex = rarDexFile();
                    if (dex.exists()) {
                      dex.delete();
                    }
                    if (!dexTmp.renameTo(dex)) {
                      FileInputStream fin = new FileInputStream(dexTmp);
                      OutputStream fo = new BufferedOutputStream(
                          new FileOutputStream(dex));
                      try {
                        byte[] buf = new byte[32768];
                        int r;
                        while ((r = fin.read(buf)) != -1) {
                          fo.write(buf, 0, r);
                        }
                      } finally {
                        try {
                          fin.close();
                        } catch (Exception e) {
                          // abaikan
                        }
                        try {
                          fo.close();
                        } catch (Exception e) {
                          // abaikan
                        }
                      }
                      dexTmp.delete();
                    }
                  }
                }
              } finally {
                if (zf != null) {
                  try {
                    zf.close();
                  } catch (Exception e) {
                    // abaikan
                  }
                }
              }
            }
          } finally {
            if (conn != null) {
              try {
                conn.disconnect();
              } catch (Exception e) {
                // abaikan
              }
            }
            if (zipTmp.exists()) {
              zipTmp.delete();
            }
          }
        } catch (Exception e) {
          failMsg = errMsg(e, "unduh paket RAR gagal");
        } finally {
          Shared.releaseSlot(SLOT_PKG);
        }
        if (failMsg == null) {
          firePkgFinished(true, "OK");
        } else {
          Shared.err(Tools_Compress.this, "Package", 0, failMsg);
          firePkgFinished(false, failMsg);
        }
      }
    });
  }

  @SimpleFunction(description = "SET: menghapus paket runtime pembuka RAR "
      + "yang sudah terunduh. Membuka RAR setelahnya gagal sampai paket "
      + "diunduh ulang.")
  public void SetClearCompressPackage() {
    if (Shared.slotBusy(SLOT_PKG)) {
      Shared.err(this, "Package", 0, "unduhan paket sedang berjalan");
      return;
    }
    deleteRecursive(pkgDir());
    try {
      pkgDir().mkdirs();
    } catch (Exception e) {
      // abaikan
    }
  }

  // ================= RAR via paket runtime (refleksi) =================
  // Kontrak paket (Fase B): rar-runtime.zip berisi classes.dex (junrar).
  // Pemanggilan reflektif mencoba beberapa bentuk tanda tangan extract
  // yang dikenal junrar; kegagalan semua bentuk = error lantang.

  private ClassLoader rarLoader() {
    try {
      File dex = rarDexFile();
      if (!dex.exists() || dex.length() == 0) {
        return null;
      }
      File opt = new File(pkgDir(), "dexopt");
      if (!opt.exists()) {
        opt.mkdirs();
      }
      return new dalvik.system.DexClassLoader(
          dex.getAbsolutePath(), opt.getAbsolutePath(), null,
          Tools_Compress.class.getClassLoader());
    } catch (Exception e) {
      return null;
    }
  }

  private String invokeString(Object obj, String method) {
    try {
      Object r = obj.getClass().getMethod(method).invoke(obj);
      return r == null ? "" : String.valueOf(r);
    } catch (Exception e) {
      return "";
    }
  }

  private List<String> rarList(File f, String pwd) {
    try {
      ClassLoader loader = rarLoader();
      if (loader == null) {
        return null;
      }
      Class<?> archiveCls = Class.forName(
          "com.github.junrar.Archive", true, loader);
      Object arch = null;
      try {
        arch = archiveCls.getConstructor(File.class).newInstance(f);
      } catch (Exception e1) {
        arch = archiveCls.getConstructor(File.class, String.class)
            .newInstance(f, pwd);
      }
      java.lang.reflect.Method m = null;
      try {
        m = archiveCls.getMethod("getFileHeaders");
      } catch (Exception e) {
        m = null;
      }
      if (m == null) {
        return null;
      }
      Object headers = m.invoke(arch);
      ArrayList<String> out = new ArrayList<String>();
      if (headers instanceof List) {
        for (Object h : (List<?>) headers) {
          out.add(invokeString(h, "getFileName"));
        }
      }
      return out;
    } catch (Exception e) {
      return null;
    }
  }

  private Object rarArg(Class<?> type, File f, File dir, String pwd,
      int pos) {
    if (pos == 0) {
      if (type == File.class) {
        return f;
      }
      return f.getAbsolutePath();
    }
    if (pos == 1) {
      if (type == File.class) {
        return dir;
      }
      return dir.getAbsolutePath();
    }
    if (type == char[].class) {
      return pwd.toCharArray();
    }
    return pwd;
  }

  private boolean rarExtractReflective(File f, File dir, String pwd) {
    try {
      ClassLoader loader = rarLoader();
      if (loader == null) {
        return false;
      }
      Class<?> junrar = Class.forName("com.github.junrar.Junrar",
          true, loader);
      java.lang.reflect.Method[] methods = junrar.getDeclaredMethods();
      for (int mi = 0; mi < methods.length; mi = mi + 1) {
        java.lang.reflect.Method m = methods[mi];
        if (!m.getName().equals("extract")) {
          continue;
        }
        Class<?>[] pts = m.getParameterTypes();
        if (pts.length < 2 || pts.length > 3) {
          continue;
        }
        Object[] args = new Object[pts.length];
        for (int pi = 0; pi < pts.length; pi = pi + 1) {
          args[pi] = rarArg(pts[pi], f, dir, pwd, pi);
        }
        try {
          Object target = null;
          if (!java.lang.reflect.Modifier.isStatic(m.getModifiers())) {
            target = junrar.newInstance();
          }
          m.setAccessible(true);
          m.invoke(target, args);
          return true;
        } catch (Exception e) {
          // coba bentuk berikutnya
        }
      }
      return false;
    } catch (Exception e) {
      return false;
    }
  }

  private int countFilesRecursive(File f) {
    int c = 0;
    try {
      if (f == null || !f.exists()) {
        return 0;
      }
      if (f.isFile()) {
        return 1;
      }
      File[] ks = f.listFiles();
      if (ks != null) {
        for (int i = 0; i < ks.length; i = i + 1) {
          c = c + countFilesRecursive(ks[i]);
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    return c;
  }

  private void extractRar(File src, File dir, String pwd) {
    String dirAbs = dir.getAbsolutePath();
    fireStartedE(src.getName(), 0, dirAbs);
    int pre = countFilesRecursive(dir);
    boolean ok = rarExtractReflective(src, dir, pwd);
    int post = countFilesRecursive(dir);
    int done = post > pre ? post - pre : 0;
    if (ok) {
      fireFinishedE(true, dirAbs, done, 0, "OK");
    } else {
      String m = "paket RAR gagal mengekstrak arsip ini";
      Shared.err(this, "Extract", 0, m);
      fireFinishedE(false, dirAbs, done, 0, m);
    }
  }

  // ================= EVENTS =================

  @SimpleEvent(description = "Pembuatan arsip dimulai: total berkas + path "
      + "arsip tujuan.")
  public void CompressStarted(int total, String destPath) {
    Shared.fire(this, "CompressStarted",
        Integer.valueOf(total), destPath);
  }

  @SimpleEvent(description = "Progres pembuatan arsip berubah: indeks/total "
      + "+ nama berkas yang sedang diproses + persen (0-100).")
  public void CompressProgressChanged(int index, int total,
      String fileName, int percent) {
    Shared.fire(this, "CompressProgressChanged",
        Integer.valueOf(index), Integer.valueOf(total), fileName,
        Integer.valueOf(percent));
  }

  @SimpleEvent(description = "Pembuatan arsip selesai: success + path arsip "
      + "+ hitungan ok/gagal + message. Success=false = gagal atau "
      + "dibatalkan.")
  public void CompressFinished(boolean success, String destPath,
      int doneCount, int failCount, String message) {
    Shared.fire(this, "CompressFinished", Boolean.valueOf(success),
        destPath, Integer.valueOf(doneCount), Integer.valueOf(failCount),
        message);
  }

  @SimpleEvent(description = "Ekstrak dimulai: nama arsip sumber + total "
      + "entri + folder tujuan.")
  public void ExtractStarted(String archiveName, int total,
      String destFolder) {
    Shared.fire(this, "ExtractStarted", archiveName,
        Integer.valueOf(total), destFolder);
  }

  @SimpleEvent(description = "Progres ekstrak berubah: indeks/total + nama "
      + "entri + persen (0-100).")
  public void ExtractProgressChanged(int index, int total,
      String entryName, int percent) {
    Shared.fire(this, "ExtractProgressChanged",
        Integer.valueOf(index), Integer.valueOf(total), entryName,
        Integer.valueOf(percent));
  }

  @SimpleEvent(description = "Ekstrak selesai: success + folder tujuan + "
      + "hitungan ok/gagal + message. Success=false = gagal atau dibatalkan.")
  public void ExtractFinished(boolean success, String destFolder,
      int doneCount, int failCount, String message) {
    Shared.fire(this, "ExtractFinished", Boolean.valueOf(success),
        destFolder, Integer.valueOf(doneCount), Integer.valueOf(failCount),
        message);
  }

  @SimpleEvent(description = "Pengunduhan paket runtime pembuka RAR dimulai.")
  public void CompressPackageStarted() {
    Shared.fire(this, "CompressPackageStarted");
  }

  @SimpleEvent(description = "Pengunduhan paket runtime selesai: success + "
      + "message (sukses berarti paket siap dimuat saat dibutuhkan).")
  public void CompressPackageFinished(boolean success, String message) {
    Shared.fire(this, "CompressPackageFinished",
        Boolean.valueOf(success), message);
  }

  @SimpleEvent(description = "SATU-SATUNYA error Tools_Compress. component "
      + "= OpCompress/OpExtract/OpPackage untuk if. UniqueId selalu 0 "
      + "(proses arsip berjalan global, tidak ber-ID).")
  public void ErrorOccurred(String component, int id, String message) {
    Shared.fire(this, "ErrorOccurred",
        component, Integer.valueOf(id), message);
  }

  @SimpleFunction(description = "GET: pesan error terakhir operasi ini "
      + "(polling; colok OpCompress/OpExtract/OpPackage, kosong bila belum "
      + "ada). Pasangan event: ErrorOccurred.")
  public String LastError(String operation) {
    return Shared.lastError(operation);
  }

  // ================= OP =================

  @SimpleProperty(description = "Nama operasi pembuatan arsip (untuk if di "
      + "ErrorOccurred: cth if component = OpCompress berarti error buat).",
      category = PropertyCategory.BEHAVIOR)
  public String OpCompress() {
    return "Compress";
  }

  @SimpleProperty(description = "Nama operasi ekstrak (untuk if di "
      + "ErrorOccurred: cth if component = OpExtract berarti error ekstrak "
      + "atau baca isi).",
      category = PropertyCategory.BEHAVIOR)
  public String OpExtract() {
    return "Extract";
  }

  @SimpleProperty(description = "Nama operasi paket runtime RAR (untuk if "
      + "di ErrorOccurred).",
      category = PropertyCategory.BEHAVIOR)
  public String OpPackage() {
    return "Package";
  }
}
