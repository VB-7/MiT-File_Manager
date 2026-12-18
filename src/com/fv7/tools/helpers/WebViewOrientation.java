package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Kunci orientasi global Tools_Webview (properti Orientation).
 * Nilai = token teks yang sama dengan helper lama; soket tetap
 * menerima teks bebas yang sama.
 */
public enum WebViewOrientation implements OptionList<String> {
  Auto("auto"),
  Portrait("portrait"),
  Landscape("landscape");

  private final String value;

  WebViewOrientation(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
