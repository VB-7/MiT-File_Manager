package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Perataan vertikal layout dinamis (Tools_Layout). Nilai tampil = nama;
 * parser blok juga menerima Atas/Tengah/Bawah dan angka 1/2/3.
 */
public enum DynamicVerticalAlignment implements OptionList<String> {
  Top("Top"),
  Center("Center"),
  Bottom("Bottom");

  private final String value;

  DynamicVerticalAlignment(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
