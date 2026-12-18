package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Visibilitas komponen untuk Tools_Style SetVisibility.
 * Nilai = token teks yang sama dengan helper lama; soket tetap
 * menerima teks bebas yang sama.
 */
public enum ComponentVisibility implements OptionList<String> {
  Visible("visible"),
  Invisible("invisible"),
  Gone("gone");

  private final String value;

  ComponentVisibility(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
