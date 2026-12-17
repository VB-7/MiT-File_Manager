package com.fv7.tools;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Alarm jatuh tempo: serahkan ke TaskStore, teruskan ke instance hidup. */
public class TaskAlarmReceiver extends BroadcastReceiver {
  @Override
  public void onReceive(Context context, Intent intent) {
    try {
      int uid = intent == null ? -1
          : intent.getIntExtra(TaskStore.EXTRA_UID, -1);
      if (uid < 1) {
        return;
      }
      TaskStore.onAlarmFired(context, uid);
      Tools_Task inst = Tools_Task.liveInstance();
      if (inst != null) {
        inst.drainInboxes();
      }
    } catch (Exception e) {
      // abaikan
    }
  }
}
