package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Jenis ember aturan manual Tools_Webview AddManualAdBlock.
 * Nilai = token teks yang sama dengan helper lama (Host/dll);
 * soket tetap menerima teks bebas yang sama (termasuk alias).
 */
public enum AdBlockType implements OptionList<String> {
  Host("Host"),
  Rule("Rule"),
  Cosmetic("Cosmetic"),
  Whitelist("Whitelist"),
  Auto("Auto");

  private final String value;

  AdBlockType(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
