package com.fv7.tools.helpers;

import com.google.appinventor.components.common.OptionList;

/**
 * Pilihan kualitas YouTube (Tools_Video SetYouTubeQuality).
 * Konstanta enum tidak boleh diawali angka, jadi memakai awalan Q;
 * nilai yang tampil/dikirim tetap teks kualitas asli.
 */
public enum VideoQuality implements OptionList<String> {
  Auto("Auto"),
  Q1080p("1080p"),
  Q720p("720p"),
  Q480p("480p"),
  Q360p("360p"),
  AudioOnly("AudioOnly");

  private final String value;

  VideoQuality(String value) {
    this.value = value;
  }

  @Override
  public String toUnderlyingValue() {
    return value;
  }
}
