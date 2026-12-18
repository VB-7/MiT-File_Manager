package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Jenis grafik untuk Tools_Chart CreateChart.
 * Nilai = token teks yang sama dengan helper lama; soket tetap
 * menerima teks bebas yang sama.
 */
public enum ChartType implements OptionList<String> {
  Line("line"),
  Bar("bar"),
  Pie("pie");

  private final String value;

  ChartType(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
