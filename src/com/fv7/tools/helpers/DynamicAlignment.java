package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Posisi ketikan TextBox dinamis (Tools_Dynamic). Nilai tampil = nama;
 * parser blok juga menerima Kiri/Tengah/Kanan dan angka 1/2/3.
 */
public enum DynamicAlignment implements OptionList<String> {
  Left("Left"),
  Center("Center"),
  Right("Right");

  private final String value;

  DynamicAlignment(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
