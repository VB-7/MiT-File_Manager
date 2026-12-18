package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Kepentingan channel notifikasi untuk Tools_Sheet
 * CreateNotificationChannel. Nilai = token teks yang sama dengan
 * helper lama; soket tetap menerima teks bebas yang sama.
 */
public enum NotificationImportance implements OptionList<String> {
  None("none"),
  Min("min"),
  Low("low"),
  Default("default"),
  High("high");

  private final String value;

  NotificationImportance(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
