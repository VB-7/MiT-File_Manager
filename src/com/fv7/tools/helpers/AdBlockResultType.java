package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Tipe hasil blokir AdBlock (Tools_Webview GetResultCountAdblock).
 * Nilai tampil = nama; parser blok juga menerima teks bebas yang sama.
 */
public enum AdBlockResultType implements OptionList<String> {
  All("All"),
  Host("Host"),
  Rule("Rule"),
  Cosmetic("Cosmetic");

  private final String value;

  AdBlockResultType(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
