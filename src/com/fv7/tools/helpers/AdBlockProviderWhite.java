package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Pilihan penyedia AdBlock (Whitelist/@@ exception).
 * HANYA daftar pengecualian/perbaikan (dibuktikan isi 2026-12-03):
 * UBOUnbreak 1283 @@ ("unbreak sites broken as a result of 3rd-party lists"),
 * IDMFilters 54 @@ (pengecualian download/video ala 1DM).
 * "Semua" = semua penyedia White ini (2 sumber).
 */
public enum AdBlockProviderWhite implements OptionList<String> {
  Semua("Semua"),
  UBOUnbreak("UBOUnbreak"),
  IDMFilters("IDMFilters");

  private final String value;

  AdBlockProviderWhite(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
