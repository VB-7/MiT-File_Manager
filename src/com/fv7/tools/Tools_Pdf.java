package com.fv7.tools;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.ScrollView;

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
import com.google.appinventor.components.runtime.OnDestroyListener;
import com.google.appinventor.components.runtime.util.AsynchUtil;

import android.graphics.Canvas;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@DesignerComponent(
    version = 1,
    description = "Tools_Pdf V2: viewer PDF ber-ID (banyak dokumen tampil "
        + "bersamaan) sekaligus mesin parse teksnya: buka/tutup, navigasi "
        + "halaman, zoom, judul/penulis/metadata, teks per halaman dan semua "
        + "halaman, daftar isi, cari teks, ukuran halaman, dan render halaman "
        + "jadi gambar. Urutan pakai: CreatePdfView -> OpenPdf. PDF terkunci "
        + "(encrypted) ditolak dengan pesan jelas; membuka PDF lain otomatis "
        + "menutup yang lama di viewer itu. Konvensi: Is = boolean; Call = "
        + "async + hasil lewat event; Set = tanpa feedback sukses; Get = "
        + "nilai balik sinkron. http: tidak didukung - unduh dulu.",
    category = ComponentCategory.EXTENSION,
    nonVisible = true,
    androidMinSdk = 21,
    iconName = "aiwebres/tools_pdf.jpg",
    helpUrl = "https://github.com/VB-7/MiT-File_Manager")
@SimpleObject(external = true)
@UsesPermissions({"android.permission.READ_EXTERNAL_STORAGE",
    "android.permission.WRITE_EXTERNAL_STORAGE",
    "android.permission.MANAGE_EXTERNAL_STORAGE"})
public class Tools_Pdf extends AndroidNonvisibleComponent
    implements OnDestroyListener {

  private static final class Holder {
    FrameLayout box;
    ScrollView vScroll;
    HorizontalScrollView hScroll;
    ImageView page;
    Bitmap bitmap;
    PdfRenderer renderer;
    ParcelFileDescriptor fd;
    File cacheFile;
    int pageCount = 0;
    int curPage = 0;
    int zoom = 100;
    boolean zoomEnabled = true;
    String path = "";
    PdfParser.Doc doc;
    GestureDetector fling;
    ScaleGestureDetector pinch;
    boolean scaling = false;
  }

  private static final Map<Integer, Holder> holders =
      new HashMap<Integer, Holder>();
  private static final Object viewLock = new Object();
  private static final java.util.List<Integer> heldIds =
      new java.util.ArrayList<Integer>();
  private static int lastTouchedId = -1;
  private int renderScale = 200;

  private static void removeHeld(int id) {
    synchronized (viewLock) {
      heldIds.remove(Integer.valueOf(id));
      if (lastTouchedId == id) {
        lastTouchedId = -1;
      }
    }
  }

  private int curIdPdf() {
    synchronized (viewLock) {
      if (lastTouchedId >= 1
          && holders.containsKey(Integer.valueOf(lastTouchedId))) {
        return lastTouchedId;
      }
      for (int i = heldIds.size() - 1; i >= 0; i = i - 1) {
        int hid = heldIds.get(i).intValue();
        if (holders.containsKey(Integer.valueOf(hid))) {
          return hid;
        }
      }
      return -1;
    }
  }
  private static final int ZOOM_MIN = 50;
  private static final int ZOOM_MAX = 400;
  private static final int BITMAP_MAX = 4096;

  private final Context context;
  private final Activity activity;

  public Tools_Pdf(ComponentContainer container) {
    super(container.$form());
    this.context = container.$context();
    this.activity = container.$context();
    try {
      container.$form().registerForOnDestroy(this);
    } catch (Exception e) {
      // abaikan
    }
  }

  public void onDestroy() {
    ArrayList<Integer> all;
    synchronized (viewLock) {
      all = new ArrayList<Integer>(holders.keySet());
    }
    for (int i = 0; i < all.size(); i = i + 1) {
      try {
        closeHolder(all.get(i).intValue(), true);
      } catch (Exception e) {
        // abaikan
      }
    }
  }

  // ================= internal =================

  private Holder holderOf(int id) {
    synchronized (viewLock) {
      return holders.get(Integer.valueOf(id));
    }
  }

  private ViewGroup groupOf(AndroidViewComponent container) {
    if (container == null) {
      return null;
    }
    try {
      View v = container.getView();
      if (v instanceof ViewGroup) {
        return (ViewGroup) v;
      }
    } catch (Exception e) {
      // abaikan
    }
    return null;
  }

  private void detach(View v) {
    try {
      if (v != null && v.getParent() instanceof ViewGroup) {
        ((ViewGroup) v.getParent()).removeView(v);
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  private boolean wantAsset(String path) {
    return Shared.isAssetPath(Shared.clean(path));
  }

  private File rootedFile(String path) {
    return Shared.resolveRooted(path);
  }

  private int clampZoom(int z) {
    if (z < ZOOM_MIN) {
      return ZOOM_MIN;
    }
    if (z > ZOOM_MAX) {
      return ZOOM_MAX;
    }
    return z;
  }

  private void closeRenderer(Holder h) {
    if (h == null) {
      return;
    }
    try {
      if (h.renderer != null) {
        h.renderer.close();
      }
    } catch (Exception e) {
      // abaikan
    }
    h.renderer = null;
    try {
      if (h.fd != null) {
        h.fd.close();
      }
    } catch (Exception e) {
      // abaikan
    }
    h.fd = null;
    h.pageCount = 0;
    h.curPage = 0;
    h.path = "";
    if (h.cacheFile != null) {
      try {
        h.cacheFile.delete();
      } catch (Exception e) {
        // abaikan
      }
      h.cacheFile = null;
    }
  }

  private void closeHolder(int id, boolean silent) {
    Holder h = holderOf(id);
    if (h == null) {
      return;
    }
    final View box = h.box;
    try {
      if (box != null) {
        detach(box);
      }
    } catch (Exception e) {
      // abaikan
    }
    try {
      if (h.bitmap != null && !h.bitmap.isRecycled()) {
        h.bitmap.recycle();
      }
    } catch (Exception e) {
      // abaikan
    }
    h.bitmap = null;
    closeRenderer(h);
    synchronized (viewLock) {
      holders.remove(Integer.valueOf(id));
    }
    removeHeld(id);
    
  }

  private int baseWidth(Holder h) {
    try {
      int w = h.box.getWidth();
      if (w > 0) {
        return w;
      }
    } catch (Exception e) {
      // abaikan
    }
    try {
      int w = context.getResources().getDisplayMetrics().widthPixels;
      return w > 0 ? w : 1080;
    } catch (Exception e) {
      return 1080;
    }
  }

  private void renderPage(final int id, final boolean fireEvent) {
    final Holder h = holderOf(id);
    if (h == null) {
      return;
    }
    AsynchUtil.runAsynchronously(new Runnable() {
      public void run() {
        final Holder hh = holderOf(id);
        if (hh == null || hh.renderer == null) {
          return;
        }
        final int pg;
        final int zm;
        synchronized (viewLock) {
          pg = hh.curPage;
          zm = hh.zoom;
        }
        if (pg < 1) {
          return;
        }
        PdfRenderer.Page page = null;
        Bitmap bmp = null;
        try {
          if (pg - 1 >= hh.renderer.getPageCount()) {
            return;
          }
          page = hh.renderer.openPage(pg - 1);
          int baseW = baseWidth(hh);
          int targetW = Math.max(1, baseW * zm / 100);
          float scale = (float) targetW / (float) Math.max(1, page.getWidth());
          int targetH = Math.max(1, (int) (page.getHeight() * scale));
          float max = (float) BITMAP_MAX;
          if (targetW > BITMAP_MAX || targetH > BITMAP_MAX) {
            float down = Math.min(max / targetW, max / targetH);
            targetW = Math.max(1, (int) (targetW * down));
            targetH = Math.max(1, (int) (targetH * down));
          }
          bmp = Bitmap.createBitmap(targetW, targetH,
              Bitmap.Config.ARGB_8888);
          page.render(bmp, null, null,
              PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
        } catch (Exception e) {
          if (page != null) {
            try {
              page.close();
            } catch (Exception e2) {
              // abaikan
            }
          }
          if (bmp != null) {
            try {
              bmp.recycle();
            } catch (Exception e2) {
              // abaikan
            }
          }
          return;
        } finally {
          if (page != null) {
            try {
              page.close();
            } catch (Exception e) {
              // abaikan
            }
          }
        }
        final Bitmap fBmp = bmp;
        try {
          form.runOnUiThread(new Runnable() {
            public void run() {
              Holder h2 = holderOf(id);
              if (h2 == null || h2.renderer == null) {
                if (fBmp != null) {
                  try {
                    fBmp.recycle();
                  } catch (Exception e) {
                    // abaikan
                  }
                }
                return;
              }
              try {
                if (h2.bitmap != null && !h2.bitmap.isRecycled()) {
                  h2.bitmap.recycle();
                }
              } catch (Exception e) {
                // abaikan
              }
              h2.bitmap = fBmp;
              try {
                h2.page.setImageBitmap(fBmp);
                ViewGroup.LayoutParams lp = h2.page.getLayoutParams();
                if (lp != null) {
                  lp.width = fBmp.getWidth();
                  lp.height = fBmp.getHeight();
                  h2.page.setLayoutParams(lp);
                }
              } catch (Exception e) {
                // abaikan
              }
              if (fireEvent) {
                PageChanged(id, h2.curPage, h2.pageCount);
              }
            }
          });
        } catch (Exception e) {
          // abaikan
        }
      }
    });
  }

  private void goTo(final int id, final int page) {
    final Holder h = holderOf(id);
    if (h == null) {
      Shared.err(this, "Pdf", id, "id tidak ada");
      return;
    }
    if (h.renderer == null || h.pageCount < 1) {
      Shared.err(this, "Pdf", id, "belum buka PDF");
      return;
    }
    int p = page < 1 ? 1 : page;
    if (p > h.pageCount) {
      p = h.pageCount;
    }
    synchronized (viewLock) {
      if (h.curPage == p) {
        return;
      }
      h.curPage = p;
    }
    try {
      form.runOnUiThread(new Runnable() {
        public void run() {
          try {
            Holder h2 = holderOf(id);
            if (h2 != null && h2.vScroll != null) {
              h2.vScroll.scrollTo(0, 0);
              h2.hScroll.scrollTo(0, 0);
            }
          } catch (Exception e) {
            // abaikan
          }
        }
      });
    } catch (Exception e) {
      // abaikan
    }
    renderPage(id, true);
  }

  // ================= blok: id + tampil =================

  @SimpleFunction(description = "Buat id PdfView unik baru (Number, siap pakai "
      + "ke CreatePdfView). URUT PEMBUATAN.")
  public int CreateUniqueIdPdf() {
    int id = Ids.createFor(Ids.PDFVIEW);
    if (id < 1) {
      Shared.err(this, "Pdf", 0, "gagal buat id");
    }
    return id;
  }

  @SimpleFunction(description = "CALL: Membuat + menampilkan viewer PDF kosong ber-ID ke layout (wadah = arrangement; langsung di Screen = mandiri). ID pakai CreateUniqueIdPdf. Buka file via OpenPdf. Sukses menembak PdfViewCreated; gagal detail via ErrorOccurred.")
  public void CreatePdfView(final int id, final AndroidViewComponent container) {
    if (id < 1) {
      Shared.err(this, "Pdf", id, "id harus >= 1 (pakai CreateUniqueIdPdf)");
      return;
    }
    boolean dupHeld = false;
    synchronized (viewLock) {
      if (heldIds.contains(Integer.valueOf(id))) {
        dupHeld = true;
      } else {
        heldIds.add(Integer.valueOf(id));
      }
    }
    if (dupHeld) {
      Shared.err(this, "Pdf", id, "ID " + id + " sedang dipakai viewer lain");
      return;
    }
    synchronized (viewLock) {
      Holder old = holders.get(Integer.valueOf(id));
      if (old != null && old.box != null) {
        removeHeld(id);
        Shared.err(this, "Pdf", id, "ID " + id + " masih tampil "
            + "(Remove dulu)");
        return;
      }
    }
    try {
      form.runOnUiThread(new Runnable() {
        public void run() {
          try {
            ViewGroup vg = groupOf(container);
            if (vg == null) {
              removeHeld(id);
              Shared.err(Tools_Pdf.this, "Pdf", id,
                  "layout tidak valid");
              return;
            }
            final Holder h = new Holder();
            final FrameLayout box = new FrameLayout(context);
            final ScrollView sv = new ScrollView(context);
            final HorizontalScrollView hsv = new HorizontalScrollView(context);
            final ImageView iv = new ImageView(context);
            try {
              iv.setScaleType(ImageView.ScaleType.FIT_XY);
              iv.setAdjustViewBounds(true);
            } catch (Exception e) {
              // abaikan
            }
            hsv.addView(iv, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            sv.addView(hsv, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
            box.addView(sv, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
            h.box = box;
            h.vScroll = sv;
            h.hScroll = hsv;
            h.page = iv;
            final int fid = id;
            GestureDetector fling = new GestureDetector(context,
                new GestureDetector.SimpleOnGestureListener() {
                  public boolean onDown(MotionEvent e) {
                    return true;
                  }
                  public boolean onFling(MotionEvent e1, MotionEvent e2,
                      float vx, float vy) {
                    try {
                      Holder h2 = holderOf(fid);
                      if (h2 == null || h2.renderer == null) {
                        return false;
                      }
                      if (!h2.zoomEnabled || h2.zoom != 100) {
                        return false;
                      }
                      if (e1 == null || e2 == null) {
                        return false;
                      }
                      float dx = e2.getX() - e1.getX();
                      float dy = e2.getY() - e1.getY();
                      if (Math.abs(dx) < 120
                          || Math.abs(dx) < Math.abs(dy) * 1.5f
                          || Math.abs(vx) < 400) {
                        return false;
                      }
                      if (dx < 0) {
                        goTo(fid, h2.curPage + 1);
                      } else {
                        goTo(fid, h2.curPage - 1);
                      }
                      return true;
                    } catch (Exception e) {
                      return false;
                    }
                  }
                });
            h.fling = fling;
            ScaleGestureDetector pinch = new ScaleGestureDetector(context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                  public boolean onScaleBegin(ScaleGestureDetector d) {
                    Holder h2 = holderOf(fid);
                    if (h2 == null || !h2.zoomEnabled) {
                      return false;
                    }
                    h2.scaling = true;
                    return true;
                  }
                  public boolean onScale(ScaleGestureDetector d) {
                    return true;
                  }
                  public void onScaleEnd(ScaleGestureDetector d) {
                    try {
                      Holder h2 = holderOf(fid);
                      if (h2 == null || !h2.zoomEnabled) {
                        if (h2 != null) {
                          h2.scaling = false;
                        }
                        return;
                      }
                      h2.scaling = false;
                      int nz = clampZoom((int) (h2.zoom * d.getScaleFactor()));
                      if (nz != h2.zoom) {
                        synchronized (viewLock) {
                          h2.zoom = nz;
                        }
                        renderPage(fid, false);
                      }
                    } catch (Exception e) {
                      // abaikan
                    }
                  }
                });
            h.pinch = pinch;
            iv.setOnTouchListener(new View.OnTouchListener() {
              public boolean onTouch(View v, MotionEvent e) {
                try {
                  Holder h2 = holderOf(fid);
                  if (h2 == null) {
                    return false;
                  }
                  if (h2.pinch != null) {
                    h2.pinch.onTouchEvent(e);
                  }
                  if (h2.scaling) {
                    return true;
                  }
                  if (h2.zoomEnabled && h2.zoom == 100
                      && h2.fling != null
                      && h2.fling.onTouchEvent(e)) {
                    return true;
                  }
                } catch (Exception ex) {
                  // abaikan
                }
                return false;
              }
            });
            synchronized (viewLock) {
              holders.put(Integer.valueOf(fid), h);
            }
            detach(box);
            ViewGroup.LayoutParams lp = new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
            vg.addView(box, lp);
            synchronized (viewLock) {
              lastTouchedId = fid;
            }
            PdfViewCreated(true, fid, "");
          } catch (Exception e) {
            String m = e.getMessage();
            removeHeld(id);
            Shared.err(Tools_Pdf.this, "Pdf", id,
                m == null ? "gagal tampil" : m);
          }
        }
      });
    } catch (Exception e) {
      String m = e.getMessage();
      removeHeld(id);
      Shared.err(this, "Pdf", id, m == null ? "gagal tampil" : m);
    }
  }

  @SimpleFunction(description = "SET: hapus viewer ber-id (tutup dokumen + lepas "
      + "tampilan + lepas id). Menembak PdfViewClosed.")
  public void RemovePdfView(int id) {
    Holder h = holderOf(id);
    if (h == null) {
      Shared.err(this, "Pdf", id, "id tidak ada");
      final int fid = id;
      fireClosed(false, fid, "id tidak ada");
      return;
    }
    final int fid = id;
    try {
      form.runOnUiThread(new Runnable() {
        public void run() {
          closeHolder(fid, true);
          fireClosed(true, fid, "");
        }
      });
    } catch (Exception e) {
      String m = e.getMessage();
      Shared.err(this, "Pdf", id, m == null ? "gagal hapus" : m);
    }
  }

  private void fireClosed(final boolean success, final int id,
      final String msg) {
    try {
      form.runOnUiThread(new Runnable() {
        public void run() {
          PdfViewClosed(success, id, msg);
        }
      });
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "SET: hapus SEMUA viewer PdfView "
      + "(id ikut dilepas). Menembak PdfViewClosed satu per satu.")
  public void SetClearPdfViews() {
    ArrayList<Integer> all;
    synchronized (viewLock) {
      all = new ArrayList<Integer>(holders.keySet());
    }
    for (int i = 0; i < all.size(); i = i + 1) {
      RemovePdfView(all.get(i).intValue());
    }
  }

  @SimpleFunction(description = "Semua id PdfView (URUT PEMBUATAN, index 1 = "
      + "pertama dibuat). Number semua.")
  public List<Integer> GetListUniqueIdsPdf() {
    synchronized (viewLock) {
      return new ArrayList<Integer>(heldIds);
    }
  }

  @SimpleFunction(description = "Id PdfView terakhir dibuat/ditampil. -1 bila "
      + "kosong. Number.")
  public int GetCurrentActiveIdPdf() {
    return curIdPdf();
  }

  @SimpleFunction(description = "Id index 1 = PERTAMA DIBUAT. -1 bila kosong.")
  public int GetFirstUniqueIdPdf() {
    synchronized (viewLock) {
      return heldIds.isEmpty() ? -1 : heldIds.get(0).intValue();
    }
  }

  @SimpleFunction(description = "Id yang dibuat TEPAT SEBELUM id ini. -1 bila "
      + "tidak ada. Number.")
  public int GetPreviousUniqueIdPdf(int id) {
    synchronized (viewLock) {
      int idx = heldIds.indexOf(Integer.valueOf(id));
      if (idx <= 0) {
        return -1;
      }
      return heldIds.get(idx - 1).intValue();
    }
  }

  @SimpleFunction(description = "True bila id viewer ini masih ada. Number.")
  public boolean IsPdfIdActive(int id) {
    synchronized (viewLock) {
      return heldIds.contains(Integer.valueOf(id));
    }
  }

  // ================= blok: dokumen + navigasi + zoom =================

  @SimpleFunction(description = "CALL: buka PDF ke viewer ber-id (path / //asset "
      + "/ file: / content:; http: ditolak, unduh dulu). Mulai di halaman 1, "
      + "zoom 100. Hasil lewat PdfOpened(id...).")
  public void OpenPdf(final int id, final String path) {
    final Holder h = holderOf(id);
    if (h == null) {
      Shared.err(this, "Pdf", id, "id tidak ada");
      return;
    }
    AsynchUtil.runAsynchronously(new Runnable() {
      public void run() {
        Holder hh = holderOf(id);
        if (hh == null) {
          return;
        }
        String p = Shared.clean(path);
        File src = null;
        File cache = null;
        ParcelFileDescriptor preFd = null;
        if (wantAsset(p)) {
          src = Shared.assetToCache(context, p);
          cache = src;
          if (src == null) {
            fireOpened(false, id, 0, "", "", "aset tidak ditemukan");
            Shared.err(Tools_Pdf.this, "Pdf", id,
                "aset tidak ditemukan");
            return;
          }
        } else if (Shared.isContentUri(p)) {
          try {
            preFd = context.getContentResolver().openFileDescriptor(
                android.net.Uri.parse(p), "r");
          } catch (Exception e) {
            preFd = null;
          }
          if (preFd == null) {
            fireOpened(false, id, 0, "", "", "content tidak bisa dibuka");
            Shared.err(Tools_Pdf.this, "Pdf", id,
                "content tidak bisa dibuka");
            return;
          }
        } else {
          src = rootedFile(p);
          if (src == null || !src.isFile()) {
            fireOpened(false, id, 0, "", "", "file tidak ada");
            Shared.err(Tools_Pdf.this, "Pdf", id, "file tidak ada");
            return;
          }
        }
        ParcelFileDescriptor fd = null;
        PdfRenderer r = null;
        try {
          if (preFd != null) {
            fd = preFd;
            preFd = null;
          } else {
            fd = ParcelFileDescriptor.open(src,
                ParcelFileDescriptor.MODE_READ_ONLY);
          }
          r = new PdfRenderer(fd);
        } catch (Exception e) {
          try {
            if (fd != null) {
              fd.close();
            }
          } catch (Exception e2) {
            // abaikan
          }
          if (cache != null) {
            try {
              cache.delete();
            } catch (Exception e2) {
              // abaikan
            }
          }
          String m = e.getMessage();
          if (m == null || m.length() == 0) {
            m = "gagal buka PDF (kunci/korup?)";
          }
          fireOpened(false, id, 0, "", "", m);
          Shared.err(Tools_Pdf.this, "Pdf", id, m);
          return;
        }
        Holder h2 = holderOf(id);
        if (h2 == null) {
          try {
            r.close();
          } catch (Exception e) {
            // abaikan
          }
          try {
            fd.close();
          } catch (Exception e) {
            // abaikan
          }
          return;
        }
        closeRenderer(h2);
        synchronized (viewLock) {
          h2.fd = fd;
          h2.renderer = r;
          h2.cacheFile = cache;
          h2.pageCount = r.getPageCount();
          h2.curPage = h2.pageCount > 0 ? 1 : 0;
          h2.path = Shared.clean(path);
          h2.zoom = 100;
        }
        synchronized (viewLock) {
          lastTouchedId = id;
        }
        if (h2.pageCount < 1) {
          fireOpened(false, id, 0, "", "", "PDF kosong");
          Shared.err(Tools_Pdf.this, "Pdf", id, "PDF kosong");
          return;
        }
        PdfParser.Doc parsedDoc = null;
        try {
          byte[] pdfBytes = null;
          if (preFd != null) {
            java.io.InputStream pin = context.getContentResolver()
                .openInputStream(
                    android.net.Uri.parse(Shared.clean(path)));
            if (pin != null) {
              try {
                pdfBytes = Shared.readAll(pin);
              } finally {
                try {
                  pin.close();
                } catch (Exception e2) {
                  // abaikan
                }
              }
            }
          } else if (src != null) {
            java.io.InputStream fin = new java.io.FileInputStream(src);
            try {
              pdfBytes = Shared.readAll(fin);
            } finally {
              try {
                fin.close();
              } catch (Exception e2) {
                // abaikan
              }
            }
          }
          if (pdfBytes != null && pdfBytes.length > 0) {
            parsedDoc = PdfParser.parse(pdfBytes);
          }
        } catch (Exception e) {
          parsedDoc = null;
        }
        synchronized (viewLock) {
          h2.doc = parsedDoc;
        }
        renderPage(id, false);
        fireOpened(true, id, h2.pageCount,
            parsedDoc == null ? "" : parsedDoc.title,
            parsedDoc == null ? "" : parsedDoc.author, "");
      }
    });
  }

  private void fireOpened(final boolean success, final int id,
      final int count, final String title, final String author,
      final String msg) {
    try {
      form.runOnUiThread(new Runnable() {
        public void run() {
          PdfOpened(success, id, count, title, author, msg);
        }
      });
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "SET: tutup dokumen di viewer ber-id (tampilan "
      + "dikosongkan, viewer tetap ada). Tanpa event.")
  public void ClosePdf(int id) {
    Holder h = holderOf(id);
    if (h == null) {
      Shared.err(this, "Pdf", id, "id tidak ada");
      return;
    }
    closeRenderer(h);
    synchronized (viewLock) {
      h.doc = null;
    }
    final ImageView iv = h.page;
    final Bitmap old;
    synchronized (viewLock) {
      old = h.bitmap;
      h.bitmap = null;
    }
    try {
      form.runOnUiThread(new Runnable() {
        public void run() {
          try {
            iv.setImageBitmap(null);
          } catch (Exception e) {
            // abaikan
          }
          if (old != null) {
            try {
              if (!old.isRecycled()) {
                old.recycle();
              }
            } catch (Exception e) {
              // abaikan
            }
          }
        }
      });
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "True bila viewer ber-id sedang membuka dokumen.")
  public boolean IsPdfOpen(int id) {
    Holder h = holderOf(id);
    return h != null && h.renderer != null && h.pageCount > 0;
  }

  @SimpleFunction(description = "Jumlah halaman dokumen di viewer ber-id. "
      + "0 bila belum buka.")
  public int GetPageCount(int id) {
    Holder h = holderOf(id);
    return h == null ? 0 : h.pageCount;
  }

  @SimpleFunction(description = "Halaman aktif viewer ber-id (1-based). "
      + "0 bila belum buka.")
  public int GetCurrentPage(int id) {
    Holder h = holderOf(id);
    return h == null ? 0 : h.curPage;
  }

  @SimpleFunction(description = "SET: halaman berikut (swipe kiri). Tanpa "
      + "feedback; pindah via PageChanged.")
  public void NextPage(int id) {
    Holder h = holderOf(id);
    if (h == null || h.renderer == null) {
      return;
    }
    goTo(id, h.curPage + 1);
  }

  @SimpleFunction(description = "SET: halaman sebelum (swipe kanan). Tanpa "
      + "feedback; pindah via PageChanged.")
  public void PrevPage(int id) {
    Holder h = holderOf(id);
    if (h == null || h.renderer == null) {
      return;
    }
    goTo(id, h.curPage - 1);
  }

  @SimpleFunction(description = "CALL: lompat ke halaman page (1-based, dijepit "
      + "1..pageCount). Pindah via PageChanged.")
  public void GoToPage(int id, int page) {
    goTo(id, page);
  }

  @SimpleFunction(description = "SET zoom viewer ber-id (persen, 50..400; "
      + "100 = pas-lebar). Render ulang tanpa PageChanged. Diabaikan bila "
      + "zoom dimatikan.")
  public void SetZoomPercent(int id, int percent) {
    Holder h = holderOf(id);
    if (h == null || h.renderer == null) {
      return;
    }
    if (!h.zoomEnabled) {
      return;
    }
    int nz = clampZoom(percent);
    synchronized (viewLock) {
      if (h.zoom == nz) {
        return;
      }
      h.zoom = nz;
    }
    renderPage(id, false);
  }

  @SimpleFunction(description = "Zoom viewer ber-id sekarang (persen).")
  public int GetZoomPercent(int id) {
    Holder h = holderOf(id);
    return h == null ? 100 : h.zoom;
  }

  @SimpleFunction(description = "SET: boleh zoom atau tidak (pinch + SetZoomPercent). "
      + "Dimatikan = zoom dikunci 100.")
  public void SetZoomEnabled(int id, boolean enabled) {
    Holder h = holderOf(id);
    if (h == null) {
      return;
    }
    synchronized (viewLock) {
      h.zoomEnabled = enabled;
      if (!enabled) {
        h.zoom = 100;
      }
    }
    if (h.renderer != null) {
      renderPage(id, false);
    }
  }

  @SimpleFunction(description = "True bila zoom viewer ber-id dibolehkan.")
  public boolean IsZoomEnabled(int id) {
    Holder h = holderOf(id);
    return h != null && h.zoomEnabled;
  }

  // ================= V2: teks + metadata + outline + cari + render =================

  @SimpleFunction(description = "GET: Usul id viewer terkecil yang belum dipakai (Number). Hasil tidak disimpan; langsung dikeluarkan.")
  public int CreateSuggestedUniqueIdPdf() {
    synchronized (viewLock) {
      int cand = 1;
      while (heldIds.contains(Integer.valueOf(cand))) {
        cand = cand + 1;
      }
      return cand;
    }
  }

  private PdfParser.Doc docOf(int id) {
    Holder h = holderOf(id);
    if (h == null) {
      return null;
    }
    synchronized (viewLock) {
      return h.doc;
    }
  }

  @SimpleFunction(description = "GET: Judul PDF /Title (kosong bila tak ada/belum buka).")
  public String GetPdfTitle(int id) {
    PdfParser.Doc d = docOf(id);
    return d == null || d.title == null ? "" : d.title;
  }

  @SimpleFunction(description = "GET: Penulis PDF /Author (kosong bila tak ada/belum buka).")
  public String GetPdfAuthor(int id) {
    PdfParser.Doc d = docOf(id);
    return d == null || d.author == null ? "" : d.author;
  }

  @SimpleFunction(description = "GET: Metadata dokumen (Title, Author, Subject, Keywords, Creator, Producer, CreationDate, ModDate, PageCount); kosong bila belum buka.")
  public com.google.appinventor.components.runtime.util.YailDictionary
      GetPdfMetadata(int id) {
    com.google.appinventor.components.runtime.util.YailDictionary out =
        new com.google.appinventor.components.runtime.util.YailDictionary();
    PdfParser.Doc d = docOf(id);
    if (d == null) {
      return out;
    }
    out.put("Title", d.title == null ? "" : d.title);
    out.put("Author", d.author == null ? "" : d.author);
    out.put("Subject", d.subject == null ? "" : d.subject);
    out.put("Keywords", d.keywords == null ? "" : d.keywords);
    out.put("Creator", d.creator == null ? "" : d.creator);
    out.put("Producer", d.producer == null ? "" : d.producer);
    out.put("CreationDate", d.creationDate == null ? "" : d.creationDate);
    out.put("ModDate", d.modDate == null ? "" : d.modDate);
    out.put("PageCount", Double.valueOf(d.pages.size()));
    return out;
  }

  @SimpleFunction(description = "GET: Teks halaman ke-Page (1-based). Kosong + ErrorOccurred bila belum buka/halaman salah.")
  public String GetPageText(int id, int page) {
    PdfParser.Doc d = docOf(id);
    if (d == null) {
      Shared.err(this, "Pdf", id, "belum buka PDF (pakai OpenPdf dulu)");
      return "";
    }
    synchronized (viewLock) {
      if (page < 1 || page > d.pages.size()) {
        Shared.err(this, "Pdf", id, "halaman 1.." + d.pages.size());
        return "";
      }
      String t = d.pages.get(page - 1).text;
      return t == null ? "" : t;
    }
  }

  @SimpleFunction(description = "GET: Teks semua halaman digabung separator. Kosong + ErrorOccurred bila gagal.")
  public String GetAllText(int id, String separator) {
    PdfParser.Doc d = docOf(id);
    if (d == null) {
      Shared.err(this, "Pdf", id, "belum buka PDF (pakai OpenPdf dulu)");
      return "";
    }
    String sep = separator == null ? "\n" : separator;
    StringBuilder sb = new StringBuilder();
    synchronized (viewLock) {
      for (int i = 0; i < d.pages.size(); i = i + 1) {
        if (i > 0) {
          sb.append(sep);
        }
        String t = d.pages.get(i).text;
        if (t != null) {
          sb.append(t);
        }
      }
    }
    return sb.toString();
  }

  @SimpleFunction(description = "GET: Ukuran halaman ke-Page: list [lebarPt, tinggiPt] (point 1/72 inci). Kosong + ErrorOccurred bila gagal.")
  public List<Object> GetPageSize(int id, int page) {
    ArrayList<Object> out = new ArrayList<Object>();
    PdfParser.Doc d = docOf(id);
    if (d == null) {
      Shared.err(this, "Pdf", id, "belum buka PDF (pakai OpenPdf dulu)");
      return out;
    }
    synchronized (viewLock) {
      if (page < 1 || page > d.pages.size()) {
        Shared.err(this, "Pdf", id, "halaman 1.." + d.pages.size());
        return out;
      }
      out.add(Double.valueOf(d.pages.get(page - 1).widthPt));
      out.add(Double.valueOf(d.pages.get(page - 1).heightPt));
    }
    return out;
  }

  @SimpleFunction(description = "GET: Daftar isi dokumen: tiap entri list [judul, halaman 1-based]. Kosong bila tak ada outline/belum buka.")
  public List<Object> GetOutline(int id) {
    ArrayList<Object> out = new ArrayList<Object>();
    PdfParser.Doc d = docOf(id);
    if (d == null) {
      return out;
    }
    synchronized (viewLock) {
      for (int i = 0; i < d.outline.size(); i = i + 1) {
        Object[] en = d.outline.get(i);
        ArrayList<Object> row = new ArrayList<Object>();
        row.add(en[0] == null ? "" : en[0]);
        row.add(en[1]);
        out.add(row);
      }
    }
    return out;
  }

  @SimpleFunction(description = "CALL: Cari teks biasa (bukan regex) di seluruh dokumen. Hasil via TextFound.")
  public void FindText(final int id, final String text) {
    final String needle = text == null ? "" : text;
    final PdfParser.Doc d = docOf(id);
    if (d == null) {
      Shared.err(this, "Pdf", id, "belum buka PDF (pakai OpenPdf dulu)");
      TextFound(false, id, 0, 0, "belum buka PDF");
      return;
    }
    if (needle.length() == 0) {
      TextFound(false, id, 0, 0, "teks kosong");
      return;
    }
    AsynchUtil.runAsynchronously(new Runnable() {
      public void run() {
        int total = 0;
        int first = 0;
        synchronized (viewLock) {
          for (int i = 0; i < d.pages.size(); i = i + 1) {
            String t = d.pages.get(i).text;
            if (t == null) {
              continue;
            }
            int idx = 0;
            int foundHere = 0;
            while (true) {
              int at = t.indexOf(needle, idx);
              if (at < 0) {
                break;
              }
              foundHere = foundHere + 1;
              idx = at + Math.max(1, needle.length());
            }
            if (foundHere > 0) {
              total = total + foundHere;
              if (first == 0) {
                first = i + 1;
              }
            }
          }
        }
        TextFound(true, id, total, first, "selesai");
      }
    });
  }

  @SimpleProperty(description = "SET: Skala render halaman global (persen, 100 = 72 dpi; default 200). Dijepit 25..800.",
      category = PropertyCategory.BEHAVIOR)
  public void RenderScale(int percent) {
    int v = percent;
    if (v < 25) {
      v = 25;
    }
    if (v > 800) {
      v = 800;
    }
    renderScale = v;
  }

  @SimpleProperty(description = "GET: Skala render sekarang (persen, default 200).",
      category = PropertyCategory.BEHAVIOR)
  public int RenderScale() {
    return renderScale;
  }

  @SimpleFunction(description = "CALL: Render halaman ke-Page jadi gambar (PNG/JPG ikut ekstensi ImageName; kosong = halaman-N.png) ke Folder. Skala ikut RenderScale. Hasil via PageRendered.")
  public void RenderPage(final int id, final int page,
      final String imageName, final String folder) {
    final String fName = Shared.clean(imageName);
    final String fFolder = Shared.clean(folder);
    final PdfParser.Doc d = docOf(id);
    if (d == null) {
      Shared.err(this, "Pdf", id, "belum buka PDF (pakai OpenPdf dulu)");
      PageRendered(false, id, page, "", "belum buka PDF");
      return;
    }
    boolean badPage = false;
    int pageCount = 0;
    synchronized (viewLock) {
      pageCount = d.pages.size();
      badPage = page < 1 || page > pageCount;
    }
    if (badPage) {
      Shared.err(this, "Pdf", id, "halaman 1.." + pageCount);
      PageRendered(false, id, page, "", "halaman 1.." + pageCount);
      return;
    }
    AsynchUtil.runAsynchronously(new Runnable() {
      public void run() {
        if (!Shared.ensurePermission(form, activity,
            Shared.PERM_WRITE_STORAGE)) {
          String msg = "izin belum granted (Android 11+: aktifkan 'Akses semua file')";
          Shared.err(Tools_Pdf.this, "Pdf", id, msg);
          PageRendered(false, id, page, "", msg);
          return;
        }
        File dir = Shared.resolveRooted(fFolder);
        if (dir == null) {
          Shared.err(Tools_Pdf.this, "Pdf", id, "tidak bisa render ke Asset");
          PageRendered(false, id, page, "", "tidak bisa render ke Asset");
          return;
        }
        try {
          if (!dir.exists()) {
            dir.mkdirs();
          }
        } catch (Exception e) {
          Shared.err(Tools_Pdf.this, "Pdf", id, "folder tujuan tidak bisa dibuat");
          PageRendered(false, id, page, "", "folder tujuan tidak bisa dibuat");
          return;
        }
        Bitmap bmp = null;
        try {
          Holder h = holderOf(id);
          if (h == null || h.renderer == null) {
            PageRendered(false, id, page, "", "PDF sudah ditutup");
            return;
          }
          double wPt;
          double hPt;
          synchronized (viewLock) {
            wPt = d.pages.get(page - 1).widthPt;
            hPt = d.pages.get(page - 1).heightPt;
          }
          int scale = renderScale;
          PdfRenderer.Page pg = null;
          synchronized (viewLock) {
            pg = h.renderer.openPage(page - 1);
            try {
              int w = (int) Math.round(wPt * scale / 100.0);
              int hh = (int) Math.round(hPt * scale / 100.0);
              if (w < 1) {
                w = 1;
              }
              if (hh < 1) {
                hh = 1;
              }
              int big = w > hh ? w : hh;
              if (big > 4096) {
                double k = 4096.0 / big;
                w = Math.max(1, (int) Math.round(w * k));
                hh = Math.max(1, (int) Math.round(hh * k));
              }
              bmp = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888);
              Canvas cv = new Canvas(bmp);
              cv.drawColor(0xFFFFFFFF);
              pg.render(bmp, null, null,
                  PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            } finally {
              try {
                pg.close();
              } catch (Exception e) {
                // abaikan
              }
            }
          }
          String name = fName;
          if (name.length() == 0) {
            name = "halaman-" + page + ".png";
          } else {
            name = Shared.sanitize(name);
            if (name.indexOf('.') < 0) {
              name = name + ".png";
            }
          }
          boolean jpg = name.toLowerCase().endsWith(".jpg")
              || name.toLowerCase().endsWith(".jpeg");
          File outFile = Shared.uniqueFile(dir, name);
          FileOutputStream fos = new FileOutputStream(outFile);
          try {
            if (jpg) {
              bmp.compress(Bitmap.CompressFormat.JPEG, 90, fos);
            } else {
              bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
            fos.flush();
          } finally {
            try {
              fos.close();
            } catch (Exception e) {
              // abaikan
            }
            try {
              if (bmp != null) {
                bmp.recycle();
              }
            } catch (Exception e) {
              // abaikan
            }
          }
          PageRendered(true, id, page, outFile.getAbsolutePath(), "OK");
        } catch (Exception e) {
          String m = e.getMessage();
          if (m == null) {
            m = "render gagal";
          }
          Shared.err(Tools_Pdf.this, "Pdf", id, m);
          PageRendered(false, id, page, "", m);
        }
      }
    });
  }

  @SimpleEvent(description = "Render halaman selesai: success + ID + nomor halaman + path gambar + message.")
  public void PageRendered(boolean success, int id, int page,
      String savePath, String message) {
    Shared.fire(this, "PageRendered", Boolean.valueOf(success),
        Integer.valueOf(id), Integer.valueOf(page), savePath, message);
  }

  @SimpleEvent(description = "Hasil FindText: success + ID + total cocok seluruh dokumen + halaman pertama yang cocok + message.")
  public void TextFound(boolean success, int id, int totalMatches,
      int firstPage, String message) {
    Shared.fire(this, "TextFound", Boolean.valueOf(success),
        Integer.valueOf(id), Integer.valueOf(totalMatches),
        Integer.valueOf(firstPage), message);
  }

  // ================= event =================

  @SimpleEvent(description = "Viewer ber-id jadi (boleh OpenPdf). Gagal "
      + "(wadah/id tak valid) = success false + pesan.")
  public void PdfViewCreated(boolean success, int id, String message) {
    Shared.fire(this, "PdfViewCreated", Boolean.valueOf(success),
        Integer.valueOf(id), message);
  }

  @SimpleEvent(description = "Dokumen kebuka di viewer ber-ID: success + ID + jumlah halaman + judul + penulis + pesan. Gagal = success false (lihat message + ErrorOccurred).")
  public void PdfOpened(boolean success, int id, int pageCount,
      String title, String author, String message) {
    Shared.fire(this, "PdfOpened", Boolean.valueOf(success),
        Integer.valueOf(id), Integer.valueOf(pageCount), title, author,
        message);
  }

  @SimpleEvent(description = "Halaman aktif pindah (blok/swipe): id + halaman "
      + "1-based + total halaman. Untuk label '3/20'.")
  public void PageChanged(int id, int page, int pageCount) {
    Shared.fire(this, "PageChanged", Integer.valueOf(id),
        Integer.valueOf(page), Integer.valueOf(pageCount));
  }

  @SimpleEvent(description = "Viewer ber-id dihapus (Remove/Clear): success + "
      + "id + pesan.")
  public void PdfViewClosed(boolean success, int id, String message) {
    Shared.fire(this, "PdfViewClosed", Boolean.valueOf(success),
        Integer.valueOf(id), message);
  }

  @SimpleEvent(description = "SATU-SATUNYA error Tools_Pdf. component = nama "
      + "operasi (isi dengan OpPdf untuk if). id = viewer terkait (0 = umum).")
  public void ErrorOccurred(String component, int id, String message) {
    Shared.fire(this, "ErrorOccurred",
        component, Integer.valueOf(id), message);
  }

  // ================= OP =================

  @SimpleProperty(description = "Nama operasi PdfView untuk if di ErrorOccurred. "
      + "Cth: jika component = OpPdf maka tampilkan message.",
      category = PropertyCategory.BEHAVIOR)
  public String OpPdf() {
    return "Pdf";
  }

  @SimpleFunction(description = "Fallback polling untuk event ErrorOccurred: "
      + "pesan error terakhir operasi ini (teks kosong bila belum ada). Isi "
      + "operation dengan blok OpPdf.")
  public String LastError(String operation) {
    return Shared.lastError(operation);
  }
}
