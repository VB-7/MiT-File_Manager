package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Gaya pesan notifikasi untuk Tools_Sheet SetNotificationStyle.
 * Nilai = token teks yang sama dengan helper lama; soket tetap
 * menerima teks bebas yang sama.
 */
public enum NotificationStyle implements OptionList<String> {
  Normal("normal"),
  BigText("big_text"),
  BigPicture("big_picture");

  private final String value;

  NotificationStyle(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
