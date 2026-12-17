package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Tipe komponen dinamis V2 (Tools_Dynamic): hanya 4 tipe.
 * Nilai = nama kanonik; soket tetap terima teks bebas case-insensitive.
 */
public enum DynamicComponentType implements OptionList<String> {
  TextBox("TextBox"),
  Button("Button"),
  Switch("Switch"),
  Label("Label");

  private final String value;

  DynamicComponentType(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
