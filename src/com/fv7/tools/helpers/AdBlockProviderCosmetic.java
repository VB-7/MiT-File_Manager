package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Pilihan penyedia AdBlock (Cosmetic/##).
 * HANYA daftar annoyance/cookie/popup (dibuktikan isi 2026-12-03):
 * AdGuardAnnoyances 53k cosmetic, FanboyAnnoyance 50k,
 * FanboyCookie 23k, FuckFuckAdblock (popup + anti-adblock bypass).
 * UBOAnnoyances DIBUANG (filenya cuma 10 baris !#include, 0 aturan).
 * "Semua" = semua penyedia Cosmetic ini (4 sumber).
 */
public enum AdBlockProviderCosmetic implements OptionList<String> {
  Semua("Semua"),
  AdGuardAnnoyances("AdGuardAnnoyances"),
  FanboyAnnoyance("FanboyAnnoyance"),
  FanboyCookie("FanboyCookie"),
  FuckFuckAdblock("FuckFuckAdblock");

  private final String value;

  AdBlockProviderCosmetic(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
