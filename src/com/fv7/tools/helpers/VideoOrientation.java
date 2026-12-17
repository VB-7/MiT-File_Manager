package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Orientasi tampilan video (Tools_Video SetVideoView).
 * Nilai tampil = nama; parser blok juga menerima teks bebas yang sama.
 */
public enum VideoOrientation implements OptionList<String> {
  Auto("Auto"),
  Portrait("Portrait"),
  Landscape("Landscape");

  private final String value;

  VideoOrientation(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
