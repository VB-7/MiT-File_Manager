package com.fv7.tools;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Pulihkan alarm + job tersimpan saat boot / paket diganti. */
public class TaskBootReceiver extends BroadcastReceiver {
  @Override
  public void onReceive(Context context, Intent intent) {
    try {
      String action = intent == null ? "" : intent.getAction();
      if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
          && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
          && !"android.intent.action.QUICKBOOT_POWERON".equals(action)) {
        return;
      }
      int count = TaskStore.restoreAll(context);
      Tools_Task inst = Tools_Task.liveInstance();
      if (inst != null) {
        inst.fireAlarmsRestored(count);
      } else {
        TaskStore.setPendingRestore(context, count);
      }
    } catch (Exception e) {
      // abaikan: pemulihan berikutnya dicoba saat komponen dibuat
    }
  }
}
