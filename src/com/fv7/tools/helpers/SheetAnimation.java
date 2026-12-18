package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Animasi masuk sheet untuk Tools_Sheet SetSheetStyle.
 * Nilai = token teks yang sama dengan helper lama; soket tetap
 * menerima teks bebas yang sama.
 */
public enum SheetAnimation implements OptionList<String> {
  SlideFromBottom("slide_from_bottom"),
  SlideFromTop("slide_from_top"),
  SlideFromLeft("slide_from_left"),
  SlideFromRight("slide_from_right"),
  None("none");

  private final String value;

  SheetAnimation(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
