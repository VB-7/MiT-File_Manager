package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Satuan waktu untuk ConvertTime/GetTimeUnits di Tools_Base.
 * Nilai = label kanonik. Soket tetap terima teks bebas
 * (alias Indonesia/Inggris/singkat tetap jalan, tak dikenal = -1).
 */
public enum TimeUnit implements OptionList<String> {
  Millisecond("Millisecond"),
  Second("Second"),
  Minute("Minute"),
  Hour("Hour"),
  Day("Day"),
  Month("Month"),
  Year("Year");

  private final String value;

  TimeUnit(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
