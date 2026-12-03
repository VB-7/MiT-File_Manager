package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Pilihan penyedia AdBlock (Rules/network).
 * HANYA filter-list pemblokir jaringan (dibuktikan isi 2026-12-03):
 * EasyList 54k rule, UBOFilters, AdGuardBase 22k, EasyPrivacy 56k,
 * OISDBig 212k (||domain^), URLhausMalware 115k, UBOBadware, UBOPrivacy,
 * UBOResourceAbuse, AntiAdblockKiller, ABPWarningRemoval,
 * AdGuardMobile (mobile ad networks), FanboyIndian, AdGuardTurkish,
 * AdGuardRussian, ABPindo, EasyGermany.
 * Hosts-file murni & daftar kosmetik/pengecualian TIDAK ada di sini.
 * UBOAnnoyances DIBUANG (filenya cuma !#include, 0 aturan).
 * "Semua" = semua penyedia Rules ini.
 */
public enum AdBlockProviderRule implements OptionList<String> {
  Semua("Semua"),
  EasyList("EasyList"),
  UBOFilters("UBOFilters"),
  AdGuardBase("AdGuardBase"),
  EasyPrivacy("EasyPrivacy"),
  OISDBig("OISDBig"),
  URLhausMalware("URLhausMalware"),
  UBOBadware("UBOBadware"),
  UBOPrivacy("UBOPrivacy"),
  UBOResourceAbuse("UBOResourceAbuse"),
  AntiAdblockKiller("AntiAdblockKiller"),
  ABPWarningRemoval("ABPWarningRemoval"),
  AdGuardMobile("AdGuardMobile"),
  ABPindo("ABPindo"),
  FanboyIndian("FanboyIndian"),
  AdGuardTurkish("AdGuardTurkish"),
  AdGuardRussian("AdGuardRussian"),
  EasyGermany("EasyGermany");

  private final String value;

  AdBlockProviderRule(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
