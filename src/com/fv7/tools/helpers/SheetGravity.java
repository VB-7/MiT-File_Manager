package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Gravitasi posisi sheet untuk Tools_Sheet SetSheetStyle.
 * Nilai = token teks yang sama dengan helper lama; soket tetap
 * menerima teks bebas yang sama.
 */
public enum SheetGravity implements OptionList<String> {
  Bottom("bottom"),
  Top("top"),
  Left("left"),
  Right("right"),
  Center("center");

  private final String value;

  SheetGravity(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
