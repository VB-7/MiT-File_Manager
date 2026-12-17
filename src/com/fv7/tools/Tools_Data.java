package com.fv7.tools;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;

import com.google.appinventor.components.annotations.DesignerComponent;
import com.google.appinventor.components.annotations.PropertyCategory;
import com.google.appinventor.components.annotations.SimpleEvent;
import com.google.appinventor.components.annotations.SimpleFunction;
import com.google.appinventor.components.annotations.SimpleObject;
import com.google.appinventor.components.annotations.SimpleProperty;
import com.google.appinventor.components.common.ComponentCategory;
import com.google.appinventor.components.runtime.AndroidNonvisibleComponent;
import com.google.appinventor.components.runtime.ComponentContainer;
import com.google.appinventor.components.runtime.util.YailList;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@DesignerComponent(
    version = 1,
    description = "Tools_Data V2: database SQLite bawaan Android (nol "
        + "dependensi). Setiap database adalah satu berkas di "
        + "penyimpanan privat internal aplikasi, dibuka lewat Name; "
        + "tidak ada soket path bebas. Semua operasi berjalan di luar "
        + "UI thread pada satu executor berurutan (transaksi aman "
        + "satu thread) dan hasilnya dilaporkan lewat event; hasil "
        + "query terakhir bisa dipolling. Nilai parameter selalu "
        + "diikat sebagai bind-param (? dari list Params) — SQL tidak "
        + "pernah disambung mentah dengan nilai pengguna. Baris hasil "
        + "query berupa list of rows berisi String (NULL menjadi "
        + "kosong). Id bebas dari CreateUniqueId Tools_Base.",
    category = ComponentCategory.EXTENSION,
    nonVisible = true,
    androidMinSdk = 21,
    iconName = "aiwebres/tools_data.jpg",
    helpUrl = "https://github.com/VB-7/MiT-File_Manager")
@SimpleObject(external = true)
public class Tools_Data extends AndroidNonvisibleComponent {

  private static final String OP = "Data";

  private final Context context;

  private static final Object lock = new Object();
  private static final HashMap<Integer, Holder> holders =
      new HashMap<Integer, Holder>();
  private static final ArrayList<Integer> order = new ArrayList<Integer>();
  private static final ArrayList<Integer> openOrder =
      new ArrayList<Integer>();
  private static ExecutorService dbExec = null;

  private static final class Holder {
    int id;
    String name = "";
    volatile SQLiteDatabase db = null;
    boolean inTx = false;
    volatile ArrayList<ArrayList<String>> lastRows =
        new ArrayList<ArrayList<String>>();
    volatile ArrayList<String> lastCols = new ArrayList<String>();
  }

  public Tools_Data(ComponentContainer container) {
    super(container.$form());
    this.context = container.$context();
  }

  private static ExecutorService exec() {
    synchronized (lock) {
      if (dbExec == null) {
        dbExec = Executors.newSingleThreadExecutor();
      }
      return dbExec;
    }
  }

  private static String errMsg(Exception e, String fallback) {
    String m = e == null ? null : e.getMessage();
    return m == null || m.length() == 0 ? fallback : m;
  }

  private static String safeName(String name) {
    String n = Shared.clean(name == null ? "" : name);
    int slash = Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\'));
    if (slash >= 0) {
      n = n.substring(slash + 1);
    }
    return n.trim();
  }

  private Holder holderOf(int uniqueId) {
    synchronized (lock) {
      return holders.get(Integer.valueOf(uniqueId));
    }
  }

  private void closeHolderAsync(final Holder h) {
    final SQLiteDatabase dbRef = h.db;
    final boolean wasTx = h.inTx;
    h.db = null;
    h.inTx = false;
    if (dbRef == null) {
      return;
    }
    try {
      exec().execute(new Runnable() {
        public void run() {
          if (wasTx) {
            try {
              dbRef.endTransaction();
            } catch (Exception e) {
              // abaikan
            }
          }
          try {
            dbRef.close();
          } catch (Exception e) {
            // abaikan
          }
        }
      });
    } catch (Exception e) {
      // abaikan
    }
  }

  // ================= buka/tutup/hapus =================

  @SimpleFunction(description = "CALL: Membuat database Name bila belum "
      + "ada dan membukanya di bawah UniqueId. Gagal buka = "
      + "ErrorOccurred dan UniqueId tidak terdaftar. UniqueId yang "
      + "sudah terbuka ditolak.")
  public void CreateDatabase(final int uniqueId, String name) {
    if (uniqueId < 1) {
      Shared.err(this, OP, uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    final String dbName = safeName(name);
    if (dbName.length() == 0) {
      Shared.err(this, OP, uniqueId, "CreateDatabase: Name kosong");
      return;
    }
    final Holder h;
    synchronized (lock) {
      Holder existing = holders.get(Integer.valueOf(uniqueId));
      if (existing != null && existing.db != null) {
        Shared.err(this, OP, uniqueId, "ID " + uniqueId
            + " sudah terbuka (CloseDatabase dulu)");
        return;
      }
      if (existing == null) {
        existing = new Holder();
        existing.id = uniqueId;
        holders.put(Integer.valueOf(uniqueId), existing);
        order.add(Integer.valueOf(uniqueId));
      }
      h = existing;
    }
    try {
      exec().execute(new Runnable() {
        public void run() {
          SQLiteDatabase db = null;
          String fail = null;
          try {
            File path = context.getDatabasePath(dbName);
            db = SQLiteDatabase.openDatabase(path.getPath(), null,
                SQLiteDatabase.OPEN_READWRITE
                    | SQLiteDatabase.CREATE_IF_NECESSARY, null);
            if (db != null && db.getVersion() == 0) {
              try {
                db.setVersion(1);
              } catch (Exception e) {
                // abaikan
              }
            }
          } catch (Exception e) {
            fail = errMsg(e, "gagal membuka database");
          }
          if (db == null) {
            synchronized (lock) {
              if (holders.get(Integer.valueOf(uniqueId)) == h
                  && h.db == null) {
                holders.remove(Integer.valueOf(uniqueId));
                order.remove(Integer.valueOf(uniqueId));
              }
            }
            Shared.err(Tools_Data.this, OP, uniqueId,
                fail == null ? "gagal membuka database" : fail);
            return;
          }
          boolean keep = true;
          synchronized (lock) {
            if (h.db != null) {
              keep = false;
            } else {
              h.db = db;
              h.name = dbName;
              h.lastRows = new ArrayList<ArrayList<String>>();
              h.lastCols = new ArrayList<String>();
              openOrder.remove(Integer.valueOf(uniqueId));
              openOrder.add(Integer.valueOf(uniqueId));
            }
          }
          if (!keep) {
            try {
              db.close();
            } catch (Exception e) {
              // abaikan
            }
            Shared.err(Tools_Data.this, OP, uniqueId,
                "ID " + uniqueId + " sudah terbuka");
          }
        }
      });
    } catch (Exception e) {
      Shared.err(this, OP, uniqueId,
          "CreateDatabase: " + errMsg(e, "gagal membuka database"));
    }
  }

  @SimpleFunction(description = "GET: Semua ID terdaftar (terbuka "
      + "maupun sudah ditutup, sampai RemoveDatabaseId).")
  public List<Integer> GetListDatabaseIds() {
    synchronized (lock) {
      return new ArrayList<Integer>(order);
    }
  }

  @SimpleFunction(description = "GET: ID pertama pada daftar; -1 bila "
      + "daftar kosong.")
  public int GetFirstDatabaseId() {
    synchronized (lock) {
      return order.isEmpty() ? -1 : order.get(0).intValue();
    }
  }

  @SimpleFunction(description = "GET: ID yang terakhir dibuka dan "
      + "masih terbuka; -1 bila tidak ada yang terbuka.")
  public int GetCurrentActiveDatabaseId() {
    synchronized (lock) {
      for (int i = openOrder.size() - 1; i >= 0; i = i - 1) {
        Integer id = openOrder.get(i);
        Holder h = holders.get(id);
        if (h != null && h.db != null) {
          return id.intValue();
        }
      }
      return -1;
    }
  }

  @SimpleFunction(description = "GET: ID sebelum UniqueId dalam "
      + "urutan daftar; -1 bila pertama atau tak terdaftar.")
  public int GetPreviousDatabaseId(int uniqueId) {
    synchronized (lock) {
      int idx = order.indexOf(Integer.valueOf(uniqueId));
      if (idx <= 0) {
        return -1;
      }
      return order.get(idx - 1).intValue();
    }
  }

  @SimpleFunction(description = "IS: True bila UniqueId terdaftar dan "
      + "database-nya sedang terbuka.")
  public boolean IsDatabaseOpen(int uniqueId) {
    Holder h = holderOf(uniqueId);
    return h != null && h.db != null;
  }

  @SimpleFunction(description = "SET: Menutup database bila terbuka, "
      + "lalu menghapus UniqueId dari daftar. Berkas database TIDAK "
      + "dihapus — untuk itu pakai DeleteDatabase.")
  public void RemoveDatabaseId(int uniqueId) {
    Holder h;
    synchronized (lock) {
      Integer key = Integer.valueOf(uniqueId);
      h = holders.remove(key);
      order.remove(key);
      openOrder.remove(key);
    }
    if (h != null) {
      closeHolderAsync(h);
    }
  }

  @SimpleFunction(description = "SET: Menutup database UniqueId; "
      + "registrasi tetap ada dan dapat dibuka ulang dengan "
      + "CreateDatabase memakai Name yang sama.")
  public void CloseDatabase(int uniqueId) {
    Holder h = holderOf(uniqueId);
    if (h != null) {
      closeHolderAsync(h);
    }
  }

  @SimpleFunction(description = "SET: Menutup lalu menghapus berkas "
      + "database UniqueId secara permanen beserta registrasinya. "
      + "Tidak dapat dibatalkan.")
  public void DeleteDatabase(final int uniqueId) {
    final Holder h;
    synchronized (lock) {
      Integer key = Integer.valueOf(uniqueId);
      h = holders.remove(key);
      order.remove(key);
      openOrder.remove(key);
    }
    if (h == null) {
      return;
    }
    final String dbName = h.name;
    final SQLiteDatabase dbRef = h.db;
    final boolean wasTx = h.inTx;
    h.db = null;
    h.inTx = false;
    try {
      exec().execute(new Runnable() {
        public void run() {
          if (dbRef != null) {
            if (wasTx) {
              try {
                dbRef.endTransaction();
              } catch (Exception e) {
                // abaikan
              }
            }
            try {
              dbRef.close();
            } catch (Exception e) {
              // abaikan
            }
          }
          try {
            if (dbName.length() > 0) {
              context.deleteDatabase(dbName);
            }
          } catch (Exception e) {
            // abaikan
          }
        }
      });
    } catch (Exception e) {
      // abaikan
    }
  }


  // ================= helper SQL =================

  private static String[] toParams(Object params) {
    ArrayList<String> out = new ArrayList<String>();
    if (params instanceof YailList) {
      for (Object x : ((YailList) params).toArray()) {
        out.add(x == null ? "" : String.valueOf(x));
      }
    } else if (params instanceof List) {
      for (Object x : (List<?>) params) {
        out.add(x == null ? "" : String.valueOf(x));
      }
    } else if (params != null) {
      out.add(String.valueOf(params));
    }
    return out.toArray(new String[out.size()]);
  }

  private static int countParams(String sql) {
    int count = 0;
    boolean inSingle = false;
    for (int i = 0; i < sql.length(); i = i + 1) {
      char c = sql.charAt(i);
      if (inSingle) {
        if (c == '\'') {
          if (i + 1 < sql.length() && sql.charAt(i + 1) == '\'') {
            i = i + 1;
          } else {
            inSingle = false;
          }
        }
      } else if (c == '\'') {
        inSingle = true;
      } else if (c == '?') {
        count = count + 1;
      }
    }
    return count;
  }

  private static String firstKeyword(String sql) {
    String s = sql == null ? "" : sql.trim();
    int sp = 0;
    while (sp < s.length() && !Character.isWhitespace(s.charAt(sp))) {
      sp = sp + 1;
    }
    return s.substring(0, sp).toUpperCase();
  }

  private static YailList toYailRows(ArrayList<ArrayList<String>> rows) {
    YailList outer = new YailList();
    if (rows != null) {
      for (ArrayList<String> r : rows) {
        YailList yr = new YailList();
        if (r != null) {
          for (String c : r) {
            yr.add(c == null ? "" : c);
          }
        }
        outer.add(yr);
      }
    }
    return outer;
  }

  // ================= eksekusi dan query =================

  @SimpleFunction(description = "CALL: Menjalankan satu pernyataan SQL "
      + "ubah-data/skema (CREATE/INSERT/UPDATE/DELETE/DROP/dsb.) "
      + "dengan bind-param dari list Params. Pernyataan SELECT di sini "
      + "dijalankan tetapi hasilnya dibuang — pakai QuerySql untuk "
      + "membaca. Hasil lewat event SqlExecuted.")
  public void ExecuteSql(final int uniqueId, final String sql,
      Object params) {
    final Holder h = holderOf(uniqueId);
    final String[] binds = toParams(params);
    final String text = sql == null ? "" : sql;
    if (h == null) {
      String fail = "database tidak terdaftar";
      Shared.err(this, OP, uniqueId, fail);
      SqlExecuted(uniqueId, false, 0, fail);
      return;
    }
    final SQLiteDatabase db = h.db;
    try {
      exec().execute(new Runnable() {
        public void run() {
          String fail = null;
          int affected = 0;
          if (db == null) {
            fail = "database belum terbuka";
          } else if (text.trim().length() == 0) {
            fail = "SQL kosong";
          } else if (countParams(text) != binds.length) {
            fail = "jumlah Params (" + binds.length
                + ") tidak cocok dengan placeholder SQL ("
                + countParams(text) + ")";
          } else {
            try {
              String kw = firstKeyword(text);
              if ("INSERT".equals(kw) || "UPDATE".equals(kw)
                  || "DELETE".equals(kw) || "REPLACE".equals(kw)) {
                SQLiteStatement st = db.compileStatement(text);
                try {
                  for (int i = 0; i < binds.length; i = i + 1) {
                    st.bindString(i + 1, binds[i]);
                  }
                  affected = st.executeUpdateDelete();
                } finally {
                  try {
                    st.close();
                  } catch (Exception e) {
                    // abaikan
                  }
                }
              } else {
                db.execSQL(text, binds);
                affected = 0;
              }
            } catch (Exception e) {
              fail = errMsg(e, "SQL gagal");
            }
          }
          if (fail == null) {
            SqlExecuted(uniqueId, true, affected, "OK");
          } else {
            Shared.err(Tools_Data.this, OP, uniqueId, fail);
            SqlExecuted(uniqueId, false, 0, fail);
          }
        }
      });
    } catch (Exception e) {
      String fail = errMsg(e, "SQL gagal dijadwalkan");
      Shared.err(this, OP, uniqueId, fail);
      SqlExecuted(uniqueId, false, 0, fail);
    }
  }

  @SimpleFunction(description = "CALL: Menjalankan satu pernyataan "
      + "baca (SELECT) dengan bind-param. Hasilnya menjadi hasil "
      + "query terakhir UniqueId (dapat dipolling dengan "
      + "GetQueryRows/GetQueryColumnNames) dan ikut dibawa event "
      + "QueryFinished.")
  public void QuerySql(final int uniqueId, final String sql,
      Object params) {
    final Holder h = holderOf(uniqueId);
    final String[] binds = toParams(params);
    final String text = sql == null ? "" : sql;
    if (h == null) {
      String fail = "database tidak terdaftar";
      Shared.err(this, OP, uniqueId, fail);
      QueryFinished(uniqueId, false, new YailList(), fail);
      return;
    }
    final SQLiteDatabase db = h.db;
    try {
      exec().execute(new Runnable() {
        public void run() {
          String fail = null;
          if (db == null) {
            fail = "database belum terbuka";
          } else if (text.trim().length() == 0) {
            fail = "SQL kosong";
          } else if (countParams(text) != binds.length) {
            fail = "jumlah Params (" + binds.length
                + ") tidak cocok dengan placeholder SQL ("
                + countParams(text) + ")";
          }
          if (fail != null) {
            h.lastRows = new ArrayList<ArrayList<String>>();
            h.lastCols = new ArrayList<String>();
            Shared.err(Tools_Data.this, OP, uniqueId, fail);
            QueryFinished(uniqueId, false, new YailList(), fail);
            return;
          }
          Cursor cur = null;
          try {
            cur = db.rawQuery(text, binds);
            ArrayList<String> cols = new ArrayList<String>();
            int cc = cur.getColumnCount();
            for (int i = 0; i < cc; i = i + 1) {
              cols.add(cur.getColumnName(i));
            }
            ArrayList<ArrayList<String>> rows =
                new ArrayList<ArrayList<String>>();
            while (cur.moveToNext()) {
              ArrayList<String> row = new ArrayList<String>();
              for (int i = 0; i < cc; i = i + 1) {
                String val = null;
                try {
                  val = cur.getString(i);
                } catch (Exception e) {
                  val = null;
                }
                row.add(val == null ? "" : val);
              }
              rows.add(row);
            }
            h.lastRows = rows;
            h.lastCols = cols;
            QueryFinished(uniqueId, true, toYailRows(rows), "OK");
          } catch (Exception e) {
            String f2 = errMsg(e, "query gagal");
            h.lastRows = new ArrayList<ArrayList<String>>();
            h.lastCols = new ArrayList<String>();
            Shared.err(Tools_Data.this, OP, uniqueId, f2);
            QueryFinished(uniqueId, false, new YailList(), f2);
          } finally {
            if (cur != null) {
              try {
                cur.close();
              } catch (Exception e) {
                // abaikan
              }
            }
          }
        }
      });
    } catch (Exception e) {
      String fail = errMsg(e, "query gagal dijadwalkan");
      Shared.err(this, OP, uniqueId, fail);
      QueryFinished(uniqueId, false, new YailList(), fail);
    }
  }

  @SimpleFunction(description = "GET: Baris hasil QuerySql terakhir "
      + "UniqueId (list of rows, tiap baris list nilai kolom String); "
      + "list kosong bila belum pernah query atau query terakhir "
      + "gagal.")
  public Object GetQueryRows(int uniqueId) {
    Holder h = holderOf(uniqueId);
    return toYailRows(h == null ? null : h.lastRows);
  }

  @SimpleFunction(description = "GET: Nama kolom hasil query terakhir "
      + "UniqueId sesuai urutan; list kosong bila belum pernah query.")
  public List<String> GetQueryColumnNames(int uniqueId) {
    Holder h = holderOf(uniqueId);
    if (h == null || h.lastCols == null) {
      return new ArrayList<String>();
    }
    return new ArrayList<String>(h.lastCols);
  }

  // ================= transaksi =================

  @SimpleFunction(description = "SET: Memulai transaksi pada database "
      + "UniqueId. Begin kedua tanpa commit/rollback di antaranya = "
      + "ErrorOccurred.")
  public void BeginTransaction(final int uniqueId) {
    final Holder h = holderOf(uniqueId);
    if (h == null) {
      Shared.err(this, OP, uniqueId, "database tidak terdaftar");
      return;
    }
    final SQLiteDatabase db = h.db;
    if (db == null) {
      Shared.err(this, OP, uniqueId, "database belum terbuka");
      return;
    }
    try {
      exec().execute(new Runnable() {
        public void run() {
          try {
            if (h.inTx) {
              Shared.err(Tools_Data.this, OP, uniqueId,
                  "transaksi sudah aktif (Commit/Rollback dulu)");
              return;
            }
            db.beginTransaction();
            h.inTx = true;
          } catch (Exception e) {
            Shared.err(Tools_Data.this, OP, uniqueId,
                "BeginTransaction: " + errMsg(e, "gagal"));
          }
        }
      });
    } catch (Exception e) {
      Shared.err(this, OP, uniqueId,
          "BeginTransaction: " + errMsg(e, "gagal"));
    }
  }

  @SimpleFunction(description = "SET: Mengesahkan transaksi UniqueId. "
      + "Tanpa transaksi aktif = ErrorOccurred.")
  public void CommitTransaction(final int uniqueId) {
    final Holder h = holderOf(uniqueId);
    if (h == null) {
      Shared.err(this, OP, uniqueId, "database tidak terdaftar");
      return;
    }
    final SQLiteDatabase db = h.db;
    if (db == null) {
      Shared.err(this, OP, uniqueId, "database belum terbuka");
      return;
    }
    try {
      exec().execute(new Runnable() {
        public void run() {
          try {
            if (!h.inTx) {
              Shared.err(Tools_Data.this, OP, uniqueId,
                  "tidak ada transaksi aktif");
              return;
            }
            db.setTransactionSuccessful();
            db.endTransaction();
            h.inTx = false;
          } catch (Exception e) {
            Shared.err(Tools_Data.this, OP, uniqueId,
                "CommitTransaction: " + errMsg(e, "gagal"));
          }
        }
      });
    } catch (Exception e) {
      Shared.err(this, OP, uniqueId,
          "CommitTransaction: " + errMsg(e, "gagal"));
    }
  }

  @SimpleFunction(description = "SET: Membatalkan transaksi UniqueId "
      + "(semua perubahan sejak Begin dibuang). Tanpa transaksi "
      + "aktif = ErrorOccurred.")
  public void RollbackTransaction(final int uniqueId) {
    final Holder h = holderOf(uniqueId);
    if (h == null) {
      Shared.err(this, OP, uniqueId, "database tidak terdaftar");
      return;
    }
    final SQLiteDatabase db = h.db;
    if (db == null) {
      Shared.err(this, OP, uniqueId, "database belum terbuka");
      return;
    }
    try {
      exec().execute(new Runnable() {
        public void run() {
          try {
            if (!h.inTx) {
              Shared.err(Tools_Data.this, OP, uniqueId,
                  "tidak ada transaksi aktif");
              return;
            }
            db.endTransaction();
            h.inTx = false;
          } catch (Exception e) {
            Shared.err(Tools_Data.this, OP, uniqueId,
                "RollbackTransaction: " + errMsg(e, "gagal"));
          }
        }
      });
    } catch (Exception e) {
      Shared.err(this, OP, uniqueId,
          "RollbackTransaction: " + errMsg(e, "gagal"));
    }
  }

  // ================= error + operasi =================

  @SimpleFunction(description = "GET: Pesan error terakhir operasi "
      + "ini (polling). Pasangan event: ErrorOccurred.")
  public String LastError(String operation) {
    return Shared.lastError(operation == null ? "" : operation);
  }

  @SimpleProperty(description = "Nama operasi Tools_Data untuk if di "
      + "ErrorOccurred.",
      category = PropertyCategory.BEHAVIOR)
  public String OpData() {
    return "Data";
  }

  // ================= EVENTS =================

  @SimpleEvent(description = "Pernyataan selesai: UniqueId + "
      + "Success + jumlah baris terpengaruh (0 untuk DDL) + Message. "
      + "Kegagalan juga lewat ErrorOccurred dengan Success=false "
      + "di sini.")
  public void SqlExecuted(int uniqueId, boolean success, int affectedRows,
      String message) {
    Shared.fire(this, "SqlExecuted", Integer.valueOf(uniqueId),
        Boolean.valueOf(success), Integer.valueOf(affectedRows),
        message == null ? "" : message);
  }

  @SimpleEvent(description = "Query selesai: UniqueId + Success + "
      + "baris hasil (list of rows) + Message. Rows kosong bila "
      + "gagal atau hasil memang nol baris (bedakan lewat Success).")
  public void QueryFinished(int uniqueId, boolean success, Object rows,
      String message) {
    Shared.fire(this, "QueryFinished", Integer.valueOf(uniqueId),
        Boolean.valueOf(success), rows,
        message == null ? "" : message);
  }

  @SimpleEvent(description = "SATU-SATUNYA error Tools_Data. "
      + "Component = OpData untuk if. UniqueId = ID database "
      + "terkait bila ada, 0 bila global. Pasangan get: LastError.")
  public void ErrorOccurred(String component, int uniqueId,
      String message) {
    Shared.fire(this, "ErrorOccurred",
        component == null ? "" : component, Integer.valueOf(uniqueId),
        message == null ? "" : message);
  }
}
