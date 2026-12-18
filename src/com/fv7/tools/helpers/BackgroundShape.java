package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Bentuk latar untuk Tools_Style SetShape.
 * Nilai = token teks yang sama dengan helper lama; soket tetap
 * menerima teks bebas yang sama.
 */
public enum BackgroundShape implements OptionList<String> {
  Rectangle("rectangle"),
  Oval("oval"),
  Line("line"),
  Ring("ring");

  private final String value;

  BackgroundShape(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
