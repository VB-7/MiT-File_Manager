package com.fv7.tools;

import android.app.Activity;
import android.content.Context;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.MediaController;
import android.widget.VideoView;

import com.google.appinventor.components.annotations.DesignerComponent;
import com.google.appinventor.components.annotations.PropertyCategory;
import com.google.appinventor.components.annotations.SimpleEvent;
import com.google.appinventor.components.annotations.SimpleFunction;
import com.google.appinventor.components.annotations.SimpleObject;
import com.google.appinventor.components.annotations.UsesPermissions;
import com.google.appinventor.components.annotations.DesignerProperty;
import com.google.appinventor.components.common.PropertyTypeConstants;
import com.google.appinventor.components.annotations.SimpleProperty;
import com.google.appinventor.components.common.ComponentCategory;
import com.google.appinventor.components.runtime.AndroidNonvisibleComponent;
import com.google.appinventor.components.runtime.AndroidViewComponent;
import com.google.appinventor.components.runtime.ComponentContainer;
import com.google.appinventor.components.runtime.EventDispatcher;
import com.google.appinventor.components.runtime.OnDestroyListener;
import com.google.appinventor.components.annotations.Options;
import com.fv7.tools.helpers.VideoFit;
import com.fv7.tools.helpers.VideoOrientation;
import com.fv7.tools.helpers.VideoQuality;
import com.google.appinventor.components.runtime.util.YailDictionary;

import java.net.HttpURLConnection;
import java.net.URL;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@UsesPermissions("android.permission.INTERNET")
@DesignerComponent(
    version = 1,
    description = "Tools_Video V2: putar BANYAK video ber-id di dalam layout "
        + "(Arrangement MIT / dinamis), kontrol lengkap (pause, lanjutkan, stop, "
        + "seek, maju, mundur), volume/loop/bisu per id, header khusus, kualitas "
        + "YouTube, dan paket codec. Satu id = satu video; id dikelola "
        + "CreateUniqueIdVideo. Lebar/tinggi memakai angka MIT (-2 Match Parent, "
        + "-1 Wrap Content, positif piksel). Kegagalan selalu lewat ErrorOccurred "
        + "berawalan [FILE]/[NET]/[CODEC]/[YT].",
    category = ComponentCategory.EXTENSION,
    nonVisible = true,
    androidMinSdk = 21,
    iconName = "aiwebres/tools_video.jpg",
    helpUrl = "https://github.com/VB-7/MiT-File_Manager")
@SimpleObject(external = true)
public class Tools_Video extends AndroidNonvisibleComponent
    implements OnDestroyListener {

  private final Context context;
  private final Activity activity;

  private int progressInterval = 500;
  private int skipSeconds = 10;
  private boolean showVideoController = true;
  private boolean videoLooping = false;
  private int mediaVolume = 100;
  private boolean doubleTapSeek = false;
  private final Map<Integer, Integer> volumes =
      new HashMap<Integer, Integer>();
  private final Map<Integer, Boolean> loops =
      new HashMap<Integer, Boolean>();
  private static final Map<Integer, MediaPlayer> mps =
      new LinkedHashMap<Integer, MediaPlayer>();
  private static final Map<Integer, Integer> mutedPrev =
      new LinkedHashMap<Integer, Integer>();

  private static final Map<Integer, VideoView> views =
      new LinkedHashMap<Integer, VideoView>();
  private static final Map<Integer, Boolean> readies =
      new LinkedHashMap<Integer, Boolean>();
  private static final List<Integer> heldIds = new ArrayList<Integer>();
  private static final Map<Integer, Map<String, String>> headersById =
      new LinkedHashMap<Integer, Map<String, String>>();
  private static Map<String, String> headersAll =
      new LinkedHashMap<String, String>();
  private static final Map<Integer, String> kindsById =
      new LinkedHashMap<Integer, String>();
  private static final Map<Integer, String> viewOrientById =
      new LinkedHashMap<Integer, String>();
  private static final Map<Integer, String> viewFitById =
      new LinkedHashMap<Integer, String>();
  private static int lastTouchedId = -1;
  private static volatile String ytQuality = "Auto";
  private static volatile int packProgress = 0;
  private static final java.util.Set<String> EXOTIC_EXT =
      new HashSet<String>(java.util.Arrays.asList(
          "avi", "wmv", "flv", "rm", "rmvb", "ogv", "divx", "xvid"));
  private static final Object videoLock = new Object();
  private Handler mediaTicks = null;

  private final Runnable mediaTick = new Runnable() {
    public void run() {
      try {
        ArrayList<Integer> keys;
        synchronized (videoLock) {
          keys = new ArrayList<Integer>(heldIds);
        }
        for (int i = 0; i < keys.size(); i = i + 1) {
          int vid = keys.get(i).intValue();
          try {
            VideoView vv;
            boolean ready;
            synchronized (videoLock) {
              vv = views.get(Integer.valueOf(vid));
              Boolean r = readies.get(Integer.valueOf(vid));
              ready = r != null && r.booleanValue();
            }
            if (vv != null && ready && vv.isPlaying()) {
              int pos = vv.getCurrentPosition();
              int dur = vv.getDuration();
              int pct = dur > 0 ? (int) Math.min(100L, pos * 100L / dur) : 0;
              VideoProgressChanged(vid, pos, dur, pct);
            }
          } catch (Exception e) {
            // abaikan per-id
          }
        }
      } catch (Exception e) {
        // abaikan
      }
      updateTickState();
    }
  };

  public Tools_Video(ComponentContainer container) {
    super(container.$form());
    this.context = container.$context();
    this.activity = container.$context();
  }

  private float effVolFloat(int id) {
    Integer o;
    synchronized (videoLock) {
      o = volumes.get(Integer.valueOf(id));
    }
    return volFloatV(o == null ? mediaVolume : o.intValue());
  }

  private int effVolInt(int id) {
    Integer o;
    synchronized (videoLock) {
      o = volumes.get(Integer.valueOf(id));
    }
    int v = o == null ? mediaVolume : o.intValue();
    if (v < 0) {
      v = 0;
    }
    if (v > 100) {
      v = 100;
    }
    return v;
  }

  private boolean effLoop(int id) {
    Boolean o;
    synchronized (videoLock) {
      o = loops.get(Integer.valueOf(id));
    }
    return o == null ? videoLooping : o.booleanValue();
  }

  private void applyVolId(int id, int volume) {
    try {
      MediaPlayer mp;
      synchronized (videoLock) {
        mp = mps.get(Integer.valueOf(id));
      }
      if (mp != null) {
        float v = volFloatV(volume);
        mp.setVolume(v, v);
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  private void updateTickState() {
    try {
      boolean need = false;
      try {
        synchronized (videoLock) {
          for (Map.Entry<Integer, VideoView> en : views.entrySet()) {
            try {
              Boolean r = readies.get(en.getKey());
              if (r != null && r.booleanValue() && en.getValue().isPlaying()) {
                need = true;
                break;
              }
            } catch (Exception e) {
              // abaikan per-id
            }
          }
        }
      } catch (Exception e) {
        // abaikan
      }
      if (mediaTicks == null) {
        mediaTicks = new Handler(context.getMainLooper());
      }
      mediaTicks.removeCallbacks(mediaTick);
      if (need) {
        int every = progressInterval > 0 ? progressInterval : 500;
        mediaTicks.postDelayed(mediaTick, every);
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  private float volFloatV(int v) {
    if (v < 0) {
      v = 0;
    }
    if (v > 100) {
      v = 100;
    }
    return v / 100.0f;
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

  private int mit_lp(int v) {
    if (v == -2) {
      return ViewGroup.LayoutParams.MATCH_PARENT;
    }
    if (v == -1) {
      return ViewGroup.LayoutParams.WRAP_CONTENT;
    }
    return v > 0 ? v : ViewGroup.LayoutParams.MATCH_PARENT;
  }

  private String extOf(String p) {
    String s = p == null ? "" : p;
    int q = s.indexOf('?');
    if (q >= 0) {
      s = s.substring(0, q);
    }
    int slash = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
    String name = slash >= 0 ? s.substring(slash + 1) : s;
    int dot = name.lastIndexOf('.');
    if (dot < 0 || dot == name.length() - 1) {
      return "";
    }
    return name.substring(dot + 1).toLowerCase(java.util.Locale.US);
  }

  @SimpleFunction(description = "CALL: Putar video ber-id di dalam layout "
      + "(Arrangement MIT / dinamis). Urutan soket: UniqueId, Container, Path, "
      + "Width, Height. Width/Height memakai angka MIT: -2 = Match Parent, "
      + "-1 = Wrap Content, nilai positif = piksel. Path file absolut apa "
      + "adanya, content:// langsung, atau http(s) URL streaming (izin "
      + "INTERNET otomatis dibawa). Id dari CreateUniqueIdVideo. Id yang masih "
      + "main tidak bisa dipakai ulang (Pause/Stop dulu); id yang sama di wadah "
      + "lain = PINDAH (lepas dari wadah lama). Atur tinggi wadah agar video "
      + "kelihatan. Sukses lewat VideoStarted; gagal lewat ErrorOccurred "
      + "berawalan [FILE]/[NET]/[CODEC]/[YT].")
  public void PlayVideoIn(final int id, final AndroidViewComponent container,
      final String path, final int width, final int height) {
    if (id < 1) {
      Shared.err(this, "Video", id,
          "id harus >= 1 (pakai CreateUniqueIdVideo)");
      return;
    }
    boolean busyNow = false;
    synchronized (videoLock) {
      if (heldIds.contains(Integer.valueOf(id))) {
        VideoView cur = views.get(Integer.valueOf(id));
        try {
          busyNow = cur != null && cur.isPlaying();
        } catch (Exception e) {
          busyNow = false;
        }
      } else {
        heldIds.add(Integer.valueOf(id));
      }
      if (!busyNow) {
        lastTouchedId = id;
      }
    }
    if (busyNow) {
      Shared.err(this, "Video", id,
          "ID " + id + " masih main (Pause / Stop dulu)");
      return;
    }
    try {
      form.runOnUiThread(new Runnable() {
        public void run() {
          try {
            ViewGroup vg = groupOf(container);
            if (vg == null) {
              stopStatic(id);
              Shared.err(Tools_Video.this, "Video", id,
                  "[FILE] layout tidak valid");
              return;
            }
            VideoView old;
            synchronized (videoLock) {
              old = views.get(Integer.valueOf(id));
            }
            if (old != null) {
              boolean busy = false;
              try {
                busy = old.isPlaying();
              } catch (Exception e) {
                busy = false;
              }
              if (busy) {
                Shared.err(Tools_Video.this, "Video", id, "ID " + id + " masih main "
                    + "(Pause / Stop dulu)");
                return;
              }
              try {
                old.stopPlayback();
              } catch (Exception e) {
                // abaikan
              }
              detach(old);
              synchronized (videoLock) {
                if (views.get(Integer.valueOf(id)) == old) {
                  views.remove(Integer.valueOf(id));
                  readies.remove(Integer.valueOf(id));
                }
              }
            }
            VideoView vv;
            synchronized (videoLock) {
              vv = views.get(Integer.valueOf(id));
            }
            if (vv == null) {
              vv = buildView(id);
              synchronized (videoLock) {
                views.put(Integer.valueOf(id), vv);
                readies.put(Integer.valueOf(id), Boolean.valueOf(false));
              }
            }
            final VideoView fVv = vv;
            detach(fVv);
            if (showVideoController) {
              try {
                MediaController mc = new MediaController(activity);
                mc.setAnchorView(fVv);
                fVv.setMediaController(mc);
              } catch (Exception e) {
                // abaikan
              }
            } else {
              try {
                fVv.setMediaController(null);
              } catch (Exception e) {
                // abaikan
              }
            }
            ViewGroup.LayoutParams lp = new ViewGroup.LayoutParams(
                mit_lp(width), mit_lp(height));
            vg.addView(fVv, lp);
            synchronized (videoLock) {
              readies.put(Integer.valueOf(id), Boolean.valueOf(false));
            }
            String sv = Shared.clean(path);
            if (sv.length() == 0) {
              stopStatic(id);
              Shared.err(Tools_Video.this, "Video", id, "[FILE] path kosong");
              return;
            }
            String lowPath = sv.toLowerCase(java.util.Locale.US);
            if (lowPath.contains("youtube.com")
                || lowPath.contains("youtu.be")) {
              stopStatic(id);
              Shared.err(Tools_Video.this, "Video", id,
                  "[YT] ekstraksi URL YouTube belum tersedia di mesin ini; "
                      + "unduh berkas video dulu lalu putar dari file");
              return;
            }
            if (sv.regionMatches(true, 0, "http", 0, 4)) {
              String ext = extOf(sv);
              if (EXOTIC_EXT.contains(ext) && !isVideoPackReadyInternal()) {
                stopStatic(id);
                Shared.err(Tools_Video.this, "Video", id,
                    "[CODEC] format ." + ext + " butuh paket codec; "
                        + "panggil DownloadVideoPack dulu");
                VideoPackReady(false, "paket codec video belum siap");
                return;
              }
              synchronized (videoLock) {
                kindsById.put(Integer.valueOf(id), "http");
              }
              fVv.setVideoURI(android.net.Uri.parse(sv));
            } else if (Shared.isContentUri(sv)) {
              synchronized (videoLock) {
                kindsById.put(Integer.valueOf(id), "content");
              }
              fVv.setVideoURI(android.net.Uri.parse(sv));
            } else if (sv.startsWith("file://")) {
              File fv = Shared.resolveRooted(sv);
              if (fv == null || !fv.exists()) {
                stopStatic(id);
                Shared.err(Tools_Video.this, "Video", id,
                    "[FILE] file tidak ada: " + sv);
                return;
              }
              synchronized (videoLock) {
                kindsById.put(Integer.valueOf(id), "file");
              }
              fVv.setVideoPath(fv.getAbsolutePath());
            } else if (Shared.isAssetPath(sv)) {
              File cache = context.getCacheDir();
              if (!cache.exists()) {
                cache.mkdirs();
              }
              File dst = new File(cache, "vid_" + id + "_"
                  + Shared.sanitize(Shared.fileNameOf(Shared.assetName(sv))));
              InputStream in = context.getAssets().open(Shared.assetName(sv));
              try {
                FileOutputStream out = new FileOutputStream(dst);
                try {
                  Shared.copyStream(in, out);
                } finally {
                  try {
                    out.close();
                  } catch (Exception e) {
                    // abaikan
                  }
                }
              } finally {
                try {
                  in.close();
                } catch (Exception e) {
                  // abaikan
                }
              }
              synchronized (videoLock) {
                kindsById.put(Integer.valueOf(id), "asset");
              }
              fVv.setVideoPath(dst.getAbsolutePath());
            } else {
              File f = Shared.resolveRooted(sv);
              if (f == null || !f.exists()) {
                stopStatic(id);
                Shared.err(Tools_Video.this, "Video", id,
                    "[FILE] file tidak ada: " + sv);
                return;
              }
              synchronized (videoLock) {
                kindsById.put(Integer.valueOf(id), "file");
              }
              fVv.setVideoPath(f.getAbsolutePath());
            }
            fVv.requestFocus();
            fVv.start();
            updateTickState();
          } catch (Exception e) {
            String kind;
            synchronized (videoLock) {
              kind = kindsById.get(Integer.valueOf(id));
            }
            stopStatic(id);
            String m = e.getMessage();
            String tag = "http".equals(kind) ? "[NET]" : "[FILE]";
            Shared.err(Tools_Video.this, "Video", id,
                tag + " video gagal diputar" + (m == null ? "" : ": " + m));
          }
        }
      });
    } catch (Exception e) {
      stopStatic(id);
      String m = e.getMessage();
      Shared.err(this, "Video", id,
          "[FILE] video gagal diputar" + (m == null ? "" : ": " + m));
      return;
    }
  }

  private VideoView buildView(final int id) {
    final VideoView vv = new VideoView(activity);
    vv.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
      public void onPrepared(MediaPlayer mp) {
        synchronized (videoLock) {
          if (views.get(Integer.valueOf(id)) != vv) {
            return;
          }
          readies.put(Integer.valueOf(id), Boolean.valueOf(true));
        }
        synchronized (videoLock) {
          mps.put(Integer.valueOf(id), mp);
        }
        try {
          mp.setLooping(effLoop(id));
          float v = effVolFloat(id);
          mp.setVolume(v, v);
        } catch (Exception e) {
          // abaikan
        }
        synchronized (videoLock) { lastTouchedId = id; }
        int dur = 0;
        try {
          dur = vv.getDuration();
        } catch (Exception e) {
          // abaikan
        }
        VideoStarted(id, dur);
        updateTickState();
      }
    });
    vv.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
      public void onCompletion(MediaPlayer mp) {
        synchronized (videoLock) {
          if (views.get(Integer.valueOf(id)) != vv) {
            return;
          }
        }
        if (effLoop(id)) {
          try {
            vv.start();
          } catch (Exception e) {
            // abaikan
          }
          return;
        }
        synchronized (videoLock) {
          readies.put(Integer.valueOf(id), Boolean.valueOf(false));
        }
        VideoFinished(id);
        updateTickState();
      }
    });
    vv.setOnErrorListener(new MediaPlayer.OnErrorListener() {
      public boolean onError(MediaPlayer mp, int what, int extra) {
        synchronized (videoLock) {
          if (views.get(Integer.valueOf(id)) == vv) {
            readies.put(Integer.valueOf(id), Boolean.valueOf(false));
          } else {
            return true;
          }
        }
        String kind;
        synchronized (videoLock) {
          kind = kindsById.get(Integer.valueOf(id));
        }
        String tag = "http".equals(kind) ? "[NET]"
            : ("content".equals(kind) || "asset".equals(kind)
                ? "[FILE]" : "[CODEC]");
        Shared.err(Tools_Video.this, "Video", id,
            tag + " video gagal diputar / format tidak didukung (what="
                + what + ", extra=" + extra + ")");
        updateTickState();
        return true;
      }
    });
    final GestureDetector gd = new GestureDetector(activity,
        new GestureDetector.SimpleOnGestureListener() {
          public boolean onDoubleTap(MotionEvent e) {
            if (!doubleTapSeek) {
              return false;
            }
            try {
              float x = e.getX();
              int w = vv.getWidth();
              int skip = skipSeconds * 1000;
              int pos = vv.getCurrentPosition();
              int dur = 0;
              try {
                dur = vv.getDuration();
              } catch (Exception ex) {
                // abaikan
              }
              if (x < w / 3.0f) {
                vv.seekTo(Math.max(0, pos - skip));
              } else if (x > w * 2.0f / 3.0f) {
                if (dur > 0) {
                  vv.seekTo(Math.min(dur, pos + skip));
                } else {
                  vv.seekTo(pos + skip);
                }
              } else {
                if (vv.isPlaying()) {
                  vv.pause();
                } else {
                  vv.start();
                  synchronized (videoLock) { lastTouchedId = id; }
                }
                updateTickState();
              }
            } catch (Exception ex) {
              // abaikan
            }
            return true;
          }
        });
    vv.setOnTouchListener(new View.OnTouchListener() {
      public boolean onTouch(View v, MotionEvent e) {
        try {
          if (doubleTapSeek) {
            gd.onTouchEvent(e);
          }
        } catch (Exception ex) {
          // abaikan
        }
        return false;
      }
    });
    return vv;
  }

  private VideoView viewOf(int id) {
    synchronized (videoLock) {
      return views.get(Integer.valueOf(id));
    }
  }

  private boolean readyOf(int id) {
    synchronized (videoLock) {
      Boolean r = readies.get(Integer.valueOf(id));
      return r != null && r.booleanValue();
    }
  }

  @SimpleFunction(description = "SET: Jeda video yang sedang main. Tanpa feedback. "
      + "Cek status via IsVideoPaused.")
  public void PauseVideo(int id) {
    try {
      VideoView vv = viewOf(id);
      if (vv != null && readyOf(id) && vv.isPlaying()) {
        vv.pause();
        updateTickState();
      } else {
      }
    } catch (Exception e) {
      String m = e.getMessage();
    }
  }

  @SimpleFunction(description = "SET: Lanjutkan video yang dijeda. Tanpa feedback. "
      + "Cek status via IsVideoPaused.")
  public void ResumeVideo(int id) {
    try {
      VideoView vv = viewOf(id);
      if (vv != null && readyOf(id) && !vv.isPlaying()) {
        vv.start();
        synchronized (videoLock) { lastTouchedId = id; }
        updateTickState();
      } else {
      }
    } catch (Exception e) {
      String m = e.getMessage();
    }
  }

  @SimpleFunction(description = "SET: Hentikan video + lepas dari layout. "
      + "Id tetap tercatat (Play lagi langsung bisa, mulai dari awal). Tanpa event. "
      + "Bersih total via RemoveVideoId.")
  public void StopVideo(int id) {
    try {
      VideoView vv = viewOf(id);
      if (vv != null) {
        try {
          vv.stopPlayback();
        } catch (Exception e) {
          // abaikan
        }
        try {
          detach(vv);
        } catch (Exception e) {
          // abaikan
        }
        synchronized (videoLock) {
          views.remove(Integer.valueOf(id));
          readies.remove(Integer.valueOf(id));
          mps.remove(Integer.valueOf(id));
          mutedPrev.remove(Integer.valueOf(id));
        }
        updateTickState();
      } else {
      }
    } catch (Exception e) {
      String m = e.getMessage();
    }
  }

  @SimpleFunction(description = "SET: Lompat video ke posisi milidetik. Bisa dipasang ke "
      + "Slider (matikan controller bawaan bila rebutan). Tanpa feedback.")
  public void SetSeekVideo(int id, int position) {
    try {
      VideoView vv = viewOf(id);
      if (vv != null && readyOf(id)) {
        vv.seekTo(position < 0 ? 0 : position);
      } else {
      }
    } catch (Exception e) {
      String m = e.getMessage();
    }
  }

  private void seekBySeconds(int id, int seconds) {
    try {
      VideoView vv = viewOf(id);
      if (vv != null && readyOf(id)) {
        int pos = vv.getCurrentPosition();
        int dur = 0;
        try {
          dur = vv.getDuration();
        } catch (Exception e) {
          // abaikan
        }
        int np = pos + seconds * 1000;
        if (np < 0) {
          np = 0;
        }
        if (dur > 0 && np > dur) {
          np = dur;
        }
        vv.seekTo(np);
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "SET: Maju video sejauh SkipSeconds DETIK. "
      + "Tanpa feedback.")
  public void ForwardVideo(int id) {
    seekBySeconds(id, skipSeconds);
  }

  @SimpleFunction(description = "SET: Mundur video sejauh SkipSeconds DETIK. "
      + "Tanpa feedback.")
  public void BackwardVideo(int id) {
    seekBySeconds(id, -skipSeconds);
  }

  @SimpleFunction(description = "Posisi video sekarang dalam milidetik. 0 bila belum siap.")
  public int GetVideoPosition(int id) {
    try {
      VideoView vv = viewOf(id);
      if (vv != null && readyOf(id)) {
        return vv.getCurrentPosition();
      }
    } catch (Exception e) {
      // abaikan
    }
    return 0;
  }

  @SimpleFunction(description = "Durasi video dalam milidetik. 0 bila belum siap.")
  public int GetVideoDuration(int id) {
    try {
      VideoView vv = viewOf(id);
      if (vv != null && readyOf(id)) {
        int d = vv.getDuration();
        return d < 0 ? 0 : d;
      }
    } catch (Exception e) {
      // abaikan
    }
    return 0;
  }

  @SimpleFunction(description = "SET: Hapus SEMUA video Tools_Video dari layout itu (id ikut dilepas, "
      + "komponen lain tidak diusik). Video ikut di-pause.")
  public void SetClearVideo(final AndroidViewComponent container) {
    try {
      form.runOnUiThread(new Runnable() {
        public void run() {
          try {
            ViewGroup vg = groupOf(container);
            if (vg == null) {
              Shared.err(Tools_Video.this, "Video", 0, "layout tidak valid");
              return;
            }
            ArrayList<Integer> gone = new ArrayList<Integer>();
            synchronized (videoLock) {
              for (Map.Entry<Integer, VideoView> en : views.entrySet()) {
                VideoView vv = en.getValue();
                if (vv != null && vv.getParent() == vg) {
                  try {
                    if (vv.isPlaying()) {
                      vv.pause();
                    }
                  } catch (Exception e) {
                    // abaikan
                  }
                  try {
                    vg.removeView(vv);
                  } catch (Exception e) {
                    // abaikan
                  }
                  gone.add(en.getKey());
                }
              }
              for (int i = 0; i < gone.size(); i = i + 1) {
                int gid = gone.get(i).intValue();
                views.remove(Integer.valueOf(gid));
                readies.remove(Integer.valueOf(gid));
                mps.remove(Integer.valueOf(gid));
                mutedPrev.remove(Integer.valueOf(gid));
                heldIds.remove(Integer.valueOf(gid));
                headersById.remove(Integer.valueOf(gid));
                kindsById.remove(Integer.valueOf(gid));
                viewOrientById.remove(Integer.valueOf(gid));
                viewFitById.remove(Integer.valueOf(gid));
                if (lastTouchedId == gid) {
                  lastTouchedId = -1;
                }
              }
            }
            updateTickState();
          } catch (Exception e) {
            String m = e.getMessage();
            Shared.err(Tools_Video.this, "Video", 0,
                m == null ? "clear gagal" : m);
          }
        }
      });
    } catch (Exception e) {
      String m = e.getMessage();
      Shared.err(this, "Video", 0, m == null ? "clear gagal" : m);
    }
  }

  /** Hentikan + lepas satu video ber-id. Dipakai komponen + Tools_Base. */
  public static void stopStatic(int id) {
    VideoView vv;
    synchronized (videoLock) {
      vv = views.remove(Integer.valueOf(id));
      readies.remove(Integer.valueOf(id));
      mps.remove(Integer.valueOf(id));
      mutedPrev.remove(Integer.valueOf(id));
      heldIds.remove(Integer.valueOf(id));
      headersById.remove(Integer.valueOf(id));
      kindsById.remove(Integer.valueOf(id));
      viewOrientById.remove(Integer.valueOf(id));
      viewFitById.remove(Integer.valueOf(id));
      if (lastTouchedId == id) {
        lastTouchedId = -1;
      }
    }
    if (vv != null) {
      try {
        try {
          if (vv.isPlaying()) {
            vv.pause();
          }
        } catch (Exception e) {
          // abaikan
        }
        try {
          vv.stopPlayback();
        } catch (Exception e) {
          // abaikan
        }
        try {
          if (vv.getParent() instanceof ViewGroup) {
            ((ViewGroup) vv.getParent()).removeView(vv);
          }
        } catch (Exception e) {
          // abaikan
        }
      } catch (Exception e) {
        // abaikan
      }
    }
  }

  // ================= ID =================

  @SimpleFunction(description = "GET: Buat id video unik baru (Number, siap pakai ke PlayVideoIn).")
  public int CreateUniqueIdVideo() {
    int id = Ids.createFor(Ids.VIDEO);
    if (id < 1) {
      Shared.err(this, "Video", 0, "gagal buat id");
    }
    return id;
  }

  @SimpleFunction(description = "GET: Semua id video yang dipegang Tools_Video "
      + "(URUT PEMBUATAN, index 1 = pertama dibuat).")
  public List<Integer> GetListUniqueIdsVideo() {
    synchronized (videoLock) {
      return new ArrayList<Integer>(heldIds);
    }
  }

  @SimpleFunction(description = "GET: Id video yang sedang tampil / terakhir "
      + "disentuh. -1 bila tidak ada video tampil.")
  public int GetCurrentActiveIdVideo() {
    synchronized (videoLock) {
      if (lastTouchedId >= 1
          && views.containsKey(Integer.valueOf(lastTouchedId))) {
        return lastTouchedId;
      }
      for (int i = heldIds.size() - 1; i >= 0; i = i - 1) {
        int hid = heldIds.get(i).intValue();
        if (views.containsKey(Integer.valueOf(hid))) {
          return hid;
        }
      }
      return -1;
    }
  }

  @SimpleFunction(description = "GET: Id index 1 = PERTAMA DIBUAT. -1 bila kosong.")
  public int GetFirstUniqueIdVideo() {
    synchronized (videoLock) {
      return heldIds.isEmpty() ? -1 : heldIds.get(0).intValue();
    }
  }

  @SimpleFunction(description = "GET: Id yang dibuat TEPAT SEBELUM id ini. -1 bila tidak ada.")
  public int GetPreviousUniqueIdVideo(int id) {
    synchronized (videoLock) {
      int idx = heldIds.indexOf(Integer.valueOf(id));
      if (idx <= 0) {
        return -1;
      }
      return heldIds.get(idx - 1).intValue();
    }
  }

  @SimpleFunction(description = "GET: True bila id video ini terdaftar (tetap "
      + "aktif walau dijeda/selesai, sampai RemoveVideoId/SetClearVideos).")
  public boolean IsVideoIdActive(int id) {
    synchronized (videoLock) {
      return heldIds.contains(Integer.valueOf(id));
    }
  }

  @SimpleFunction(description = "GET: Usul id terkecil yang belum dipakai "
      + "(Number). Belum terdaftar sampai dipakai ke PlayVideoIn.")
  public int CreateSuggestedUniqueIdVideo() {
    synchronized (videoLock) {
      int cand = 1;
      while (heldIds.contains(Integer.valueOf(cand))) {
        cand = cand + 1;
      }
      return cand;
    }
  }

  @SimpleFunction(description = "True bila id video ini sedang dijeda (Pause tapi "
      + "belum Stop/selesai). False = main/berhenti/belum ada.")
  public boolean IsVideoPaused(int id) {
    try {
      VideoView vv = viewOf(id);
      return vv != null && readyOf(id) && !vv.isPlaying();
    } catch (Exception e) {
      return false;
    }
  }

  @SimpleFunction(description = "Volume khusus satu id (0-100). = volume global "
      + "bila belum diatur via SetVideoVolume.")
  public int GetVideoVolume(int id) {
    synchronized (videoLock) {
      Integer o = volumes.get(Integer.valueOf(id));
      if (o != null) {
        return o.intValue();
      }
    }
    return mediaVolume;
  }

  @SimpleFunction(description = "SET: Volume khusus satu id (0-100). Menimpa "
      + "volume global untuk id ini. Tanpa feedback.")
  public void SetVideoVolume(int id, int volume) {
    if (volume < 0) {
      volume = 0;
    }
    if (volume > 100) {
      volume = 100;
    }
    synchronized (videoLock) {
      volumes.put(Integer.valueOf(id), Integer.valueOf(volume));
      mutedPrev.remove(Integer.valueOf(id));
    }
    applyVolId(id, volume);
  }

  @SimpleFunction(description = "Loop khusus satu id. = loop global bila belum "
      + "diatur via SetVideoLooping.")
  public boolean IsVideoLooping(int id) {
    synchronized (videoLock) {
      Boolean o = loops.get(Integer.valueOf(id));
      if (o != null) {
        return o.booleanValue();
      }
    }
    return videoLooping;
  }

  @SimpleFunction(description = "SET: Loop khusus satu id (true = mengulang bila "
      + "selesai). Menimpa loop global untuk id ini. Berlaku untuk putaran "
      + "berikutnya. Tanpa feedback.")
  public void SetVideoLooping(int id, boolean loop) {
    synchronized (videoLock) {
      loops.put(Integer.valueOf(id), Boolean.valueOf(loop));
    }
  }

  @SimpleFunction(description = "True bila id video ini sedang dibisukan via "
      + "SetVideoMuted.")
  public boolean IsVideoMuted(int id) {
    synchronized (videoLock) {
      return mutedPrev.containsKey(Integer.valueOf(id));
    }
  }

  @SimpleFunction(description = "SET: Bisukan/suarakan satu id. Bisu = volume 0 "
      + "sementara (nilai lama disimpan, pulih saat unmute). Tanpa feedback.")
  public void SetVideoMuted(int id, boolean muted) {
    if (muted) {
      synchronized (videoLock) {
        if (!mutedPrev.containsKey(Integer.valueOf(id))) {
          mutedPrev.put(Integer.valueOf(id), Integer.valueOf(effVolInt(id)));
        }
      }
      applyVolId(id, 0);
    } else {
      Integer p;
      synchronized (videoLock) {
        p = mutedPrev.remove(Integer.valueOf(id));
      }
      applyVolId(id, p == null ? effVolInt(id) : p.intValue());
    }
  }

  @SimpleFunction(description = "SET: Maju video sejauh seconds DETIK "
      + "(tanpa ubah SkipSeconds). Tanpa feedback.")
  public void SetForwardVideoBy(int id, int seconds) {
    seekBySeconds(id, seconds);
  }

  @SimpleFunction(description = "SET: Mundur video sejauh seconds DETIK "
      + "(tanpa ubah SkipSeconds). Tanpa feedback.")
  public void SetBackwardVideoBy(int id, int seconds) {
    seekBySeconds(id, -seconds);
  }

  @SimpleFunction(description = "SET: Hapus SEMUA video (semua layout) + buang "
      + "semua id. Tanpa feedback.")
  public void SetClearVideos() {
    try {
      List<Integer> ids;
      synchronized (videoLock) {
        ids = new ArrayList<Integer>(heldIds);
      }
      for (int i = 0; i < ids.size(); i = i + 1) {
        try {
          stopStatic(ids.get(i).intValue());
        } catch (Exception e) {
          // abaikan per-id
        }
      }
      updateTickState();
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "Hapus id video: hentikan + lepas dari layout + lepas id "
      + "(otomatis beres-beres).")
  public void RemoveVideoId(int id) {
    stopStatic(id);
    synchronized (videoLock) {
      volumes.remove(Integer.valueOf(id));
      loops.remove(Integer.valueOf(id));
    }
    updateTickState();
  }

  // ================= header + tampilan + pack =================

  private Map<String, String> dictToMapV(YailDictionary d) {
    Map<String, String> out = new LinkedHashMap<String, String>();
    if (d == null) {
      return out;
    }
    try {
      for (Object k : d.keySet()) {
        if (k == null) {
          continue;
        }
        Object v = null;
        try {
          v = d.get(k);
        } catch (Exception e) {
          v = null;
        }
        out.put(String.valueOf(k), v == null ? "" : String.valueOf(v));
      }
    } catch (Exception e) {
      Shared.err(this, "Video", 0, "daftar header tidak terbaca");
    }
    return out;
  }

  @SimpleFunction(description = "SET: Pasang header khusus untuk satu id video "
      + "(Dictionary String ke String). Disimpan untuk mesin pemutar; header "
      + "semua id memakai SetCustomHeaderAllVideo. Id harus terdaftar (sudah Play).")
  public void SetCustomHeaderVideoById(int id, YailDictionary headers) {
    boolean held;
    synchronized (videoLock) {
      held = heldIds.contains(Integer.valueOf(id));
    }
    if (!held) {
      Shared.err(this, "Video", id, "id " + id + " belum terdaftar");
      return;
    }
    Map<String, String> m = dictToMapV(headers);
    synchronized (videoLock) {
      if (m.isEmpty()) {
        headersById.remove(Integer.valueOf(id));
      } else {
        headersById.put(Integer.valueOf(id), m);
      }
    }
  }

  @SimpleFunction(description = "SET: Pasang header khusus untuk SEMUA video "
      + "(Dictionary kosong = reset). Disimpan untuk mesin pemutar.")
  public void SetCustomHeaderAllVideo(YailDictionary headers) {
    Map<String, String> m = dictToMapV(headers);
    synchronized (videoLock) {
      headersAll = m;
    }
  }

  @SimpleFunction(description = "SET: Atur tampilan satu id: Width/Height angka "
      + "MIT (-2 Match Parent, -1 Wrap Content, positif piksel) langsung "
      + "diterapkan ke tampilan; Orientation (Auto/Portrait/Landscape) dan Fit "
      + "(Fit/Fill/Stretch) disimpan dan diterapkan mesin pemutar di Fase C. "
      + "Id harus terdaftar (sudah Play).")
  public void SetVideoView(int id, int width, int height,
      @Options(VideoOrientation.class) String orientation,
      @Options(VideoFit.class) String fit) {
    boolean held;
    synchronized (videoLock) {
      held = heldIds.contains(Integer.valueOf(id));
    }
    if (!held) {
      Shared.err(this, "Video", id, "id " + id + " belum terdaftar");
      return;
    }
    String o = orientation == null ? "Auto" : orientation.trim();
    String f = fit == null ? "Fit" : fit.trim();
    boolean oOk = "Auto".equals(o) || "Portrait".equals(o)
        || "Landscape".equals(o);
    boolean fOk = "Fit".equals(f) || "Fill".equals(f) || "Stretch".equals(f);
    if (!oOk) {
      Shared.err(this, "Video", id,
          "Orientation tidak dikenal: " + o + " (Auto/Portrait/Landscape)");
      return;
    }
    if (!fOk) {
      Shared.err(this, "Video", id,
          "Fit tidak dikenal: " + f + " (Fit/Fill/Stretch)");
      return;
    }
    synchronized (videoLock) {
      viewOrientById.put(Integer.valueOf(id), o);
      viewFitById.put(Integer.valueOf(id), f);
    }
    VideoView vv;
    synchronized (videoLock) {
      vv = views.get(Integer.valueOf(id));
    }
    if (vv != null) {
      try {
        ViewGroup.LayoutParams lp = vv.getLayoutParams();
        if (lp == null) {
          lp = new ViewGroup.LayoutParams(mit_lp(width), mit_lp(height));
        } else {
          lp.width = mit_lp(width);
          lp.height = mit_lp(height);
        }
        vv.setLayoutParams(lp);
      } catch (Exception e) {
        Shared.err(this, "Video", id, "gagal menerapkan ukuran tampilan");
      }
    }
  }

  @SimpleFunction(description = "SET: Atur kualitas preferensi YouTube global "
      + "(Auto/1080p/720p/480p/360p/AudioOnly). Disimpan untuk mesin ekstraksi "
      + "YouTube (Fase C).")
  public void SetYouTubeQuality(@Options(VideoQuality.class) String quality) {
    String q = quality == null ? "Auto" : quality.trim();
    if ("Auto".equals(q) || "1080p".equals(q) || "720p".equals(q)
        || "480p".equals(q) || "360p".equals(q) || "AudioOnly".equals(q)) {
      ytQuality = q;
    } else {
      Shared.err(this, "Video", 0,
          "Kualitas tidak dikenal: " + q
              + " (Auto/1080p/720p/480p/360p/AudioOnly)");
    }
  }

  private String videoAbi() {
    String abi = "";
    try {
      for (String abiStr : android.os.Build.SUPPORTED_ABIS) {
        if (abiStr != null && abiStr.length() > 0) {
          abi = abiStr;
          break;
        }
      }
    } catch (Exception e) {
      abi = "";
    }
    if (abi.length() == 0) {
      try {
        abi = android.os.Build.CPU_ABI;
      } catch (Exception e) {
        abi = "";
      }
    }
    String clean = abi == null ? ""
        : abi.trim().toLowerCase(java.util.Locale.US)
            .replaceAll("[^a-z0-9_-]", "-");
    return clean.length() == 0 ? "universal" : clean;
  }

  private File videoPackFile() {
    File dir = new File(context.getFilesDir(), "codec");
    try {
      if (!dir.exists()) {
        dir.mkdirs();
      }
    } catch (Exception e) {
      // abaikan, pembuatan ulang dicoba saat isReady/write
    }
    return new File(dir, "video-" + videoAbi() + ".zip");
  }

  private boolean isVideoPackReadyInternal() {
    try {
      File pf = videoPackFile();
      return pf.exists() && pf.length() > 0;
    } catch (Exception e) {
      return false;
    }
  }

  @SimpleFunction(description = "GET: True bila paket codec video sudah "
      + "terunduh di penyimpanan privat aplikasi.")
  public boolean IsVideoPackReady() {
    return isVideoPackReadyInternal();
  }

  @SimpleFunction(description = "GET: Progres unduhan paket codec video "
      + "0-100 (0 bila belum mengunduh).")
  public int GetVideoPackProgress() {
    return packProgress;
  }

  @SimpleFunction(description = "CALL: Unduh paket codec video per ABI ke "
      + "penyimpanan privat aplikasi. Hasil lewat VideoPackProgress/"
      + "VideoPackReady; gagal lewat ErrorOccurred berawalan [NET].")
  public void DownloadVideoPack() {
    new Thread(new Runnable() {
      public void run() {
        packProgress = 0;
        HttpURLConnection conn = null;
        try {
          URL url = new URL(
              "https://raw.githubusercontent.com/VB-7/MiT-File_Manager/main/codec/video-"
                  + videoAbi() + ".zip");
          conn = (HttpURLConnection) url.openConnection();
          conn.setConnectTimeout(15000);
          conn.setReadTimeout(60000);
          conn.setInstanceFollowRedirects(true);
          int code = conn.getResponseCode();
          if (code < 200 || code >= 300) {
            Shared.err(Tools_Video.this, "VideoPack", 0,
                "[NET] unduh paket codec gagal HTTP " + code);
            VideoPackReady(false, "unduh gagal HTTP " + code);
            return;
          }
          int total = conn.getContentLength();
          File dst = videoPackFile();
          InputStream in = conn.getInputStream();
          FileOutputStream out = new FileOutputStream(dst);
          try {
            byte[] buf = new byte[8192];
            int n;
            long doneL = 0;
            while ((n = in.read(buf)) > 0) {
              out.write(buf, 0, n);
              doneL = doneL + n;
              if (total > 0) {
                packProgress = (int) Math.min(100L, doneL * 100L / total);
                VideoPackProgress(packProgress, (int) doneL, total);
              }
            }
          } finally {
            try {
              out.close();
            } catch (Exception e) {
              // abaikan
            }
            try {
              in.close();
            } catch (Exception e) {
              // abaikan
            }
          }
          packProgress = 100;
          VideoPackProgress(100, total, total);
          VideoPackReady(true, dst.getAbsolutePath());
        } catch (Exception e) {
          String m = e.getMessage();
          Shared.err(Tools_Video.this, "VideoPack", 0,
              "[NET] unduh paket codec gagal: "
                  + (m == null ? "jaringan" : m));
          VideoPackReady(false, m == null ? "unduh gagal" : m);
        } finally {
          if (conn != null) {
            try {
              conn.disconnect();
            } catch (Exception e) {
              // abaikan
            }
          }
        }
      }
    }).start();
  }

  // ================= pengaturan =================

  @SimpleProperty(description = "Jeda event VideoProgressChanged dalam milidetik (default 500). "
      + "Lagu 3 menit = 360 event; HP kentang naikkan ke 1000.",
      category = PropertyCategory.BEHAVIOR)
  public int ProgressInterval() {
    return progressInterval;
  }

  @DesignerProperty(editorType = PropertyTypeConstants.PROPERTY_TYPE_INTEGER,
      defaultValue = "500")
  @SimpleProperty(category = PropertyCategory.BEHAVIOR)
  public void ProgressInterval(int interval) {
    progressInterval = interval <= 0 ? 500 : interval;
    updateTickState();
  }

  @SimpleProperty(description = "Lompatan Maju/Mundur + double-tap dalam DETIK (bukan ms). "
      + "Default 10. Untuk lompatan sekali-sekali pakai SetForwardVideoBy/SetBackwardVideoBy.",
      category = PropertyCategory.BEHAVIOR)
  public int SkipSeconds() {
    return skipSeconds;
  }

  @DesignerProperty(editorType = PropertyTypeConstants.PROPERTY_TYPE_INTEGER,
      defaultValue = "10")
  @SimpleProperty(category = PropertyCategory.BEHAVIOR)
  public void SkipSeconds(int seconds) {
    skipSeconds = seconds <= 0 ? 10 : seconds;
  }

  @SimpleProperty(description = "Tampilkan kontrol bawaan video (ada tombol play + geser bawaan). "
      + "Default true. Matikan bila pakai slider sendiri (bisa rebutan).",
      category = PropertyCategory.BEHAVIOR)
  public boolean ShowVideoController() {
    return showVideoController;
  }

  @DesignerProperty(editorType = PropertyTypeConstants.PROPERTY_TYPE_BOOLEAN,
      defaultValue = "True")
  @SimpleProperty(category = PropertyCategory.BEHAVIOR)
  public void ShowVideoController(boolean show) {
    showVideoController = show;
  }

  @SimpleProperty(description = "Loop global (default false). Id yang sudah diatur via "
      + "SetVideoLooping memakai nilainya sendiri.",
      category = PropertyCategory.BEHAVIOR)
  public boolean VideoLooping() {
    return videoLooping;
  }

  @DesignerProperty(editorType = PropertyTypeConstants.PROPERTY_TYPE_BOOLEAN,
      defaultValue = "False")
  @SimpleProperty(category = PropertyCategory.BEHAVIOR)
  public void VideoLooping(boolean loop) {
    videoLooping = loop;
  }

  @SimpleProperty(description = "Volume global 0-100 (default 100, awal semua id). Id yang "
      + "sudah diatur via SetVideoVolume memakai nilainya sendiri. Bisu sementara via "
      + "SetVideoMuted.",
      category = PropertyCategory.BEHAVIOR)
  public int MediaVolume() {
    return mediaVolume;
  }

  @DesignerProperty(editorType = PropertyTypeConstants.PROPERTY_TYPE_INTEGER,
      defaultValue = "100")
  @SimpleProperty(category = PropertyCategory.BEHAVIOR)
  public void MediaVolume(int volume) {
    if (volume < 0) {
      volume = 0;
    }
    if (volume > 100) {
      volume = 100;
    }
    mediaVolume = volume;
    try {
      ArrayList<Integer> keys;
      synchronized (videoLock) {
        keys = new ArrayList<Integer>(mps.keySet());
      }
      for (int i = 0; i < keys.size(); i = i + 1) {
        int vid = keys.get(i).intValue();
        Integer mo;
        synchronized (videoLock) {
          mo = mutedPrev.get(Integer.valueOf(vid));
        }
        if (mo == null) {
          applyVolId(vid, effVolInt(vid));
        }
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleProperty(description = "Double-tap video: kiri = mundur, kanan = maju, "
      + "tengah = pause/resume. Default false (matikan perilaku tak terduga; "
      + "nyalakan bila butuh).",
      category = PropertyCategory.BEHAVIOR)
  public boolean DoubleTapSeek() {
    return doubleTapSeek;
  }

  @DesignerProperty(editorType = PropertyTypeConstants.PROPERTY_TYPE_BOOLEAN,
      defaultValue = "False")
  @SimpleProperty(category = PropertyCategory.BEHAVIOR)
  public void DoubleTapSeek(boolean enabled) {
    doubleTapSeek = enabled;
  }

  // ================= events =================

  @SimpleEvent(description = "Video mulai main: id + durasi (ms) diketahui.")
  public void VideoStarted(int id, int duration) {
    Shared.fire(this, "VideoStarted",
        Integer.valueOf(id), Integer.valueOf(duration));
  }

  @SimpleEvent(description = "Progres video berubah: id + posisi + durasi (ms) + persen 0-100.")
  public void VideoProgressChanged(int id, int position, int duration, int percent) {
    Shared.fire(this, "VideoProgressChanged",
        Integer.valueOf(id), Integer.valueOf(position), Integer.valueOf(duration),
        Integer.valueOf(percent));
  }

  @SimpleEvent(description = "Video selesai (tidak loop). Putar lagi via PlayVideoIn.")
  public void VideoFinished(int id) {
    Shared.fire(this, "VideoFinished", Integer.valueOf(id));
  }

  @SimpleEvent(description = "Progres unduhan paket codec video: percent "
      + "(0-100) + bytesDone + bytesTotal.")
  public void VideoPackProgress(int percent, int bytesDone, int bytesTotal) {
    Shared.fire(this, "VideoPackProgress",
        Integer.valueOf(percent), Integer.valueOf(bytesDone),
        Integer.valueOf(bytesTotal));
  }

  @SimpleEvent(description = "Unduhan paket codec video selesai/gagal: "
      + "success + message.")
  public void VideoPackReady(boolean success, String message) {
    Shared.fire(this, "VideoPackReady",
        Boolean.valueOf(success), message);
  }

  @SimpleEvent(description = "SATU-SATUNYA error Tools_Video. component = nama operasi "
      + "(isi dengan OpVideo untuk if). Contoh: jika component = OpVideo "
      + "maka tampilkan message.")
  public void ErrorOccurred(String component, int id, String message) {
    Shared.fire(this, "ErrorOccurred",
        component, Integer.valueOf(id), message);
  }

  @SimpleProperty(description = "Nama operasi Video untuk if di ErrorOccurred. Contoh: "
      + "colok ke perbandingan = dengan component dari event ErrorOccurred.",
      category = PropertyCategory.BEHAVIOR)
  public String OpVideo() {
    return "Video";
  }

  @SimpleFunction(description = "Fallback polling untuk event ErrorOccurred: pesan error "
      + "terakhir operasi ini (teks kosong bila belum ada). Isi operation dengan blok OpVideo.")
  public String LastError(String operation) {
    return Shared.lastError(operation);
  }

  // ================= destroy =================

  public void onDestroy() {
    try {
      if (mediaTicks != null) {
        mediaTicks.removeCallbacks(mediaTick);
      }
    } catch (Exception e) {
      // abaikan
    }
    try {
      ArrayList<Integer> keys;
      synchronized (videoLock) {
        keys = new ArrayList<Integer>(heldIds);
      }
      for (int i = 0; i < keys.size(); i = i + 1) {
        stopStatic(keys.get(i).intValue());
      }
    } catch (Exception e) {
      // abaikan
    }
  }
}
