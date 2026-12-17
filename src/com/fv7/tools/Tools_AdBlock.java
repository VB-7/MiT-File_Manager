package com.fv7.tools;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.google.appinventor.components.annotations.DesignerComponent;
import com.google.appinventor.components.annotations.PropertyCategory;
import com.google.appinventor.components.annotations.SimpleEvent;
import com.google.appinventor.components.annotations.SimpleFunction;
import com.google.appinventor.components.annotations.SimpleObject;
import com.google.appinventor.components.annotations.SimpleProperty;
import com.google.appinventor.components.annotations.UsesPermissions;
import com.google.appinventor.components.common.ComponentCategory;
import com.google.appinventor.components.runtime.AndroidNonvisibleComponent;
import com.google.appinventor.components.runtime.Component;
import com.google.appinventor.components.runtime.ComponentContainer;
import com.google.appinventor.components.runtime.util.AsynchUtil;
import com.google.appinventor.components.runtime.util.YailList;
import com.google.appinventor.components.annotations.Options;
import com.fv7.tools.helpers.AdBlockInterval;
import com.fv7.tools.helpers.AdBlockProviderCosmetic;
import com.fv7.tools.helpers.AdBlockProviderHost;
import com.fv7.tools.helpers.AdBlockProviderRule;
import com.fv7.tools.helpers.AdBlockProviderWhite;
import com.fv7.tools.helpers.AdBlockType;
import com.fv7.tools.helpers.ScriptletName;
import com.fv7.tools.helpers.AdBlockUpdateMode;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@UsesPermissions({"android.permission.INTERNET",
    "android.permission.ACCESS_NETWORK_STATE"})
public class Tools_AdBlock extends AndroidNonvisibleComponent {

  public static final String PREFS = "Fv7ToolsAdBlock";
  public static final String K_MODE = "mode";
  public static final String K_LAST = "lastUpdate";
  public static final String K_ENABLED = "enabled";
  public static final String K_CUSTOM = "customSources";
  public static final String K_MANUAL = "manualRules";
  public static final String K_BLACKLIST = "userBlacklist";
  public static final String K_TMANUAL = "typedManualRules";
  public static final String K_SETHOST = "setHost";
  public static final String K_SETRULE = "setRule";
  public static final String K_SETWHITE = "setWhite";
  public static final String K_SETCOS = "setCos";
  public static final String K_INTHOST = "intHost";
  public static final String K_INTRULE = "intRule";
  public static final String K_INTWHITE = "intWhite";
  public static final String K_INTCOS = "intCos";
  public static final String K_LASTHOST = "lastHost";
  public static final String K_LASTRULE = "lastRule";
  public static final String K_LASTWHITE = "lastWhite";
  public static final String K_LASTCOS = "lastCos";
  public static final String K_EXPHOST = "expHost";
  public static final String K_EXPRULE = "expRule";
  public static final String K_EXPWHITE = "expWhite";
  public static final String K_EXPCOS = "expCos";
  public static final String K_SHOST = "storeHost";
  public static final String K_SRULE = "storeRule";
  public static final String K_SWHITE = "storeWhite";
  public static final String K_SCOS = "storeCos";

  public static final String MODE_MANUAL = "Manual";
  public static final String MODE_TIAPBUKA = "TiapBuka";
  public static final String MODE_HARIAN = "Harian";
  public static final String MODE_MINGGUAN = "Mingguan";
  public static final String MODE_AUTO = "Auto";

  public static final String[] DEFAULT_SOURCES = {
    "https://www.apps2sd.info/idm/filters.txt",
    "https://easylist.to/easylist/easylist.txt",
    "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/filters.txt",
    "https://filters.adtidy.org/extension/ublock/filters/2_without_easylist.txt",
    "https://easylist.to/easylist/easyprivacy.txt",
    "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=1&mimetype=plaintext",
    "https://raw.githubusercontent.com/reek/anti-adblock-killer/master/anti-adblock-killer-filters.txt",
    "https://easylist-downloads.adblockplus.org/antiadblockfilters.txt",
    "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/unbreak.txt",
    "https://filters.adtidy.org/extension/ublock/filters/11.txt",
    "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/badware.txt",
    "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/privacy.txt",
    "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/resource-abuse.txt",
    "https://malware-filter.gitlab.io/malware-filter/urlhaus-filter-online.txt",
    "https://filters.adtidy.org/extension/ublock/filters/14.txt",
    "https://secure.fanboy.co.nz/fanboy-annoyance.txt",
    "https://secure.fanboy.co.nz/fanboy-cookiemonster.txt",
    "https://badmojr.github.io/1Hosts/Lite/hosts.txt",
    "https://secure.fanboy.co.nz/fanboy-indian.txt",
    "https://filters.adtidy.org/windows/filters/13.txt?id=13",
    "https://raw.githubusercontent.com/ABPindo/indonesianadblockrules/master/subscriptions/abpindo.txt",
    "https://filters.adtidy.org/windows/filters/1.txt?id=1",
    "https://easylist-downloads.adblockplus.org/easylistgermany.txt",
    "https://abp.oisd.nl",
    "https://raw.githubusercontent.com/bogachenko/fuckfuckadblock/master/fuckfuckadblock.txt",
    "https://pgl.yoyo.org/as/serverlist.php?hostformat=nohtml&showintro=0&mimetype=plaintext"
  };

  public static final String[] ALL_PROVIDER_KEYS = {
    "PeterLowe", "PeterLoweNoHtml", "OneHostsLite", "OISDBig",
    "EasyList", "UBOFilters", "AdGuardBase", "IDMFilters",
    "EasyPrivacy", "AntiAdblockKiller", "ABPWarningRemoval",
    "UBOUnbreak", "AdGuardMobile", "UBOBadware", "UBOPrivacy",
    "UBOResourceAbuse", "URLhausMalware", "AdGuardAnnoyances",
    "FanboyAnnoyance", "UBOAnnoyances", "FanboyCookie",
    "FanboyIndian", "AdGuardTurkish", "AdGuardRussian",
    "ABPindo", "EasyGermany", "FuckFuckAdblock"
  };

  // Partisi TEPAT per fungsi (riset isi 2026-12-03, lihat src/ADBLOCK_SOURCES.md).
  // Tiap kunci muncul di TEPAT SATU tipe (fungsi primernya). UBOAnnoyances
  // DIBUANG dari partisi (filenya cuma !#include, 0 aturan) tapi URL-nya
  // tetap dipetakan di providerUrl demi kompatibilitas pilihan lama.
  public static final String[] HOST_PROVIDER_KEYS = {
    "PeterLowe", "PeterLoweNoHtml", "OneHostsLite"
  };
  public static final String[] RULE_PROVIDER_KEYS = {
    "EasyList", "UBOFilters", "AdGuardBase", "EasyPrivacy",
    "OISDBig", "URLhausMalware", "UBOBadware", "UBOPrivacy",
    "UBOResourceAbuse", "AntiAdblockKiller", "ABPWarningRemoval",
    "AdGuardMobile", "ABPindo", "FanboyIndian", "AdGuardTurkish",
    "AdGuardRussian", "EasyGermany"
  };
  public static final String[] WHITE_PROVIDER_KEYS = {
    "UBOUnbreak", "IDMFilters"
  };
  public static final String[] COSMETIC_PROVIDER_KEYS = {
    "AdGuardAnnoyances", "FanboyAnnoyance", "FanboyCookie",
    "FuckFuckAdblock"
  };

  /** Daftar kunci "Semua" untuk tipe (partisi tepat, bukan semua 27). */
  public static String[] allKeysFor(String type) {
    if ("host".equals(type)) {
      return HOST_PROVIDER_KEYS;
    }
    if ("rule".equals(type)) {
      return RULE_PROVIDER_KEYS;
    }
    if ("white".equals(type)) {
      return WHITE_PROVIDER_KEYS;
    }
    if ("cosmetic".equals(type)) {
      return COSMETIC_PROVIDER_KEYS;
    }
    return ALL_PROVIDER_KEYS;
  }

  /** True bila kunci = pilihan "Semua penyedia". */
  public static boolean isAllProviders(String key) {
    if (key == null) {
      return false;
    }
    String k = key.trim();
    return k.equalsIgnoreCase("semua") || k.equalsIgnoreCase("all");
  }

  /** Kunci langganan tersimpan untuk tipe (mendukung multi via newline; "Semua" = semua kunci TIPE ini). */
  public static ArrayList<String> keysForSet(String type) {
    ArrayList<String> out = new ArrayList<String>();
    try {
      String stored = prefGet(prefOf(type, K_SETHOST, K_SETRULE,
          K_SETWHITE, K_SETCOS), "");
      ArrayList<String> parts = splitFlexible(stored);
      boolean semua = false;
      for (int i = 0; i < parts.size(); i = i + 1) {
        String k = parts.get(i).trim();
        if (k.length() == 0) {
          continue;
        }
        if (isAllProviders(k)) {
          semua = true;
          break;
        }
        if (providerUrl(k).length() > 0 && !out.contains(k)) {
          out.add(k);
        }
      }
      if (semua) {
        out.clear();
        String[] keys = allKeysFor(type);
        for (int i = 0; i < keys.length; i = i + 1) {
          out.add(keys[i]);
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    return out;
  }

  public static final Object lock = new Object();
  public static final LinkedHashSet<String> hosts = new LinkedHashSet<String>();
  public static final ArrayList<String> netRules = new ArrayList<String>();
  public static final ArrayList<String> whitelist = new ArrayList<String>();
  public static final ArrayList<String> manual = new ArrayList<String>();
  public static final ArrayList<String> userBlacklist = new ArrayList<String>();
  public static final ArrayList<String> typedManual = new ArrayList<String>();
  public static final ArrayList<String> hostLines = new ArrayList<String>();
  public static final ArrayList<String> ruleLines = new ArrayList<String>();
  public static final ArrayList<String> whiteLines = new ArrayList<String>();
  public static final ArrayList<String> cosmeticLines = new ArrayList<String>();
  public static boolean refreshingHost = false;
  public static boolean refreshingRule = false;
  public static boolean refreshingWhite = false;
  public static boolean refreshingCosmetic = false;
  public static final ArrayList<String> cosmetics = new ArrayList<String>();
  public static boolean enabled = false;
  public static long blockedCount = 0;
  public static long allowedCount = 0;
  public static long blockedHostCount = 0;
  public static long blockedRuleCount = 0;
  public static long blockedCosmeticCount = 0;
  public static String updateMode = MODE_HARIAN;
  public static long lastUpdate = 0;
  public static boolean refreshing = false;
  public static Context adCtx = null;
  public static final ArrayList<Component> adListeners =
      new ArrayList<Component>();
  public static boolean adInitDone = false;
  // Cache pola regex terkompilasi (LRU maks 1500): hasil SAMA dengan kompilasi
  // per panggil, hanya lebih cepat. Kunci = pola SESUDAH opsi $ dipotong.
  private static final java.util.LinkedHashMap<String, java.util.regex.Pattern> patCache =
      new java.util.LinkedHashMap<String, java.util.regex.Pattern>(256, 0.75f, true) {
        protected boolean removeEldestEntry(
            java.util.Map.Entry<String, java.util.regex.Pattern> e) {
          return size() > 1500;
        }
      };

  private final Context context;
  private final Activity activity;

  public Tools_AdBlock(ComponentContainer container) {
    super(container.$form());
    this.context = container.$context();
    this.activity = container.$context();
    ensureAdInit(container.$context());
    adListen(this);
  }

  public static synchronized void ensureAdInit(Context ctx) {
    if (ctx != null) {
      adCtx = ctx;
    }
    if (adInitDone || adCtx == null) {
      return;
    }
    adInitDone = true;
    loadPrefs();
    loadCache();
    loadTypedManual();
    loadManual();
    loadBlacklist();
    loadStores();
    if (storesEmpty() && bucketsNonEmpty()) {
      importBucketsToStores();
    } else if (!storesEmpty()) {
      rebuildBuckets();
    }
    foldManualToStores();
    migrateBlacklistToManual();
    saveStores();
    maybeAutoRefresh();
  }

  public static void adListen(Component c) {
    try {
      synchronized (lock) {
        for (int i = adListeners.size() - 1; i >= 0; i--) {
          if (adListeners.get(i) == c) {
            adListeners.remove(i);
          }
        }
        if (c != null) {
          adListeners.add(c);
        }
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  public static void adUi(Runnable r) {
    try {
      new Handler(Looper.getMainLooper()).post(r);
    } catch (Exception e) {
      // abaikan
    }
  }

  public static void adBroadcast(String evt, Object... args) {
    ArrayList<Component> copy;
    synchronized (lock) {
      copy = new ArrayList<Component>(adListeners);
    }
    for (int i = 0; i < copy.size(); i = i + 1) {
      try {
        Shared.fire(copy.get(i), evt, args);
      } catch (Exception e) {
        // abaikan
      }
    }
  }

  // ================= internal: prefs + cache =================

  public static void loadPrefs() {
    try {
      SharedPreferences p = adCtx.getSharedPreferences(PREFS,
          Context.MODE_PRIVATE);
      updateMode = normMode(p.getString(K_MODE, MODE_HARIAN));
      lastUpdate = p.getLong(K_LAST, 0);
      enabled = p.getBoolean(K_ENABLED, false);
    } catch (Exception e) {
      updateMode = MODE_HARIAN;
      lastUpdate = 0;
      enabled = false;
    }
  }

  public static void savePrefs() {
    try {
      SharedPreferences p = adCtx.getSharedPreferences(PREFS,
          Context.MODE_PRIVATE);
      p.edit().putString(K_MODE, updateMode)
        .putLong(K_LAST, lastUpdate).apply();
    } catch (Exception e) {
      // abaikan
    }
  }

  public static File cacheDir() {
    try {
      File d = new File(adCtx.getFilesDir(), "fv7_adblock");
      if (!d.exists()) {
        d.mkdirs();
      }
      return d;
    } catch (Exception e) {
      return null;
    }
  }

  public static void writeCache(String name, List<String> lines) {
    try {
      File d = cacheDir();
      if (d == null) {
        return;
      }
      File f = new File(d, name);
      FileOutputStream out = new FileOutputStream(f);
      try {
        for (int i = 0; i < lines.size(); i = i + 1) {
          String s = lines.get(i);
          if (s == null) {
            continue;
          }
          out.write((s + "\n").getBytes("UTF-8"));
        }
        out.flush();
      } finally {
        try {
          out.close();
        } catch (Exception e) {
          // abaikan
        }
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  public static ArrayList<String> readCache(String name) {
    ArrayList<String> out = new ArrayList<String>();
    try {
      File d = cacheDir();
      if (d == null) {
        return out;
      }
      File f = new File(d, name);
      if (!f.exists()) {
        return out;
      }
      FileInputStream in = new FileInputStream(f);
      try {
        byte[] data = readAll(in);
        String t = new String(data, "UTF-8");
        String[] parts = t.split("\n");
        for (int i = 0; i < parts.length; i = i + 1) {
          String s = parts[i].trim();
          if (s.length() > 0 && !out.contains(s)) {
            out.add(s);
          }
        }
      } finally {
        try {
          in.close();
        } catch (Exception e) {
          // abaikan
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    return out;
  }

  public static void loadCache() {
    synchronized (lock) {
      ArrayList<String> h = readCache("hosts.txt");
      ArrayList<String> r = readCache("rules.txt");
      ArrayList<String> w = readCache("white.txt");
      ArrayList<String> c = readCache("cosmetic.txt");
      if (!h.isEmpty() || !r.isEmpty() || !w.isEmpty() || !c.isEmpty()) {
        hosts.clear();
        for (int i = 0; i < h.size(); i = i + 1) {
          hosts.add(h.get(i));
        }
        netRules.clear();
        netRules.addAll(r);
        whitelist.clear();
        whitelist.addAll(w);
        cosmetics.clear();
        cosmetics.addAll(c);
      }
    }
  }

  public static void persistCache() {
    synchronized (lock) {
      ArrayList<String> h = new ArrayList<String>(hosts);
      writeCache("hosts.txt", h);
      writeCache("rules.txt", netRules);
      writeCache("white.txt", whitelist);
      writeCache("cosmetic.txt", cosmetics);
    }
  }

  public static void loadManual() {
    ArrayList<String> kept = new ArrayList<String>();
    try {
      SharedPreferences p = adCtx.getSharedPreferences(PREFS,
          Context.MODE_PRIVATE);
      String c = p.getString(K_MANUAL, "");
      if (c != null) {
        String[] parts = c.split("\n");
        for (int i = 0; i < parts.length; i = i + 1) {
          String s = parts[i].trim();
          if (s.length() > 0 && !kept.contains(s)) {
            kept.add(s);
          }
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    synchronized (lock) {
      manual.clear();
      manual.addAll(kept);
    }
    applyManual();
    persistIfReady();
  }

  public static void saveManual() {
    try {
      StringBuilder sb = new StringBuilder();
      synchronized (lock) {
        for (int i = 0; i < manual.size(); i = i + 1) {
          if (i > 0) {
            sb.append('\n');
          }
          sb.append(manual.get(i));
        }
      }
      SharedPreferences p = adCtx.getSharedPreferences(PREFS,
          Context.MODE_PRIVATE);
      p.edit().putString(K_MANUAL, sb.toString()).apply();
    } catch (Exception e) {
      // abaikan
    }
  }

  public static void saveManualIfReady() {
    try {
      saveManual();
    } catch (Exception e) {
      // abaikan
    }
  }

  public static void loadBlacklist() {
    ArrayList<String> kept = new ArrayList<String>();
    try {
      SharedPreferences p = adCtx.getSharedPreferences(PREFS,
          Context.MODE_PRIVATE);
      String c = p.getString(K_BLACKLIST, "");
      if (c != null) {
        String[] parts = c.split("\n");
        for (int i = 0; i < parts.length; i = i + 1) {
          String s = parts[i].trim();
          if (s.length() > 0 && !kept.contains(s) && looksDomain(s)) {
            kept.add(s);
          }
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    synchronized (lock) {
      userBlacklist.clear();
      userBlacklist.addAll(kept);
    }
  }

  public static String typedTypeOf(String entry) {
    if (entry == null) {
      return "";
    }
    int p = entry.indexOf("::");
    if (p <= 0) {
      return "";
    }
    String tp = entry.substring(0, p);
    if (tp.equals("host") || tp.equals("rule") || tp.equals("white")
        || tp.equals("cosmetic")) {
      return tp;
    }
    return "";
  }

  public static String typedLineOf(String entry) {
    if (entry == null) {
      return "";
    }
    int p = entry.indexOf("::");
    if (p <= 0 || typedTypeOf(entry).length() == 0) {
      return "";
    }
    return entry.substring(p + 2);
  }

  public static ArrayList<String> typedTypesOfRaw(String raw) {
    ArrayList<String> out = new ArrayList<String>();
    if (raw == null) {
      return out;
    }
    synchronized (lock) {
      for (int i = 0; i < typedManual.size(); i = i + 1) {
        String e = typedManual.get(i);
        String tp = typedTypeOf(e);
        if (tp.length() > 0 && raw.equals(typedLineOf(e))
            && !out.contains(tp)) {
          out.add(tp);
        }
      }
    }
    return out;
  }

  public static String canonicalTypedLine(String typeNorm, String raw) {
    String t = raw == null ? "" : raw.trim();
    if (!usableManualLine(t)) {
      return "";
    }
    if ("host".equals(typeNorm)) {
      String d = lowerHost(derivedHostOf(t));
      return looksDomain(d) ? d : "";
    }
    if ("white".equals(typeNorm)) {
      if (t.startsWith("@@")) {
        return t;
      }
      String d = lowerHost(derivedHostOf(t));
      if (!looksDomain(d)) {
        return "";
      }
      return "@@||" + d + "^";
    }
    if ("rule".equals(typeNorm) || "cosmetic".equals(typeNorm)) {
      return t;
    }
    return "";
  }

  public static void classifyTypedLine(String typeNorm, String line) {
    if (line == null || typeNorm == null) {
      return;
    }
    String t = line.trim();
    if (t.length() == 0) {
      return;
    }
    synchronized (lock) {
      if ("host".equals(typeNorm)) {
        String d = lowerHost(derivedHostOf(t));
        if (looksDomain(d) && !hosts.contains(d)) {
          hosts.add(d);
        }
      } else if ("rule".equals(typeNorm)) {
        if (!netRules.contains(t)) {
          netRules.add(t);
        }
        String d = domainOfRule(t);
        if (d.length() > 2 && looksDomain(d) && !hosts.contains(d)) {
          hosts.add(d);
        }
      } else if ("white".equals(typeNorm)) {
        if (!whitelist.contains(t)) {
          whitelist.add(t);
        }
        String d = domainOfRule(t);
        if (d.length() > 0 && !hosts.contains("@@" + ":" + d)) {
          hosts.add("@@" + ":" + d);
        }
      } else if ("cosmetic".equals(typeNorm)) {
        if (!cosmetics.contains(t)) {
          cosmetics.add(t);
        }
      }
    }
  }

  public static void classifyManualEntry(String raw) {
    ArrayList<String> types = typedTypesOfRaw(raw);
    if (types.isEmpty()) {
      classifyLine(raw);
      return;
    }
    for (int i = 0; i < types.size(); i = i + 1) {
      classifyTypedLine(types.get(i), raw);
    }
  }

  public static void classifyStoreLine(String line, String storeType) {
    if (typedTypesOfRaw(line).contains(storeType)) {
      classifyTypedLine(storeType, line);
    } else {
      classifyLine(line);
    }
  }

  public static void routeManualEntry(String raw) {
    ArrayList<String> types = typedTypesOfRaw(raw);
    if (types.isEmpty()) {
      routeToStore(raw);
      return;
    }
    String t = raw == null ? "" : raw.trim();
    synchronized (lock) {
      for (int i = 0; i < types.size(); i = i + 1) {
        ArrayList<String> st = storeFor(types.get(i));
        if (st != null && t.length() > 0 && !st.contains(t)) {
          st.add(t);
        }
      }
    }
  }

  public static boolean manualHasEquivalent(String typeNorm, String line) {
    synchronized (lock) {
      for (int i = 0; i < manual.size(); i = i + 1) {
        String e = manual.get(i);
        String et = e == null ? "" : e.trim();
        if (et.equals(line)) {
          return true;
        }
        if ("host".equals(typeNorm) && categoryOf(et) == 1) {
          if (lowerHost(derivedHostOf(et)).equals(line)) {
            return true;
          }
        }
        if ("white".equals(typeNorm) && categoryOf(et) == 3) {
          String ce = et;
          if (!ce.startsWith("@@")) {
            String d = lowerHost(derivedHostOf(et));
            ce = looksDomain(d) ? "@@||" + d + "^" : "";
          }
          if (ce.length() > 0 && ce.equals(line)) {
            return true;
          }
        }
      }
    }
    return false;
  }

  public static boolean manualHasEquivalentAuto(String s) {
    int c = categoryOf(s);
    if (c == 1) {
      String d = lowerHost(derivedHostOf(s));
      return d.length() > 0 && manualHasEquivalent("host", d);
    }
    if (c == 3) {
      String cs = s == null ? "" : s.trim();
      if (!cs.startsWith("@@")) {
        String d = lowerHost(derivedHostOf(cs));
        cs = looksDomain(d) ? "@@||" + d + "^" : "";
      }
      return cs.length() > 0 && manualHasEquivalent("white", cs);
    }
    return manualHasEquivalent("", s == null ? "" : s.trim());
  }

  public static boolean addTypedManualLine(String typeNorm, String raw) {
    if ("auto".equals(typeNorm)) {
      String t = raw == null ? "" : raw.trim();
      if (!usableManualLine(t)) {
        return false;
      }
      if (categoryOf(t) == 1) {
        return addTypedManualLine("host", t);
      }
      ArrayList<String> one = new ArrayList<String>();
      one.add(t);
      return addManualLines(one) > 0;
    }
    String line = canonicalTypedLine(typeNorm, raw);
    if (line.length() == 0) {
      return false;
    }
    String tag = typeNorm + "::" + line;
    if (manualHasEquivalent(typeNorm, line)) {
      return false;
    }
    synchronized (lock) {
      if (typedManual.contains(tag)) {
        return false;
      }
      manual.add(line);
      typedManual.add(tag);
      ArrayList<String> st = storeFor(typeNorm);
      if (st != null && !st.contains(line)) {
        st.add(line);
      }
    }
    classifyTypedLine(typeNorm, line);
    persistIfReady();
    persistStoresIfReady();
    saveManualIfReady();
    saveTypedManualIfReady();
    return true;
  }

  public static void migrateBlacklistToManual() {
    ArrayList<String> doms;
    synchronized (lock) {
      doms = new ArrayList<String>(userBlacklist);
    }
    boolean changed = false;
    for (int i = 0; i < doms.size(); i = i + 1) {
      String dom = lowerHost(doms.get(i) == null ? "" : doms.get(i));
      if (!looksDomain(dom)) {
        continue;
      }
      String tag = "host::" + dom;
      synchronized (lock) {
        if (!manual.contains(dom)
            && !manualHasEquivalent("host", dom)) {
          manual.add(dom);
          changed = true;
        }
        if (!typedManual.contains(tag)) {
          typedManual.add(tag);
          changed = true;
        }
        ArrayList<String> st = storeFor("host");
        if (st != null && !st.contains(dom)) {
          st.add(dom);
          changed = true;
        }
      }
      classifyTypedLine("host", dom);
    }
    if (changed) {
      persistIfReady();
      persistStoresIfReady();
      saveManualIfReady();
      saveTypedManualIfReady();
    }
  }

  public static void loadTypedManual() {
    ArrayList<String> kept = new ArrayList<String>();
    try {
      SharedPreferences p = adCtx.getSharedPreferences(PREFS,
          Context.MODE_PRIVATE);
      String c = p.getString(K_TMANUAL, "");
      if (c != null) {
        String[] parts = c.split("\n");
        for (int i = 0; i < parts.length; i = i + 1) {
          String s = parts[i].trim();
          if (s.length() > 0 && typedTypeOf(s).length() > 0
              && typedLineOf(s).length() > 0 && !kept.contains(s)) {
            kept.add(s);
          }
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    synchronized (lock) {
      typedManual.clear();
      typedManual.addAll(kept);
    }
  }

  public static void saveTypedManual() {
    try {
      StringBuilder sb = new StringBuilder();
      synchronized (lock) {
        for (int i = 0; i < typedManual.size(); i = i + 1) {
          if (i > 0) {
            sb.append('\n');
          }
          sb.append(typedManual.get(i));
        }
      }
      SharedPreferences p = adCtx.getSharedPreferences(PREFS,
          Context.MODE_PRIVATE);
      p.edit().putString(K_TMANUAL, sb.toString()).apply();
    } catch (Exception e) {
      // abaikan
    }
  }

  public static void saveTypedManualIfReady() {
    try {
      saveTypedManual();
    } catch (Exception e) {
      // abaikan
    }
  }

  public static boolean usableManualLine(String t) {
    if (t == null) {
      return false;
    }
    String s = t.trim();
    if (s.length() == 0) {
      return false;
    }
    if (s.startsWith("!") || s.startsWith("[Adblock")) {
      return false;
    }
    if (s.startsWith("#") && !s.startsWith("##")
        && !s.startsWith("#$#") && !s.startsWith("#?#")) {
      return false;
    }
    return true;
  }

  public static void applyManual() {
    try {
      ArrayList<String> copy;
      synchronized (lock) {
        copy = new ArrayList<String>(manual);
      }
      for (int i = 0; i < copy.size(); i = i + 1) {
        classifyManualEntry(copy.get(i));
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  public static String derivedHostOf(String t) {
    try {
      if (t.startsWith("0.0.0.0") || t.startsWith("127.0.0.1")
          || t.startsWith("::1") || t.startsWith("0 ")) {
        String[] parts = t.split("\\s+");
        for (int i = parts.length - 1; i >= 0; i = i - 1) {
          String d = lowerHost(parts[i]);
          if (looksDomain(d) && !d.equals("localhost")) {
            return d;
          }
        }
        return "";
      }
      if (t.startsWith("http://") || t.startsWith("https://")) {
        return hostOfUrl(t);
      }
      if (looksDomain(t)) {
        return lowerHost(t);
      }
      return domainOfRule(t);
    } catch (Exception e) {
      return "";
    }
  }

  public static boolean ruleRefAlive(String ref, String skipRaw) {
    try {
      synchronized (lock) {
        for (int i = 0; i < netRules.size(); i = i + 1) {
          String r = netRules.get(i);
          if (r.equals(skipRaw)) {
            continue;
          }
          if (r.equals(ref) || derivedHostOf(r).equals(ref)) {
            return true;
          }
        }
        for (int i = 0; i < whitelist.size(); i = i + 1) {
          String w = whitelist.get(i);
          if (w.equals(skipRaw)) {
            continue;
          }
          if (w.equals(ref) || domainOfRule(w).equals(ref)) {
            return true;
          }
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    return false;
  }

  public static void dropManualEffects(String t) {
    synchronized (lock) {
      netRules.remove(t);
      whitelist.remove(t);
      cosmetics.remove(t);
      hosts.remove(t);
      if (t.startsWith("@@")) {
        String d = domainOfRule(t);
        if (d.length() > 0 && !ruleRefAlive("@@:" + d, t)
            && !ruleRefAlive(d, t)) {
          hosts.remove("@@:" + d);
        }
      } else {
        String d = derivedHostOf(t);
        if (d.length() > 0 && !ruleRefAlive(d, t)) {
          hosts.remove(d);
        }
      }
    }
  }

  public static int addManualLines(ArrayList<String> lines) {
    int n = 0;
    synchronized (lock) {
      for (int i = 0; i < lines.size(); i = i + 1) {
        String raw = lines.get(i);
        String s = raw == null ? "" : raw.trim();
        if (!usableManualLine(s) || manualHasEquivalentAuto(s)) {
          continue;
        }
        manual.add(s);
        routeToStore(s);
        n = n + 1;
      }
    }
    if (n > 0) {
      applyManual();
      persistIfReady();
      persistStoresIfReady();
      saveManualIfReady();
    }
    return n;
  }

  public static boolean removeManualLine(String line) {
    String s = line == null ? "" : line.trim();
    if (s.length() == 0) {
      return false;
    }
    boolean out = false;
    synchronized (lock) {
      out = manual.remove(s);
      if (out) {
        for (int i = typedManual.size() - 1; i >= 0; i = i - 1) {
          if (s.equals(typedLineOf(typedManual.get(i)))) {
            typedManual.remove(i);
          }
        }
      }
    }
    if (out) {
      dropManualEffects(s);
      synchronized (lock) {
        hostLines.remove(s);
        ruleLines.remove(s);
        whiteLines.remove(s);
        cosmeticLines.remove(s);
      }
      persistIfReady();
      persistStoresIfReady();
      saveManualIfReady();
      saveTypedManualIfReady();
    }
    return out;
  }

  public static void clearManualAll() {
    ArrayList<String> copy;
    synchronized (lock) {
      copy = new ArrayList<String>(manual);
      manual.clear();
      typedManual.clear();
    }
    for (int i = 0; i < copy.size(); i = i + 1) {
      dropManualEffects(copy.get(i));
      synchronized (lock) {
        hostLines.remove(copy.get(i));
        ruleLines.remove(copy.get(i));
        whiteLines.remove(copy.get(i));
        cosmeticLines.remove(copy.get(i));
      }
    }
    persistIfReady();
    persistStoresIfReady();
    saveManualIfReady();
    saveTypedManualIfReady();
  }

  public static boolean storesEmpty() {
    synchronized (lock) {
      return hostLines.isEmpty() && ruleLines.isEmpty()
          && whiteLines.isEmpty() && cosmeticLines.isEmpty();
    }
  }

  public static boolean bucketsNonEmpty() {
    synchronized (lock) {
      return !hosts.isEmpty() || !netRules.isEmpty()
          || !whitelist.isEmpty() || !cosmetics.isEmpty();
    }
  }

  public static void loadStores() {
    synchronized (lock) {
      hostLines.clear();
      ruleLines.clear();
      whiteLines.clear();
      cosmeticLines.clear();
      hostLines.addAll(readPrefLines(K_SHOST));
      ruleLines.addAll(readPrefLines(K_SRULE));
      whiteLines.addAll(readPrefLines(K_SWHITE));
      cosmeticLines.addAll(readPrefLines(K_SCOS));
    }
  }

  private static ArrayList<String> readPrefLines(String key) {
    ArrayList<String> out = new ArrayList<String>();
    try {
      SharedPreferences p = adCtx.getSharedPreferences(PREFS,
          Context.MODE_PRIVATE);
      String c = p.getString(key, "");
      if (c != null) {
        String[] parts = c.split("\n");
        for (int i = 0; i < parts.length; i = i + 1) {
          String s = parts[i].trim();
          if (s.length() > 0 && !out.contains(s)) {
            out.add(s);
          }
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    return out;
  }

  public static void saveStores() {
    try {
      SharedPreferences p = adCtx.getSharedPreferences(PREFS,
          Context.MODE_PRIVATE);
      synchronized (lock) {
        p.edit().putString(K_SHOST, joinLines(hostLines))
            .putString(K_SRULE, joinLines(ruleLines))
            .putString(K_SWHITE, joinLines(whiteLines))
            .putString(K_SCOS, joinLines(cosmeticLines)).apply();
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  public static String joinLines(ArrayList<String> lines) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < lines.size(); i = i + 1) {
      if (i > 0) {
        sb.append('\n');
      }
      sb.append(lines.get(i));
    }
    return sb.toString();
  }

  public static void persistStoresIfReady() {
    try {
      saveStores();
    } catch (Exception e) {
      // abaikan
    }
  }

  public static void importBucketsToStores() {
    synchronized (lock) {
      for (String h : new ArrayList<String>(hosts)) {
        if (h.startsWith("@@:")) {
          String d = h.substring(3);
          String w = "@@||" + d + "^";
          if (!whiteLines.contains(w)) {
            whiteLines.add(w);
          }
        } else if (!hostLines.contains(h)) {
          hostLines.add(h);
        }
      }
      for (int i = 0; i < netRules.size(); i = i + 1) {
        if (!ruleLines.contains(netRules.get(i))) {
          ruleLines.add(netRules.get(i));
        }
      }
      for (int i = 0; i < whitelist.size(); i = i + 1) {
        if (!whiteLines.contains(whitelist.get(i))) {
          whiteLines.add(whitelist.get(i));
        }
      }
      for (int i = 0; i < cosmetics.size(); i = i + 1) {
        if (!cosmeticLines.contains(cosmetics.get(i))) {
          cosmeticLines.add(cosmetics.get(i));
        }
      }
    }
    persistStoresIfReady();
  }

  public static void rebuildBuckets() {
    ArrayList<String> h;
    ArrayList<String> r;
    ArrayList<String> w;
    ArrayList<String> c;
    synchronized (lock) {
      h = new ArrayList<String>(hostLines);
      r = new ArrayList<String>(ruleLines);
      w = new ArrayList<String>(whiteLines);
      c = new ArrayList<String>(cosmeticLines);
      hosts.clear();
      netRules.clear();
      whitelist.clear();
      cosmetics.clear();
    }
    for (int i = 0; i < h.size(); i = i + 1) {
      classifyStoreLine(h.get(i), "host");
    }
    for (int i = 0; i < r.size(); i = i + 1) {
      classifyStoreLine(r.get(i), "rule");
    }
    for (int i = 0; i < w.size(); i = i + 1) {
      classifyStoreLine(w.get(i), "white");
    }
    for (int i = 0; i < c.size(); i = i + 1) {
      classifyStoreLine(c.get(i), "cosmetic");
    }
  }

  public static void foldManualToStores() {
    ArrayList<String> copy;
    synchronized (lock) {
      copy = new ArrayList<String>(manual);
    }
    for (int i = 0; i < copy.size(); i = i + 1) {
      routeManualEntry(copy.get(i));
      classifyManualEntry(copy.get(i));
    }
    persistStoresIfReady();
  }

  public static int categoryOf(String line) {
    if (line == null) {
      return 0;
    }
    String t = line.trim();
    if (t.length() == 0) {
      return 0;
    }
    if (t.startsWith("!") || t.startsWith("[Adblock")) {
      return 0;
    }
    if (t.startsWith("#") && !t.startsWith("##")
        && !t.startsWith("#$#") && !t.startsWith("#?#")) {
      return 0;
    }
    if (t.startsWith("@@")) {
      return 3;
    }
    if (t.indexOf("##") >= 0 || t.indexOf("#$#") >= 0
        || t.indexOf("#?#") >= 0) {
      return 4;
    }
    if (t.startsWith("||") || t.startsWith("|http")
        || t.startsWith("|ws") || t.indexOf("*") >= 0
        || t.endsWith("^") || t.indexOf("$") >= 0) {
      return 2;
    }
    if (t.startsWith("0.0.0.0") || t.startsWith("127.0.0.1")
        || t.startsWith("::1") || t.startsWith("0 ")) {
      return 1;
    }
    if (looksDomain(t)) {
      return 1;
    }
    if (t.startsWith("http://") || t.startsWith("https://")) {
      return hostOfUrl(t).length() > 0 ? 1 : 2;
    }
    return 2;
  }

  public static void routeToStore(String line) {
    if (line == null) {
      return;
    }
    String t = line.trim();
    if (t.length() == 0) {
      return;
    }
    int c = categoryOf(t);
    if (c == 0) {
      return;
    }
    synchronized (lock) {
      if (c == 1 && !hostLines.contains(t)) {
        hostLines.add(t);
      } else if (c == 2 && !ruleLines.contains(t)) {
        ruleLines.add(t);
      } else if (c == 3 && !whiteLines.contains(t)) {
        whiteLines.add(t);
      } else if (c == 4 && !cosmeticLines.contains(t)) {
        cosmeticLines.add(t);
      }
    }
  }

  public static String normType(String s) {
    String t = s == null ? "" : s.trim().toLowerCase();
    if (t.equals("semua")) {
      return "all";
    }
    if (t.equals("aturan")) {
      return "rule";
    }
    if (t.equals("putih")) {
      return "white";
    }
    if (t.equals("whitelist")) {
      return "white";
    }
    if (t.equals("kosmetik")) {
      return "cosmetic";
    }
    if (t.equals("all") || t.equals("host") || t.equals("rule")
        || t.equals("white") || t.equals("cosmetic")) {
      return t;
    }
    return "";
  }

  public static String normInterval(String s) {
    String t = s == null ? "" : s.trim().toLowerCase();
    if (t.equals("harian") || t.equals("daily") || t.equals("1 day")
        || t.equals("day")) {
      return "daily";
    }
    if (t.equals("mingguan") || t.equals("weekly") || t.equals("1 week")
        || t.equals("week")) {
      return "weekly";
    }
    return "auto";
  }

  public static long intervalMs(String code) {
    if ("daily".equals(code)) {
      return 24L * 3600L * 1000L;
    }
    if ("weekly".equals(code)) {
      return 7L * 24L * 3600L * 1000L;
    }
    return -1L;
  }

  public static long expiresMs(String text) {
    try {
      String[] lines = text.split("\n");
      for (int i = 0; i < lines.length && i < 40; i = i + 1) {
        String l = lines[i].trim();
        if (!l.startsWith("! Expires:")) {
          continue;
        }
        String rest = l.substring(10).trim().toLowerCase();
        String[] parts = rest.split(" ");
        if (parts.length < 2) {
          continue;
        }
        long n = 0;
        try {
          n = Long.parseLong(parts[0]);
        } catch (Exception e) {
          continue;
        }
        if (parts[1].startsWith("hour")) {
          return n * 3600L * 1000L;
        }
        if (parts[1].startsWith("day")) {
          return n * 24L * 3600L * 1000L;
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    return -1L;
  }

  public static String prefOf(String type, String host, String rule,
      String white, String cos) {
    if ("host".equals(type)) {
      return host;
    }
    if ("rule".equals(type)) {
      return rule;
    }
    if ("white".equals(type)) {
      return white;
    }
    if ("cosmetic".equals(type)) {
      return cos;
    }
    return "";
  }

  public static String prefGet(String key, String def) {
    try {
      SharedPreferences p = adCtx.getSharedPreferences(PREFS,
          Context.MODE_PRIVATE);
      String v = p.getString(key, def);
      return v == null ? def : v;
    } catch (Exception e) {
      return def;
    }
  }

  public static void prefSet(String key, String val) {
    try {
      SharedPreferences p = adCtx.getSharedPreferences(PREFS,
          Context.MODE_PRIVATE);
      p.edit().putString(key, val).apply();
    } catch (Exception e) {
      // abaikan
    }
  }

  public static long prefGetLong(String key, long def) {
    try {
      SharedPreferences p = adCtx.getSharedPreferences(PREFS,
          Context.MODE_PRIVATE);
      return p.getLong(key, def);
    } catch (Exception e) {
      return def;
    }
  }

  public static ArrayList<String> storeFor(String type) {
    if ("host".equals(type)) {
      return hostLines;
    }
    if ("rule".equals(type)) {
      return ruleLines;
    }
    if ("white".equals(type)) {
      return whiteLines;
    }
    if ("cosmetic".equals(type)) {
      return cosmeticLines;
    }
    return null;
  }

  public static int storeCount(String type) {
    ArrayList<String> s = storeFor(type);
    if (s == null) {
      return 0;
    }
    synchronized (lock) {
      return s.size();
    }
  }

  public static String storeText(String type) {
    ArrayList<String> s = storeFor(type);
    if (s == null) {
      return "";
    }
    synchronized (lock) {
      return joinLines(new ArrayList<String>(s));
    }
  }

  public static boolean typeFresh(String type) {
    ArrayList<String> s = storeFor(type);
    if (s == null) {
      return false;
    }
    synchronized (lock) {
      if (s.isEmpty()) {
        return false;
      }
    }
    String iv = normInterval(prefGet(prefOf(type, K_INTHOST, K_INTRULE,
        K_INTWHITE, K_INTCOS), "auto"));
    long last = prefGetLong(prefOf(type, K_LASTHOST, K_LASTRULE,
        K_LASTWHITE, K_LASTCOS), 0);
    if (last <= 0) {
      return false;
    }
    long limit = intervalMs(iv);
    if (limit < 0) {
      limit = prefGetLong(prefOf(type, K_EXPHOST, K_EXPRULE,
          K_EXPWHITE, K_EXPCOS), -1L);
      if (limit < 0) {
        limit = 24L * 3600L * 1000L;
      }
    }
    return System.currentTimeMillis() - last < limit;
  }

  public static String providerUrl(String key) {
    if ("IDMFilters".equals(key)) {
      return "https://www.apps2sd.info/idm/filters.txt";
    }
    if ("EasyList".equals(key)) {
      return "https://easylist.to/easylist/easylist.txt";
    }
    if ("UBOFilters".equals(key)) {
      return "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/filters.txt";
    }
    if ("AdGuardBase".equals(key)) {
      return "https://filters.adtidy.org/extension/ublock/filters/2_without_easylist.txt";
    }
    if ("EasyPrivacy".equals(key)) {
      return "https://easylist.to/easylist/easyprivacy.txt";
    }
    if ("PeterLowe".equals(key)) {
      return "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=1&mimetype=plaintext";
    }
    if ("AntiAdblockKiller".equals(key)) {
      return "https://raw.githubusercontent.com/reek/anti-adblock-killer/master/anti-adblock-killer-filters.txt";
    }
    if ("ABPWarningRemoval".equals(key)) {
      return "https://easylist-downloads.adblockplus.org/antiadblockfilters.txt";
    }
    if ("UBOUnbreak".equals(key)) {
      return "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/unbreak.txt";
    }
    if ("AdGuardMobile".equals(key)) {
      return "https://filters.adtidy.org/extension/ublock/filters/11.txt";
    }
    if ("UBOBadware".equals(key)) {
      return "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/badware.txt";
    }
    if ("UBOPrivacy".equals(key)) {
      return "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/privacy.txt";
    }
    if ("UBOResourceAbuse".equals(key)) {
      return "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/resource-abuse.txt";
    }
    if ("URLhausMalware".equals(key)) {
      return "https://malware-filter.gitlab.io/malware-filter/urlhaus-filter-online.txt";
    }
    if ("AdGuardAnnoyances".equals(key)) {
      return "https://filters.adtidy.org/extension/ublock/filters/14.txt";
    }
    if ("FanboyAnnoyance".equals(key)) {
      return "https://secure.fanboy.co.nz/fanboy-annoyance.txt";
    }
    if ("UBOAnnoyances".equals(key)) {
      return "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/annoyances.txt";
    }
    if ("FanboyCookie".equals(key)) {
      return "https://secure.fanboy.co.nz/fanboy-cookiemonster.txt";
    }
    if ("OneHostsLite".equals(key)) {
      return "https://badmojr.github.io/1Hosts/Lite/hosts.txt";
    }
    if ("FanboyIndian".equals(key)) {
      return "https://secure.fanboy.co.nz/fanboy-indian.txt";
    }
    if ("AdGuardTurkish".equals(key)) {
      return "https://filters.adtidy.org/windows/filters/13.txt?id=13";
    }
    if ("ABPindo".equals(key)) {
      return "https://raw.githubusercontent.com/ABPindo/indonesianadblockrules/master/subscriptions/abpindo.txt";
    }
    if ("AdGuardRussian".equals(key)) {
      return "https://filters.adtidy.org/windows/filters/1.txt?id=1";
    }
    if ("EasyGermany".equals(key)) {
      return "https://easylist-downloads.adblockplus.org/easylistgermany.txt";
    }
    if ("OISDBig".equals(key)) {
      return "https://abp.oisd.nl";
    }
    if ("FuckFuckAdblock".equals(key)) {
      return "https://raw.githubusercontent.com/bogachenko/fuckfuckadblock/master/fuckfuckadblock.txt";
    }
    if ("PeterLoweNoHtml".equals(key)) {
      return "https://pgl.yoyo.org/as/serverlist.php?hostformat=nohtml&showintro=0&mimetype=plaintext";
    }
    return "";
  }

  public static boolean typeRefreshing(String type) {
    synchronized (lock) {
      if ("host".equals(type)) {
        return refreshingHost;
      }
      if ("rule".equals(type)) {
        return refreshingRule;
      }
      if ("white".equals(type)) {
        return refreshingWhite;
      }
      if ("cosmetic".equals(type)) {
        return refreshingCosmetic;
      }
      return refreshing;
    }
  }

  public static void setRefreshing(String type, boolean on) {
    synchronized (lock) {
      if ("host".equals(type)) {
        refreshingHost = on;
      } else if ("rule".equals(type)) {
        refreshingRule = on;
      } else if ("white".equals(type)) {
        refreshingWhite = on;
      } else if ("cosmetic".equals(type)) {
        refreshingCosmetic = on;
      }
    }
  }

  public static void fireGot(final String type, final boolean ok) {
    final int total = storeCount(type);
    final String data = storeText(type);
    final String evt;
    if ("host".equals(type)) {
      evt = "GotAdBlockHost";
    } else if ("rule".equals(type)) {
      evt = "GotAdBlockRules";
    } else if ("white".equals(type)) {
      evt = "GotAdBlockWhite";
    } else {
      evt = "GotAdBlockCosmetic";
    }
    final String fEvt = evt;
    final int fTotal = total;
    final String fData = data;
    try {
      adUi(new Runnable() {
        public void run() {
          adBroadcast(fEvt, Boolean.valueOf(ok),
              Integer.valueOf(fTotal), fData);
        }
      });
    } catch (Exception e) {
      // abaikan
    }
  }

  public static void refreshType(final String type, final boolean fire) {
    setRefreshing(type, true);
    boolean ok = false;
    try {
      ArrayList<String> keys = keysForSet(type);
      if (keys.isEmpty()) {
        if (fire) {
          fireGot(type, false);
        }
        return;
      }
      int want = "host".equals(type) ? 1 : "rule".equals(type) ? 2
          : "white".equals(type) ? 3 : 4;
      LinkedHashSet<String> fresh = new LinkedHashSet<String>();
      long expBest = -1L;
      for (int k = 0; k < keys.size(); k = k + 1) {
        String url = providerUrl(keys.get(k));
        if (url.length() == 0) {
          continue;
        }
        String txt = downloadText(url);
        if (txt == null || txt.length() == 0) {
          continue;
        }
        long e = expiresMs(txt);
        if (e > 0 && (expBest < 0 || e < expBest)) {
          expBest = e;
        }
        String[] lines = txt.replace("\r\n", "\n").replace("\r", "\n").split("\n");
        for (int i = 0; i < lines.length; i = i + 1) {
          String s = lines[i].trim();
          if (s.length() == 0 || fresh.contains(s)) {
            continue;
          }
          if (categoryOf(s) == want) {
            fresh.add(s);
          }
        }
      }
      if (fresh.isEmpty()) {
        if (fire) {
          fireGot(type, false);
        }
        return;
      }
      if (!fresh.isEmpty()) {
        ArrayList<String> s = storeFor(type);
        synchronized (lock) {
          s.clear();
          s.addAll(fresh);
        }
        rebuildBuckets();
        persistIfReady();
        persistStoresIfReady();
        setEnabled(true);
      }
      try {
        SharedPreferences p = adCtx.getSharedPreferences(PREFS,
            Context.MODE_PRIVATE);
        SharedPreferences.Editor ed = p.edit();
        ed.putLong(prefOf(type, K_LASTHOST, K_LASTRULE,
            K_LASTWHITE, K_LASTCOS), System.currentTimeMillis());
        if (expBest > 0) {
          ed.putLong(prefOf(type, K_EXPHOST, K_EXPRULE,
              K_EXPWHITE, K_EXPCOS), expBest);
        }
        ed.apply();
      } catch (Exception e) {
        // abaikan
      }
      ok = !fresh.isEmpty();
    } catch (Exception e) {
      ok = false;
    } finally {
      setRefreshing(type, false);
    }
    if (fire) {
      fireGot(type, ok);
    }
  }

  public static void startTypeSet(Component origin, final String type, String provider,
      String interval) {
    String key = provider == null ? "" : provider.trim();
    if (key.length() == 0) {
      key = "Semua";
    }
    final String storeVal;
    if (isAllProviders(key)) {
      StringBuilder sb = new StringBuilder();
      String[] keys = allKeysFor(type);
      for (int i = 0; i < keys.length; i = i + 1) {
        if (i > 0) {
          sb.append('\n');
        }
        sb.append(keys[i]);
      }
      storeVal = sb.toString();
    } else if (providerUrl(key).length() == 0) {
      Shared.err(origin, "AdBlock", 0, "penyedia tidak dikenal");
      fireGot(type, false);
      return;
    } else {
      storeVal = key;
    }
    prefSet(prefOf(type, K_SETHOST, K_SETRULE,
        K_SETWHITE, K_SETCOS), storeVal);
    prefSet(prefOf(type, K_INTHOST, K_INTRULE,
        K_INTWHITE, K_INTCOS), normInterval(interval));
    if (typeFresh(type)) {
      if (storeCount(type) > 0) {
        setEnabled(true);
      }
      fireGot(type, true);
      return;
    }
    AsynchUtil.runAsynchronously(new Runnable() {
      public void run() {
        refreshType(type, true);
      }
    });
  }

  public static void changeTypeInterval(Component origin, final String type, String interval) {
    prefSet(prefOf(type, K_INTHOST, K_INTRULE,
        K_INTWHITE, K_INTCOS), normInterval(interval));
    AsynchUtil.runAsynchronously(new Runnable() {
      public void run() {
        boolean ok = true;
        if ("all".equals(type)) {
          String[] all = {"host", "rule", "white", "cosmetic"};
          final boolean[] anyOk = {false};
          for (int i = 0; i < all.length; i = i + 1) {
            if (keysForSet(all[i]).isEmpty()) {
              continue;
            }
            refreshType(all[i], false);
            if (storeCount(all[i]) > 0) {
              anyOk[0] = true;
            }
          }
          adUi(new Runnable() {
            public void run() {
              adBroadcast("AdBlockIntervalChanged",
                  Boolean.valueOf(anyOk[0]), "All");
            }
          });
          return;
        }
        String prov = prefGet(prefOf(type, K_SETHOST, K_SETRULE,
            K_SETWHITE, K_SETCOS), "");
        if (keysForSet(type).isEmpty()) {
          ok = false;
        } else {
          refreshType(type, false);
          ok = storeCount(type) > 0;
        }
        final boolean fOk = ok;
        adUi(new Runnable() {
          public void run() {
            adBroadcast("AdBlockIntervalChanged",
                Boolean.valueOf(fOk), type.substring(0, 1).toUpperCase()
                    + type.substring(1));
          }
        });
      }
    });
  }

  public static void retainManualInStores() {
    synchronized (lock) {
      hostLines.retainAll(manual);
      ruleLines.retainAll(manual);
      whiteLines.retainAll(manual);
      cosmeticLines.retainAll(manual);
    }
  }

  public static void reapplyManual() {
    ArrayList<String> copy;
    synchronized (lock) {
      copy = new ArrayList<String>(manual);
    }
    for (int i = 0; i < copy.size(); i = i + 1) {
      routeManualEntry(copy.get(i));
      classifyManualEntry(copy.get(i));
    }
  }

  public static void reapplyManualFor(int cat) {
    ArrayList<String> copy;
    synchronized (lock) {
      copy = new ArrayList<String>(manual);
    }
    String catType = cat == 1 ? "host" : cat == 2 ? "rule"
        : cat == 3 ? "white" : cat == 4 ? "cosmetic" : "";
    for (int i = 0; i < copy.size(); i = i + 1) {
      ArrayList<String> types = typedTypesOfRaw(copy.get(i));
      if (!types.isEmpty()) {
        if (types.contains(catType)) {
          synchronized (lock) {
            ArrayList<String> st = storeFor(catType);
            if (st != null && !st.contains(copy.get(i))) {
              st.add(copy.get(i));
            }
          }
          classifyTypedLine(catType, copy.get(i));
        }
      } else if (categoryOf(copy.get(i)) == cat) {
        routeToStore(copy.get(i));
        classifyLine(copy.get(i));
      }
    }
  }

  public static void maybeAutoRefresh() {
    try {
      String m = updateMode;
      if (MODE_MANUAL.equals(m)) {
        return;
      }
      long now = System.currentTimeMillis();
      boolean stale = false;
      if (MODE_TIAPBUKA.equals(m)) {
        stale = true;
      } else if (MODE_MINGGUAN.equals(m)) {
        stale = (now - lastUpdate) > 7L * 24L * 3600L * 1000L;
      } else {
        stale = (now - lastUpdate) > 24L * 3600L * 1000L;
      }
      if (stale && !isEmpty()) {
        return;
      }
      if (stale) {
        AsynchUtil.runAsynchronously(new Runnable() {
          public void run() {
            doRefresh(null, false);
          }
        });
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  public static boolean isEmpty() {
    synchronized (lock) {
      return hosts.isEmpty() && netRules.isEmpty();
    }
  }

  // ================= internal: input fleksibel =================

  public static ArrayList<String> splitFlexible(String s) {
    ArrayList<String> out = new ArrayList<String>();
    if (s == null) {
      return out;
    }
    String t = s.replace("\r\n", "\n").replace("\r", "\n");
    String[] lines = t.split("[\n;,]");
    for (int i = 0; i < lines.length; i = i + 1) {
      String[] parts = lines[i].split(",");
      for (int j = 0; j < parts.length; j = j + 1) {
        String x = parts[j].trim();
        if (x.length() > 0) {
          out.add(x);
        }
      }
    }
    return out;
  }

  public static ArrayList<String> toStrList(Object o) {
    ArrayList<String> out = new ArrayList<String>();
    try {
      if (o instanceof YailList) {
        Object[] arr = ((YailList) o).toArray();
        for (int i = 0; i < arr.length; i = i + 1) {
          if (arr[i] == null) {
            continue;
          }
          ArrayList<String> sub = splitFlexible(arr[i].toString());
          for (int j = 0; j < sub.size(); j = j + 1) {
            out.add(sub.get(j));
          }
        }
      } else if (o instanceof List) {
        List<?> l = (List<?>) o;
        for (int i = 0; i < l.size(); i = i + 1) {
          Object x = l.get(i);
          if (x == null) {
            continue;
          }
          ArrayList<String> sub = splitFlexible(x.toString());
          for (int j = 0; j < sub.size(); j = j + 1) {
            out.add(sub.get(j));
          }
        }
      } else if (o != null) {
        ArrayList<String> sub = splitFlexible(o.toString());
        for (int j = 0; j < sub.size(); j = j + 1) {
          out.add(sub.get(j));
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    return out;
  }

  public static String normMode(String m) {
    String t = m == null ? "" : m.trim().toLowerCase();
    if (t.equals("manual")) {
      return MODE_MANUAL;
    } else if (t.equals("tiapbuka") || t.equals("tiap buka")
        || t.equals("setiap buka") || t.equals("onopen")) {
      return MODE_TIAPBUKA;
    } else if (t.equals("harian") || t.equals("daily") || t.equals("hari")) {
      return MODE_HARIAN;
    } else if (t.equals("mingguan") || t.equals("weekly")
        || t.equals("minggu")) {
      return MODE_MINGGUAN;
    } else if (t.equals("auto") || t.equals("otomatis")
        || t.equals("ikut pembuat")) {
      return MODE_AUTO;
    }
    return MODE_HARIAN;
  }

  public static byte[] readAll(InputStream in) throws Exception {
    ByteArrayOutputStream bos = new ByteArrayOutputStream();
    byte[] buf = new byte[32768];
    int n;
    while ((n = in.read(buf)) > 0) {
      bos.write(buf, 0, n);
    }
    bos.flush();
    return bos.toByteArray();
  }

  // ================= internal: parse =================

  public static String lowerHost(String h) {
    if (h == null) {
      return "";
    }
    return h.trim().toLowerCase();
  }

  public static boolean looksDomain(String s) {
    if (s == null) {
      return false;
    }
    String t = s.trim().toLowerCase();
    if (t.length() < 4 || t.length() > 253) {
      return false;
    }
    if (t.indexOf(' ') >= 0 || t.indexOf('/') >= 0
        || t.indexOf(':') >= 0 || t.indexOf('@') >= 0) {
      return false;
    }
    int dot = t.lastIndexOf('.');
    if (dot <= 0 || dot == t.length() - 1) {
      return false;
    }
    for (int i = 0; i < t.length(); i = i + 1) {
      char c = t.charAt(i);
      boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
          || c == '.' || c == '-' || c == '_';
      if (!ok) {
        return false;
      }
    }
    return true;
  }

  public static String hostOfUrl(String url) {
    if (url == null) {
      return "";
    }
    String u = url.trim();
    if (u.length() == 0) {
      return "";
    }
    try {
      if (u.indexOf("://") < 0 && looksDomain(u)) {
        return lowerHost(u);
      }
      android.net.Uri uri = android.net.Uri.parse(u);
      String h = uri.getHost();
      if (h != null && h.length() > 0) {
        return lowerHost(h);
      }
    } catch (Exception e) {
      // jatuh ke bawah
    }
    try {
      String t = u.toLowerCase();
      int p = t.indexOf("://");
      if (p >= 0) {
        t = t.substring(p + 3);
      }
      int s = t.indexOf('/');
      if (s >= 0) {
        t = t.substring(0, s);
      }
      int c = t.indexOf(':');
      if (c >= 0) {
        t = t.substring(0, c);
      }
      if (looksDomain(t)) {
        return t;
      }
    } catch (Exception e) {
      // abaikan
    }
    return "";
  }

  public static String domainOfRule(String rule) {
    try {
      String r = rule.trim();
      if (r.startsWith("@@")) {
        r = r.substring(2);
      }
      if (r.startsWith("||")) {
        r = r.substring(2);
        int i = 0;
        while (i < r.length()) {
          char c = r.charAt(i);
          if (c == '^' || c == '/' || c == '|' || c == '$'
              || c == ',' || c == ' ') {
            break;
          }
          i = i + 1;
        }
        String d = r.substring(0, i).toLowerCase();
        if (looksDomain(d) || (d.startsWith("*.") && looksDomain(d.substring(2)))) {
          return d.startsWith("*.") ? d.substring(2) : d;
        }
        return d;
      }
    } catch (Exception e) {
      // abaikan
    }
    return "";
  }

  public static void classifyLine(String line) {
    if (line == null) {
      return;
    }
    String t = line.trim();
    if (t.length() == 0) {
      return;
    }
    if (t.startsWith("!") || t.startsWith("[Adblock")) {
      return;
    }
    if (t.startsWith("#") && !t.startsWith("##")
        && !t.startsWith("#$#") && !t.startsWith("#?#")) {
      return;
    }
    synchronized (lock) {
      if (t.startsWith("@@")) {
        if (!whitelist.contains(t)) {
          whitelist.add(t);
        }
        String d = domainOfRule(t);
        if (d.length() > 0 && !hosts.contains("@@:" + d)) {
          hosts.add("@@:" + d);
        }
        return;
      }
      if (t.indexOf("##") >= 0 || t.indexOf("#$#") >= 0
          || t.indexOf("#?#") >= 0) {
        if (!cosmetics.contains(t)) {
          cosmetics.add(t);
        }
        return;
      }
      if (t.startsWith("||") || t.startsWith("|http")
          || t.startsWith("|ws") || t.indexOf("*") >= 0
          || t.endsWith("^") || t.indexOf("$") >= 0) {
        if (!netRules.contains(t)) {
          netRules.add(t);
        }
        String d = domainOfRule(t);
        if (d.length() > 2 && looksDomain(d) && !hosts.contains(d)) {
          hosts.add(d);
        }
        return;
      }
      if (t.startsWith("0.0.0.0") || t.startsWith("127.0.0.1")
          || t.startsWith("::1") || t.startsWith("0 ")) {
        String[] parts = t.split("\\s+");
        for (int i = parts.length - 1; i >= 0; i = i - 1) {
          String d = lowerHost(parts[i]);
          if (looksDomain(d) && !d.equals("localhost")) {
            if (!hosts.contains(d)) {
              hosts.add(d);
            }
            return;
          }
        }
        return;
      }
      if (looksDomain(t)) {
        String d = lowerHost(t);
        if (!hosts.contains(d)) {
          hosts.add(d);
        }
        return;
      }
      if (t.startsWith("http://") || t.startsWith("https://")) {
        String h = hostOfUrl(t);
        if (h.length() > 0) {
          if (!hosts.contains(h)) {
            hosts.add(h);
          }
        } else if (!netRules.contains(t)) {
          netRules.add(t);
        }
        return;
      }
      if (!netRules.contains(t)) {
        netRules.add(t);
      }
    }
  }

  public static boolean hostBlocked(String host) {
    if (host.length() == 0) {
      return false;
    }
    synchronized (lock) {
      if (hosts.contains(host)) {
        return true;
      }
      for (String h : hosts) {
        if (h.startsWith("@@:")) {
          continue;
        }
        if (host.endsWith("." + h)) {
          return true;
        }
      }
    }
    return false;
  }

  public static boolean hostWhitelisted(String host) {
    if (host.length() == 0) {
      return false;
    }
    synchronized (lock) {
      if (hosts.contains("@@:" + host)) {
        return true;
      }
      for (String h : hosts) {
        if (h.startsWith("@@:")) {
          String d = h.substring(3);
          if (host.equals(d) || host.endsWith("." + d)) {
            return true;
          }
        }
      }
    }
    return false;
  }

  /** Cek gabungan (dipakai Webview tiap request): whitelist dulu, baru blokir. */
  public static boolean shouldBlock(String url) {
    boolean r = decideBlock(url);
    if (r) {
      synchronized (lock) {
        blockedCount = blockedCount + 1;
      }
    } else {
      try {
        String u = url == null ? "" : url.trim();
        if (enabled && (u.startsWith("http://")
            || u.startsWith("https://"))) {
          synchronized (lock) {
            allowedCount = allowedCount + 1;
          }
        }
      } catch (Exception e) {
        // abaikan
      }
    }
    return r;
  }

  public static boolean decideBlock(String url) {
    try {
      if (!enabled) {
        return false;
      }
      if (url == null || url.trim().length() == 0) {
        return false;
      }
      String u = url.trim();
      if (!(u.startsWith("http://") || u.startsWith("https://"))) {
        return false;
      }
      String host = hostOfUrl(u);
      if (host.length() == 0) {
        return false;
      }
      if (hostWhitelisted(host)) {
        return false;
      }
      synchronized (lock) {
        for (int i = 0; i < whitelist.size(); i = i + 1) {
          String w = whitelist.get(i);
          if (w.length() > 2 && matchRule(w.substring(2), u, host)) {
            return false;
          }
        }
        if (hostBlocked(host)) {
          blockedHostCount = blockedHostCount + 1;
          return true;
        }
        for (int i = 0; i < netRules.size(); i = i + 1) {
          if (matchRule(netRules.get(i), u, host)) {
            blockedRuleCount = blockedRuleCount + 1;
            return true;
          }
        }
      }
    } catch (Exception e) {
      // abaikan = jangan blokir
    }
    return false;
  }

  // ================= jembatan statik (dipakai Tools_Webview) =================

  private static boolean coverRunning = false;

  /**
   * Plug-and-play: cukup nyalakan AdBlock, sisanya otomatis. Bila mesin nyala
   * tapi ada tipe yang datanya masih kosong: tipe itu dilanggan ke SEMUA
   * penyedia (interval Auto) lalu diunduh di background. Event Got* tetap
   * ditembak bagi yang pasang, tapi tidak wajib dipasang.
   */
  public static synchronized void ensureCoverage(Component origin) {
    if (!enabled || adCtx == null || coverRunning) {
      return;
    }
    String[] types = {"host", "rule", "white", "cosmetic"};
    boolean full = true;
    for (int i = 0; i < types.length; i = i + 1) {
      if (storeCount(types[i]) == 0) {
        full = false;
        break;
      }
    }
    if (full) {
      return;
    }
    coverRunning = true;
    final Component o = origin;
    AsynchUtil.runAsynchronously(new Runnable() {
      public void run() {
        try {
          String[] types = {"host", "rule", "white", "cosmetic"};
          boolean needFull = true;
          for (int i = 0; i < types.length; i = i + 1) {
            if (!keysForSet(types[i]).isEmpty()
                || storeCount(types[i]) > 0) {
              needFull = false;
              break;
            }
          }
          if (needFull) {
            // Belum pernah set apa-apa: 1x unduh semua sumber, isi 4 ember.
            doRefresh(o, true);
          } else {
            for (int i = 0; i < types.length; i = i + 1) {
              if (storeCount(types[i]) > 0
                  || typeRefreshing(types[i])) {
                continue;
              }
              if (keysForSet(types[i]).isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (int k = 0; k < ALL_PROVIDER_KEYS.length; k = k + 1) {
                  if (k > 0) {
                    sb.append('\n');
                  }
                  sb.append(ALL_PROVIDER_KEYS[k]);
                }
                prefSet(prefOf(types[i], K_SETHOST, K_SETRULE,
                    K_SETWHITE, K_SETCOS), sb.toString());
                prefSet(prefOf(types[i], K_INTHOST, K_INTRULE,
                    K_INTWHITE, K_INTCOS), "auto");
              }
              refreshType(types[i], true);
            }
          }
        } catch (Exception e) {
          // abaikan
        } finally {
          synchronized (Tools_AdBlock.class) {
            coverRunning = false;
          }
        }
      }
    });
  }

  /** Nyala/mati global dari luar (properti BlockAds Webview). */
  public static void setEnabled(boolean on) {
    enabled = on;
    try {
      if (adCtx != null) {
        SharedPreferences p = adCtx.getSharedPreferences(PREFS,
            Context.MODE_PRIVATE);
        p.edit().putBoolean(K_ENABLED, on).apply();
      }
    } catch (Exception e) {
      // abaikan
    }
    if (on) {
      ensureCoverage(null);
    }
  }

  public static boolean isEnabled() {
    return enabled;
  }

  /** Jumlah host (tanpa marker internal @@:). */
  public static int hostCount() {
    synchronized (lock) {
      int n = 0;
      for (String h : hosts) {
        if (!h.startsWith("@@:")) {
          n = n + 1;
        }
      }
      return n;
    }
  }

  public static int ruleCount() {
    synchronized (lock) {
      return netRules.size();
    }
  }

  public static int whiteCount() {
    synchronized (lock) {
      return whitelist.size();
    }
  }

  /** True bila URL/host ini di-whitelist (dipakai blok IsWhitelisted Webview). */
  public static boolean isWhitelistedUrl(String url) {
    String h = hostOfUrl(url == null ? "" : url);
    return hostWhitelisted(h);
  }

  // ================= scriptlet: popup/antiadblock/overlay/redirect =================

  public static final String[] SCRIPTLET_NAMES = {"popup", "antiadblock",
      "overlay", "redirect", "privacy"};
  public static final LinkedHashSet<String> scriptletsOn =
      new LinkedHashSet<String>();

  static {
    scriptletsOn.add("popup");
    scriptletsOn.add("antiadblock");
    scriptletsOn.add("overlay");
    scriptletsOn.add("redirect");
    scriptletsOn.add("privacy");
  }

  /** Nyalakan/matikan satu scriptlet (nama bebas kapital, tidak dikenal = false). */
  public static boolean setScriptlet(String name, boolean on) {
    try {
      String n = name == null ? "" : name.trim().toLowerCase();
      boolean known = false;
      for (int i = 0; i < SCRIPTLET_NAMES.length; i = i + 1) {
        if (SCRIPTLET_NAMES[i].equals(n)) {
          known = true;
        }
      }
      if (!known) {
        return false;
      }
      synchronized (lock) {
        if (on) {
          scriptletsOn.add(n);
        } else {
          scriptletsOn.remove(n);
        }
      }
      return true;
    } catch (Exception e) {
      return false;
    }
  }

  public static boolean isScriptletOn(String name) {
    try {
      String n = name == null ? "" : name.trim().toLowerCase();
      synchronized (lock) {
        return scriptletsOn.contains(n);
      }
    } catch (Exception e) {
      return false;
    }
  }

  public static boolean scOn(String name) {
    synchronized (lock) {
      return scriptletsOn.contains(name);
    }
  }

  /** JS injeksi awal-load (dipanggil Webview di onPageStarted). Kosong = mati. */
  public static String scriptletJsFor(String url) {
    try {
      if (!enabled) {
        return "";
      }
      StringBuilder js = new StringBuilder();
      js.append("(function(){try{");
      if (scOn("popup") || scOn("redirect")) {
        js.append("if(!window.__fv7pop){window.__fv7pop=1;window.__fv7g=0;window.__fv7ok=false;");
        js.append("['click','touchstart','keydown'].forEach(function(e){");
        js.append("document.addEventListener(e,function(ev){window.__fv7g=Date.now();");
        js.append("try{var t=ev.target;window.__fv7ok=!!(t&&t.closest&&t.closest('a,button,input,select,textarea,label,summary,[role=button]'));}catch(err){window.__fv7ok=false;}},true);});");
        js.append("var __open=window.open;window.open=function(){");
        js.append("try{if(Date.now()-window.__fv7g>1500||!window.__fv7ok){return null;}}catch(e){}");
        js.append("try{return __open.apply(window,arguments);}catch(e){return null;}};}");
      }
      if (scOn("antiadblock")) {
        js.append("try{if(typeof window.adsbygoogle==='undefined'){window.adsbygoogle={loaded:true};}");
        js.append("if(typeof window.canRunAds==='undefined'){window.canRunAds=true;}");
        js.append("if(typeof window.fuckAdBlock==='undefined'){window.fuckAdBlock={on:function(){},check:function(){return false;}};}");
        js.append("if(typeof window.BlockAdBlock==='undefined'){window.BlockAdBlock={};}}catch(e){}");
      }
      if (scOn("redirect")) {
        js.append("try{var __rm=function(){try{var __m=document.querySelectorAll('meta[http-equiv]');");
        js.append("for(var i=0;i<__m.length;i++){try{var h=__m[i].getAttribute('http-equiv');");
        js.append("if(h&&h.toLowerCase()==='refresh'&&__m[i].parentNode){__m[i].parentNode.removeChild(__m[i]);}}catch(e){}}}catch(e){}};");
        js.append("__rm();");
        js.append("try{new MutationObserver(function(){__rm();}).observe(document.documentElement,{childList:true,subtree:true});}catch(e){}}catch(e){}");
      }
      if (scOn("overlay")) {
        js.append("if(!window.__fv7ov){window.__fv7ov=1;");
        js.append("var __dead=function(el){try{");
        js.append("el.style.setProperty('display','none','important');");
        js.append("el.style.setProperty('pointer-events','none','important');");
        js.append("el.style.setProperty('visibility','hidden','important');}catch(e){}};");
        js.append("var __kill=function(){try{");
        js.append("var els=document.querySelectorAll('iframe,body div,body ins,body a');");
        js.append("for(var i=0;i<els.length;i++){try{");
        js.append("var el=els[i];if(el.__fv7dead)continue;");
        js.append("var s=window.getComputedStyle(el);if(!s)continue;");
        js.append("var pos=s.position;");
        js.append("if(pos!=='fixed'&&pos!=='absolute'&&pos!=='sticky')continue;");
        js.append("if(s.pointerEvents==='none')continue;");
        js.append("var r=el.getBoundingClientRect();");
        js.append("if(!r||r.width<10||r.height<10)continue;");
        js.append("var op=parseFloat(s.opacity||'1');if(isNaN(op))op=1;");
        js.append("var p=el.parentElement,g=0;");
        js.append("while(p&&g<20){var po=parseFloat(window.getComputedStyle(p).opacity||'1');");
        js.append("if(!isNaN(po))op=op*po;if(op<0.05)break;p=p.parentElement;g++;}");
        js.append("var invis=op<0.05;");
        js.append("if(!invis){var f=s.filter||'';");
        js.append("if(/opacity\\(\\s*0(\\.0+)?\\s*\\)/.test(f))invis=true;}");
        js.append("var zi=parseInt(s.zIndex||'0',10);if(isNaN(zi))zi=0;");
        js.append("var vw=innerWidth,vh=innerHeight;");
        js.append("var kill=false;");
        js.append("if(invis&&r.width>vw*0.6&&r.height>vh*0.15)kill=true;");
        js.append("if(!kill&&(pos==='fixed'||pos==='sticky')&&r.width>vw*0.8&&r.height>vh*0.5&&zi>=999)kill=true;");
        js.append("if(!kill&&el.tagName!=='IFRAME'&&(pos==='absolute'||pos==='fixed')&&r.width>vw*0.9&&r.height>vh*0.5){");
        js.append("var empty=true;var cn=el.childNodes||[];");
        js.append("for(var j=0;j<cn.length;j++){var n=cn[j];");
        js.append("if(n&&n.nodeType===1&&n.tagName!=='SCRIPT'){empty=false;break;}}");
        js.append("if(empty&&(el.textContent||'').trim().length>0)empty=false;");
        js.append("var bg=s.backgroundColor||'';");
        js.append("if(bg!=='transparent'&&bg!=='rgba(0, 0, 0, 0)')empty=false;");
        js.append("if(empty)kill=true;}");
        js.append("if(kill){el.__fv7dead=1;__dead(el);}");
        js.append("}catch(e){}}}catch(e){}};");
        js.append("var __pend=0;");
        js.append("var __sched=function(){if(__pend)return;__pend=1;");
        js.append("setTimeout(function(){__pend=0;__kill();},50);};");
        js.append("try{new MutationObserver(function(){__sched();}).observe(document.documentElement,");
        js.append("{childList:true,subtree:true,attributes:true,attributeFilter:['style','class']});}catch(e){}");
        js.append("__kill();}");
      }
      if (scOn("privacy")) {
        js.append("try{var __c=window.CanvasRenderingContext2D;");
        js.append("if(__c&&__c.prototype){var __g=__c.prototype.getImageData;");
        js.append("__c.prototype.getImageData=function(){");
        js.append("var d=__g.apply(this,arguments);try{var a=d.data;");
        js.append("for(var i=0;i<a.length;i+=401){a[i]=(a[i]+(i%5))%256;}}");
        js.append("catch(e){}return d;};}}catch(e){}");
        js.append("try{Object.defineProperty(window.navigator,'webdriver',");
        js.append("{get:function(){return false;},configurable:true});}");
        js.append("catch(e){}");
        js.append("try{Object.defineProperty(window.navigator,");
        js.append("'hardwareConcurrency',{get:function(){return 4;},");
        js.append("configurable:true});}catch(e){}");
        js.append("try{Object.defineProperty(window.navigator,'deviceMemory',");
        js.append("{get:function(){return 4;},configurable:true});}");
        js.append("catch(e){}");
      }
      js.append("}catch(e){}})()") ;
      String out = js.toString();
      if (out.length() < 60) {
        return "";
      }
      return out;
    } catch (Exception e) {
      return "";
    }
  }

  /** Tulis cache bila ada instance (dipanggil tiap ada perubahan ember). */
  public static void persistIfReady() {
    try {
      persistCache();
    } catch (Exception e) {
      // abaikan
    }
  }

  /** Muat cache bila ember kosong (dipakai InitAdBlocker). */
  public static void ensureLoaded() {
    try {
      synchronized (lock) {
        if (!hosts.isEmpty() || !netRules.isEmpty()
            || !whitelist.isEmpty() || !cosmetics.isEmpty()) {
          return;
        }
      }
      if (adCtx != null) {
        loadCache();
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  /** Masukkan teks filter campuran (ABP/hosts/whitelist/cosmetic).
   *  Kembali: jumlah entri BARU yang masuk ember. */
  public static int addFilterText(String text) {
    int before = 0;
    int after = 0;
    try {
      synchronized (lock) {
        before = hosts.size() + netRules.size() + whitelist.size()
            + cosmetics.size();
      }
      if (text != null) {
        String t = text.replace("\r\n", "\n").replace("\r", "\n");
        String[] lines = t.split("\n");
        for (int i = 0; i < lines.length; i = i + 1) {
          classifyLine(lines[i]);
          routeToStore(lines[i]);
        }
      }
      synchronized (lock) {
        after = hosts.size() + netRules.size() + whitelist.size()
            + cosmetics.size();
      }
      persistIfReady();
    } catch (Exception e) {
      // abaikan
    }
    persistStoresIfReady();
    return after - before;
  }

  /** Tambah 1 host whitelist (ala Sunny AddToWhitelist). */
  public static boolean addWhiteHost(String host) {
    boolean added = false;
    try {
      String h = lowerHost(host == null ? "" : host);
      if (!looksDomain(h)) {
        return false;
      }
      synchronized (lock) {
        if (!hosts.contains("@@:" + h)) {
          hosts.add("@@:" + h);
          added = true;
        }
        String rule = "@@||" + h + "^";
        if (!whitelist.contains(rule)) {
          whitelist.add(rule);
          added = true;
        }
      }
      if (added) {
        synchronized (lock) {
          String wr = "@@||" + h + "^";
          if (!whiteLines.contains(wr)) {
            whiteLines.add(wr);
          }
        }
        persistIfReady();
        persistStoresIfReady();
      }
    } catch (Exception e) {
      // abaikan
    }
    return added;
  }

  /** Buang 1 host dari whitelist (ala Sunny RemoveFromWhitelist). */
  public static boolean removeWhiteHost(String host) {
    boolean out = false;
    try {
      String h = lowerHost(host == null ? "" : host);
      if (h.length() == 0) {
        return false;
      }
      synchronized (lock) {
        if (hosts.remove("@@:" + h)) {
          out = true;
        }
        for (int i = whitelist.size() - 1; i >= 0; i = i - 1) {
          String w = whitelist.get(i);
          if (w.equals("@@||" + h + "^") || w.equals("@@" + h)
              || w.indexOf(h) >= 0 && w.startsWith("@@")) {
            whitelist.remove(i);
            whiteLines.remove(w);
            out = true;
          }
        }
      }
      if (out) {
        persistIfReady();
        persistStoresIfReady();
      }
    } catch (Exception e) {
      // abaikan
    }
    return out;
  }

  /** Buang SEMUA network rule (whitelist + setting tetap). */
  public static void clearRulesOnly() {
    try {
      synchronized (lock) {
        netRules.clear();
        ruleLines.clear();
      }
      reapplyManualFor(2);
      persistIfReady();
      persistStoresIfReady();
    } catch (Exception e) {
      // abaikan
    }
  }

  /** Hapus file cache saja (ember tetap). */
  public static void clearCachesOnly() {
    try {
      File d = cacheDir();
      if (d != null) {
        File[] fs = d.listFiles();
        if (fs != null) {
          for (int i = 0; i < fs.length; i = i + 1) {
            try {
              fs[i].delete();
            } catch (Exception e) {
              // abaikan
            }
          }
        }
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  /** Buang SEMUA hasil + cache. */
  public static void clearAllData() {
    try {
      synchronized (lock) {
        hosts.clear();
        netRules.clear();
        whitelist.clear();
        cosmetics.clear();
      }
      persistIfReady();
      clearCachesOnly();
      retainManualInStores();
      reapplyManual();
      persistIfReady();
      persistStoresIfReady();
    } catch (Exception e) {
      // abaikan
    }
  }

  public static boolean matchRule(String rule, String url, String host) {
    try {
      String r = rule.trim();
      if (r.length() == 0) {
        return false;
      }
      if (r.startsWith("@@")) {
        r = r.substring(2);
      }
      String low = url.toLowerCase();
      if (r.startsWith("||")) {
        String d = domainOfRule("||" + r.substring(2));
        if (d.length() > 0) {
          if (host.equals(d) || host.endsWith("." + d)) {
            return true;
          }
          return false;
        }
        String tail = r.substring(2).toLowerCase();
        int cut = tail.indexOf('^');
        if (cut >= 0) {
          tail = tail.substring(0, cut);
        }
        cut = tail.indexOf('$');
        if (cut >= 0) {
          tail = tail.substring(0, cut);
        }
        cut = tail.indexOf('/');
        if (cut >= 0) {
          tail = tail.substring(0, cut);
        }
        return tail.length() > 3 && host.indexOf(tail) >= 0;
      }
      if (r.indexOf("##") >= 0 || r.indexOf("#$#") >= 0) {
        return false;
      }
      // Opsi ABP ($...): potong dari pola. Opsi tipe (script/image/...) berlaku
      // untuk semua tipe (konteks tipe tak tersedia); domain=/third-party butuh
      // konteks halaman (belum tersedia) jadi diabaikan. Pola tanpa opsi = utuh.
      int dol = r.indexOf('$');
      if (dol >= 0) {
        r = r.substring(0, dol);
      }
      StringBuilder rx = new StringBuilder();
      for (int i = 0; i < r.length(); i = i + 1) {
        char c = r.charAt(i);
        if (c == '*') {
          rx.append(".*");
        } else if (c == '^') {
          rx.append("[^a-zA-Z0-9_.%-]");
        } else if (c == '|') {
          // jangkar, abaikan di pencocokan sederhana
        } else {
          if ("\\.[]{}()+-?".indexOf(c) >= 0) {
            rx.append('\\');
          }
          rx.append(Character.toLowerCase(c));
        }
      }
      String pat = rx.toString();
      if (pat.length() < 4) {
        return false;
      }
      java.util.regex.Pattern rxp;
      synchronized (patCache) {
        if (patCache.containsKey(pat)) {
          rxp = patCache.get(pat);
        } else {
          java.util.regex.Pattern c = null;
          try {
            c = java.util.regex.Pattern.compile(".*" + pat + ".*");
          } catch (Exception e) {
            c = null;
          }
          if (c != null) {
            patCache.put(pat, c);
          }
          rxp = c;
        }
      }
      if (rxp == null) {
        return false;
      }
      return rxp.matcher(low).matches();
    } catch (Exception e) {
      return false;
    }
  }

  // ================= download + refresh =================

  public static List<String> activeSources() {
    ArrayList<String> out = new ArrayList<String>();
    try {
      SharedPreferences p = adCtx.getSharedPreferences(PREFS,
          Context.MODE_PRIVATE);
      String c = p.getString(K_CUSTOM, "");
      if (c != null && c.trim().length() > 0) {
        ArrayList<String> sub = splitFlexible(c);
        for (int i = 0; i < sub.size(); i = i + 1) {
          out.add(sub.get(i));
        }
      }
    } catch (Exception e) {
      // abaikan
    }
    if (out.isEmpty()) {
      for (int i = 0; i < DEFAULT_SOURCES.length; i = i + 1) {
        out.add(DEFAULT_SOURCES[i]);
      }
    }
    return out;
  }

  public static void doRefresh(final Component origin, boolean fireEvent) {
    boolean ok = false;
    String msg = "";
    int nHost = 0;
    int nRule = 0;
    int nWhite = 0;
    int nCos = 0;
    try {
      synchronized (lock) {
        if (refreshing) {
          if (fireEvent && origin != null) {
            Shared.err(origin, "AdBlock", 0, "sedang refresh, coba lagi nanti");
          }
          return;
        }
        refreshing = true;
      }
      List<String> src = activeSources();
      int done = 0;
      for (int i = 0; i < src.size(); i = i + 1) {
        String u = src.get(i);
        try {
          String txt = downloadText(u);
          if (txt != null) {
            String[] lines = txt.split("\n");
            for (int j = 0; j < lines.length; j = j + 1) {
              classifyLine(lines[j]);
              routeToStore(lines[j]);
            }
          }
        } catch (Exception e) {
          // satu sumber gagal = lanjut, tidak batalkan semua
        }
        done = done + 1;
        if (origin != null) {
          final int fDone = done;
          final int fTotal = src.size();
          adUi(new Runnable() {
            public void run() {
              adBroadcast("AdBlockProgressChanged",
                  Integer.valueOf(fDone), Integer.valueOf(fTotal));
            }
          });
        }
      }
      synchronized (lock) {
        nHost = hosts.size();
        nRule = netRules.size();
        nWhite = whitelist.size();
        nCos = cosmetics.size();
      }
      persistCache();
      saveStores();
      synchronized (lock) {
        lastUpdate = System.currentTimeMillis();
      }
      savePrefs();
      ok = (nHost + nRule) > 0;
      if (ok) {
        setEnabled(true);
      }
      msg = ok ? "ok" : "hasil kosong (cek koneksi)";
    } catch (Exception e) {
      String m = e.getMessage();
      msg = m == null ? "refresh gagal" : m;
      ok = false;
    } finally {
      synchronized (lock) {
        refreshing = false;
      }
    }
    if (fireEvent) {
      final boolean fOk = ok;
      final int fH = nHost;
      final int fR = nRule;
      final int fW = nWhite;
      final int fC = nCos;
      final String fM = msg;
      adUi(new Runnable() {
        public void run() {
          adBroadcast("AdBlockUpdated", Boolean.valueOf(fOk),
              Integer.valueOf(fH), Integer.valueOf(fR),
              Integer.valueOf(fW), Integer.valueOf(fC), fM);
        }
      });
    }
  }

  public static String downloadText(String urlStr) {
    HttpURLConnection c = null;
    try {
      URL url = new URL(urlStr);
      c = (HttpURLConnection) url.openConnection();
      c.setConnectTimeout(20000);
      c.setReadTimeout(30000);
      c.setInstanceFollowRedirects(true);
      c.setRequestProperty("User-Agent", "Mozilla/5.0");
      int code = c.getResponseCode();
      if (code >= 400) {
        return null;
      }
      InputStream in = c.getInputStream();
      try {
        byte[] data = readAll(in);
        if (data.length > 8 * 1024 * 1024) {
          return null;
        }
        return new String(data, "UTF-8");
      } finally {
        try {
          in.close();
        } catch (Exception e) {
          // abaikan
        }
      }
    } catch (Exception e) {
      return null;
    } finally {
      if (c != null) {
        try {
          c.disconnect();
        } catch (Exception e) {
          // abaikan
        }
      }
    }
  }

  public static void requestTypeSet(Component origin, String type,
      String provider, String interval) {
    try {
      startTypeSet(origin, type, provider, interval);
    } catch (Exception e) {
      // abaikan
    }
  }

  public static void requestIntervalChange(Component origin, String type,
      String interval) {
    try {
      String tp = normType(type);
      if ("".equals(tp)) {
        Shared.err(origin, "AdBlock", 0, "tipe tidak dikenal");
        return;
      }
      if ("all".equals(tp)) {
        String[] all = {"host", "rule", "white", "cosmetic"};
        for (int i = 0; i < all.length; i = i + 1) {
          prefSet(prefOf(all[i], K_INTHOST, K_INTRULE,
              K_INTWHITE, K_INTCOS), normInterval(interval));
        }
      } else {
        prefSet(prefOf(tp, K_INTHOST, K_INTRULE,
            K_INTWHITE, K_INTCOS), normInterval(interval));
      }
      changeTypeInterval(origin, tp, interval);
    } catch (Exception e) {
      // abaikan
    }
  }

  public static void requestRefresh(Component origin) {
    final Component o = origin;
    try {
      synchronized (lock) {
        if (refreshing) {
          Shared.err(o, "AdBlock", 0, "sedang refresh, coba lagi nanti");
          return;
        }
      }
      AsynchUtil.runAsynchronously(new Runnable() {
        public void run() {
          doRefresh(o, true);
        }
      });
    } catch (Exception e) {
      // abaikan
    }
  }

  // ================= blok: mode + refresh =================














  public static long updateIntervalMs(String m) {
    if (MODE_TIAPBUKA.equals(m)) {
      return 0;
    }
    if (MODE_MINGGUAN.equals(m)) {
      return 7L * 24L * 3600L * 1000L;
    }
    return 24L * 3600L * 1000L;
  }

  public static String ageText(long ms) {
    long s = ms / 1000L;
    if (s < 60L) {
      return s + " dtk";
    }
    long m = s / 60L;
    if (m < 60L) {
      return m + " mnt";
    }
    long h = m / 60L;
    if (h < 48L) {
      return h + " jam";
    }
    return (h / 24L) + " hari";
  }





  // ================= blok: hosts =================







  // ================= blok: rules =================










  // ================= blok: whitelist =================





  // ================= blok: langganan per-tipe (tanpa id) =================











  // ================= blok: manual (koleksi user ala Via) =================








  // ================= blok: cosmetic =================




  /** Cosmetic JS untuk satu host (dipanggil Tools_Webview saat PageLoaded). */
  public static String cosmeticJsFor(String url) {
    try {
      String host = hostOfUrl(url == null ? "" : url);
      if (host.length() == 0) {
        return "";
      }
      ArrayList<String> sels = new ArrayList<String>();
      synchronized (lock) {
        for (int i = 0; i < cosmetics.size(); i = i + 1) {
          String r = cosmetics.get(i);
          int p = r.indexOf("##");
          if (p <= 0) {
            continue;
          }
          String dom = r.substring(0, p).trim().toLowerCase();
          String sel = r.substring(p + 2).trim();
          if (sel.length() == 0) {
            continue;
          }
          if (dom.length() == 0 || host.equals(dom)
              || host.endsWith("." + dom)) {
            sels.add(sel);
          }
        }
      }
      if (sels.isEmpty()) {
        return "";
      }
      synchronized (lock) {
        blockedCosmeticCount = blockedCosmeticCount + sels.size();
      }
      StringBuilder js = new StringBuilder();
      js.append("(function(){try{var s=[");
      for (int i = 0; i < sels.size(); i = i + 1) {
        if (i > 0) {
          js.append(",");
        }
        js.append("\"");
        String s = sels.get(i).replace("\\", "\\\\").replace("\"", "\\\"");
        js.append(s);
        js.append("\"");
        if (i >= 200) {
          break;
        }
      }
      js.append("];for(var i=0;i<s.length;i++){try{var els=document.querySelectorAll(s[i]);for(var j=0;j<els.length;j++){els[j].style.setProperty('display','none','important');}}catch(e){}}return s.length;}catch(e){return 0}}") ;
      return js.toString();
    } catch (Exception e) {
      return "";
    }
  }

  // ================= blok: scriptlet =================




  // ================= events =================










}
