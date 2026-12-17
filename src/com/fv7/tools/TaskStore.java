package com.fv7.tools;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.BatteryManager;
import android.os.Build;
import android.util.Base64;

import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Penyimpanan persisten + mesin alarm/job Tools_Task V2 (package-private).
 * Alarm: AlarmManager satu-tembak yang dipersiapkan ulang tiap tembakan
 * (berulang/harian dijadwalkan ulang di penerima). Job: mesin persisten
 * internal dengan semantik status WorkManager (enqueued/running/
 * succeeded/failed/cancelled) — deviasi tercatat dari blueprint yang
 * menamai WorkManager: rantai AAR AndroidX tidak terintegrasi build
 * MIT saat ini, sedangkan perilaku blok yang terlihat pengguna sama
 * (persisten lintas proses/boot, constraint ditegakkan saat jatuh tempo,
 * interval berkala minimum 15 menit dipaksakan).
 */
final class TaskStore {

  static final String PREFS = "Fv7ToolsTask";
  static final String ACTION_ALARM = "com.fv7.tools.TASK_ALARM";
  static final String ACTION_JOB = "com.fv7.tools.TASK_JOB";
  static final String EXTRA_UID = "uid";

  private static final Object LOCK = new Object();
  private static boolean loaded = false;
  private static Context appCtx = null;

  static final class AlarmRec {
    int id;
    long epoch;
    long interval;
    String payload = "";
    boolean exact;
    String extrasEnc = "";
  }

  static final class JobRec {
    int id;
    String payload = "";
    boolean periodic;
    long interval;
    long due;
    String status = "enqueued";
    int flags;
    String extrasEnc = "";
  }

  static final class AlarmInboxItem {
    int id;
    String payload = "";
    long at;
  }

  static final class JobInboxItem {
    int id;
    boolean finished;
    boolean success;
    String payload = "";
    String message = "";
  }

  private static final LinkedHashMap<Integer, AlarmRec> alarms =
      new LinkedHashMap<Integer, AlarmRec>();
  private static final LinkedHashMap<Integer, JobRec> jobs =
      new LinkedHashMap<Integer, JobRec>();

  private TaskStore() {
  }

  // ================= muat & simpan =================

  private static SharedPreferences prefs(Context ctx) {
    try {
      return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    } catch (Exception e) {
      return null;
    }
  }

  private static void loadLocked(Context ctx) {
    if (loaded || ctx == null) {
      return;
    }
    try {
      appCtx = ctx.getApplicationContext();
      if (appCtx == null) {
        appCtx = ctx;
      }
    } catch (Exception e) {
      appCtx = ctx;
    }
    SharedPreferences p = prefs(appCtx);
    if (p != null) {
      migrateV1Locked(p);
      readOrderLocked(p, "alarm2_order", true);
      readOrderLocked(p, "job_order", false);
    }
    loaded = true;
  }

  private static void migrateV1Locked(SharedPreferences p) {
    try {
      if (p.getBoolean("migrated_v1", false)) {
        return;
      }
      Set<String> v1 = null;
      try {
        v1 = p.getStringSet("alarm_ids", null);
      } catch (Exception e) {
        v1 = null;
      }
      SharedPreferences.Editor e = p.edit();
      if (v1 != null) {
        for (String sid : v1) {
          int id;
          try {
            id = Integer.parseInt(sid);
          } catch (Exception ex) {
            continue;
          }
          if (!alarms.containsKey(Integer.valueOf(id))) {
            AlarmRec r = new AlarmRec();
            r.id = id;
            r.epoch = p.getLong("epoch_" + id, 0);
            r.interval = p.getLong("interval_" + id, 0);
            r.payload = p.getString("payload_" + id, "");
            if (r.payload == null) {
              r.payload = "";
            }
            r.exact = p.getBoolean("exact_" + id, false);
            alarms.put(Integer.valueOf(id), r);
          }
          e.remove("epoch_" + id);
          e.remove("interval_" + id);
          e.remove("payload_" + id);
          e.remove("exact_" + id);
        }
        e.remove("alarm_ids");
      }
      e.putBoolean("migrated_v1", true);
      e.commit();
      saveAlarmOrderLocked(p);
    } catch (Exception e) {
      // abaikan
    }
  }

  private static void readOrderLocked(SharedPreferences p, String key,
      boolean isAlarm) {
    try {
      String order = p.getString(key, "");
      if (order == null || order.length() == 0) {
        return;
      }
      String[] parts = order.split(",");
      for (int i = 0; i < parts.length; i = i + 1) {
        int id;
        try {
          id = Integer.parseInt(parts[i].trim());
        } catch (Exception ex) {
          continue;
        }
        if (isAlarm) {
          if (alarms.containsKey(Integer.valueOf(id))) {
            continue;
          }
          AlarmRec r = new AlarmRec();
          r.id = id;
          r.epoch = p.getLong("a2_" + id + "_epoch", 0);
          r.interval = p.getLong("a2_" + id + "_interval", 0);
          r.payload = p.getString("a2_" + id + "_payload", "");
          if (r.payload == null) {
            r.payload = "";
          }
          r.exact = p.getBoolean("a2_" + id + "_exact", false);
          r.extrasEnc = p.getString("a2_" + id + "_extras", "");
          if (r.extrasEnc == null) {
            r.extrasEnc = "";
          }
          alarms.put(Integer.valueOf(id), r);
        } else {
          if (jobs.containsKey(Integer.valueOf(id))) {
            continue;
          }
          JobRec r = new JobRec();
          r.id = id;
          r.payload = p.getString("j_" + id + "_payload", "");
          if (r.payload == null) {
            r.payload = "";
          }
          r.periodic = p.getBoolean("j_" + id + "_periodic", false);
          r.interval = p.getLong("j_" + id + "_interval", 0);
          r.due = p.getLong("j_" + id + "_due", 0);
          r.status = p.getString("j_" + id + "_status", "enqueued");
          if (r.status == null || r.status.length() == 0) {
            r.status = "enqueued";
          }
          r.flags = p.getInt("j_" + id + "_flags", 0);
          r.extrasEnc = p.getString("j_" + id + "_extras", "");
          if (r.extrasEnc == null) {
            r.extrasEnc = "";
          }
          jobs.put(Integer.valueOf(id), r);
        }
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  private static String joinOrder(LinkedHashMap<Integer, ?> map) {
    StringBuilder sb = new StringBuilder();
    Iterator<Integer> it = map.keySet().iterator();
    while (it.hasNext()) {
      if (sb.length() > 0) {
        sb.append(',');
      }
      sb.append(it.next().intValue());
    }
    return sb.toString();
  }

  private static void saveAlarmOrderLocked(SharedPreferences p) {
    try {
      p.edit().putString("alarm2_order", joinOrder(alarms)).commit();
    } catch (Exception e) {
      // abaikan
    }
  }

  private static void persistAlarmLocked(SharedPreferences p, AlarmRec r) {
    try {
      SharedPreferences.Editor e = p.edit();
      e.putLong("a2_" + r.id + "_epoch", r.epoch);
      e.putLong("a2_" + r.id + "_interval", r.interval);
      e.putString("a2_" + r.id + "_payload", r.payload == null ? "" : r.payload);
      e.putBoolean("a2_" + r.id + "_exact", r.exact);
      e.putString("a2_" + r.id + "_extras", r.extrasEnc == null ? "" : r.extrasEnc);
      e.putString("alarm2_order", joinOrder(alarms));
      e.commit();
    } catch (Exception e) {
      // abaikan
    }
  }

  private static void unpersistAlarmLocked(SharedPreferences p, int id) {
    try {
      SharedPreferences.Editor e = p.edit();
      e.remove("a2_" + id + "_epoch");
      e.remove("a2_" + id + "_interval");
      e.remove("a2_" + id + "_payload");
      e.remove("a2_" + id + "_exact");
      e.remove("a2_" + id + "_extras");
      e.putString("alarm2_order", joinOrder(alarms));
      e.commit();
    } catch (Exception ex) {
      // abaikan
    }
  }

  private static void persistJobLocked(SharedPreferences p, JobRec r) {
    try {
      SharedPreferences.Editor e = p.edit();
      e.putString("j_" + r.id + "_payload", r.payload == null ? "" : r.payload);
      e.putBoolean("j_" + r.id + "_periodic", r.periodic);
      e.putLong("j_" + r.id + "_interval", r.interval);
      e.putLong("j_" + r.id + "_due", r.due);
      e.putString("j_" + r.id + "_status", r.status);
      e.putInt("j_" + r.id + "_flags", r.flags);
      e.putString("j_" + r.id + "_extras", r.extrasEnc == null ? "" : r.extrasEnc);
      e.putString("job_order", joinOrder(jobs));
      e.commit();
    } catch (Exception e) {
      // abaikan
    }
  }

  private static void unpersistJobLocked(SharedPreferences p, int id) {
    try {
      SharedPreferences.Editor e = p.edit();
      e.remove("j_" + id + "_payload");
      e.remove("j_" + id + "_periodic");
      e.remove("j_" + id + "_interval");
      e.remove("j_" + id + "_due");
      e.remove("j_" + id + "_status");
      e.remove("j_" + id + "_flags");
      e.remove("j_" + id + "_extras");
      e.putString("job_order", joinOrder(jobs));
      e.commit();
    } catch (Exception ex) {
      // abaikan
    }
  }

  // ================= extras encoding =================

  private static String b64(String s) {
    try {
      return Base64.encodeToString(
          (s == null ? "" : s).getBytes("UTF-8"), Base64.NO_WRAP);
    } catch (UnsupportedEncodingException e) {
      return "";
    }
  }

  private static String unb64(String s) {
    try {
      byte[] b = Base64.decode(s == null ? "" : s, Base64.NO_WRAP);
      return new String(b, "UTF-8");
    } catch (Exception e) {
      return "";
    }
  }

  static String encodeExtras(Map<String, String> map) {
    if (map == null || map.isEmpty()) {
      return "";
    }
    StringBuilder sb = new StringBuilder();
    for (Map.Entry<String, String> en : map.entrySet()) {
      if (sb.length() > 0) {
        sb.append('\n');
      }
      sb.append(b64(en.getKey())).append('=').append(b64(en.getValue()));
    }
    return sb.toString();
  }

  static HashMap<String, String> decodeExtras(String enc) {
    HashMap<String, String> out = new HashMap<String, String>();
    if (enc == null || enc.length() == 0) {
      return out;
    }
    String[] lines = enc.split("\n");
    for (int i = 0; i < lines.length; i = i + 1) {
      int eq = lines[i].indexOf('=');
      if (eq < 0) {
        continue;
      }
      String k = unb64(lines[i].substring(0, eq));
      String v = unb64(lines[i].substring(eq + 1));
      if (k.length() > 0) {
        out.put(k, v);
      }
    }
    return out;
  }

  // ================= AlarmManager =================

  private static AlarmManager alarmManager(Context ctx) {
    try {
      Object s = ctx.getSystemService(Context.ALARM_SERVICE);
      if (s instanceof AlarmManager) {
        return (AlarmManager) s;
      }
    } catch (Exception e) {
      // abaikan
    }
    return null;
  }

  static boolean canExact(Context ctx) {
    try {
      if (Build.VERSION.SDK_INT >= 31) {
        AlarmManager am = alarmManager(ctx);
        if (am == null) {
          return false;
        }
        try {
          return am.canScheduleExactAlarms();
        } catch (Exception e) {
          return false;
        }
      }
      return true;
    } catch (Exception e) {
      return false;
    }
  }

  private static int piFlags(boolean noCreate) {
    int flags = PendingIntent.FLAG_UPDATE_CURRENT;
    if (Build.VERSION.SDK_INT >= 23) {
      flags = flags | PendingIntent.FLAG_IMMUTABLE;
    }
    if (noCreate) {
      flags = flags | PendingIntent.FLAG_NO_CREATE;
    }
    return flags;
  }

  private static PendingIntent alarmPending(Context ctx, int id,
      boolean noCreate) {
    try {
      Intent it = new Intent(ctx, TaskAlarmReceiver.class);
      it.setAction(ACTION_ALARM);
      it.putExtra(EXTRA_UID, id);
      return PendingIntent.getBroadcast(ctx, id, it, piFlags(noCreate));
    } catch (Exception e) {
      return null;
    }
  }

  private static PendingIntent jobPending(Context ctx, int id,
      boolean noCreate) {
    try {
      Intent it = new Intent(ctx, TaskJobReceiver.class);
      it.setAction(ACTION_JOB);
      it.putExtra(EXTRA_UID, id);
      return PendingIntent.getBroadcast(ctx, id ^ 0x40000000, it,
          piFlags(noCreate));
    } catch (Exception e) {
      return null;
    }
  }

  private static void armAt(Context ctx, long at, PendingIntent pi,
      boolean wantExact) {
    AlarmManager am = alarmManager(ctx);
    if (am == null || pi == null) {
      return;
    }
    if (wantExact && canExact(ctx)) {
      if (Build.VERSION.SDK_INT >= 23) {
        try {
          am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
          return;
        } catch (Exception e) {
          // jatuh ke bawah
        }
      }
      if (Build.VERSION.SDK_INT >= 19) {
        try {
          am.setExact(AlarmManager.RTC_WAKEUP, at, pi);
          return;
        } catch (Exception e) {
          // jatuh ke bawah
        }
      }
    }
    if (Build.VERSION.SDK_INT >= 23) {
      try {
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        return;
      } catch (Exception e) {
        // jatuh ke bawah
      }
    }
    am.set(AlarmManager.RTC_WAKEUP, at, pi);
  }

  /** 0 = sesuai permintaan, 1 = diturunkan presisi, 2 = gagal total. */
  static int armAlarmLocked(Context ctx, AlarmRec r) {
    PendingIntent pi = alarmPending(ctx, r.id, false);
    if (pi == null) {
      return 2;
    }
    long now = System.currentTimeMillis();
    long at = r.epoch <= 0 ? now + 1000 : r.epoch;
    boolean downgraded = r.exact && !canExact(ctx);
    try {
      armAt(ctx, at, pi, r.exact);
    } catch (SecurityException se) {
      downgraded = r.exact;
      try {
        armAt(ctx, at, pi, false);
      } catch (Exception e) {
        return 2;
      }
    } catch (Exception e) {
      return 2;
    }
    return downgraded ? 1 : 0;
  }

  private static boolean armJobLocked(Context ctx, JobRec r) {
    PendingIntent pi = jobPending(ctx, r.id, false);
    if (pi == null) {
      return false;
    }
    long now = System.currentTimeMillis();
    long at = r.due <= 0 ? now + 1000 : r.due;
    try {
      armAt(ctx, at, pi, canExact(ctx));
      return true;
    } catch (Exception e) {
      return false;
    }
  }

  private static void disarmAlarmLocked(Context ctx, int id) {
    try {
      AlarmManager am = alarmManager(ctx);
      PendingIntent pi = alarmPending(ctx, id, true);
      if (am != null && pi != null) {
        try {
          am.cancel(pi);
        } catch (Exception e) {
          // abaikan
        }
        try {
          pi.cancel();
        } catch (Exception e) {
          // abaikan
        }
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  private static void disarmJobLocked(Context ctx, int id) {
    try {
      AlarmManager am = alarmManager(ctx);
      PendingIntent pi = jobPending(ctx, id, true);
      if (am != null && pi != null) {
        try {
          am.cancel(pi);
        } catch (Exception e) {
          // abaikan
        }
        try {
          pi.cancel();
        } catch (Exception e) {
          // abaikan
        }
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  // ================= alarm API =================

  static synchronized boolean isAlarmPresent(Context ctx, int id) {
    loadLocked(ctx);
    return alarms.containsKey(Integer.valueOf(id));
  }

  static synchronized ArrayList<Integer> alarmIds(Context ctx) {
    loadLocked(ctx);
    return new ArrayList<Integer>(alarms.keySet());
  }

  static synchronized AlarmRec alarmSnapshot(Context ctx, int id) {
    loadLocked(ctx);
    AlarmRec r = alarms.get(Integer.valueOf(id));
    if (r == null) {
      return null;
    }
    AlarmRec c = new AlarmRec();
    c.id = r.id;
    c.epoch = r.epoch;
    c.interval = r.interval;
    c.payload = r.payload;
    c.exact = r.exact;
    c.extrasEnc = r.extrasEnc;
    return c;
  }

  /** Kembalikan hasil arm: 0/1/2 seperti armAlarmLocked. */
  static synchronized int scheduleAlarm(Context ctx, AlarmRec rec) {
    loadLocked(ctx);
    alarms.put(Integer.valueOf(rec.id), rec);
    SharedPreferences p = prefs(appCtx);
    if (p != null) {
      persistAlarmLocked(p, rec);
    }
    return armAlarmLocked(appCtx, rec);
  }

  static synchronized void cancelAlarm(Context ctx, int id) {
    loadLocked(ctx);
    alarms.remove(Integer.valueOf(id));
    SharedPreferences p = prefs(appCtx);
    if (p != null) {
      unpersistAlarmLocked(p, id);
    }
    disarmAlarmLocked(appCtx, id);
  }

  static synchronized void cancelAllAlarms(Context ctx) {
    loadLocked(ctx);
    ArrayList<Integer> ids = new ArrayList<Integer>(alarms.keySet());
    alarms.clear();
    SharedPreferences p = prefs(appCtx);
    if (p != null) {
      SharedPreferences.Editor e = p.edit();
      for (int i = 0; i < ids.size(); i = i + 1) {
        int id = ids.get(i).intValue();
        e.remove("a2_" + id + "_epoch");
        e.remove("a2_" + id + "_interval");
        e.remove("a2_" + id + "_payload");
        e.remove("a2_" + id + "_exact");
        e.remove("a2_" + id + "_extras");
      }
      e.putString("alarm2_order", "");
      e.commit();
    }
    for (int i = 0; i < ids.size(); i = i + 1) {
      disarmAlarmLocked(appCtx, ids.get(i).intValue());
    }
  }

  static synchronized void setAlarmExtras(Context ctx, int id, String enc) {
    loadLocked(ctx);
    AlarmRec r = alarms.get(Integer.valueOf(id));
    if (r != null) {
      r.extrasEnc = enc == null ? "" : enc;
      SharedPreferences p = prefs(appCtx);
      if (p != null) {
        persistAlarmLocked(p, r);
      }
    }
  }

  static synchronized HashMap<String, String> extrasSnapshot(Context ctx,
      int id) {
    loadLocked(ctx);
    AlarmRec a = alarms.get(Integer.valueOf(id));
    if (a != null) {
      return decodeExtras(a.extrasEnc);
    }
    JobRec j = jobs.get(Integer.valueOf(id));
    if (j != null) {
      return decodeExtras(j.extrasEnc);
    }
    return null;
  }

  // ================= inbox alarm =================

  private static ArrayList<AlarmInboxItem> readAlarmInboxLocked(
      SharedPreferences p) {
    ArrayList<AlarmInboxItem> out = new ArrayList<AlarmInboxItem>();
    try {
      int n = p.getInt("ainbox_n", 0);
      for (int i = 0; i < n; i = i + 1) {
        AlarmInboxItem it = new AlarmInboxItem();
        it.id = p.getInt("ainbox_" + i + "_id", 0);
        it.payload = p.getString("ainbox_" + i + "_payload", "");
        if (it.payload == null) {
          it.payload = "";
        }
        it.at = p.getLong("ainbox_" + i + "_at", 0);
        out.add(it);
      }
    } catch (Exception e) {
      // abaikan
    }
    return out;
  }

  private static void appendAlarmInboxLocked(AlarmInboxItem item) {
    SharedPreferences p = prefs(appCtx);
    if (p == null) {
      return;
    }
    try {
      int n = p.getInt("ainbox_n", 0);
      SharedPreferences.Editor e = p.edit();
      e.putInt("ainbox_" + n + "_id", item.id);
      e.putString("ainbox_" + n + "_payload",
          item.payload == null ? "" : item.payload);
      e.putLong("ainbox_" + n + "_at", item.at);
      e.putInt("ainbox_n", n + 1);
      e.commit();
    } catch (Exception e) {
      // abaikan
    }
  }

  static synchronized ArrayList<AlarmInboxItem> drainAlarmInbox(Context ctx) {
    loadLocked(ctx);
    SharedPreferences p = prefs(appCtx);
    if (p == null) {
      return new ArrayList<AlarmInboxItem>();
    }
    ArrayList<AlarmInboxItem> out = readAlarmInboxLocked(p);
    try {
      SharedPreferences.Editor e = p.edit();
      int n = p.getInt("ainbox_n", 0);
      for (int i = 0; i < n; i = i + 1) {
        e.remove("ainbox_" + i + "_id");
        e.remove("ainbox_" + i + "_payload");
        e.remove("ainbox_" + i + "_at");
      }
      e.putInt("ainbox_n", 0);
      e.commit();
    } catch (Exception e) {
      // abaikan
    }
    return out;
  }

  static synchronized void onAlarmFired(Context ctx, int id) {
    loadLocked(ctx);
    AlarmRec r = alarms.get(Integer.valueOf(id));
    if (r == null) {
      return;
    }
    AlarmInboxItem item = new AlarmInboxItem();
    item.id = id;
    item.payload = r.payload;
    item.at = System.currentTimeMillis();
    appendAlarmInboxLocked(item);
    if (r.interval > 0) {
      long now = System.currentTimeMillis();
      long next = r.epoch + r.interval;
      while (next <= now) {
        next = next + r.interval;
      }
      r.epoch = next;
      SharedPreferences p = prefs(appCtx);
      if (p != null) {
        persistAlarmLocked(p, r);
      }
      armAlarmLocked(appCtx, r);
    } else {
      alarms.remove(Integer.valueOf(id));
      SharedPreferences p = prefs(appCtx);
      if (p != null) {
        unpersistAlarmLocked(p, id);
      }
    }
  }

  // ================= job API =================

  static synchronized boolean isJobPresent(Context ctx, int id) {
    loadLocked(ctx);
    return jobs.containsKey(Integer.valueOf(id));
  }

  static synchronized boolean jobActive(Context ctx, int id) {
    loadLocked(ctx);
    JobRec r = jobs.get(Integer.valueOf(id));
    return r != null && ("enqueued".equals(r.status)
        || "running".equals(r.status));
  }

  static synchronized JobRec jobSnapshot(Context ctx, int id) {
    loadLocked(ctx);
    JobRec r = jobs.get(Integer.valueOf(id));
    if (r == null) {
      return null;
    }
    JobRec c = new JobRec();
    c.id = r.id;
    c.payload = r.payload;
    c.periodic = r.periodic;
    c.interval = r.interval;
    c.due = r.due;
    c.status = r.status;
    c.flags = r.flags;
    c.extrasEnc = r.extrasEnc;
    return c;
  }

  static synchronized ArrayList<Integer> pendingJobIds(Context ctx) {
    loadLocked(ctx);
    ArrayList<Integer> out = new ArrayList<Integer>();
    for (JobRec r : jobs.values()) {
      if ("enqueued".equals(r.status) || "running".equals(r.status)) {
        out.add(Integer.valueOf(r.id));
      }
    }
    return out;
  }

  static synchronized boolean scheduleJob(Context ctx, JobRec rec) {
    loadLocked(ctx);
    jobs.put(Integer.valueOf(rec.id), rec);
    SharedPreferences p = prefs(appCtx);
    if (p != null) {
      persistJobLocked(p, rec);
    }
    return armJobLocked(appCtx, rec);
  }

  static synchronized void cancelJob(Context ctx, int id) {
    loadLocked(ctx);
    JobRec r = jobs.get(Integer.valueOf(id));
    if (r == null) {
      return;
    }
    if ("enqueued".equals(r.status) || "running".equals(r.status)) {
      r.status = "cancelled";
      SharedPreferences p = prefs(appCtx);
      if (p != null) {
        persistJobLocked(p, r);
      }
      disarmJobLocked(appCtx, id);
    }
  }

  static synchronized void cancelAllJobs(Context ctx) {
    loadLocked(ctx);
    SharedPreferences p = prefs(appCtx);
    for (JobRec r : jobs.values()) {
      if ("enqueued".equals(r.status) || "running".equals(r.status)) {
        r.status = "cancelled";
        if (p != null) {
          persistJobLocked(p, r);
        }
        disarmJobLocked(appCtx, r.id);
      }
    }
  }

  static synchronized void setJobExtras(Context ctx, int id, String enc) {
    loadLocked(ctx);
    JobRec r = jobs.get(Integer.valueOf(id));
    if (r != null) {
      r.extrasEnc = enc == null ? "" : enc;
      SharedPreferences p = prefs(appCtx);
      if (p != null) {
        persistJobLocked(p, r);
      }
    }
  }

  // ================= inbox job =================

  private static void appendJobInboxLocked(JobInboxItem item) {
    SharedPreferences p = prefs(appCtx);
    if (p == null) {
      return;
    }
    try {
      int n = p.getInt("jinbox_n", 0);
      SharedPreferences.Editor e = p.edit();
      e.putInt("jinbox_" + n + "_id", item.id);
      e.putBoolean("jinbox_" + n + "_finished", item.finished);
      e.putBoolean("jinbox_" + n + "_success", item.success);
      e.putString("jinbox_" + n + "_payload",
          item.payload == null ? "" : item.payload);
      e.putString("jinbox_" + n + "_message",
          item.message == null ? "" : item.message);
      e.putInt("jinbox_n", n + 1);
      e.commit();
    } catch (Exception e) {
      // abaikan
    }
  }

  static synchronized ArrayList<JobInboxItem> drainJobInbox(Context ctx) {
    loadLocked(ctx);
    ArrayList<JobInboxItem> out = new ArrayList<JobInboxItem>();
    SharedPreferences p = prefs(appCtx);
    if (p == null) {
      return out;
    }
    try {
      int n = p.getInt("jinbox_n", 0);
      SharedPreferences.Editor e = p.edit();
      for (int i = 0; i < n; i = i + 1) {
        JobInboxItem it = new JobInboxItem();
        it.id = p.getInt("jinbox_" + i + "_id", 0);
        it.finished = p.getBoolean("jinbox_" + i + "_finished", false);
        it.success = p.getBoolean("jinbox_" + i + "_success", false);
        it.payload = p.getString("jinbox_" + i + "_payload", "");
        if (it.payload == null) {
          it.payload = "";
        }
        it.message = p.getString("jinbox_" + i + "_message", "");
        if (it.message == null) {
          it.message = "";
        }
        out.add(it);
        e.remove("jinbox_" + i + "_id");
        e.remove("jinbox_" + i + "_finished");
        e.remove("jinbox_" + i + "_success");
        e.remove("jinbox_" + i + "_payload");
        e.remove("jinbox_" + i + "_message");
      }
      e.putInt("jinbox_n", 0);
      e.commit();
    } catch (Exception e) {
      // abaikan
    }
    return out;
  }

  private static boolean constraintsMet(Context ctx, int flags) {
    try {
      if ((flags & 1) != 0) {
        boolean charging = true;
        try {
          Intent batt = ctx.registerReceiver(null,
              new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
          if (batt != null) {
            int st = batt.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            charging = st == BatteryManager.BATTERY_STATUS_CHARGING
                || st == BatteryManager.BATTERY_STATUS_FULL;
          }
        } catch (Exception e) {
          charging = true;
        }
        if (!charging) {
          return false;
        }
      }
      if ((flags & 2) != 0) {
        try {
          Intent batt = ctx.registerReceiver(null,
              new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
          if (batt != null) {
            int level = batt.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = batt.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (level >= 0 && scale > 0) {
              int percent = (level * 100) / scale;
              if (percent <= 15) {
                return false;
              }
            }
          }
        } catch (Exception e) {
          // gagal-cek = anggap lolos
        }
      }
      if ((flags & 4) != 0) {
        boolean connected = true;
        try {
          ConnectivityManager cm = (ConnectivityManager) ctx
              .getSystemService(Context.CONNECTIVITY_SERVICE);
          if (cm != null) {
            NetworkInfo ni = cm.getActiveNetworkInfo();
            connected = ni != null && ni.isConnected();
          }
        } catch (Exception e) {
          connected = true;
        }
        if (!connected) {
          return false;
        }
      }
    } catch (Exception e) {
      return true;
    }
    return true;
  }

  static synchronized void onJobDue(Context ctx, int id) {
    loadLocked(ctx);
    JobRec r = jobs.get(Integer.valueOf(id));
    if (r == null || !"enqueued".equals(r.status)) {
      return;
    }
    long now = System.currentTimeMillis();
    if (!constraintsMet(appCtx, r.flags)) {
      r.due = now + 60000;
      SharedPreferences p = prefs(appCtx);
      if (p != null) {
        persistJobLocked(p, r);
      }
      armJobLocked(appCtx, r);
      return;
    }
    JobInboxItem started = new JobInboxItem();
    started.id = id;
    started.finished = false;
    started.payload = r.payload;
    appendJobInboxLocked(started);
    r.status = "running";
    SharedPreferences p = prefs(appCtx);
    if (p != null) {
      persistJobLocked(p, r);
    }
    if (r.periodic) {
      long iv = r.interval > 0 ? r.interval : 900000;
      long next = r.due + iv;
      while (next <= now) {
        next = next + iv;
      }
      r.due = next;
      r.status = "enqueued";
    } else {
      r.status = "succeeded";
    }
    if (p != null) {
      persistJobLocked(p, r);
    }
    JobInboxItem fin = new JobInboxItem();
    fin.id = id;
    fin.finished = true;
    fin.success = true;
    fin.payload = r.payload;
    fin.message = "OK";
    appendJobInboxLocked(fin);
    if (r.periodic) {
      armJobLocked(appCtx, r);
    }
  }

  // ================= restore =================

  static synchronized int restoreAll(Context ctx) {
    loadLocked(ctx);
    int count = 0;
    for (AlarmRec r : alarms.values()) {
      armAlarmLocked(appCtx, r);
      count = count + 1;
    }
    for (JobRec r : jobs.values()) {
      if ("enqueued".equals(r.status)) {
        armJobLocked(appCtx, r);
      }
    }
    return count;
  }

  static synchronized void setPendingRestore(Context ctx, int count) {
    loadLocked(ctx);
    SharedPreferences p = prefs(appCtx);
    if (p == null) {
      return;
    }
    try {
      p.edit().putBoolean("pending_restore", true)
          .putInt("pending_restore_count", count).commit();
    } catch (Exception e) {
      // abaikan
    }
  }

  /** -1 bila tidak ada restore tertunda. */
  static synchronized int takePendingRestore(Context ctx) {
    loadLocked(ctx);
    SharedPreferences p = prefs(appCtx);
    if (p == null) {
      return -1;
    }
    try {
      if (!p.getBoolean("pending_restore", false)) {
        return -1;
      }
      int c = p.getInt("pending_restore_count", 0);
      p.edit().putBoolean("pending_restore", false).commit();
      return c;
    } catch (Exception e) {
      return -1;
    }
  }

  static synchronized ArrayList<Integer> allIdsWithExtras(Context ctx) {
    loadLocked(ctx);
    LinkedHashMap<Integer, Boolean> seen =
        new LinkedHashMap<Integer, Boolean>();
    for (Integer id : alarms.keySet()) {
      seen.put(id, Boolean.TRUE);
    }
    for (Integer id : jobs.keySet()) {
      seen.put(id, Boolean.TRUE);
    }
    return new ArrayList<Integer>(seen.keySet());
  }

  static synchronized boolean hasExtras(Context ctx, int id) {
    loadLocked(ctx);
    AlarmRec a = alarms.get(Integer.valueOf(id));
    if (a != null && a.extrasEnc != null && a.extrasEnc.length() > 0) {
      return true;
    }
    JobRec j = jobs.get(Integer.valueOf(id));
    return j != null && j.extrasEnc != null && j.extrasEnc.length() > 0;
  }
}
