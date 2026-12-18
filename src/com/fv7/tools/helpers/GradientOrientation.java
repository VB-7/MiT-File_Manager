package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Arah gradien linear untuk Tools_Style SetGradient.
 * Nilai = token teks yang sama dengan helper lama (left_right/dll);
 * soket tetap menerima teks bebas yang sama.
 */
public enum GradientOrientation implements OptionList<String> {
  LeftRight("left_right"),
  RightLeft("right_left"),
  TopBottom("top_bottom"),
  BottomTop("bottom_top"),
  TlBr("tl_br"),
  TrBl("tr_bl"),
  BlTr("bl_tr"),
  BrTl("br_tl");

  private final String value;

  GradientOrientation(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
