package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Preset jenis huruf untuk Tools_Style SetTextTypeface.
 * Nilai = token teks yang sama dengan helper lama; soket tetap
 * menerima teks bebas yang sama.
 */
public enum TextTypeface implements OptionList<String> {
  Default("default"),
  DefaultBold("default_bold"),
  SansSerif("sans_serif"),
  Serif("serif"),
  Monospace("monospace"),
  Cursive("cursive");

  private final String value;

  TextTypeface(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
