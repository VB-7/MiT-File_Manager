package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Pilihan penyedia AdBlock (Host).
 * HANYA sumber format hosts/domain murni (terbukti empiris 2026-12-03:
 * PeterLowe 3577 host/0 rule, PeterLoweNoHtml 3577/0, OneHostsLite 202961/7).
 * OISDBig TIDAK di sini (isinya 212706 baris ||domain^ = network rules).
 * "Semua" = semua penyedia Host ini (3 sumber).
 */
public enum AdBlockProviderHost implements OptionList<String> {
  Semua("Semua"),
  PeterLowe("PeterLowe"),
  PeterLoweNoHtml("PeterLoweNoHtml"),
  OneHostsLite("OneHostsLite");

  private final String value;

  AdBlockProviderHost(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
