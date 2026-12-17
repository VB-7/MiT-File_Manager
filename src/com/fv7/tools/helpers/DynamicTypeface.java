package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Font TextBox dinamis (Tools_Dynamic). Custom memakai CustomPath.
 * Nilai tampil = nama; parser blok juga menerima varian spasi/garis-bawah.
 */
public enum DynamicTypeface implements OptionList<String> {
  Default("Default"),
  SansSerif("SansSerif"),
  Serif("Serif"),
  Monospace("Monospace"),
  Custom("Custom");

  private final String value;

  DynamicTypeface(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
