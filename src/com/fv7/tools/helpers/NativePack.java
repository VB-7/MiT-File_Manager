package com.fv7.tools.helpers;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import dalvik.system.DexClassLoader;

/**
 * Pemasang paket native (audio/video) dari folder codec/ repositori.
 * Kontrak paket: zip berisi berkas .so (dulu di jni/<abi>/, kini rata di
 * root zip oleh workflow) + classes.dex (kelas Java engine) di root.
 * Urutan: verifikasi SHA-1 (bila expectedSha1 tidak kosong) -> ekstrak ke
 * files/codec/<tag>/<abi>/ -> System.load urut dependency dengan retry ->
 * DexClassLoader untuk classes.dex -> marker installed.ok. Kegagalan apa
 * pun dilaporkan lewat Result.error (tidak meledak diam-diam).
 */
public final class NativePack {

  public static final class Result {
    public boolean ok = false;
    public String error = "";
    public File dir = null;
    public ClassLoader loader = null;
  }

  private NativePack() {
  }

  public static File packDir(Context ctx, String tag, String abi) {
    return new File(new File(new File(ctx.getFilesDir(), "codec"),
        tag), abi);
  }

  public static boolean installedOnDisk(Context ctx, String tag, String abi) {
    try {
      File d = packDir(ctx, tag, abi);
      File marker = new File(d, "installed.ok");
      File dex = new File(d, "classes.dex");
      if (!marker.exists() || !dex.exists() || dex.length() == 0) {
        return false;
      }
      String[] ks = d.list();
      if (ks == null) {
        return false;
      }
      int so = 0;
      for (int i = 0; i < ks.length; i = i + 1) {
        if (ks[i].endsWith(".so")) {
          so = so + 1;
        }
      }
      return so > 0;
    } catch (Exception e) {
      return false;
    }
  }

  public static String sha1Hex(File f) throws Exception {
    MessageDigest md = MessageDigest.getInstance("SHA-1");
    InputStream in = new FileInputStream(f);
    try {
      byte[] buf = new byte[65536];
      int n;
      while ((n = in.read(buf)) > 0) {
        md.update(buf, 0, n);
      }
    } finally {
      try {
        in.close();
      } catch (Exception e) {
        // abaikan
      }
    }
    byte[] digest = md.digest();
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < digest.length; i = i + 1) {
      int b = digest[i] & 0xff;
      if (b < 16) {
        sb.append('0');
      }
      sb.append(Integer.toHexString(b));
    }
    return sb.toString();
  }

  public static synchronized Result install(Context ctx, String tag,
      String abi, File zip, String expectedSha1, String[] loadFirst,
      String[] loadLast) {
    Result r = new Result();
    try {
      if (zip == null || !zip.exists() || zip.length() == 0) {
        r.error = "berkas pack tidak ada";
        return r;
      }
      if (expectedSha1 != null && expectedSha1.length() > 0) {
        String actual = sha1Hex(zip);
        if (!expectedSha1.equalsIgnoreCase(actual)) {
          r.error = "SHA-1 pack tidak cocok (diunduh=" + actual
              + ", tercatat=" + expectedSha1 + "); hapus pack lalu unduh ulang";
          return r;
        }
      }
      File dir = packDir(ctx, tag, abi);
      if (!dir.exists()) {
        dir.mkdirs();
      }
      boolean already = installedOnDisk(ctx, tag, abi);
      if (!already) {
        int soCount = 0;
        boolean dexFound = false;
        ZipInputStream zin = new ZipInputStream(new FileInputStream(zip));
        try {
          ZipEntry en;
          byte[] buf = new byte[65536];
          while ((en = zin.getNextEntry()) != null) {
            String name = en.getName();
            String base = name;
            int slash = Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\'));
            if (slash >= 0) {
              base = base.substring(slash + 1);
            }
            if (base.length() == 0 || en.isDirectory()) {
              continue;
            }
            if (base.endsWith(".so")) {
              writeEntry(zin, buf, new File(dir, base));
              soCount = soCount + 1;
            } else if (base.equals("classes.dex")) {
              writeEntry(zin, buf, new File(dir, base));
              dexFound = true;
            }
          }
        } finally {
          try {
            zin.close();
          } catch (Exception e) {
            // abaikan
          }
        }
        if (soCount == 0) {
          r.error = "pack tidak berisi library native (.so)";
          return r;
        }
        if (!dexFound) {
          r.error = "pack tidak berisi classes.dex (kelas engine Java)";
          return r;
        }
      }
      // Susun urutan muat: kelompok awal (urut kunci), lalu sisa alfabetis,
      // lalu kelompok akhir (urut kunci). Loop retry di bawah menambal
      // urutan yang masih kurang pas.
      String[] ks = dir.list();
      ArrayList<String> names = new ArrayList<String>();
      if (ks != null) {
        for (int i = 0; i < ks.length; i = i + 1) {
          if (ks[i].endsWith(".so")) {
            names.add(ks[i]);
          }
        }
      }
      Collections.sort(names);
      List<String> ordered = orderLibs(names, loadFirst, loadLast);
      Set<String> pending = new LinkedHashSet<String>(ordered);
      int passes = ordered.size() + 2;
      for (int p = 0; p < passes && !pending.isEmpty(); p = p + 1) {
        boolean progress = false;
        ArrayList<String> todo = new ArrayList<String>(pending);
        for (int i = 0; i < todo.size(); i = i + 1) {
          String lib = todo.get(i);
          try {
            System.load(new File(dir, lib).getAbsolutePath());
            pending.remove(lib);
            progress = true;
          } catch (Throwable t) {
            // coba lagi pada pass berikutnya (dependency belum termuat)
          }
        }
        if (!progress) {
          break;
        }
      }
      if (!pending.isEmpty()) {
        r.error = "library gagal dimuat: " + pending.toString();
        return r;
      }
      File dex = new File(dir, "classes.dex");
      File opt = new File(ctx.getCacheDir(), "codec-dex-" + tag + "-" + abi);
      if (!opt.exists()) {
        opt.mkdirs();
      }
      ClassLoader loader = new DexClassLoader(dex.getAbsolutePath(),
          opt.getAbsolutePath(), null, ctx.getClassLoader());
      File marker = new File(dir, "installed.ok");
      FileOutputStream mout = new FileOutputStream(marker);
      try {
        mout.write(abi.getBytes("UTF-8"));
      } finally {
        try {
          mout.close();
        } catch (Exception e) {
          // abaikan
        }
      }
      r.ok = true;
      r.dir = dir;
      r.loader = loader;
      return r;
    } catch (Throwable t) {
      String m = t.getMessage();
      r.error = m == null ? t.getClass().getName() : m;
      return r;
    }
  }

  private static void writeEntry(InputStream in, byte[] buf, File dest)
      throws Exception {
    File tmp = new File(dest.getAbsolutePath() + ".tmp");
    FileOutputStream out = new FileOutputStream(tmp);
    try {
      int n;
      while ((n = in.read(buf)) > 0) {
        out.write(buf, 0, n);
      }
    } finally {
      try {
        out.close();
      } catch (Exception e) {
        // abaikan
      }
    }
    if (!tmp.renameTo(dest)) {
      if (dest.exists()) {
        dest.delete();
      }
      tmp.renameTo(dest);
    }
  }

  private static String libBase(String fileName) {
    String s = fileName;
    if (s.endsWith(".so")) {
      s = s.substring(0, s.length() - 3);
    }
    if (s.startsWith("lib")) {
      s = s.substring(3);
    }
    return s;
  }

  private static boolean matchesKey(String fileName, String key) {
    String b = libBase(fileName);
    return b.equals(key) || b.startsWith(key + "_");
  }

  private static List<String> orderLibs(List<String> names, String[] first,
      String[] last) {
    ArrayList<String> out = new ArrayList<String>();
    if (first != null) {
      for (int k = 0; k < first.length; k = k + 1) {
        for (int i = 0; i < names.size(); i = i + 1) {
          String n = names.get(i);
          if (!out.contains(n) && matchesKey(n, first[k])) {
            out.add(n);
          }
        }
      }
    }
    for (int i = 0; i < names.size(); i = i + 1) {
      String n = names.get(i);
      boolean inLast = false;
      if (last != null) {
        for (int k = 0; k < last.length; k = k + 1) {
          if (matchesKey(n, last[k])) {
            inLast = true;
            break;
          }
        }
      }
      if (!inLast && !out.contains(n)) {
        out.add(n);
      }
    }
    if (last != null) {
      for (int k = 0; k < last.length; k = k + 1) {
        for (int i = 0; i < names.size(); i = i + 1) {
          String n = names.get(i);
          if (!out.contains(n) && matchesKey(n, last[k])) {
            out.add(n);
          }
        }
      }
    }
    return out;
  }
}
