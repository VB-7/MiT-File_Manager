package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Format teks waktu untuk Tools_Base GetFormattedTime.
 * Nilai = token teks yang persis diterima parser GetFormattedTime;
 * soket tetap menerima teks bebas yang sama.
 */
public enum TimeFormat implements OptionList<String> {
  JamMenitDetik("Jam:Menit:Detik"),
  MenitDetik("Menit:Detik"),
  JamMenit("Jam:Menit"),
  Jam("Jam"),
  Menit("Menit"),
  Detik("Detik");

  private final String value;

  TimeFormat(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
