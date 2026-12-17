package com.fv7.tools;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;

import com.google.appinventor.components.annotations.DesignerComponent;
import com.google.appinventor.components.annotations.PropertyCategory;
import com.google.appinventor.components.annotations.SimpleEvent;
import com.google.appinventor.components.annotations.SimpleFunction;
import com.google.appinventor.components.annotations.SimpleObject;
import com.google.appinventor.components.annotations.SimpleProperty;
import com.google.appinventor.components.annotations.UsesBroadcastReceivers;
import com.google.appinventor.components.annotations.UsesPermissions;
import com.google.appinventor.components.annotations.androidmanifest.ActionElement;
import com.google.appinventor.components.annotations.androidmanifest.IntentFilterElement;
import com.google.appinventor.components.annotations.androidmanifest.ReceiverElement;
import com.google.appinventor.components.common.ComponentCategory;
import com.google.appinventor.components.runtime.AndroidNonvisibleComponent;
import com.google.appinventor.components.runtime.ComponentContainer;
import com.google.appinventor.components.runtime.OnDestroyListener;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

@DesignerComponent(
    version = 1,
    description = "Tools_Task V2: penjadwal ber-id tiga keluarga. Tugas "
        + "dalam-aplikasi (sekali jalan, berulang, pada epoch) hidup selama "
        + "proses berjalan; job persisten lintas proses dan boot dengan "
        + "constraint; alarm sistem persisten yang pulih otomatis saat boot "
        + "dan saat paket diganti. Id bebas dari CreateUniqueId Tools_Base "
        + "dan terpisah per keluarga. Payload teks diteruskan apa adanya; "
        + "data kompleks lewat JSON Tools_Base. Kegagalan penjadwalan "
        + "dilaporkan lewat ErrorOccurred; status akhir selalu bisa "
        + "dibaca lewat blok Get bila event terlewat.",
    category = ComponentCategory.EXTENSION,
    nonVisible = true,
    androidMinSdk = 21,
    iconName = "aiwebres/tools_task.jpg",
    helpUrl = "https://github.com/VB-7/MiT-File_Manager")
@SimpleObject(external = true)
@UsesPermissions({"android.permission.WAKE_LOCK",
    "android.permission.RECEIVE_BOOT_COMPLETED",
    "android.permission.SCHEDULE_EXACT_ALARM",
    "android.permission.POST_NOTIFICATIONS"})
@UsesBroadcastReceivers(receivers = {
    @ReceiverElement(name = "com.fv7.tools.TaskBootReceiver",
        exported = "true",
        intentFilters = {
            @IntentFilterElement(actionElements = {
                @ActionElement(
                    name = "android.intent.action.BOOT_COMPLETED"),
                @ActionElement(
                    name = "android.intent.action.MY_PACKAGE_REPLACED"),
                @ActionElement(
                    name = "android.intent.action.QUICKBOOT_POWERON") }) }),
    @ReceiverElement(name = "com.fv7.tools.TaskAlarmReceiver",
        exported = "false",
        intentFilters = {
            @IntentFilterElement(actionElements = {
                @ActionElement(name = "com.fv7.tools.TASK_ALARM") }) }),
    @ReceiverElement(name = "com.fv7.tools.TaskJobReceiver",
        exported = "false",
        intentFilters = {
            @IntentFilterElement(actionElements = {
                @ActionElement(name = "com.fv7.tools.TASK_JOB") }) }) })
public class Tools_Task extends AndroidNonvisibleComponent
    implements OnDestroyListener {

  private static final String CHANNEL_ID = "tools_task_channel";
  private static final long MIN_ALARM_INTERVAL = 1000L;
  private static final long MIN_JOB_INTERVAL = 900000L;

  private final Context context;
  private final Activity activity;

  private static volatile Tools_Task liveField = null;
  private static Handler mainHandler = null;
  private static final Object lock = new Object();

  private static final HashMap<Integer, TaskRec> tasks =
      new HashMap<Integer, TaskRec>();
  private static final ArrayList<Integer> taskRegistry =
      new ArrayList<Integer>();
  private static final HashMap<Integer, HashMap<String, String>> extrasAll =
      new HashMap<Integer, HashMap<String, String>>();

  private static int lastFiredTaskId = 0;
  private static String lastFiredPayload = "";
  private static long lastFiredAt = 0;

  private static PowerManager.WakeLock wakeLock = null;
  private static final HashSet<Integer> shownNotifIds =
      new HashSet<Integer>();

  private static final class TaskRec {
    int id;
    String payload = "";
    String kind = "once";
    long delay;
    long interval;
    int repeatCount;
    int tick;
    String status = "pending";
    boolean success;
    String message = "";
    long scheduledAt;
    long nextFire;
    long remaining;
    Runnable runner;
  }

  static Tools_Task liveInstance() {
    return liveField;
  }

  private static Handler main() {
    synchronized (lock) {
      if (mainHandler == null) {
        try {
          mainHandler = new Handler(Looper.getMainLooper());
        } catch (Exception e) {
          mainHandler = null;
        }
      }
      return mainHandler;
    }
  }

  public Tools_Task(ComponentContainer container) {
    super(container.$form());
    this.context = container.$context();
    this.activity = container.$context();
    liveField = this;
    try {
      TaskStore.restoreAll(context);
    } catch (Exception e) {
      // abaikan: penjadwalan berikutnya tetap jalan
    }
    try {
      ArrayList<Integer> withExtras =
          TaskStore.allIdsWithExtras(context);
      for (int i = 0; i < withExtras.size(); i = i + 1) {
        int eid = withExtras.get(i).intValue();
        HashMap<String, String> snap =
            TaskStore.extrasSnapshot(context, eid);
        if (snap == null || snap.isEmpty()) {
          continue;
        }
        synchronized (lock) {
          HashMap<String, String> mine =
              extrasAll.get(Integer.valueOf(eid));
          if (mine == null) {
            mine = new HashMap<String, String>();
            extrasAll.put(Integer.valueOf(eid), mine);
          }
          for (Map.Entry<String, String> en : snap.entrySet()) {
            if (!mine.containsKey(en.getKey())) {
              mine.put(en.getKey(), en.getValue());
            }
          }
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    try {
      Handler h = main();
      if (h != null) {
        h.postDelayed(new Runnable() {
          public void run() {
            drainInboxes();
            int pending = -1;
            try {
              pending = TaskStore.takePendingRestore(context);
            } catch (Exception e) {
              pending = -1;
            }
            if (pending >= 0) {
              AlarmsRestored(pending);
            }
          }
        }, 600);
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  public void onDestroy() {
    if (liveField == this) {
      liveField = null;
    }
  }

  void drainInboxes() {
    try {
      ArrayList<TaskStore.AlarmInboxItem> items =
          TaskStore.drainAlarmInbox(context);
      for (int i = 0; i < items.size(); i = i + 1) {
        TaskStore.AlarmInboxItem item = items.get(i);
        AlarmFired(item.id, item.payload == null ? "" : item.payload);
      }
    } catch (Exception e) {
      // abaikan
    }
    try {
      ArrayList<TaskStore.JobInboxItem> items =
          TaskStore.drainJobInbox(context);
      for (int i = 0; i < items.size(); i = i + 1) {
        TaskStore.JobInboxItem item = items.get(i);
        String pay = item.payload == null ? "" : item.payload;
        if (item.finished) {
          JobFinished(item.id, item.success, pay,
              item.message == null ? "" : item.message);
          hideNotificationSilent(item.id);
        } else {
          JobStarted(item.id, pay);
        }
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  void fireAlarmsRestored(int count) {
    AlarmsRestored(count);
  }

  private static boolean isActiveStatus(String status) {
    return "pending".equals(status) || "running".equals(status)
        || "paused".equals(status);
  }

  private static Runnable createRunner(final TaskRec rec) {
    return new Runnable() {
      public void run() {
        fireTaskStatic(rec);
      }
    };
  }

  private static void fireTaskStatic(TaskRec rec) {
    boolean fireTick = false;
    boolean fireDone = false;
    boolean isRepeat = false;
    long iv = 0;
    int tickNow = 0;
    int fid = rec.id;
    String pay = "";
    synchronized (lock) {
      if (!"pending".equals(rec.status)) {
        return;
      }
      pay = rec.payload == null ? "" : rec.payload;
      isRepeat = "repeat".equals(rec.kind);
      iv = rec.interval;
      rec.status = "running";
      long now = System.currentTimeMillis();
      if (isRepeat) {
        if (rec.repeatCount == 0) {
          rec.status = "finished";
          rec.success = true;
          rec.message = "OK";
          lastFiredTaskId = fid;
          lastFiredPayload = pay;
          lastFiredAt = now;
          fireDone = true;
        } else {
          rec.tick = rec.tick + 1;
          tickNow = rec.tick;
          lastFiredTaskId = fid;
          lastFiredPayload = pay;
          lastFiredAt = now;
          fireTick = true;
          if (rec.repeatCount > 0 && rec.tick >= rec.repeatCount) {
            rec.status = "finished";
            rec.success = true;
            rec.message = "OK";
            fireDone = true;
          } else {
            rec.status = "pending";
            rec.nextFire = now + rec.interval;
          }
        }
      } else {
        rec.tick = 1;
        rec.status = "finished";
        rec.success = true;
        rec.message = "OK";
        lastFiredTaskId = fid;
        lastFiredPayload = pay;
        lastFiredAt = now;
        fireDone = true;
      }
    }
    Tools_Task inst = liveField;
    if (inst != null) {
      if (fireTick) {
        inst.TaskTick(fid, tickNow, pay);
      }
      if (fireDone) {
        inst.TaskFinished(fid, true, pay, "OK");
      }
    }
    if (!fireDone && isRepeat) {
      try {
        Handler h = main();
        if (h != null && rec.runner != null) {
          h.postDelayed(rec.runner, iv);
        }
      } catch (Exception e) {
        // abaikan
      }
    }
  }

  private boolean scheduleKind(int id, String kind, long delay,
      long interval, int repeatCount, String payload) {
    if (id < 1) {
      Shared.err(this, "Task", id,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return false;
    }
    long clampedDelay = Math.max(0, delay);
    long clampedInterval =
        "repeat".equals(kind) ? Math.max(1, interval) : 0;
    int clampedCount = repeatCount < -1 ? -1 : repeatCount;
    TaskRec rec = new TaskRec();
    synchronized (lock) {
      TaskRec old = tasks.get(Integer.valueOf(id));
      if (old != null && isActiveStatus(old.status)) {
        Shared.err(this, "Task", id, "ID " + id
            + " masih aktif di keluarga Task (CancelTask dulu)");
        return false;
      }
      if (old != null && mainHandler != null && old.runner != null) {
        try {
          mainHandler.removeCallbacks(old.runner);
        } catch (Exception e) {
          // abaikan
        }
      }
      rec.id = id;
      rec.kind = kind;
      rec.payload = payload == null ? "" : payload;
      rec.delay = clampedDelay;
      rec.interval = clampedInterval;
      rec.repeatCount = clampedCount;
      rec.tick = 0;
      rec.status = "pending";
      rec.success = false;
      rec.message = "";
      rec.scheduledAt = System.currentTimeMillis();
      rec.nextFire = rec.scheduledAt + clampedDelay;
      rec.remaining = 0;
      rec.runner = createRunner(rec);
      tasks.put(Integer.valueOf(id), rec);
      if (!taskRegistry.contains(Integer.valueOf(id))) {
        taskRegistry.add(Integer.valueOf(id));
      }
    }
    Handler h = main();
    if (h == null) {
      synchronized (lock) {
        rec.status = "failed";
        rec.message = "handler tidak ada";
      }
      Shared.err(this, "Task", id, "penjadwal tidak tersedia");
      return false;
    }
    try {
      h.postDelayed(rec.runner, clampedDelay);
    } catch (Exception e) {
      synchronized (lock) {
        rec.status = "failed";
        String m = e.getMessage();
        rec.message = m == null ? "gagal menjadwalkan" : m;
      }
      Shared.err(this, "Task", id, "penjadwal tidak tersedia");
      return false;
    }
    TaskStarted(id, rec.payload);
    return true;
  }

  // ================= registry tugas =================

  @SimpleFunction(description = "Daftar semua id tugas terdaftar (termasuk "
      + "yang sudah selesai) urut pendaftaran. Id tugas yang aktif saja "
      + "disaring dengan IsTaskIdActive.")
  public List<Integer> GetListTaskIds() {
    synchronized (lock) {
      return new ArrayList<Integer>(taskRegistry);
    }
  }

  @SimpleFunction(description = "Id tugas pertama terdaftar; -1 bila "
      + "belum ada.")
  public int GetFirstTaskId() {
    synchronized (lock) {
      if (taskRegistry.isEmpty()) {
        return -1;
      }
      return taskRegistry.get(0).intValue();
    }
  }

  @SimpleFunction(description = "Id tugas aktif (pending/running) yang "
      + "paling akhir dijadwalkan; -1 bila tidak ada yang aktif.")
  public int GetCurrentActiveTaskId() {
    synchronized (lock) {
      int best = -1;
      long bestAt = -1;
      for (int i = 0; i < taskRegistry.size(); i = i + 1) {
        Integer id = taskRegistry.get(i);
        TaskRec rec = tasks.get(id);
        if (rec != null && isActiveStatus(rec.status)
            && rec.scheduledAt >= bestAt) {
          bestAt = rec.scheduledAt;
          best = id.intValue();
        }
      }
      return best;
    }
  }

  @SimpleFunction(description = "Id tepat sebelum UniqueId dalam urutan "
      + "pendaftaran; -1 bila UniqueId pertama atau belum terdaftar.")
  public int GetPreviousTaskId(int uniqueId) {
    synchronized (lock) {
      int idx = taskRegistry.indexOf(Integer.valueOf(uniqueId));
      if (idx <= 0) {
        return -1;
      }
      return taskRegistry.get(idx - 1).intValue();
    }
  }

  @SimpleFunction(description = "True bila UniqueId terdaftar dan sedang "
      + "pending/running (termasuk yang dijeda tetap dihitung aktif).")
  public boolean IsTaskIdActive(int uniqueId) {
    synchronized (lock) {
      TaskRec rec = tasks.get(Integer.valueOf(uniqueId));
      return rec != null && isActiveStatus(rec.status);
    }
  }

  @SimpleFunction(description = "Hapus UniqueId dari registry tugas. "
      + "Tidak membatalkan tugas yang sedang jalan; pakai CancelTask dulu "
      + "bila perlu.")
  public void RemoveTaskId(int uniqueId) {
    boolean drop = false;
    synchronized (lock) {
      Integer key = Integer.valueOf(uniqueId);
      taskRegistry.remove(key);
      TaskRec rec = tasks.get(key);
      if (rec != null && !isActiveStatus(rec.status)) {
        tasks.remove(key);
        drop = true;
      }
    }
    if (drop) {
      maybeDropExtras(uniqueId);
    }
  }

  // ================= tugas: jadwal =================

  @SimpleFunction(description = "Jadwalkan tugas sekali jalan: UniqueId + "
      + "DelayMillis + Payload. TaskStarted menyala saat jadwal diterima; "
      + "TaskFinished menyala sekali saat jatuh tempo. DelayMillis negatif "
      + "dianggap 0. Id yang masih aktif di keluarga Task ditolak.")
  public void ScheduleOnce(int uniqueId, long delayMillis, String payload) {
    scheduleKind(uniqueId, "once", delayMillis, 0, 1, payload);
  }

  @SimpleFunction(description = "Jadwalkan tugas berulang: UniqueId + "
      + "InitialDelayMillis + IntervalMillis + RepeatCount + Payload. "
      + "RepeatCount adalah total tick; -1 berarti tanpa akhir; 0 berarti "
      + "selesai tanpa tick sama sekali. Tiap tick menyala lewat TaskTick.")
  public void ScheduleRepeating(int uniqueId, long initialDelayMillis,
      long intervalMillis, long repeatCount, String payload) {
    int clamped;
    if (repeatCount < -1) {
      clamped = -1;
    } else if (repeatCount > Integer.MAX_VALUE) {
      clamped = Integer.MAX_VALUE;
    } else {
      clamped = (int) repeatCount;
    }
    scheduleKind(uniqueId, "repeat", initialDelayMillis, intervalMillis,
        clamped, payload);
  }

  @SimpleFunction(description = "Jadwalkan tugas pada EpochMillis (epoch "
      + "mili-detik, lihat GetNowMillis). Waktu yang sudah lewat berarti "
      + "langsung jalan.")
  public void ScheduleAt(int uniqueId, long epochMillis, String payload) {
    long delay = epochMillis - System.currentTimeMillis();
    scheduleKind(uniqueId, "once", delay, 0, 1, payload);
  }

  // ================= tugas: kendali =================

  @SimpleFunction(description = "Bekukan hitung mundur tugas ber-UniqueId "
      + "beserta sisa waktunya; lanjutkan dengan ResumeTask. Berlaku juga "
      + "untuk tugas sekali jalan yang belum menyala. Id tidak aktif = "
      + "diam tanpa efek.")
  public void PauseTask(int uniqueId) {
    synchronized (lock) {
      TaskRec rec = tasks.get(Integer.valueOf(uniqueId));
      if (rec == null || !"pending".equals(rec.status)) {
        return;
      }
      try {
        if (mainHandler != null && rec.runner != null) {
          mainHandler.removeCallbacks(rec.runner);
        }
      } catch (Exception e) {
        // abaikan
      }
      long left = rec.nextFire - System.currentTimeMillis();
      rec.remaining = left > 0 ? left : 0;
      rec.status = "paused";
    }
  }

  @SimpleFunction(description = "Lanjutkan tugas yang dibekukan PauseTask "
      + "dari sisa waktunya. Id yang tidak sedang dijeda = diam tanpa efek.")
  public void ResumeTask(int uniqueId) {
    TaskRec rec;
    long wait;
    synchronized (lock) {
      rec = tasks.get(Integer.valueOf(uniqueId));
      if (rec == null || !"paused".equals(rec.status)) {
        return;
      }
      rec.status = "pending";
      if (rec.remaining > 0) {
        wait = rec.remaining;
      } else if ("once".equals(rec.kind)) {
        wait = 0;
      } else {
        wait = rec.interval;
      }
      rec.nextFire = System.currentTimeMillis() + wait;
      rec.remaining = 0;
    }
    Handler h = main();
    if (h == null || rec.runner == null) {
      synchronized (lock) {
        rec.status = "failed";
        rec.message = "handler tidak ada";
      }
      return;
    }
    try {
      h.postDelayed(rec.runner, wait);
    } catch (Exception e) {
      synchronized (lock) {
        rec.status = "failed";
        String m = e.getMessage();
        rec.message = m == null ? "resume gagal" : m;
      }
    }
  }

  @SimpleFunction(description = "Batalkan tugas ber-UniqueId: TaskCancelled "
      + "menyala dan status akhir menjadi cancelled. Id tidak aktif = "
      + "diam tanpa efek.")
  public void CancelTask(int uniqueId) {
    boolean fire = false;
    synchronized (lock) {
      TaskRec rec = tasks.get(Integer.valueOf(uniqueId));
      if (rec != null && isActiveStatus(rec.status)) {
        try {
          if (mainHandler != null && rec.runner != null) {
            mainHandler.removeCallbacks(rec.runner);
          }
        } catch (Exception e) {
          // abaikan
        }
        rec.status = "cancelled";
        rec.success = false;
        rec.message = "dibatalkan";
        fire = true;
      }
    }
    if (fire) {
      TaskCancelled(uniqueId);
    }
  }

  @SimpleFunction(description = "Batalkan semua tugas aktif; TaskCancelled "
      + "menyala sekali per tugas yang dibatalkan.")
  public void SetCancelAllTasks() {
    ArrayList<Integer> ids = new ArrayList<Integer>();
    synchronized (lock) {
      for (int i = 0; i < taskRegistry.size(); i = i + 1) {
        Integer id = taskRegistry.get(i);
        TaskRec rec = tasks.get(id);
        if (rec != null && isActiveStatus(rec.status)) {
          ids.add(id);
        }
      }
    }
    for (int i = 0; i < ids.size(); i = i + 1) {
      CancelTask(ids.get(i).intValue());
    }
  }

  // ================= tugas: kueri =================

  @SimpleFunction(description = "True bila tugas ber-UniqueId sedang "
      + "dibekukan PauseTask.")
  public boolean IsTaskPaused(int uniqueId) {
    synchronized (lock) {
      TaskRec rec = tasks.get(Integer.valueOf(uniqueId));
      return rec != null && "paused".equals(rec.status);
    }
  }

  @SimpleFunction(description = "Sisa mili-detik sampai tick/selesai "
      + "berikutnya (beku selama dijeda); -1 bila tugas tidak aktif.")
  public long GetTaskRemaining(int uniqueId) {
    synchronized (lock) {
      TaskRec rec = tasks.get(Integer.valueOf(uniqueId));
      if (rec == null || !isActiveStatus(rec.status)) {
        return -1;
      }
      if ("paused".equals(rec.status)) {
        return rec.remaining;
      }
      long left = rec.nextFire - System.currentTimeMillis();
      return left > 0 ? left : 0;
    }
  }

  @SimpleFunction(description = "Mili-detik dinding sejak jadwal diterima "
      + "(termasuk waktu jeda); -1 bila id tidak dikenal.")
  public long GetTaskElapsed(int uniqueId) {
    synchronized (lock) {
      TaskRec rec = tasks.get(Integer.valueOf(uniqueId));
      if (rec == null) {
        return -1;
      }
      return System.currentTimeMillis() - rec.scheduledAt;
    }
  }

  @SimpleFunction(description = "Status tugas: pending, running, paused, "
      + "finished, cancelled, failed; id tidak dikenal = unknown.")
  public String GetTaskStatus(int uniqueId) {
    synchronized (lock) {
      TaskRec rec = tasks.get(Integer.valueOf(uniqueId));
      return rec == null ? "unknown" : rec.status;
    }
  }

  @SimpleFunction(description = "List [jumlah tick selesai, total tick]: "
      + "total -1 berarti tanpa akhir. List kosong bila id tidak dikenal.")
  public List<Object> GetTaskProgress(int uniqueId) {
    ArrayList<Object> out = new ArrayList<Object>();
    synchronized (lock) {
      TaskRec rec = tasks.get(Integer.valueOf(uniqueId));
      if (rec == null) {
        return out;
      }
      int total = "repeat".equals(rec.kind) ? rec.repeatCount : 1;
      out.add(Integer.valueOf(rec.tick));
      out.add(Integer.valueOf(total));
      return out;
    }
  }

  @SimpleFunction(description = "List [Success, Payload, Message] setelah "
      + "TaskFinished atau pembatalan; list kosong bila belum selesai "
      + "atau id tidak dikenal.")
  public List<Object> GetTaskResult(int uniqueId) {
    ArrayList<Object> out = new ArrayList<Object>();
    synchronized (lock) {
      TaskRec rec = tasks.get(Integer.valueOf(uniqueId));
      if (rec == null || !("finished".equals(rec.status)
          || "cancelled".equals(rec.status)
          || "failed".equals(rec.status))) {
        return out;
      }
      out.add(Boolean.valueOf(rec.success));
      out.add(rec.payload == null ? "" : rec.payload);
      out.add(rec.message == null ? "" : rec.message);
      return out;
    }
  }

  @SimpleFunction(description = "UniqueId dari tick/selesai terakhir; 0 "
      + "bila belum pernah ada yang menyala.")
  public int GetLastFiredTaskId() {
    synchronized (lock) {
      return lastFiredTaskId;
    }
  }

  @SimpleFunction(description = "Payload dari tick/selesai terakhir; "
      + "kosong bila belum pernah ada yang menyala.")
  public String GetLastFiredPayload() {
    synchronized (lock) {
      return lastFiredPayload == null ? "" : lastFiredPayload;
    }
  }

  @SimpleFunction(description = "Waktu epoch mili-detik dari tick/selesai "
      + "terakhir; 0 bila belum pernah ada yang menyala.")
  public long GetLastFiredTime() {
    synchronized (lock) {
      return lastFiredAt;
    }
  }

  @SimpleFunction(description = "Epoch mili-detik saat ini (acuan untuk "
      + "ScheduleAt dan ScheduleAlarm).")
  public long GetNowMillis() {
    return System.currentTimeMillis();
  }


  // ================= job: jadwal =================

  private static int jobFlags(boolean requireCharging,
      boolean requireBatteryNotLow, boolean requireNetwork) {
    int flags = 0;
    if (requireCharging) {
      flags = flags | 1;
    }
    if (requireBatteryNotLow) {
      flags = flags | 2;
    }
    if (requireNetwork) {
      flags = flags | 4;
    }
    return flags;
  }

  @SimpleFunction(description = "Jadwalkan job sekali jalan yang "
      + "persisten (bertahan lintas proses dan boot): UniqueId + "
      + "DelayMillis + Payload + RequireCharging + "
      + "RequireBatteryNotLow + RequireNetwork. DelayMillis negatif "
      + "dianggap 0. Constraint yang belum terpenuhi saat jatuh tempo "
      + "menunda job sampai constraint terpenuhi. Id yang masih aktif "
      + "di keluarga Job ditolak.")
  public void ScheduleJob(int uniqueId, long delayMillis, String payload,
      boolean requireCharging, boolean requireBatteryNotLow,
      boolean requireNetwork) {
    if (uniqueId < 1) {
      Shared.err(this, "Job", uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    try {
      if (TaskStore.jobActive(context, uniqueId)) {
        Shared.err(this, "Job", uniqueId, "ID " + uniqueId
            + " masih aktif di keluarga Job (CancelJob dulu)");
        return;
      }
    } catch (Exception e) {
      // abaikan
    }
    TaskStore.JobRec rec = new TaskStore.JobRec();
    rec.id = uniqueId;
    rec.payload = payload == null ? "" : payload;
    rec.periodic = false;
    rec.interval = 0;
    rec.due = System.currentTimeMillis() + Math.max(0, delayMillis);
    rec.status = "enqueued";
    rec.flags = jobFlags(requireCharging, requireBatteryNotLow,
        requireNetwork);
    rec.extrasEnc = "";
    boolean armed;
    try {
      armed = TaskStore.scheduleJob(context, rec);
    } catch (Exception e) {
      armed = false;
    }
    if (!armed) {
      Shared.err(this, "Job", uniqueId,
          "job gagal dijadwalkan (alarm manager tidak tersedia)");
    }
  }

  @SimpleFunction(description = "Jadwalkan job berkala yang persisten: "
      + "UniqueId + IntervalMillis + Payload + RequireCharging + "
      + "RequireBatteryNotLow + RequireNetwork. Interval di bawah "
      + "900000 ms dipaksakan menjadi 900000 ms (15 menit). Job pertama "
      + "jalan setelah satu interval penuh.")
  public void SchedulePeriodicJob(int uniqueId, long intervalMillis,
      String payload, boolean requireCharging,
      boolean requireBatteryNotLow, boolean requireNetwork) {
    if (uniqueId < 1) {
      Shared.err(this, "Job", uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    try {
      if (TaskStore.jobActive(context, uniqueId)) {
        Shared.err(this, "Job", uniqueId, "ID " + uniqueId
            + " masih aktif di keluarga Job (CancelJob dulu)");
        return;
      }
    } catch (Exception e) {
      // abaikan
    }
    long interval = Math.max(MIN_JOB_INTERVAL, intervalMillis);
    TaskStore.JobRec rec = new TaskStore.JobRec();
    rec.id = uniqueId;
    rec.payload = payload == null ? "" : payload;
    rec.periodic = true;
    rec.interval = interval;
    rec.due = System.currentTimeMillis() + interval;
    rec.status = "enqueued";
    rec.flags = jobFlags(requireCharging, requireBatteryNotLow,
        requireNetwork);
    rec.extrasEnc = "";
    boolean armed;
    try {
      armed = TaskStore.scheduleJob(context, rec);
    } catch (Exception e) {
      armed = false;
    }
    if (!armed) {
      Shared.err(this, "Job", uniqueId,
          "job gagal dijadwalkan (alarm manager tidak tersedia)");
    }
  }

  // ================= job: kendali dan kueri =================

  @SimpleFunction(description = "Batalkan job ber-UniqueId; status akhir "
      + "menjadi cancelled.")
  public void CancelJob(int uniqueId) {
    try {
      TaskStore.cancelJob(context, uniqueId);
    } catch (Exception e) {
      // abaikan
    }
    hideNotificationSilent(uniqueId);
    maybeDropExtras(uniqueId);
  }

  @SimpleFunction(description = "Batalkan semua job aktif dan sembunyikan "
      + "notifikasi ongoing yang sedang tampil.")
  public void SetCancelAllJobs() {
    ArrayList<Integer> ids;
    try {
      ids = TaskStore.pendingJobIds(context);
    } catch (Exception e) {
      ids = new ArrayList<Integer>();
    }
    try {
      TaskStore.cancelAllJobs(context);
    } catch (Exception e) {
      // abaikan
    }
    ArrayList<Integer> shown;
    synchronized (lock) {
      shown = new ArrayList<Integer>(shownNotifIds);
    }
    for (int i = 0; i < shown.size(); i = i + 1) {
      hideNotificationSilent(shown.get(i).intValue());
    }
    for (int i = 0; i < ids.size(); i = i + 1) {
      maybeDropExtras(ids.get(i).intValue());
    }
  }

  @SimpleFunction(description = "Status job: enqueued, running, "
      + "succeeded, failed, cancelled; id tidak dikenal = unknown. "
      + "Inilah sumber kebenaran hasil job; event JobStarted/JobFinished "
      + "hanya menyala selama proses hidup.")
  public String GetJobStatus(int uniqueId) {
    try {
      TaskStore.JobRec snap = TaskStore.jobSnapshot(context, uniqueId);
      if (snap == null || snap.status == null) {
        return "unknown";
      }
      return snap.status;
    } catch (Exception e) {
      return "unknown";
    }
  }

  @SimpleFunction(description = "Daftar UniqueId job yang sedang "
      + "enqueued/running.")
  public List<Integer> GetPendingJobIds() {
    try {
      return TaskStore.pendingJobIds(context);
    } catch (Exception e) {
      return new ArrayList<Integer>();
    }
  }

  // ================= notifikasi ongoing job =================

  private void ensureChannel() {
    try {
      if (Build.VERSION.SDK_INT >= 26) {
        NotificationManager nm = (NotificationManager) context
            .getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
          NotificationChannel ch = new NotificationChannel(CHANNEL_ID,
              "Tools Task", NotificationManager.IMPORTANCE_DEFAULT);
          nm.createNotificationChannel(ch);
        }
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  private void hideNotificationSilent(int id) {
    synchronized (lock) {
      shownNotifIds.remove(Integer.valueOf(id));
    }
    try {
      NotificationManager nm = (NotificationManager) context
          .getSystemService(Context.NOTIFICATION_SERVICE);
      if (nm != null) {
        nm.cancel(id);
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "Tampilkan notifikasi ongoing ber-UniqueId "
      + "selama job berjalan: Title + Text. Otomatis hilang saat job "
      + "selesai/dibatalkan atau lewat SetHideOngoingNotification.")
  public void SetShowOngoingNotification(int uniqueId, String title,
      String text) {
    ensureChannel();
    final String t = title == null ? "" : title;
    final String x = text == null ? "" : text;
    final int nid = uniqueId;
    try {
      activity.runOnUiThread(new Runnable() {
        public void run() {
          try {
            int icon = android.R.drawable.ic_dialog_info;
            try {
              int appIcon = context.getApplicationInfo().icon;
              if (appIcon != 0) {
                icon = appIcon;
              }
            } catch (Exception e) {
              // pakai bawaan
            }
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
              b = new Notification.Builder(activity, CHANNEL_ID);
            } else {
              b = new Notification.Builder(activity);
            }
            b.setContentTitle(t).setContentText(x).setSmallIcon(icon)
                .setOngoing(true).setAutoCancel(false);
            try {
              Intent launch = context.getPackageManager()
                  .getLaunchIntentForPackage(context.getPackageName());
              if (launch != null) {
                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= 23) {
                  flags = flags | PendingIntent.FLAG_IMMUTABLE;
                }
                PendingIntent pi = PendingIntent.getActivity(activity, nid,
                    launch, flags);
                b.setContentIntent(pi);
              }
            } catch (Exception e) {
              // tanpa tap-action
            }
            NotificationManager nm = (NotificationManager) context
                .getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
              Shared.err(Tools_Task.this, "Job", nid,
                  "layanan notifikasi tidak ada");
              return;
            }
            if (Build.VERSION.SDK_INT >= 16) {
              nm.notify(nid, b.build());
            } else {
              nm.notify(nid, b.getNotification());
            }
            synchronized (lock) {
              shownNotifIds.add(Integer.valueOf(nid));
            }
          } catch (SecurityException se) {
            Shared.err(Tools_Task.this, "Job", nid,
                "izin notifikasi belum diberikan");
          } catch (Exception e) {
            String m = e.getMessage();
            Shared.err(Tools_Task.this, "Job", nid,
                m == null ? "notifikasi gagal" : m);
          }
        }
      });
    } catch (Exception e) {
      String m = e.getMessage();
      Shared.err(this, "Job", nid,
          m == null ? "notifikasi gagal" : m);
    }
  }

  @SimpleFunction(description = "Sembunyikan notifikasi ongoing "
      + "ber-UniqueId.")
  public void SetHideOngoingNotification(int uniqueId) {
    hideNotificationSilent(uniqueId);
  }

  // ================= alarm =================

  private boolean scheduleAlarmRec(TaskStore.AlarmRec rec) {
    try {
      if (TaskStore.isAlarmPresent(context, rec.id)) {
        Shared.err(this, "Alarm", rec.id, "ID " + rec.id
            + " masih terpasang di keluarga Alarm (CancelAlarm dulu)");
        return false;
      }
    } catch (Exception e) {
      // abaikan
    }
    int res;
    try {
      res = TaskStore.scheduleAlarm(context, rec);
    } catch (Exception e) {
      res = 2;
    }
    if (res == 1) {
      Shared.err(this, "Alarm", rec.id,
          "izin alarm presisi belum diberikan; alarm dijadwalkan tidak presisi");
      return true;
    }
    if (res == 2) {
      Shared.err(this, "Alarm", rec.id, "alarm gagal dijadwalkan");
      try {
        TaskStore.cancelAlarm(context, rec.id);
      } catch (Exception e) {
        // abaikan
      }
      maybeDropExtras(rec.id);
      return false;
    }
    return true;
  }

  @SimpleFunction(description = "Pasang alarm sistem sekali bunyi yang "
      + "persisten: UniqueId + EpochMillis + Payload + Exact. Exact=true "
      + "membutuhkan izin alarm presisi; bila belum diberikan alarm tetap "
      + "dipasang tidak presisi disertai ErrorOccurred. Waktu yang sudah "
      + "lewat berarti langsung bunyi. Alarm pulih otomatis setelah boot "
      + "dan setelah paket diganti.")
  public void ScheduleAlarm(int uniqueId, long epochMillis, String payload,
      boolean exact) {
    if (uniqueId < 1) {
      Shared.err(this, "Alarm", uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    TaskStore.AlarmRec rec = new TaskStore.AlarmRec();
    rec.id = uniqueId;
    rec.epoch = epochMillis <= 0
        ? System.currentTimeMillis() + 1000 : epochMillis;
    rec.interval = 0;
    rec.payload = payload == null ? "" : payload;
    rec.exact = exact;
    rec.extrasEnc = "";
    scheduleAlarmRec(rec);
  }

  @SimpleFunction(description = "Pasang alarm sistem berulang yang "
      + "persisten: UniqueId + FirstEpochMillis + IntervalMillis + "
      + "Payload. IntervalMillis minimal 1000. Ketepatan mengikuti "
      + "kebijakan platform; alarm dijadwalkan ulang otomatis setelah "
      + "tiap bunyi.")
  public void ScheduleRepeatingAlarm(int uniqueId, long firstEpochMillis,
      long intervalMillis, String payload) {
    if (uniqueId < 1) {
      Shared.err(this, "Alarm", uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    if (intervalMillis < MIN_ALARM_INTERVAL) {
      Shared.err(this, "Alarm", uniqueId,
          "interval alarm berulang minimal 1000 ms");
      return;
    }
    TaskStore.AlarmRec rec = new TaskStore.AlarmRec();
    rec.id = uniqueId;
    rec.epoch = firstEpochMillis <= 0
        ? System.currentTimeMillis() + 1000 : firstEpochMillis;
    rec.interval = intervalMillis;
    rec.payload = payload == null ? "" : payload;
    rec.exact = false;
    rec.extrasEnc = "";
    scheduleAlarmRec(rec);
  }

  @SimpleFunction(description = "Pasang alarm harian pada jam dinding: "
      + "UniqueId + Hour (0-23) + Minute (0-59) + Payload. Bunyi pertama "
      + "hari ini bila jamnya belum lewat, selain itu besok; lalu "
      + "berulang tiap 24 jam. Jam/menit di luar rentang = ErrorOccurred.")
  public void ScheduleDailyAt(int uniqueId, int hour, int minute,
      String payload) {
    if (uniqueId < 1) {
      Shared.err(this, "Alarm", uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
      Shared.err(this, "Alarm", uniqueId, "jam 0-23, menit 0-59");
      return;
    }
    Calendar c = Calendar.getInstance();
    c.set(Calendar.HOUR_OF_DAY, hour);
    c.set(Calendar.MINUTE, minute);
    c.set(Calendar.SECOND, 0);
    c.set(Calendar.MILLISECOND, 0);
    long epoch = c.getTimeInMillis();
    if (epoch <= System.currentTimeMillis()) {
      epoch = epoch + 86400000L;
    }
    TaskStore.AlarmRec rec = new TaskStore.AlarmRec();
    rec.id = uniqueId;
    rec.epoch = epoch;
    rec.interval = 86400000L;
    rec.payload = payload == null ? "" : payload;
    rec.exact = false;
    rec.extrasEnc = "";
    scheduleAlarmRec(rec);
  }

  @SimpleFunction(description = "Cabut alarm sistem ber-UniqueId "
      + "beserta simpanan persistennya. Diam tanpa event.")
  public void CancelAlarm(int uniqueId) {
    try {
      TaskStore.cancelAlarm(context, uniqueId);
    } catch (Exception e) {
      // abaikan
    }
    maybeDropExtras(uniqueId);
  }

  @SimpleFunction(description = "Cabut semua alarm sistem beserta "
      + "simpanan persistennya. Diam tanpa event.")
  public void SetCancelAllAlarms() {
    ArrayList<Integer> ids;
    try {
      ids = TaskStore.alarmIds(context);
    } catch (Exception e) {
      ids = new ArrayList<Integer>();
    }
    try {
      TaskStore.cancelAllAlarms(context);
    } catch (Exception e) {
      // abaikan
    }
    for (int i = 0; i < ids.size(); i = i + 1) {
      maybeDropExtras(ids.get(i).intValue());
    }
  }

  @SimpleFunction(description = "True bila alarm sistem ber-UniqueId "
      + "sedang terpasang.")
  public boolean IsAlarmSet(int uniqueId) {
    try {
      return TaskStore.isAlarmPresent(context, uniqueId);
    } catch (Exception e) {
      return false;
    }
  }

  @SimpleFunction(description = "Daftar UniqueId semua alarm sistem yang "
      + "terpasang, termasuk hasil pulihan boot.")
  public List<Integer> GetPendingAlarmIds() {
    try {
      return TaskStore.alarmIds(context);
    } catch (Exception e) {
      return new ArrayList<Integer>();
    }
  }

  @SimpleFunction(description = "List [EpochMillis berikutnya, Payload, "
      + "Exact efektif, IntervalMillis]: interval 0 berarti sekali bunyi. "
      + "List kosong bila alarm tidak terpasang.")
  public List<Object> GetAlarmInfo(int uniqueId) {
    ArrayList<Object> out = new ArrayList<Object>();
    TaskStore.AlarmRec snap;
    try {
      snap = TaskStore.alarmSnapshot(context, uniqueId);
    } catch (Exception e) {
      snap = null;
    }
    if (snap == null) {
      return out;
    }
    boolean exactEff = snap.exact && TaskStore.canExact(context);
    out.add(Long.valueOf(snap.epoch));
    out.add(snap.payload == null ? "" : snap.payload);
    out.add(Boolean.valueOf(exactEff));
    out.add(Long.valueOf(snap.interval));
    return out;
  }

  // ================= extras per id =================

  private void persistExtras(int id) {
    HashMap<String, String> copy;
    synchronized (lock) {
      HashMap<String, String> mine = extrasAll.get(Integer.valueOf(id));
      copy = mine == null ? new HashMap<String, String>()
          : new HashMap<String, String>(mine);
    }
    String enc;
    try {
      enc = TaskStore.encodeExtras(copy);
    } catch (Exception e) {
      enc = "";
    }
    try {
      TaskStore.setAlarmExtras(context, id, enc);
    } catch (Exception e) {
      // abaikan
    }
    try {
      TaskStore.setJobExtras(context, id, enc);
    } catch (Exception e) {
      // abaikan
    }
  }

  private void maybeDropExtras(int id) {
    synchronized (lock) {
      if (tasks.containsKey(Integer.valueOf(id))) {
        return;
      }
    }
    try {
      if (TaskStore.isAlarmPresent(context, id)
          || TaskStore.isJobPresent(context, id)) {
        return;
      }
    } catch (Exception e) {
      return;
    }
    synchronized (lock) {
      extrasAll.remove(Integer.valueOf(id));
    }
  }

  @SimpleFunction(description = "Simpan/menimpa satu nilai extras untuk "
      + "UniqueId (Key + Value). Berlaku lintas keluarga: untuk alarm/job "
      + "nilai ikut persisten bersama induknya, untuk tugas hanya "
      + "seumur proses. Key kosong diabaikan.")
  public void SetTaskExtra(int uniqueId, String key, String value) {
    String k = key == null ? "" : key.trim();
    if (k.length() == 0) {
      return;
    }
    String v = value == null ? "" : value;
    synchronized (lock) {
      Integer boxed = Integer.valueOf(uniqueId);
      HashMap<String, String> mine = extrasAll.get(boxed);
      if (mine == null) {
        mine = new HashMap<String, String>();
        extrasAll.put(boxed, mine);
      }
      mine.put(k, v);
    }
    persistExtras(uniqueId);
  }

  @SimpleFunction(description = "Baca extras UniqueId pada Key; "
      + "DefaultValue dipakai bila key tidak ada.")
  public String GetTaskExtra(int uniqueId, String key,
      String defaultValue) {
    String k = key == null ? "" : key.trim();
    synchronized (lock) {
      HashMap<String, String> mine =
          extrasAll.get(Integer.valueOf(uniqueId));
      if (mine != null) {
        String hit = mine.get(k);
        if (hit != null) {
          return hit;
        }
      }
    }
    return defaultValue == null ? "" : defaultValue;
  }

  @SimpleFunction(description = "Daftar semua Key extras milik UniqueId.")
  public List<String> GetTaskExtraKeys(int uniqueId) {
    synchronized (lock) {
      HashMap<String, String> mine =
          extrasAll.get(Integer.valueOf(uniqueId));
      if (mine == null) {
        return new ArrayList<String>();
      }
      return new ArrayList<String>(mine.keySet());
    }
  }

  @SimpleFunction(description = "Hapus satu Key extras milik UniqueId.")
  public void RemoveTaskExtra(int uniqueId, String key) {
    String k = key == null ? "" : key.trim();
    synchronized (lock) {
      HashMap<String, String> mine =
          extrasAll.get(Integer.valueOf(uniqueId));
      if (mine != null) {
        mine.remove(k);
      }
    }
    persistExtras(uniqueId);
  }

  @SimpleFunction(description = "Kosongkan semua extras milik UniqueId.")
  public void SetClearTaskExtras(int uniqueId) {
    synchronized (lock) {
      extrasAll.remove(Integer.valueOf(uniqueId));
    }
    persistExtras(uniqueId);
  }


  // ================= wake-lock =================

  @SimpleFunction(description = "Jaga CPU tetap hidup (wake-lock "
      + "parsial) agar tugas tidak tidur. TimeoutMillis 0 berarti "
      + "sampai SetKeepAwake(false) dipanggil. Pakai seperlunya "
      + "(boros baterai).")
  public void SetKeepAwake(boolean on, long timeoutMillis) {
    try {
      if (on) {
        PowerManager pm = null;
        try {
          Object s = context.getSystemService(Context.POWER_SERVICE);
          if (s instanceof PowerManager) {
            pm = (PowerManager) s;
          }
        } catch (Exception e) {
          pm = null;
        }
        if (pm == null) {
          return;
        }
        synchronized (lock) {
          try {
            if (wakeLock != null && wakeLock.isHeld()) {
              try {
                wakeLock.release();
              } catch (Exception e) {
                // abaikan
              }
            }
          } catch (Exception e) {
            // abaikan
          }
          try {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                "Fv7ToolsTask:lock");
            wakeLock.setReferenceCounted(false);
            if (timeoutMillis > 0) {
              wakeLock.acquire(timeoutMillis);
            } else {
              wakeLock.acquire();
            }
          } catch (Exception e) {
            // abaikan
          }
        }
      } else {
        synchronized (lock) {
          try {
            if (wakeLock != null && wakeLock.isHeld()) {
              wakeLock.release();
            }
          } catch (Exception e) {
            // abaikan
          }
          wakeLock = null;
        }
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  @SimpleFunction(description = "True bila wake-lock sedang dipegang.")
  public boolean IsAwake() {
    synchronized (lock) {
      try {
        return wakeLock != null && wakeLock.isHeld();
      } catch (Exception e) {
        return false;
      }
    }
  }

  // ================= izin alarm presisi =================

  @SimpleFunction(description = "Minta izin alarm presisi. Bila sudah "
      + "diizinkan, GotPermission menyala dengan success=true; bila "
      + "belum, layar Settings izin alarm exact dibuka dan "
      + "GotPermission menyala dengan success=false. "
      + "PermanentlyDenied selalu false untuk izin ini.")
  public void SetExactAlarmPermission() {
    final String perm = "android.permission.SCHEDULE_EXACT_ALARM";
    boolean ok = false;
    try {
      ok = TaskStore.canExact(context);
    } catch (Exception e) {
      ok = false;
    }
    if (ok) {
      GotPermission(true, perm, false, "");
      return;
    }
    try {
      if (Build.VERSION.SDK_INT >= 31) {
        Intent it = new Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
        try {
          it.setData(Uri.parse("package:" + context.getPackageName()));
        } catch (Exception e) {
          // abaikan
        }
        it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(it);
        GotPermission(false, perm, false,
            "aktifkan izin alarm exact di Setelan aplikasi");
      } else {
        GotPermission(false, perm, false,
            "exact-alarm tidak tersedia di OS ini");
      }
    } catch (Exception e) {
      String m = e.getMessage();
      GotPermission(false, perm, false,
          m == null ? "gagal buka Settings" : m);
    }
  }

  @SimpleFunction(description = "True bila boleh memasang alarm "
      + "presisi (selalu true pada Android di bawah 12).")
  public boolean IsExactAlarmAllowed() {
    try {
      return TaskStore.canExact(context);
    } catch (Exception e) {
      return false;
    }
  }

  // ================= EVENTS =================

  @SimpleEvent(description = "Jadwal tugas diterima: UniqueId + Payload.")
  public void TaskStarted(int uniqueId, String payload) {
    Shared.fire(this, "TaskStarted", Integer.valueOf(uniqueId),
        payload == null ? "" : payload);
  }

  @SimpleEvent(description = "Satu tick tugas berulang menyala: "
      + "UniqueId + nomor tick (mulai 1) + Payload.")
  public void TaskTick(int uniqueId, int tick, String payload) {
    Shared.fire(this, "TaskTick", Integer.valueOf(uniqueId),
        Integer.valueOf(tick), payload == null ? "" : payload);
  }

  @SimpleEvent(description = "Tugas selesai tepat sekali: UniqueId + "
      + "Success + Payload + Message.")
  public void TaskFinished(int uniqueId, boolean success, String payload,
      String message) {
    Shared.fire(this, "TaskFinished", Integer.valueOf(uniqueId),
        Boolean.valueOf(success), payload == null ? "" : payload,
        message == null ? "" : message);
  }

  @SimpleEvent(description = "Tugas ber-UniqueId dibatalkan (tanpa "
      + "TaskFinished menyusul).")
  public void TaskCancelled(int uniqueId) {
    Shared.fire(this, "TaskCancelled", Integer.valueOf(uniqueId));
  }

  @SimpleEvent(description = "Job ber-UniqueId mulai berjalan (hanya "
      + "menyala selama proses hidup): UniqueId + Payload.")
  public void JobStarted(int uniqueId, String payload) {
    Shared.fire(this, "JobStarted", Integer.valueOf(uniqueId),
        payload == null ? "" : payload);
  }

  @SimpleEvent(description = "Job ber-UniqueId selesai (hanya "
      + "menyala selama proses hidup): UniqueId + Success + Payload + "
      + "Message. Status otoritatif tetap lewat GetJobStatus.")
  public void JobFinished(int uniqueId, boolean success, String payload,
      String message) {
    Shared.fire(this, "JobFinished", Integer.valueOf(uniqueId),
        Boolean.valueOf(success), payload == null ? "" : payload,
        message == null ? "" : message);
  }

  @SimpleEvent(description = "Alarm sistem ber-UniqueId bunyi: "
      + "UniqueId + Payload.")
  public void AlarmFired(int uniqueId, String payload) {
    Shared.fire(this, "AlarmFired", Integer.valueOf(uniqueId),
        payload == null ? "" : payload);
  }

  @SimpleEvent(description = "Alarm tersimpan selesai dipulihkan "
      + "otomatis setelah boot/penggantian paket: Count = jumlah alarm "
      + "yang dipasang ulang.")
  public void AlarmsRestored(int count) {
    Shared.fire(this, "AlarmsRestored", Integer.valueOf(count));
  }

  @SimpleEvent(description = "Hasil permintaan izin alarm presisi: "
      + "Success + Permission + PermanentlyDenied + Message.")
  public void GotPermission(boolean success, String permission,
      boolean permanentlyDenied, String message) {
    Shared.fire(this, "GotPermission", Boolean.valueOf(success),
        permission == null ? "" : permission,
        Boolean.valueOf(permanentlyDenied),
        message == null ? "" : message);
  }

  @SimpleEvent(description = "Error global Tools_Task: Component "
      + "(OpTask/OpJob/OpAlarm) + UniqueId terkait (0 bila global) + "
      + "Message.")
  public void ErrorOccurred(String component, int uniqueId,
      String message) {
    Shared.fire(this, "ErrorOccurred",
        component == null ? "" : component, Integer.valueOf(uniqueId),
        message == null ? "" : message);
  }

  // ================= error + operasi =================

  @SimpleFunction(description = "Fallback polling untuk ErrorOccurred: "
      + "pesan error terakhir operasi ini (colok OpTask/OpJob/OpAlarm; "
      + "kosong bila belum ada).")
  public String LastError(String operation) {
    return Shared.lastError(operation == null ? "" : operation);
  }

  @SimpleProperty(description = "Nama operasi Task (untuk if di "
      + "ErrorOccurred: cth if component = OpTask berarti error tugas).",
      category = PropertyCategory.BEHAVIOR)
  public String OpTask() {
    return "Task";
  }

  @SimpleProperty(description = "Nama operasi Job (untuk if di "
      + "ErrorOccurred: cth if component = OpJob berarti error job).",
      category = PropertyCategory.BEHAVIOR)
  public String OpJob() {
    return "Job";
  }

  @SimpleProperty(description = "Nama operasi Alarm (untuk if di "
      + "ErrorOccurred: cth if component = OpAlarm berarti error alarm).",
      category = PropertyCategory.BEHAVIOR)
  public String OpAlarm() {
    return "Alarm";
  }
}
