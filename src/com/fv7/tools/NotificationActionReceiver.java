package com.fv7.tools;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class NotificationActionReceiver extends BroadcastReceiver {

  public static final String ACTION = "com.fv7.tools.NOTIF_ACTION";
  public static final String EXTRA_UID = "uid";
  public static final String EXTRA_INDEX = "index";
  public static final String EXTRA_TITLE = "title";
  public static final String EXTRA_DATA = "data";

  public void onReceive(Context context, Intent intent) {
    if (intent == null) {
      return;
    }
    int uid = intent.getIntExtra(EXTRA_UID, 0);
    int index = intent.getIntExtra(EXTRA_INDEX, 0);
    String title = intent.getStringExtra(EXTRA_TITLE);
    String data = intent.getStringExtra(EXTRA_DATA);
    try {
      NotificationManager nm = (NotificationManager) context
          .getSystemService(Context.NOTIFICATION_SERVICE);
      if (nm != null && uid >= 1) {
        nm.cancel(uid);
      }
    } catch (Exception e) {
      // abaikan
    }
    Tools_Sheet live = Tools_Sheet.liveInstance();
    if (live != null) {
      live.fireNotificationAction(uid, index,
          title == null ? "" : title, data == null ? "" : data);
    }
  }
}
