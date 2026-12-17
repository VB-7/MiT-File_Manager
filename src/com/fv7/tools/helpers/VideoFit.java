package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Mode fit tampilan video (Tools_Video SetVideoView).
 * Nilai tampil = nama; parser blok juga menerima teks bebas yang sama.
 */
public enum VideoFit implements OptionList<String> {
  Fit("Fit"),
  Fill("Fill"),
  Stretch("Stretch");

  private final String value;

  VideoFit(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
