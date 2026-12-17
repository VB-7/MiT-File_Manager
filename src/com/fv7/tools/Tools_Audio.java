package com.fv7.tools;

import android.app.Activity;
import android.content.Context;
import android.media.MediaPlayer;
import android.app.Notification;
import android.app.NotificationManager;
import android.media.AudioManager;
import android.os.Handler;

import com.google.appinventor.components.annotations.DesignerComponent;
import com.google.appinventor.components.annotations.DesignerProperty;
import com.google.appinventor.components.annotations.PropertyCategory;
import com.google.appinventor.components.annotations.SimpleEvent;
import com.google.appinventor.components.annotations.SimpleFunction;
import com.google.appinventor.components.annotations.SimpleObject;
import com.google.appinventor.components.annotations.SimpleProperty;
import com.google.appinventor.components.annotations.UsesPermissions;
import com.google.appinventor.components.common.ComponentCategory;
import com.google.appinventor.components.common.PropertyTypeConstants;
import com.google.appinventor.components.runtime.AndroidNonvisibleComponent;
import com.google.appinventor.components.runtime.ComponentContainer;
import com.google.appinventor.components.runtime.EventDispatcher;
import com.google.appinventor.components.runtime.OnDestroyListener;
import com.fv7.tools.helpers.NativePack;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.lang.reflect.Method;

@UsesPermissions("android.permission.INTERNET")
@DesignerComponent(
    version = 2,
    description = "Tools_Audio V2: putar BANYAK audio ber-id (background, tanpa tampilan), "
        + "kontrol pause/resume/seek/maju/mundur, loop, volume, kecepatan, notifikasi media, "
        + "dan pack native opsional. Satu id = satu audio, bisa jalan bareng. Id dikelola "
        + "CreateUniqueIdAudio (atau CreateUniqueId Tools_Base). Streaming URL butuh izin "
        + "INTERNET (otomatis dibawa). Format umum jalan tanpa pack; format butuh pack "
        + "gagal [CODEC] sampai DownloadAudioPack. Konvensi: Is = boolean ber-plug, "
        + "Get/Create = ber-plug, Set = statement; gagal via ErrorOccurred + LastError(OpAudio).",
    category = ComponentCategory.EXTENSION,
    nonVisible = true,
    androidMinSdk = 21,
    iconName = "aiwebres/tools_audio.jpg",
    helpUrl = "https://github.com/VB-7/MiT-File_Manager")
@SimpleObject(external = true)
public class Tools_Audio extends AndroidNonvisibleComponent
    implements OnDestroyListener {

  private final Context context;
  private final Activity activity;

  private int progressInterval = 500;
  private int skipSeconds = 10;
  private boolean audioLooping = false;
  private int mediaVolume = 100;
  private final Map<Integer, Integer> volumes =
      new HashMap<Integer, Integer>();
  private final Map<Integer, Boolean> loops =
      new HashMap<Integer, Boolean>();
  private final Map<Integer, Float> speeds =
      new HashMap<Integer, Float>();

  private static final Map<Integer, MediaPlayer> players =
      new LinkedHashMap<Integer, MediaPlayer>();
  private static final Map<Integer, Boolean> heldIds =
      new LinkedHashMap<Integer, Boolean>();
  private volatile int lastTouchedId = -1;
  private final Map<Integer, AudioManager.OnAudioFocusChangeListener> focusListeners =
      new HashMap<Integer, AudioManager.OnAudioFocusChangeListener>();
  private final Map<Integer, Boolean> focusAutoResume =
      new HashMap<Integer, Boolean>();
  private final java.util.Set<Integer> notifShown =
      new java.util.HashSet<Integer>();
  private final Map<Integer, String> notifTitles = new HashMap<Integer, String>();
  private final Map<Integer, String> notifDescs = new HashMap<Integer, String>();
  private final Map<Integer, Integer> notifColors = new HashMap<Integer, Integer>();
  private final Map<Integer, Integer> notifProgress = new HashMap<Integer, Integer>();
  private static volatile int packProgress = -1;
  private static volatile boolean packLoaded = false;
  private static volatile ClassLoader packLoader = null;
  private static volatile String packError = "";
  private static final java.util.Set<Integer> transcodingIds =
      new java.util.HashSet<Integer>();
  private static final String AUDIO_SHA1_ARM64 =
      "63ba796b1dec5e911edeb31daaad4f6ef4b739be";
  private static final String AUDIO_SHA1_ARMEABI =
      "f8d4cbf14392a33374e665748cd64e942c22b6e6";
  private static final String[] AUDIO_LOAD_FIRST = {"libc++_shared"};
  private static final String[] AUDIO_LOAD_LAST =
      {"libffmpegkit", "libffmpegkit_abidetect"};
  private static final java.util.Set<String> EXOTIC_EXT = new HashSet<String>();
  static {
    EXOTIC_EXT.add("wma"); EXOTIC_EXT.add("ape"); EXOTIC_EXT.add("ac3");
    EXOTIC_EXT.add("dts"); EXOTIC_EXT.add("tta"); EXOTIC_EXT.add("alac");
    EXOTIC_EXT.add("mka");
  }
  private static final Map<Integer, Boolean> readies =
      new HashMap<Integer, Boolean>();
  private static final Object audioLock = new Object();
  private static Handler mediaTicks = null;

  private final Runnable mediaTick = new Runnable() {
    public void run() {
      try {
        ArrayList<Integer> keys;
        synchronized (audioLock) {
          keys = new ArrayList<Integer>(players.keySet());
        }
        for (int i = 0; i < keys.size(); i = i + 1) {
          int aid = keys.get(i).intValue();
          try {
            MediaPlayer mp;
            boolean ready;
            synchronized (audioLock) {
              mp = players.get(Integer.valueOf(aid));
              Boolean r = readies.get(Integer.valueOf(aid));
              ready = r != null && r.booleanValue();
            }
            if (mp != null && ready && mp.isPlaying()) {
              int pos = mp.getCurrentPosition();
              int dur = mp.getDuration();
              int pct = dur > 0 ? (int) Math.min(100L, pos * 100L / dur) : 0;
              AudioProgressChanged(aid, pos, dur, pct);
              updateAudioNotificationProgress(aid, pct);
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

  public Tools_Audio(ComponentContainer container) {
    super(container.$form());
    this.context = container.$context();
    this.activity = container.$context();
  }

  private void updateTickState() {
    try {
      boolean need = false;
      try {
        synchronized (audioLock) {
          for (Map.Entry<Integer, MediaPlayer> en : players.entrySet()) {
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
      synchronized (audioLock) {
        if (mediaTicks == null) {
          try {
            mediaTicks = new Handler(context.getMainLooper());
          } catch (Exception e) {
            return;
          }
        }
        mediaTicks.removeCallbacks(mediaTick);
        if (need) {
          int every = progressInterval > 0 ? progressInterval : 500;
          mediaTicks.postDelayed(mediaTick, every);
        }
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

  private float effVolFloat(int id) {
    Integer o;
    synchronized (audioLock) {
      o = volumes.get(Integer.valueOf(id));
    }
    return volFloatV(o == null ? mediaVolume : o.intValue());
  }

  private boolean effLoop(int id) {
    Boolean o;
    synchronized (audioLock) {
      o = loops.get(Integer.valueOf(id));
    }
    return o == null ? audioLooping : o.booleanValue();
  }

  private void applySpeed(int id, MediaPlayer mp) {
    try {
      if (android.os.Build.VERSION.SDK_INT < 23) {
        return;
      }
      Float s;
      synchronized (audioLock) {
        s = speeds.get(Integer.valueOf(id));
      }
      if (s != null && mp != null) {
        try {
          mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(s.floatValue()));
        } catch (Exception e) {
          // abaikan
        }
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  private void abandonAudioFocus(int id) {
    AudioManager.OnAudioFocusChangeListener lis;
    synchronized (audioLock) {
      lis = focusListeners.remove(Integer.valueOf(id));
      focusAutoResume.remove(Integer.valueOf(id));
    }
    if (lis != null) {
      try {
        AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
          am.abandonAudioFocus(lis);
        }
      } catch (Exception e) {
        android.util.Log.e("ToolsAudio", "abandon focus gagal", e);
      }
    }
  }

  private void requestAudioFocusFor(final int id) {
    try {
      final AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
      if (am == null) {
        return;
      }
      synchronized (audioLock) {
        if (focusListeners.containsKey(Integer.valueOf(id))) {
          return;
        }
      }
      AudioManager.OnAudioFocusChangeListener lis =
          new AudioManager.OnAudioFocusChangeListener() {
            public void onAudioFocusChange(int change) {
              try {
                MediaPlayer mp;
                boolean ready;
                synchronized (audioLock) {
                  mp = players.get(Integer.valueOf(id));
                  Boolean r = readies.get(Integer.valueOf(id));
                  ready = r != null && r.booleanValue();
                }
                if (mp == null || !ready) {
                  return;
                }
                if (change == AudioManager.AUDIOFOCUS_LOSS) {
                  synchronized (audioLock) {
                    focusAutoResume.put(Integer.valueOf(id), Boolean.FALSE);
                  }
                  if (mp.isPlaying()) {
                    mp.pause();
                  }
                  updateTickState();
                } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                    || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                  boolean was = false;
                  try { was = mp.isPlaying(); } catch (Exception e) { was = false; }
                  synchronized (audioLock) {
                    focusAutoResume.put(Integer.valueOf(id), Boolean.valueOf(was));
                  }
                  if (was) {
                    mp.pause();
                  }
                  updateTickState();
                } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
                  Boolean ar;
                  synchronized (audioLock) {
                    ar = focusAutoResume.remove(Integer.valueOf(id));
                  }
                  if (ar != null && ar.booleanValue()) {
                    try { mp.start(); } catch (Exception e) { android.util.Log.e("ToolsAudio", "resume focus gagal", e); }
                    updateTickState();
                  }
                }
              } catch (Exception e) {
                android.util.Log.e("ToolsAudio", "focus change gagal", e);
              }
            }
          };
      synchronized (audioLock) {
        focusListeners.put(Integer.valueOf(id), lis);
      }
      am.requestAudioFocus(lis, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
    } catch (Exception e) {
      android.util.Log.e("ToolsAudio", "request focus gagal", e);
    }
  }

  private void ensureAudioChannel(NotificationManager nm) {
    try {
      if (android.os.Build.VERSION.SDK_INT >= 26) {
        android.app.NotificationChannel ch = nm.getNotificationChannel("tools_audio");
        if (ch == null) {
          nm.createNotificationChannel(new android.app.NotificationChannel(
              "tools_audio", "Audio", NotificationManager.IMPORTANCE_LOW));
        }
      }
    } catch (Exception e) {
      android.util.Log.e("ToolsAudio", "channel notifikasi gagal", e);
    }
  }

  private void postAudioNotification(int id) {
    try {
      NotificationManager nm = (NotificationManager)
          context.getSystemService(Context.NOTIFICATION_SERVICE);
      if (nm == null) {
        return;
      }
      ensureAudioChannel(nm);
      String title;
      String desc;
      Integer col;
      Integer pct;
      synchronized (audioLock) {
        title = notifTitles.get(Integer.valueOf(id));
        desc = notifDescs.get(Integer.valueOf(id));
        col = notifColors.get(Integer.valueOf(id));
        pct = notifProgress.get(Integer.valueOf(id));
      }
      Notification.Builder b;
      if (android.os.Build.VERSION.SDK_INT >= 26) {
        b = new Notification.Builder(context, "tools_audio");
      } else {
        b = new Notification.Builder(context);
      }
      try {
        int icon = context.getApplicationInfo().icon;
        if (icon != 0) {
          b.setSmallIcon(icon);
        }
      } catch (Exception e) {
        android.util.Log.e("ToolsAudio", "ikon notifikasi gagal", e);
      }
      b.setContentTitle(title == null ? "Audio " + id : title);
      b.setContentText(desc == null ? "" : desc);
      b.setOngoing(true);
      if (col != null) {
        try { b.setColor(col.intValue()); } catch (Exception e) { android.util.Log.e("ToolsAudio", "warna notifikasi gagal", e); }
      }
      b.setProgress(100, pct == null ? 0 : pct.intValue(), false);
      try { b.setStyle(new Notification.MediaStyle()); } catch (Exception e) { android.util.Log.e("ToolsAudio", "style notifikasi gagal", e); }
      nm.notify(700000 + id, b.build());
    } catch (Exception e) {
      android.util.Log.e("ToolsAudio", "pasang notifikasi gagal", e);
    }
  }

  private void updateAudioNotificationProgress(int id, int pct) {
    boolean shown;
    synchronized (audioLock) {
      shown = notifShown.contains(Integer.valueOf(id));
      if (shown) {
        notifProgress.put(Integer.valueOf(id), Integer.valueOf(pct));
      }
    }
    if (shown) {
      postAudioNotification(id);
    }
  }

  private void cancelAudioNotification(int id) {
    synchronized (audioLock) {
      notifShown.remove(Integer.valueOf(id));
    }
    try {
      NotificationManager nm = (NotificationManager)
          context.getSystemService(Context.NOTIFICATION_SERVICE);
      if (nm != null) {
        nm.cancel(700000 + id);
      }
    } catch (Exception e) {
      android.util.Log.e("ToolsAudio", "turunkan notifikasi gagal", e);
    }
  }

  private void stopInternal(int id) {
    cancelAudioNotification(id);
    abandonAudioFocus(id);
    MediaPlayer mp;
    synchronized (audioLock) {
      mp = players.remove(Integer.valueOf(id));
      readies.remove(Integer.valueOf(id));
      transcodingIds.remove(Integer.valueOf(id));
    }
    if (mp != null) {
      try { mp.stop(); } catch (Exception e) { android.util.Log.e("ToolsAudio", "stop gagal", e); }
      try { mp.reset(); } catch (Exception e) { android.util.Log.e("ToolsAudio", "reset gagal", e); }
      try { mp.release(); } catch (Exception e) { android.util.Log.e("ToolsAudio", "release gagal", e); }
    }
  }

  /** Hentikan + lepas id. Dipakai komponen + Tools_Base RemoveAudioId. */
  public static void stopStatic(int id) {
    MediaPlayer mp;
    synchronized (audioLock) {
      mp = players.remove(Integer.valueOf(id));
      readies.remove(Integer.valueOf(id));
      heldIds.remove(Integer.valueOf(id));
      transcodingIds.remove(Integer.valueOf(id));
    }
    if (mp != null) {
      try { mp.stop(); } catch (Exception e) { android.util.Log.e("ToolsAudio", "stop gagal", e); }
      try { mp.reset(); } catch (Exception e) { android.util.Log.e("ToolsAudio", "reset gagal", e); }
      try { mp.release(); } catch (Exception e) { android.util.Log.e("ToolsAudio", "release gagal", e); }
    }
  }

  @SimpleFunction(description = "Putar audio ber-ID (background, tanpa tampilan). "
      + "Beberapa audio dapat berjalan bersamaan (satu ID untuk satu audio). Path: file "
      + "(/Download/... atau absolut apa adanya), file:/// absolut, content:// langsung, "
      + "atau URL http(s) termasuk HLS .m3u8 (izin INTERNET otomatis dibawa). "
      + "UniqueId dari CreateUniqueIdAudio atau CreateUniqueId Tools_Base. "
      + "ID yang masih berbunyi tidak dapat dipakai ulang (hentikan/jeda dulu). "
      + "Stop lalu Play berarti mulai dari awal. Meminta audio focus (STREAM_MUSIC); "
      + "fokus hilang permanen = dijeda, hilang sementara = dijeda lalu lanjut sendiri. "
      + "Format butuh pack tanpa pack gagal [CODEC]. Sukses via AudioStarted; "
      + "gagal via ErrorOccurred dan LastError(OpAudio).")
  public void PlayAudio(final int id, final String path) {
    if (id < 1) {
      Shared.err(this, "Audio", id, "id harus >= 1 (pakai CreateUniqueIdAudio)");
      return;
    }
    synchronized (audioLock) {
      if (players.containsKey(Integer.valueOf(id))) {
        Shared.err(this, "Audio", id, "ID " + id + " masih berbunyi (tunggu selesai / Pause / Stop dulu)");
        return;
      }
      heldIds.put(Integer.valueOf(id), Boolean.TRUE);
    }
    lastTouchedId = id;
    stopInternal(id);
    requestAudioFocusFor(id);
    try {
      form.runOnUiThread(new Runnable() {
        public void run() {
          final MediaPlayer mp = new MediaPlayer();
          String sa = Shared.clean(path);
          String kind = "file";
          String ext = Shared.extensionOf(sa);
          try {
            if (sa.length() == 0) {
              Shared.err(Tools_Audio.this, "Audio", id, "[FILE] path kosong");
              return;
            }
            if (sa.regionMatches(true, 0, "http", 0, 4)) {
              kind = "http";
              mp.setDataSource(sa);
            } else if (Shared.isContentUri(sa)) {
              kind = "content";
              android.net.Uri uu = android.net.Uri.parse(sa);
              try {
                context.getContentResolver().takePersistableUriPermission(uu,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
              } catch (Exception e) {
                android.util.Log.e("ToolsAudio", "persistable uri gagal", e);
              }
              mp.setDataSource(context, uu);
            } else {
              if (EXOTIC_EXT.contains(ext)) {
                if (!isAudioPackReadyInternal()) {
                  Shared.err(Tools_Audio.this, "Audio", id,
                      "[CODEC] format " + ext + " butuh pack, panggil DownloadAudioPack");
                  return;
                }
                File srcFile = resolveAudioFile(sa, id);
                if (srcFile == null) {
                  try { mp.release(); } catch (Exception e) { /* abaikan */ }
                  return;
                }
                try { mp.release(); } catch (Exception e) { /* abaikan */ }
                playExoticAudio(id, srcFile, ext);
                return;
              }
              if (sa.startsWith("file://")) {
                kind = "file";
                File ff = Shared.resolveRooted(sa);
                if (ff == null || !ff.exists()) {
                  Shared.err(Tools_Audio.this, "Audio", id, "[FILE] file tidak ada: " + sa);
                  return;
                }
                mp.setDataSource(ff.getAbsolutePath());
              } else if (Shared.isAssetPath(sa)) {
                kind = "asset";
                android.content.res.AssetFileDescriptor afd =
                    context.getAssets().openFd(Shared.assetName(sa));
                try {
                  mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
                } finally {
                  try { afd.close(); } catch (Exception e) { android.util.Log.e("ToolsAudio", "tutup asset gagal", e); }
                }
              } else {
                kind = "file";
                File f = Shared.resolveRooted(sa);
                if (f == null || !f.exists()) {
                  Shared.err(Tools_Audio.this, "Audio", id, "[FILE] file tidak ada: " + sa);
                  return;
                }
                mp.setDataSource(f.getAbsolutePath());
              }
            }
            synchronized (audioLock) {
              players.put(Integer.valueOf(id), mp);
              readies.put(Integer.valueOf(id), Boolean.valueOf(false));
            }
            final int fId = id;
            final String fKind = kind;
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
              public void onPrepared(MediaPlayer p) {
                synchronized (audioLock) {
                  if (players.get(Integer.valueOf(fId)) != p) {
                    return;
                  }
                  readies.put(Integer.valueOf(fId), Boolean.valueOf(true));
                }
                lastTouchedId = fId;
                try {
                  p.setLooping(effLoop(fId));
                  float v = effVolFloat(fId);
                  p.setVolume(v, v);
                  applySpeed(fId, p);
                } catch (Exception e) {
                  android.util.Log.e("ToolsAudio", "atur prepared gagal", e);
                }
                int dur = 0;
                try {
                  dur = p.getDuration();
                  p.start();
                } catch (Exception e) {
                  android.util.Log.e("ToolsAudio", "start gagal", e);
                }
                if (dur < 0) { dur = 0; }
                AudioStarted(fId, dur);
                updateTickState();
              }
            });
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
              public void onCompletion(MediaPlayer p) {
                synchronized (audioLock) {
                  if (players.get(Integer.valueOf(fId)) != p) {
                    return;
                  }
                }
                if (effLoop(fId)) {
                  try { p.start(); } catch (Exception e) { android.util.Log.e("ToolsAudio", "loop ulang gagal", e); }
                  return;
                }
                stopInternal(fId);
                AudioFinished(fId);
                updateTickState();
              }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
              public boolean onError(MediaPlayer p, int what, int extra) {
                synchronized (audioLock) {
                  if (players.get(Integer.valueOf(fId)) != p) {
                    return true;
                  }
                }
                stopInternal(fId);
                if ("http".equals(fKind)) {
                  Shared.err(Tools_Audio.this, "Audio", fId,
                      "[NET] streaming gagal (what=" + what + ", extra=" + extra + ")");
                } else if ("content".equals(fKind) || "asset".equals(fKind)) {
                  Shared.err(Tools_Audio.this, "Audio", fId,
                      "[FILE] sumber tidak terbaca (what=" + what + ", extra=" + extra + ")");
                } else {
                  Shared.err(Tools_Audio.this, "Audio", fId,
                      "[CODEC] format tidak didukung / file rusak (what=" + what + ", extra=" + extra + ")");
                }
                updateTickState();
                return true;
              }
            });
            mp.prepareAsync();
          } catch (Exception e) {
            String m = e.getMessage();
            if ("http".equals(kind)) {
              Shared.err(Tools_Audio.this, "Audio", id, "[NET] " + (m == null ? "streaming gagal" : m));
            } else if ("content".equals(kind) || "asset".equals(kind)) {
              Shared.err(Tools_Audio.this, "Audio", id, "[FILE] " + (m == null ? "sumber tidak terbaca" : m));
            } else {
              Shared.err(Tools_Audio.this, "Audio", id, "[CODEC] " + (m == null ? "audio gagal diputar" : m));
            }
          }
        }
      });
    } catch (Exception e) {
      String m = e.getMessage();
      Shared.err(this, "Audio", id, m == null ? "audio gagal diputar" : m);
    }
  }

  @SimpleFunction(description = "SET: Jeda audio yang sedang bunyi. Tanpa feedback. "
      + "Cek status via IsAudioPaused.")
  public void PauseAudio(int id) {
    try {
      MediaPlayer mp;
      boolean ready;
      synchronized (audioLock) {
        mp = players.get(Integer.valueOf(id));
        Boolean r = readies.get(Integer.valueOf(id));
        ready = r != null && r.booleanValue();
      }
      if (mp != null && ready && mp.isPlaying()) {
        mp.pause();
        updateTickState();
      } else {
      }
    } catch (Exception e) {
      String m = e.getMessage();
    }
  }

  @SimpleFunction(description = "SET: Lanjutkan audio yang dijeda. Tanpa feedback. "
      + "Cek status via IsAudioPaused.")
  public void ResumeAudio(int id) {
    try {
      MediaPlayer mp;
      boolean ready;
      synchronized (audioLock) {
        mp = players.get(Integer.valueOf(id));
        Boolean r = readies.get(Integer.valueOf(id));
        ready = r != null && r.booleanValue();
      }
      if (mp != null && ready && !mp.isPlaying()) {
        mp.start();
        updateTickState();
      } else {
      }
    } catch (Exception e) {
      String m = e.getMessage();
    }
  }

  @SimpleFunction(description = "SET: Hentikan audio (posisi kembali ke 0, tanpa event). "
      + "Putar lagi via PlayAudio (mulai dari awal). Cek via IsAudioIdActive.")
  public void StopAudio(int id) {
    try {
      boolean has;
      synchronized (audioLock) {
        has = players.containsKey(Integer.valueOf(id));
      }
      if (has) {
        stopInternal(id);
        updateTickState();
      } else {
      }
    } catch (Exception e) {
      String m = e.getMessage();
    }
  }

  @SimpleFunction(description = "SET: Lompat audio ke posisi milidetik. Bisa dipasang ke "
      + "Slider. Tanpa feedback.")
  public void SetSeekAudio(int id, int position) {
    try {
      MediaPlayer mp;
      boolean ready;
      synchronized (audioLock) {
        mp = players.get(Integer.valueOf(id));
        Boolean r = readies.get(Integer.valueOf(id));
        ready = r != null && r.booleanValue();
      }
      if (mp != null && ready) {
        mp.seekTo(position < 0 ? 0 : position);
      } else {
      }
    } catch (Exception e) {
      String m = e.getMessage();
    }
  }

  private void seekBySeconds(int id, int seconds) {
    try {
      MediaPlayer mp;
      boolean ready;
      synchronized (audioLock) {
        mp = players.get(Integer.valueOf(id));
        Boolean r = readies.get(Integer.valueOf(id));
        ready = r != null && r.booleanValue();
      }
      if (mp != null && ready) {
        int pos = mp.getCurrentPosition();
        int dur = 0;
        try {
          dur = mp.getDuration();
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
        mp.seekTo(np);
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "SET: Maju audio sejauh SkipSeconds DETIK. "
      + "Tanpa feedback.")
  public void ForwardAudio(int id) {
    seekBySeconds(id, skipSeconds);
  }

  @SimpleFunction(description = "SET: Maju audio sejauh seconds DETIK "
      + "(tanpa ubah SkipSeconds). Tanpa feedback.")
  public void SetForwardAudioBy(int id, int seconds) {
    seekBySeconds(id, seconds);
  }

  @SimpleFunction(description = "SET: Mundur audio sejauh SkipSeconds DETIK. "
      + "Tanpa feedback.")
  public void BackwardAudio(int id) {
    seekBySeconds(id, -skipSeconds);
  }

  @SimpleFunction(description = "SET: Mundur audio sejauh seconds DETIK "
      + "(tanpa ubah SkipSeconds). Tanpa feedback.")
  public void SetBackwardAudioBy(int id, int seconds) {
    seekBySeconds(id, -seconds);
  }

  @SimpleFunction(description = "Posisi audio sekarang dalam milidetik. 0 bila belum siap.")
  public int GetAudioPosition(int id) {
    try {
      synchronized (audioLock) {
        MediaPlayer mp = players.get(Integer.valueOf(id));
        Boolean r = readies.get(Integer.valueOf(id));
        if (mp != null && r != null && r.booleanValue()) {
          return mp.getCurrentPosition();
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    return 0;
  }

  @SimpleFunction(description = "Durasi audio dalam milidetik. 0 bila belum siap.")
  public int GetAudioDuration(int id) {
    try {
      synchronized (audioLock) {
        MediaPlayer mp = players.get(Integer.valueOf(id));
        Boolean r = readies.get(Integer.valueOf(id));
        if (mp != null && r != null && r.booleanValue()) {
          int d = mp.getDuration();
          return d < 0 ? 0 : d;
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    return 0;
  }

  // ================= ID =================

  @SimpleFunction(description = "ID audio unik acak (siap pakai ke PlayAudio). "
      + "Hasil tidak otomatis tersimpan.")
  public int CreateUniqueIdAudio() {
    return Ids.randomId();
  }

  @SimpleFunction(description = "ID unik acak yang dibandingkan dulu dengan daftar "
      + "ID audio tersimpan. Hasil tidak disimpan.")
  public int CreateSuggestedUniqueIdAudio() {
    java.util.HashSet<Integer> taken = new java.util.HashSet<Integer>();
    synchronized (audioLock) {
      taken.addAll(heldIds.keySet());
    }
    int id = Ids.randomId();
    while (taken.contains(Integer.valueOf(id))) {
      id = Ids.randomId();
    }
    return id;
  }

  @SimpleFunction(description = "Semua ID audio yang dipegang (urut pembuatan, "
      + "indeks 1 = pertama dibuat).")
  public List<Integer> GetListUniqueIdsAudio() {
    synchronized (audioLock) {
      return new ArrayList<Integer>(heldIds.keySet());
    }
  }

  @SimpleFunction(description = "ID audio yang terakhir disentuh (dibuat atau "
      + "di-start). -1 bila kosong.")
  public int GetCurrentActiveIdAudio() {
    synchronized (audioLock) {
      if (heldIds.isEmpty()) {
        return -1;
      }
      if (heldIds.containsKey(Integer.valueOf(lastTouchedId))) {
        return lastTouchedId;
      }
      Integer last = null;
      for (Integer k : heldIds.keySet()) {
        last = k;
      }
      return last == null ? -1 : last.intValue();
    }
  }

  @SimpleFunction(description = "ID indeks 1 = pertama dibuat. -1 bila kosong.")
  public int GetFirstUniqueIdAudio() {
    synchronized (audioLock) {
      for (Integer k : heldIds.keySet()) {
        return k.intValue();
      }
      return -1;
    }
  }

  @SimpleFunction(description = "ID yang dibuat tepat sebelum ID ini. "
      + "-1 bila tidak ada.")
  public int GetPreviousUniqueIdAudio(int id) {
    synchronized (audioLock) {
      Integer prev = null;
      for (Integer k : heldIds.keySet()) {
        if (k.intValue() == id) {
          return prev == null ? -1 : prev.intValue();
        }
        prev = k;
      }
      return -1;
    }
  }

  @SimpleFunction(description = "True bila ID audio ini terdaftar (tetap aktif walau "
      + "dijeda, berhenti, selesai, atau error). False = belum ada / sudah dihapus.")
  public boolean IsAudioIdActive(int id) {
    synchronized (audioLock) {
      return heldIds.containsKey(Integer.valueOf(id));
    }
  }

  @SimpleFunction(description = "True bila id audio ini sedang dijeda (Pause tapi "
      + "belum Stop/selesai). False = bunyi/berhenti/belum ada.")
  public boolean IsAudioPaused(int id) {
    try {
      synchronized (audioLock) {
        MediaPlayer mp = players.get(Integer.valueOf(id));
        Boolean r = readies.get(Integer.valueOf(id));
        return mp != null && r != null && r.booleanValue() && !mp.isPlaying();
      }
    } catch (Exception e) {
      return false;
    }
  }

  @SimpleFunction(description = "Volume khusus satu id (0-100). = volume global "
      + "bila belum diatur via SetAudioVolume.")
  public int GetAudioVolume(int id) {
    synchronized (audioLock) {
      Integer o = volumes.get(Integer.valueOf(id));
      if (o != null) {
        return o.intValue();
      }
    }
    return mediaVolume;
  }

  @SimpleFunction(description = "SET: Volume khusus satu id (0-100). Menimpa "
      + "volume global untuk id ini. Tanpa feedback.")
  public void SetAudioVolume(int id, int volume) {
    if (volume < 0) {
      volume = 0;
    }
    if (volume > 100) {
      volume = 100;
    }
    synchronized (audioLock) {
      volumes.put(Integer.valueOf(id), Integer.valueOf(volume));
    }
    try {
      MediaPlayer mp;
      synchronized (audioLock) {
        mp = players.get(Integer.valueOf(id));
      }
      if (mp != null) {
        float v = effVolFloat(id);
        mp.setVolume(v, v);
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "Loop khusus satu id. = loop global bila belum "
      + "diatur via SetAudioLooping.")
  public boolean IsAudioLooping(int id) {
    synchronized (audioLock) {
      Boolean o = loops.get(Integer.valueOf(id));
      if (o != null) {
        return o.booleanValue();
      }
    }
    return audioLooping;
  }

  @SimpleFunction(description = "SET: Loop khusus satu id (true = mengulang bila "
      + "selesai). Menimpa loop global untuk id ini. Tanpa feedback.")
  public void SetAudioLooping(int id, boolean loop) {
    synchronized (audioLock) {
      loops.put(Integer.valueOf(id), Boolean.valueOf(loop));
    }
    try {
      MediaPlayer mp;
      synchronized (audioLock) {
        mp = players.get(Integer.valueOf(id));
      }
      if (mp != null) {
        mp.setLooping(loop);
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "Kecepatan id ini (1.0 = normal). 1.0 bila belum "
      + "diatur via SetAudioSpeed.")
  public float GetAudioSpeed(int id) {
    synchronized (audioLock) {
      Float o = speeds.get(Integer.valueOf(id));
      if (o != null) {
        return o.floatValue();
      }
    }
    return 1.0f;
  }

  @SimpleFunction(description = "SET: Kecepatan khusus satu id (1.0 = normal, "
      + "0.5 = setengah, 2.0 = ganda). Butuh Android 6+. Tanpa feedback.")
  public void SetAudioSpeed(int id, float speed) {
    if (speed < 0.25f) {
      speed = 0.25f;
    }
    if (speed > 4.0f) {
      speed = 4.0f;
    }
    synchronized (audioLock) {
      speeds.put(Integer.valueOf(id), Float.valueOf(speed));
    }
    try {
      MediaPlayer mp;
      synchronized (audioLock) {
        mp = players.get(Integer.valueOf(id));
      }
      if (mp != null) {
        applySpeed(id, mp);
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "Hapus ID audio: menghentikan bila berbunyi, "
      + "melepas ID, dan menurunkan notifikasi ID ini.")
  public void RemoveAudioId(int id) {
    cancelAudioNotification(id);
    synchronized (audioLock) {
      volumes.remove(Integer.valueOf(id));
      loops.remove(Integer.valueOf(id));
      speeds.remove(Integer.valueOf(id));
      notifTitles.remove(Integer.valueOf(id));
      notifDescs.remove(Integer.valueOf(id));
      notifColors.remove(Integer.valueOf(id));
      notifProgress.remove(Integer.valueOf(id));
    }
    abandonAudioFocus(id);
    stopStatic(id);
    updateTickState();
  }

  @SimpleFunction(description = "Menghentikan semua audio, membuang semua ID, "
      + "dan menurunkan semua notifikasi.")
  public void SetClearAudios() {
    ArrayList<Integer> ids;
    synchronized (audioLock) {
      ids = new ArrayList<Integer>(heldIds.keySet());
    }
    for (int i = 0; i < ids.size(); i = i + 1) {
      try {
        RemoveAudioId(ids.get(i).intValue());
      } catch (Exception e) {
        android.util.Log.e("ToolsAudio", "clear per-id gagal", e);
      }
    }
  }

  @SimpleFunction(description = "Menampilkan notifikasi media Android untuk ID "
      + "ini (ikon aplikasi, judul, deskripsi, warna progres). Syarat ID sudah ada; "
      + "tidak ada via ErrorOccurred.")
  public void ShowAudioNotification(int id, int progressColor,
      String title, String description) {
    synchronized (audioLock) {
      if (!heldIds.containsKey(Integer.valueOf(id))) {
        Shared.err(this, "Audio", id, "ID tidak ada (Play dulu)");
        return;
      }
      notifTitles.put(Integer.valueOf(id), title == null ? "Audio " + id : title);
      notifDescs.put(Integer.valueOf(id), description == null ? "" : description);
      notifColors.put(Integer.valueOf(id), Integer.valueOf(progressColor));
      if (!notifProgress.containsKey(Integer.valueOf(id))) {
        notifProgress.put(Integer.valueOf(id), Integer.valueOf(0));
      }
      notifShown.add(Integer.valueOf(id));
    }
    postAudioNotification(id);
  }

  @SimpleFunction(description = "Mengubah isi notifikasi audio yang sudah tampil. "
      + "ID yang belum memiliki notifikasi dilaporkan via ErrorOccurred.")
  public void SetAudioNotification(int id, int progressColor,
      String title, String description) {
    synchronized (audioLock) {
      if (!notifShown.contains(Integer.valueOf(id))) {
        Shared.err(this, "Audio", id,
            "notifikasi ID ini belum tampil (ShowAudioNotification dulu)");
        return;
      }
      notifTitles.put(Integer.valueOf(id), title == null ? "Audio " + id : title);
      notifDescs.put(Integer.valueOf(id), description == null ? "" : description);
      notifColors.put(Integer.valueOf(id), Integer.valueOf(progressColor));
    }
    postAudioNotification(id);
  }

  @SimpleFunction(description = "Menurunkan notifikasi ID ini (audio tetap berjalan).")
  public void RemoveAudioNotification(int id) {
    cancelAudioNotification(id);
  }

  // ================= PACK =================

  private static String audioAbi() {
    String abi = "armeabi-v7a";
    try {
      if (android.os.Build.SUPPORTED_ABIS != null
          && android.os.Build.SUPPORTED_ABIS.length > 0) {
        abi = android.os.Build.SUPPORTED_ABIS[0];
      } else if (android.os.Build.CPU_ABI != null) {
        abi = android.os.Build.CPU_ABI;
      }
    } catch (Exception e) {
      android.util.Log.e("ToolsAudio", "baca ABI gagal", e);
    }
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < abi.length(); i = i + 1) {
      char ch = abi.charAt(i);
      if (Character.isLetterOrDigit(ch) || ch == 45 || ch == 46 || ch == 95) {
        sb.append(ch);
      } else {
        sb.append(95);
      }
    }
    return sb.toString();
  }

  private File audioPackFile() {
    return new File(new File(context.getFilesDir(), "codec"),
        "audio-" + audioAbi() + ".zip");
  }

  private boolean isAudioPackReadyInternal() {
    if (packLoaded) {
      return true;
    }
    try {
      if (!NativePack.installedOnDisk(context, "audio", audioAbi())) {
        return false;
      }
      return ensureAudioPackLoaded();
    } catch (Exception e) {
      return false;
    }
  }

  private String expectedAudioSha1() {
    String abi = audioAbi();
    if (abi != null && abi.indexOf("arm64") >= 0) {
      return AUDIO_SHA1_ARM64;
    }
    if (abi != null && abi.indexOf("armeabi") >= 0) {
      return AUDIO_SHA1_ARMEABI;
    }
    return "";
  }

  private boolean ensureAudioPackLoaded() {
    if (packLoaded) {
      return true;
    }
    synchronized (audioLock) {
      if (packLoaded) {
        return true;
      }
      NativePack.Result r = NativePack.install(context, "audio", audioAbi(),
          audioPackFile(), expectedAudioSha1(), AUDIO_LOAD_FIRST,
          AUDIO_LOAD_LAST);
      if (r.ok) {
        packLoader = r.loader;
        packLoaded = true;
        packError = "";
        return true;
      }
      packLoader = null;
      packLoaded = false;
      packError = r.error;
      return false;
    }
  }

  @SimpleFunction(description = "Mengunduh pack native audio sekali per ABI ke "
      + "app-private dir (tidak dibundel di .aix) dari repositori GitHub yang ada. "
      + "Hasil via AudioPackProgress/AudioPackReady.")
  public void DownloadAudioPack() {
    if (isAudioPackReadyInternal()) {
      AudioPackReady(true, "pack sudah terpasang");
      return;
    }
    synchronized (audioLock) {
      if (packProgress >= 0 && packProgress < 100) {
        return;
      }
      packProgress = 0;
      packLoaded = false;
      packLoader = null;
    }
    final String urlStr = "https://raw.githubusercontent.com/VB-7/"
        + "MiT-File_Manager/main/codec/audio-" + audioAbi() + ".zip";
    new Thread(new Runnable() {
      public void run() {
        HttpURLConnection conn = null;
        InputStream in = null;
        FileOutputStream out = null;
        try {
          File dir = new File(context.getFilesDir(), "codec");
          if (!dir.exists()) {
            dir.mkdirs();
          }
          File tmp = new File(dir, "audio-" + audioAbi() + ".part");
          conn = (HttpURLConnection) new URL(urlStr).openConnection();
          conn.setConnectTimeout(15000);
          conn.setReadTimeout(60000);
          conn.setInstanceFollowRedirects(true);
          int code = conn.getResponseCode();
          if (code != 200) {
            packProgress = -1;
            AudioPackReady(false, "HTTP " + code + " - pack belum tersedia di repositori");
            return;
          }
          long total = conn.getContentLength();
          in = conn.getInputStream();
          out = new FileOutputStream(tmp);
          byte[] buf = new byte[65536];
          long done = 0;
          int lastPct = -1;
          int n;
          while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            done = done + n;
            int pct = total > 0 ? (int) Math.min(100L, done * 100L / total) : 0;
            if (pct != lastPct) {
              lastPct = pct;
              packProgress = pct;
              AudioPackProgress(pct, (int) done, (int) total);
            }
          }
          out.flush();
          out.close();
          out = null;
          File dst = audioPackFile();
          if (dst.exists()) {
            dst.delete();
          }
          if (!tmp.renameTo(dst) || !dst.exists() || dst.length() == 0) {
            packProgress = -1;
            AudioPackReady(false, "pack gagal disimpan");
            return;
          }
          NativePack.Result ir = NativePack.install(context, "audio",
              audioAbi(), dst, expectedAudioSha1(), AUDIO_LOAD_FIRST,
              AUDIO_LOAD_LAST);
          if (ir.ok) {
            packLoader = ir.loader;
            packLoaded = true;
            packError = "";
            packProgress = 100;
            AudioPackReady(true, "pack terpasang untuk " + audioAbi());
          } else {
            packLoader = null;
            packLoaded = false;
            packError = ir.error;
            packProgress = -1;
            AudioPackReady(false,
                "pack terunduh tapi gagal dipasang: " + ir.error);
          }
        } catch (Exception e) {
          packProgress = -1;
          String m = e.getMessage();
          AudioPackReady(false, m == null ? "unduh pack gagal" : m);
        } finally {
          try { if (in != null) { in.close(); } } catch (Exception e) { android.util.Log.e("ToolsAudio", "tutup stream pack gagal", e); }
          try { if (out != null) { out.close(); } } catch (Exception e) { android.util.Log.e("ToolsAudio", "tutup file pack gagal", e); }
          try { if (conn != null) { conn.disconnect(); } } catch (Exception e) { android.util.Log.e("ToolsAudio", "disconnect pack gagal", e); }
        }
      }
    }).start();
  }

  private File resolveAudioFile(String sa, int id) {
    try {
      if (sa.startsWith("file://")) {
        File f = Shared.resolveRooted(sa);
        if (f == null || !f.exists()) {
          Shared.err(Tools_Audio.this, "Audio", id, "[FILE] file tidak ada: " + sa);
          return null;
        }
        return f;
      }
      if (Shared.isAssetPath(sa)) {
        File cache = context.getCacheDir();
        if (!cache.exists()) {
          cache.mkdirs();
        }
        File dst = new File(cache, "aud_" + id + "_"
            + Shared.sanitize(Shared.fileNameOf(Shared.assetName(sa))));
        InputStream in = context.getAssets().open(Shared.assetName(sa));
        try {
          FileOutputStream out = new FileOutputStream(dst);
          try {
            Shared.copyStream(in, out);
          } finally {
            try { out.close(); } catch (Exception e) { /* abaikan */ }
          }
        } finally {
          try { in.close(); } catch (Exception e) { /* abaikan */ }
        }
        return dst.exists() ? dst : null;
      }
      File f = Shared.resolveRooted(sa);
      if (f == null || !f.exists()) {
        Shared.err(Tools_Audio.this, "Audio", id, "[FILE] file tidak ada: " + sa);
        return null;
      }
      return f;
    } catch (Exception e) {
      String m = e.getMessage();
      Shared.err(Tools_Audio.this, "Audio", id,
          "[FILE] sumber tidak terbaca" + (m == null ? "" : ": " + m));
      return null;
    }
  }

  private void playExoticAudio(final int id, final File srcFile,
      final String ext) {
    synchronized (audioLock) {
      transcodingIds.add(Integer.valueOf(id));
    }
    new Thread(new Runnable() {
      public void run() {
        final File wav = transcodeToWav(srcFile, id);
        boolean cancelled;
        synchronized (audioLock) {
          cancelled = !transcodingIds.contains(Integer.valueOf(id));
        }
        if (cancelled) {
          return;
        }
        if (wav == null) {
          synchronized (audioLock) {
            transcodingIds.remove(Integer.valueOf(id));
          }
          Shared.err(Tools_Audio.this, "Audio", id,
              "[CODEC] transcode format ." + ext + " ke WAV gagal "
                  + "(mesin pack ditolak / file rusak)");
          stopInternal(id);
          return;
        }
        form.runOnUiThread(new Runnable() {
          public void run() {
            synchronized (audioLock) {
              transcodingIds.remove(Integer.valueOf(id));
            }
            startPlayerFromFile(id, wav);
          }
        });
      }
    }).start();
  }

  private File transcodeToWav(File src, int id) {
    try {
      ClassLoader loader = packLoader;
      if (loader == null && !ensureAudioPackLoaded()) {
        return null;
      }
      loader = packLoader;
      if (loader == null) {
        return null;
      }
      Class<?> ff = Class.forName("com.arthenica.ffmpegkit.FFmpegKit",
          true, loader);
      File outDir = new File(context.getCacheDir(), "transcoded");
      if (!outDir.exists()) {
        outDir.mkdirs();
      }
      String base = Shared.sanitize(Shared.fileNameOf(src.getAbsolutePath()));
      int dot = base.lastIndexOf('.');
      if (dot > 0) {
        base = base.substring(0, dot);
      }
      File wav = new File(outDir, "aud_" + id + "_" + base + ".wav");
      if (wav.exists()) {
        wav.delete();
      }
      String[] argv = new String[] {"-y", "-i", src.getAbsolutePath(),
          "-vn", "-acodec", "pcm_s16le", wav.getAbsolutePath()};
      Object session = null;
      try {
        Method m = ff.getMethod("execute", String[].class);
        session = m.invoke(null, (Object) argv);
      } catch (Exception e1) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < argv.length; i = i + 1) {
          if (i > 0) {
            sb.append(' ');
          }
          if (argv[i].indexOf(' ') >= 0) {
            sb.append('"').append(argv[i]).append('"');
          } else {
            sb.append(argv[i]);
          }
        }
        Method m2 = ff.getMethod("execute", String.class);
        session = m2.invoke(null, sb.toString());
      }
      if (session == null) {
        return null;
      }
      boolean ok = false;
      Object rc = null;
      try {
        rc = session.getClass().getMethod("getReturnCode").invoke(session);
      } catch (Exception e) {
        rc = null;
      }
      if (rc != null) {
        try {
          Object v = rc.getClass().getMethod("isSuccess").invoke(rc);
          ok = Boolean.TRUE.equals(v);
        } catch (Exception e) {
          ok = "0".equals(String.valueOf(rc));
        }
      }
      if (!ok) {
        try {
          Object st = session.getClass().getMethod("getState")
              .invoke(session);
          ok = "COMPLETED".equals(String.valueOf(st));
        } catch (Exception e) {
          // abaikan, hasil akhir ditentukan isi berkas WAV
        }
      }
      if (!ok) {
        return null;
      }
      return wav.exists() && wav.length() > 0 ? wav : null;
    } catch (Exception e) {
      android.util.Log.e("ToolsAudio", "transcode gagal", e);
      return null;
    }
  }

  private void startPlayerFromFile(final int id, File wav) {
    final MediaPlayer mp = new MediaPlayer();
    try {
      mp.setDataSource(wav.getAbsolutePath());
      synchronized (audioLock) {
        players.put(Integer.valueOf(id), mp);
        readies.put(Integer.valueOf(id), Boolean.FALSE);
      }
      mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
        public void onPrepared(MediaPlayer p) {
          synchronized (audioLock) {
            if (players.get(Integer.valueOf(id)) != p) {
              return;
            }
            readies.put(Integer.valueOf(id), Boolean.TRUE);
          }
          lastTouchedId = id;
          try {
            p.setLooping(effLoop(id));
            float v = effVolFloat(id);
            p.setVolume(v, v);
            applySpeed(id, p);
          } catch (Exception e) {
            android.util.Log.e("ToolsAudio", "atur prepared gagal", e);
          }
          int dur = 0;
          try {
            dur = p.getDuration();
            p.start();
          } catch (Exception e) {
            android.util.Log.e("ToolsAudio", "start gagal", e);
          }
          if (dur < 0) {
            dur = 0;
          }
          AudioStarted(id, dur);
          updateTickState();
        }
      });
      mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
        public void onCompletion(MediaPlayer p) {
          synchronized (audioLock) {
            if (players.get(Integer.valueOf(id)) != p) {
              return;
            }
          }
          if (effLoop(id)) {
            try { p.start(); } catch (Exception e) {
              android.util.Log.e("ToolsAudio", "loop ulang gagal", e);
            }
            return;
          }
          stopInternal(id);
          AudioFinished(id);
          updateTickState();
        }
      });
      mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
        public boolean onError(MediaPlayer p, int what, int extra) {
          synchronized (audioLock) {
            if (players.get(Integer.valueOf(id)) != p) {
              return true;
            }
          }
          stopInternal(id);
          Shared.err(Tools_Audio.this, "Audio", id,
              "[CODEC] audio hasil transcode gagal diputar (what="
                  + what + ", extra=" + extra + ")");
          updateTickState();
          return true;
        }
      });
      mp.prepareAsync();
    } catch (Exception e) {
      try { mp.release(); } catch (Exception ignored) { /* abaikan */ }
      String m = e.getMessage();
      Shared.err(this, "Audio", id,
          "[CODEC] audio hasil transcode gagal diputar"
              + (m == null ? "" : ": " + m));
    }
  }

  @SimpleFunction(description = "True bila pack native audio sudah terpasang "
      + "dan siap dipakai. False berarti belum diunduh / ABI tak cocok / rusak.")
  public boolean IsAudioPackReady() {
    return isAudioPackReadyInternal();
  }

  @SimpleFunction(description = "Persen unduhan pack yang berjalan (0-100). "
      + "100 berarti selesai. -1 bila tidak ada unduhan yang berjalan.")
  public int GetAudioPackProgress() {
    return packProgress;
  }

  // ================= pengaturan =================

  @SimpleProperty(description = "Jeda event AudioProgressChanged dalam milidetik (default 500). "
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

  @SimpleProperty(description = "Lompatan Maju/Mundur dalam DETIK (bukan ms). Default 10. "
      + "Untuk lompatan sekali-sekali pakai SetForwardAudioBy/SetBackwardAudioBy.",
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

  @SimpleProperty(description = "Loop global (default false). Id yang sudah diatur via "
      + "SetAudioLooping memakai nilainya sendiri.",
      category = PropertyCategory.BEHAVIOR)
  public boolean AudioLooping() {
    return audioLooping;
  }

  @DesignerProperty(editorType = PropertyTypeConstants.PROPERTY_TYPE_BOOLEAN,
      defaultValue = "False")
  @SimpleProperty(category = PropertyCategory.BEHAVIOR)
  public void AudioLooping(boolean loop) {
    audioLooping = loop;
  }

  @SimpleProperty(description = "Volume global 0-100 (default 100, awal semua id). Id yang "
      + "sudah diatur via SetAudioVolume memakai nilainya sendiri.",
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
      synchronized (audioLock) {
        keys = new ArrayList<Integer>(players.keySet());
      }
      for (int i = 0; i < keys.size(); i = i + 1) {
        int aid = keys.get(i).intValue();
        try {
          MediaPlayer p2;
          synchronized (audioLock) {
            p2 = players.get(Integer.valueOf(aid));
          }
          if (p2 != null) {
            float v = effVolFloat(aid);
            p2.setVolume(v, v);
          }
        } catch (Exception e) {
          // abaikan per-id
        }
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  // ================= events =================

  @SimpleEvent(description = "Audio mulai bunyi: id + durasi (ms) diketahui.")
  public void AudioStarted(int id, int duration) {
    Shared.fire(this, "AudioStarted",
        Integer.valueOf(id), Integer.valueOf(duration));
  }

  @SimpleEvent(description = "Progres audio berubah: id + posisi + durasi (ms) + persen 0-100.")
  public void AudioProgressChanged(int id, int position, int duration, int percent) {
    Shared.fire(this, "AudioProgressChanged",
        Integer.valueOf(id), Integer.valueOf(position), Integer.valueOf(duration),
        Integer.valueOf(percent));
  }

  @SimpleEvent(description = "Audio selesai (tidak loop). Putar lagi via PlayAudio.")
  public void AudioFinished(int id) {
    Shared.fire(this, "AudioFinished", Integer.valueOf(id));
  }

  @SimpleEvent(description = "Progres unduhan pack native audio: percent, "
      + "bytesDone, bytesTotal. Pasang progress bar ke percent.")
  public void AudioPackProgress(int percent, int bytesDone, int bytesTotal) {
    if (percent < 0) {
      percent = 0;
    } else if (percent > 100) {
      percent = 100;
    }
    Shared.fire(this, "AudioPackProgress", Integer.valueOf(percent),
        Integer.valueOf(bytesDone), Integer.valueOf(bytesTotal));
  }

  @SimpleEvent(description = "Unduhan pack selesai/gagal: success + message. "
      + "success true berarti siap dipakai (IsAudioPackReady true).")
  public void AudioPackReady(boolean success, String message) {
    Shared.fire(this, "AudioPackReady", Boolean.valueOf(success), message);
  }

  @SimpleEvent(description = "SATU-SATUNYA error Tools_Audio. component = nama operasi "
      + "(isi dengan OpAudio untuk if). Contoh: jika component = OpAudio "
      + "maka tampilkan message.")
  public void ErrorOccurred(String component, int id, String message) {
    Shared.fire(this, "ErrorOccurred",
        component, Integer.valueOf(id), message);
  }

  @SimpleProperty(description = "Nama operasi Audio untuk if di ErrorOccurred. Contoh: "
      + "colok ke perbandingan = dengan component dari event ErrorOccurred.",
      category = PropertyCategory.BEHAVIOR)
  public String OpAudio() {
    return "Audio";
  }

  @SimpleFunction(description = "Fallback polling untuk event ErrorOccurred: pesan error "
      + "terakhir operasi ini (teks kosong bila belum ada). Isi operation dengan blok OpAudio.")
  public String LastError(String operation) {
    return Shared.lastError(operation);
  }

  // ================= destroy =================

  public void onDestroy() {
    try {
      synchronized (audioLock) {
        if (mediaTicks != null) {
          mediaTicks.removeCallbacks(mediaTick);
        }
      }
    } catch (Exception e) {
      android.util.Log.e("ToolsAudio", "stop tick gagal", e);
    }
    try {
      ArrayList<Integer> keys;
      synchronized (audioLock) {
        keys = new ArrayList<Integer>(heldIds.keySet());
      }
      for (int i = 0; i < keys.size(); i = i + 1) {
        RemoveAudioId(keys.get(i).intValue());
      }
    } catch (Exception e) {
      android.util.Log.e("ToolsAudio", "onDestroy gagal", e);
    }
  }
}
