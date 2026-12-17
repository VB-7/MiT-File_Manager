package com.fv7.tools;

import android.content.Context;
import android.util.Base64;

import com.google.appinventor.components.annotations.DesignerComponent;
import com.google.appinventor.components.annotations.PropertyCategory;
import com.google.appinventor.components.annotations.SimpleEvent;
import com.google.appinventor.components.annotations.SimpleFunction;
import com.google.appinventor.components.annotations.SimpleObject;
import com.google.appinventor.components.annotations.SimpleProperty;
import com.google.appinventor.components.annotations.UsesPermissions;
import com.google.appinventor.components.common.ComponentCategory;
import com.google.appinventor.components.runtime.AndroidNonvisibleComponent;
import com.google.appinventor.components.runtime.ComponentContainer;
import com.google.appinventor.components.runtime.util.AsynchUtil;

import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

@DesignerComponent(
    version = 1,
    description = "Tools_Net V2: lima keluarga protokol teks dalam satu "
        + "komponen — WebSocket (handshake dan parser frame sendiri, "
        + "sambung-ulang otomatis ber-backoff), MQTT (Paho vendored, "
        + "sambung-ulang otomatis), TCP, UDP, dan SSE (parser sendiri). "
        + "Pola seragam: Create mendaftarkan konfigurasi tanpa membuka "
        + "jaringan, Connect membuka, Send/Publish mengirim, Close "
        + "menutup dengan sengaja. UDP langsung terikat saat dibuat. "
        + "Payload teks saja. Mengirim pada ID yang belum terhubung "
        + "ditolak lewat ErrorOccurred dan tidak pernah diantrekan. "
        + "Id bebas dari CreateUniqueId Tools_Base dan terpisah per "
        + "keluarga. Catatan: tools ini memang bertukar data dengan "
        + "server tujuan pilihan pengguna sendiri — aplikasi pemakai "
        + "wajib memberi tahu penggunanya di antarmukanya sendiri.",
    category = ComponentCategory.EXTENSION,
    nonVisible = true,
    androidMinSdk = 21,
    iconName = "aiwebres/tools_net.jpg",
    helpUrl = "https://github.com/VB-7/MiT-File_Manager")
@SimpleObject(external = true)
@UsesPermissions({"android.permission.INTERNET"})
public class Tools_Net extends AndroidNonvisibleComponent {

  private static final String OP = "Net";

  private static final int FAM_WS = 0;
  private static final int FAM_MQTT = 1;
  private static final int FAM_TCP = 2;
  private static final int FAM_UDP = 3;
  private static final int FAM_SSE = 4;

  private final Context context;

  private static final Object lock = new Object();

  private static final HashMap<Integer, WsHolder> wsHolders =
      new HashMap<Integer, WsHolder>();
  private static final ArrayList<Integer> wsOrder = new ArrayList<Integer>();
  private static final HashMap<Integer, MqttHolder> mqttHolders =
      new HashMap<Integer, MqttHolder>();
  private static final ArrayList<Integer> mqttOrder =
      new ArrayList<Integer>();
  private static final HashMap<Integer, TcpHolder> tcpHolders =
      new HashMap<Integer, TcpHolder>();
  private static final ArrayList<Integer> tcpOrder =
      new ArrayList<Integer>();
  private static final HashMap<Integer, UdpHolder> udpHolders =
      new HashMap<Integer, UdpHolder>();
  private static final ArrayList<Integer> udpOrder =
      new ArrayList<Integer>();
  private static final HashMap<Integer, SseHolder> sseHolders =
      new HashMap<Integer, SseHolder>();
  private static final ArrayList<Integer> sseOrder =
      new ArrayList<Integer>();

  private static final class WsHolder {
    int id;
    String url = "";
    volatile boolean connected = false;
    volatile boolean deliberateClose = true;
    volatile boolean errReported = false;
    volatile boolean openedInCycle = false;
    volatile boolean closeFired = false;
    volatile Thread thread = null;
    volatile Socket socket = null;
    volatile InputStream in = null;
    volatile OutputStream out = null;
    final Object writeLock = new Object();
    long backoffMs = 1000;
    int finalCloseCode = 1000;
    String finalCloseReason = "";
  }

  private static final class WsFrame {
    boolean fin;
    int opcode;
    byte[] payload = new byte[0];
  }

  public Tools_Net(ComponentContainer container) {
    super(container.$form());
    this.context = container.$context();
  }

  private static String errMsg(Exception e, String fallback) {
    String m = e == null ? null : e.getMessage();
    return m == null || m.length() == 0 ? fallback : m;
  }

  // ================= helper registry =================

  private ArrayList<Integer> orderOf(int fam) {
    switch (fam) {
      case FAM_WS: return wsOrder;
      case FAM_MQTT: return mqttOrder;
      case FAM_TCP: return tcpOrder;
      case FAM_UDP: return udpOrder;
      default: return sseOrder;
    }
  }

  private boolean isRegistered(int fam, int id) {
    synchronized (lock) {
      Integer key = Integer.valueOf(id);
      switch (fam) {
        case FAM_WS: return wsHolders.containsKey(key);
        case FAM_MQTT: return mqttHolders.containsKey(key);
        case FAM_TCP: return tcpHolders.containsKey(key);
        case FAM_UDP: return udpHolders.containsKey(key);
        default: return sseHolders.containsKey(key);
      }
    }
  }

  private boolean flatRemove(int fam, int id) {
    synchronized (lock) {
      Integer key = Integer.valueOf(id);
      boolean existed;
      switch (fam) {
        case FAM_WS: existed = wsHolders.remove(key) != null; break;
        case FAM_MQTT: existed = mqttHolders.remove(key) != null; break;
        case FAM_TCP: existed = tcpHolders.remove(key) != null; break;
        case FAM_UDP: existed = udpHolders.remove(key) != null; break;
        default: existed = sseHolders.remove(key) != null; break;
      }
      orderOf(fam).remove(key);
      return existed;
    }
  }

  private List<Integer> listIds(int fam) {
    synchronized (lock) {
      return new ArrayList<Integer>(orderOf(fam));
    }
  }

  private int firstId(int fam) {
    synchronized (lock) {
      ArrayList<Integer> o = orderOf(fam);
      return o.isEmpty() ? -1 : o.get(0).intValue();
    }
  }

  private int currentActiveId(int fam) {
    synchronized (lock) {
      ArrayList<Integer> o = orderOf(fam);
      return o.isEmpty() ? -1 : o.get(o.size() - 1).intValue();
    }
  }

  private int previousId(int fam, int id) {
    synchronized (lock) {
      ArrayList<Integer> o = orderOf(fam);
      int idx = o.indexOf(Integer.valueOf(id));
      return idx <= 0 ? -1 : o.get(idx - 1).intValue();
    }
  }

  private static void closeQuietSocket(Socket s) {
    try {
      if (s != null) {
        s.close();
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  private static void closeQuietStream(java.io.Closeable c) {
    try {
      if (c != null) {
        c.close();
      }
    } catch (Exception e) {
      // abaikan
    }
  }

  // ================= WebSocket: mesin =================

  private WsHolder wsOf(int id) {
    synchronized (lock) {
      return wsHolders.get(Integer.valueOf(id));
    }
  }

  private void wsFail(WsHolder h, String msg) {
    if (!h.errReported) {
      h.errReported = true;
      Shared.err(this, OP, h.id, msg);
    }
  }

  private void wsFireClosedFinal(WsHolder h) {
    if (h.openedInCycle && !h.closeFired) {
      h.closeFired = true;
      WebSocketClosed(h.id, h.finalCloseCode,
          h.finalCloseReason == null ? "" : h.finalCloseReason);
    }
  }

  private boolean wsSleepBackoff(WsHolder h) {
    try {
      Thread.sleep(h.backoffMs);
    } catch (InterruptedException e) {
      return false;
    }
    if (h.backoffMs < 30000) {
      h.backoffMs = h.backoffMs * 2;
      if (h.backoffMs > 30000) {
        h.backoffMs = 30000;
      }
    }
    return !h.deliberateClose;
  }

  private void wsCleanup(WsHolder h) {
    Socket s = h.socket;
    h.socket = null;
    h.in = null;
    h.out = null;
    closeQuietSocket(s);
  }

  private void wsLoop(final WsHolder h) {
    while (!h.deliberateClose) {
      boolean opened = wsTryConnect(h);
      if (!opened) {
        if (h.deliberateClose) {
          break;
        }
        if (!wsSleepBackoff(h)) {
          wsFireClosedFinal(h);
          break;
        }
        continue;
      }
      h.backoffMs = 1000;
      wsReadLoop(h);
      h.connected = false;
      wsCleanup(h);
      if (h.deliberateClose) {
        wsFireClosedFinal(h);
        break;
      }
      if (!wsSleepBackoff(h)) {
        wsFireClosedFinal(h);
        break;
      }
    }
  }

  private static String headerValue(String head, String name) {
    String[] lines = head.split("\r\n");
    for (String line : lines) {
      int colon = line.indexOf(':');
      if (colon > 0
          && line.substring(0, colon).trim().equalsIgnoreCase(name)) {
        return line.substring(colon + 1).trim();
      }
    }
    return null;
  }

  private static String sha1Base64(String s) throws Exception {
    MessageDigest md = MessageDigest.getInstance("SHA-1");
    byte[] d = md.digest(s.getBytes("UTF-8"));
    return Base64.encodeToString(d, Base64.NO_WRAP);
  }

  private boolean wsTryConnect(WsHolder h) {
    Socket sock = null;
    try {
      URI uri = new URI(h.url);
      String scheme = uri.getScheme();
      boolean secure = "wss".equalsIgnoreCase(scheme);
      if (!secure && !"ws".equalsIgnoreCase(scheme)) {
        wsFail(h, "WebSocket: skema harus ws:// atau wss://");
        return false;
      }
      String host = uri.getHost();
      if (host == null || host.length() == 0) {
        wsFail(h, "WebSocket: host kosong");
        return false;
      }
      int port = uri.getPort();
      if (port < 0) {
        port = secure ? 443 : 80;
      }
      String path = uri.getRawPath();
      if (path == null || path.length() == 0) {
        path = "/";
      }
      if (uri.getRawQuery() != null) {
        path = path + "?" + uri.getRawQuery();
      }
      if (secure) {
        SSLSocketFactory f =
            (SSLSocketFactory) SSLSocketFactory.getDefault();
        SSLSocket ss = (SSLSocket) f.createSocket();
        try {
          SSLParameters p = ss.getSSLParameters();
          p.setEndpointIdentificationAlgorithm("HTTPS");
          ss.setSSLParameters(p);
        } catch (Exception e) {
          // abaikan: verifikasi default tetap berlaku
        }
        ss.connect(new InetSocketAddress(host, port), 15000);
        try {
          ss.startHandshake();
        } catch (Exception e) {
          // abaikan
        }
        sock = ss;
      } else {
        sock = new Socket();
        sock.connect(new InetSocketAddress(host, port), 15000);
      }
      sock.setSoTimeout(0);
      try {
        sock.setTcpNoDelay(true);
      } catch (Exception e) {
        // abaikan
      }
      InputStream in = sock.getInputStream();
      OutputStream out = sock.getOutputStream();
      byte[] nonce = new byte[16];
      new SecureRandom().nextBytes(nonce);
      String key = Base64.encodeToString(nonce, Base64.NO_WRAP);
      StringBuilder req = new StringBuilder();
      req.append("GET ").append(path).append(" HTTP/1.1\r\n");
      req.append("Host: ").append(host).append(':').append(port)
          .append("\r\n");
      req.append("Upgrade: websocket\r\n");
      req.append("Connection: Upgrade\r\n");
      req.append("Sec-WebSocket-Key: ").append(key).append("\r\n");
      req.append("Sec-WebSocket-Version: 13\r\n");
      req.append("\r\n");
      out.write(req.toString().getBytes("UTF-8"));
      out.flush();
      StringBuilder head = new StringBuilder();
      int state = 0;
      while (state < 4) {
        int b = in.read();
        if (b < 0) {
          wsFail(h, "WebSocket: koneksi tertutup saat handshake");
          closeQuietSocket(sock);
          return false;
        }
        head.append((char) b);
        if (b == '\r') {
          state = (state == 0 || state == 2) ? state + 1 : 0;
        } else if (b == '\n') {
          state = (state == 1 || state == 3) ? state + 1 : 0;
        } else {
          state = 0;
        }
        if (head.length() > 16384) {
          wsFail(h, "WebSocket: header handshake terlalu besar");
          closeQuietSocket(sock);
          return false;
        }
      }
      String headStr = head.toString();
      String firstLine = headStr.split("\r\n")[0];
      if (!firstLine.contains(" 101")) {
        wsFail(h, "WebSocket: handshake ditolak (" + firstLine + ")");
        closeQuietSocket(sock);
        return false;
      }
      String accept = headerValue(headStr, "Sec-WebSocket-Accept");
      String expect = sha1Base64(key
          + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11");
      if (accept == null || !accept.equals(expect)) {
        wsFail(h, "WebSocket: Sec-WebSocket-Accept tidak cocok");
        closeQuietSocket(sock);
        return false;
      }
      h.socket = sock;
      h.in = in;
      h.out = out;
      h.connected = true;
      h.openedInCycle = true;
      WebSocketOpened(h.id);
      return true;
    } catch (Exception e) {
      closeQuietSocket(sock);
      wsFail(h, "WebSocket: " + errMsg(e, "gagal tersambung"));
      return false;
    }
  }

  private static boolean readFully(InputStream in, byte[] buf) {
    int off = 0;
    while (off < buf.length) {
      int n;
      try {
        n = in.read(buf, off, buf.length - off);
      } catch (Exception e) {
        return false;
      }
      if (n < 0) {
        return false;
      }
      off = off + n;
    }
    return true;
  }

  private WsFrame wsReadFrame(WsHolder h) throws Exception {
    InputStream in = h.in;
    if (in == null) {
      return null;
    }
    byte[] head = new byte[2];
    if (!readFully(in, head)) {
      return null;
    }
    WsFrame fr = new WsFrame();
    fr.fin = (head[0] & 0x80) != 0;
    fr.opcode = head[0] & 0x0f;
    boolean masked = (head[1] & 0x80) != 0;
    long len = head[1] & 0x7f;
    if (len == 126) {
      byte[] b2 = new byte[2];
      if (!readFully(in, b2)) {
        return null;
      }
      len = ((b2[0] & 0xff) << 8) | (b2[1] & 0xff);
    } else if (len == 127) {
      byte[] b8 = new byte[8];
      if (!readFully(in, b8)) {
        return null;
      }
      len = 0;
      for (int i = 0; i < 8; i = i + 1) {
        len = (len << 8) | (b8[i] & 0xff);
      }
    }
    if (len < 0 || len > 16777216) {
      throw new Exception("frame terlalu besar");
    }
    byte[] mask = null;
    if (masked) {
      mask = new byte[4];
      if (!readFully(in, mask)) {
        return null;
      }
    }
    byte[] payload = new byte[(int) len];
    if (len > 0 && !readFully(in, payload)) {
      return null;
    }
    if (mask != null) {
      for (int i = 0; i < payload.length; i = i + 1) {
        payload[i] = (byte) (payload[i] ^ mask[i % 4]);
      }
    }
    fr.payload = payload;
    return fr;
  }

  private void wsWriteFrame(WsHolder h, int opcode, byte[] payload)
      throws Exception {
    OutputStream out = h.out;
    if (out == null) {
      throw new Exception("belum terhubung");
    }
    byte[] mask = new byte[4];
    new SecureRandom().nextBytes(mask);
    ByteArrayOutputStream bos = new ByteArrayOutputStream();
    bos.write(0x80 | opcode);
    long len = payload == null ? 0 : payload.length;
    if (len < 126) {
      bos.write((int) (0x80 | len));
    } else if (len < 65536) {
      bos.write(0x80 | 126);
      bos.write((int) ((len >> 8) & 0xff));
      bos.write((int) (len & 0xff));
    } else {
      bos.write(0x80 | 127);
      for (int i = 7; i >= 0; i = i - 1) {
        bos.write((int) ((len >> (i * 8)) & 0xff));
      }
    }
    bos.write(mask);
    if (payload != null) {
      for (int i = 0; i < payload.length; i = i + 1) {
        bos.write((payload[i] ^ mask[i % 4]) & 0xff);
      }
    }
    byte[] frame = bos.toByteArray();
    synchronized (h.writeLock) {
      out.write(frame);
      out.flush();
    }
  }

  private void wsReadLoop(WsHolder h) {
    ByteArrayOutputStream frag = null;
    boolean fragText = false;
    try {
      while (true) {
        WsFrame fr = wsReadFrame(h);
        if (fr == null) {
          break;
        }
        if (fr.opcode == 8) {
          int code = 1005;
          String reason = "";
          if (fr.payload.length >= 2) {
            code = ((fr.payload[0] & 0xff) << 8)
                | (fr.payload[1] & 0xff);
            if (fr.payload.length > 2) {
              reason = new String(fr.payload, 2,
                  fr.payload.length - 2, "UTF-8");
            }
          }
          h.finalCloseCode = code;
          h.finalCloseReason = reason == null ? "" : reason;
          if (!h.deliberateClose) {
            try {
              wsWriteFrame(h, 8, fr.payload);
            } catch (Exception e) {
              // abaikan
            }
          }
          break;
        } else if (fr.opcode == 9) {
          try {
            wsWriteFrame(h, 10, fr.payload);
          } catch (Exception e) {
            break;
          }
        } else if (fr.opcode == 10) {
          // pong: abaikan
        } else if (fr.opcode == 1 || fr.opcode == 2 || fr.opcode == 0) {
          if (fr.opcode != 0) {
            frag = new ByteArrayOutputStream();
            fragText = fr.opcode == 1;
          }
          if (frag == null) {
            frag = new ByteArrayOutputStream();
            fragText = fr.opcode == 1;
          }
          frag.write(fr.payload);
          if (fr.fin) {
            if (fragText) {
              String text = new String(frag.toByteArray(), "UTF-8");
              WebSocketMessage(h.id, text);
            }
            frag = null;
            fragText = false;
          }
        }
      }
    } catch (Exception e) {
      // putus: diperlakukan sebagai drop
    }
  }

  // ================= WebSocket: blok =================

  @SimpleFunction(description = "CALL: Mendaftarkan konfigurasi "
      + "WebSocket ke Url (ws:// atau wss://). Belum membuka jaringan "
      + "— pakai ConnectWebSocket. Id yang sudah terdaftar di "
      + "keluarga ini ditolak.")
  public void CreateWebSocket(int uniqueId, String url) {
    if (uniqueId < 1) {
      Shared.err(this, OP, uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    String u = url == null ? "" : url.trim();
    if (u.length() == 0) {
      Shared.err(this, OP, uniqueId, "CreateWebSocket: Url kosong");
      return;
    }
    synchronized (lock) {
      Integer key = Integer.valueOf(uniqueId);
      if (wsHolders.containsKey(key)) {
        Shared.err(this, OP, uniqueId, "ID " + uniqueId
            + " sudah terdaftar di keluarga WebSocket");
        return;
      }
      WsHolder h = new WsHolder();
      h.id = uniqueId;
      h.url = u;
      wsHolders.put(key, h);
      wsOrder.add(key);
    }
  }

  @SimpleFunction(description = "CALL: Membuka hubungan WebSocket "
      + "UniqueId (handshake manual). Berhasil = WebSocketOpened; "
      + "putus di tengah jalan disambung ulang otomatis dengan "
      + "backoff sampai CloseWebSocket.")
  public void ConnectWebSocket(int uniqueId) {
    final WsHolder h = wsOf(uniqueId);
    if (h == null) {
      Shared.err(this, OP, uniqueId, "WebSocket tidak terdaftar");
      return;
    }
    synchronized (h) {
      if (h.thread != null && h.thread.isAlive()) {
        return;
      }
      h.deliberateClose = false;
      h.errReported = false;
      h.openedInCycle = false;
      h.closeFired = false;
      h.backoffMs = 1000;
      h.finalCloseCode = 1000;
      h.finalCloseReason = "";
      Thread t = new Thread(new Runnable() {
        public void run() {
          wsLoop(h);
        }
      });
      t.setDaemon(true);
      h.thread = t;
      t.start();
    }
  }

  @SimpleFunction(description = "CALL: Mengirim satu pesan teks lewat "
      + "WebSocket UniqueId. Belum terhubung = ErrorOccurred, pesan "
      + "tidak terkirim.")
  public void SendWebSocket(int uniqueId, String text) {
    WsHolder h = wsOf(uniqueId);
    if (h == null || !h.connected) {
      Shared.err(this, OP, uniqueId, "WebSocket belum terhubung");
      return;
    }
    try {
      byte[] data = (text == null ? "" : text).getBytes("UTF-8");
      wsWriteFrame(h, 1, data);
    } catch (Exception e) {
      Shared.err(this, OP, uniqueId,
          "SendWebSocket: " + errMsg(e, "gagal mengirim"));
      h.connected = false;
      closeQuietSocket(h.socket);
    }
  }

  @SimpleFunction(description = "SET: Menutup WebSocket UniqueId "
      + "secara disengaja dan mematikan sambung-ulang otomatisnya. "
      + "Registrasi tetap; ConnectWebSocket dapat membuka lagi.")
  public void CloseWebSocket(int uniqueId) {
    WsHolder h = wsOf(uniqueId);
    if (h == null) {
      return;
    }
    h.deliberateClose = true;
    if (h.connected) {
      try {
        byte[] payload = new byte[] { (byte) 0x03, (byte) 0xe8 };
        wsWriteFrame(h, 8, payload);
      } catch (Exception e) {
        // abaikan
      }
    }
    Thread t = h.thread;
    if (t != null) {
      t.interrupt();
    }
    closeQuietSocket(h.socket);
    h.connected = false;
  }

  @SimpleFunction(description = "IS: True bila WebSocket UniqueId "
      + "sedang terhubung.")
  public boolean IsWebSocketConnected(int uniqueId) {
    WsHolder h = wsOf(uniqueId);
    return h != null && h.connected;
  }


  // ================= MQTT: mesin =================

  private static final class MqttHolder {
    int id;
    String brokerUrl = "";
    String clientId = "";
    volatile MqttClient client = null;
    volatile boolean connected = false;
    volatile boolean deliberate = true;
    volatile boolean errReported = false;
    String username = "";
    String password = "";
    final LinkedHashMap<String, Integer> subs =
        new LinkedHashMap<String, Integer>();
    final Object stateLock = new Object();
    volatile Thread thread = null;
    long backoffMs = 1000;
  }

  private MqttHolder mqttOf(int id) {
    synchronized (lock) {
      return mqttHolders.get(Integer.valueOf(id));
    }
  }

  private boolean mqttSleepBackoff(MqttHolder h) {
    synchronized (h.stateLock) {
      try {
        h.stateLock.wait(h.backoffMs);
      } catch (InterruptedException e) {
        return false;
      }
    }
    if (h.backoffMs < 30000) {
      h.backoffMs = Math.min(30000, h.backoffMs * 2);
    }
    return !h.deliberate;
  }

  private void mqttLoop(final MqttHolder h) {
    while (!h.deliberate) {
      boolean ok = mqttTryConnect(h);
      if (!ok) {
        if (h.deliberate) {
          break;
        }
        if (!mqttSleepBackoff(h)) {
          break;
        }
        continue;
      }
      h.backoffMs = 1000;
      MqttConnected(h.id);
      mqttResubscribe(h);
      synchronized (h.stateLock) {
        while (!h.deliberate && h.connected) {
          try {
            h.stateLock.wait(500);
          } catch (InterruptedException e) {
            break;
          }
        }
      }
      if (h.deliberate) {
        break;
      }
      if (!mqttSleepBackoff(h)) {
        break;
      }
    }
  }

  private void mqttResubscribe(MqttHolder h) {
    MqttClient c = h.client;
    if (c == null) {
      return;
    }
    ArrayList<Map.Entry<String, Integer>> copy;
    synchronized (h.subs) {
      copy = new ArrayList<Map.Entry<String, Integer>>(h.subs.entrySet());
    }
    for (Map.Entry<String, Integer> en : copy) {
      try {
        c.subscribe(en.getKey(), en.getValue().intValue());
      } catch (Exception e) {
        // abaikan satu topik gagal
      }
    }
  }

  private boolean mqttTryConnect(final MqttHolder h) {
    MqttClient c = null;
    try {
      c = new MqttClient(h.brokerUrl, h.clientId, new MemoryPersistence());
      c.setCallback(new MqttCallbackExtended() {
        public void connectComplete(boolean reconnect, String serverURI) {
          // abaikan
        }
        public void connectionLost(Throwable cause) {
          h.connected = false;
          synchronized (h.stateLock) {
            h.stateLock.notifyAll();
          }
        }
        public void messageArrived(String topic, MqttMessage message) {
          String payload = "";
          try {
            payload = new String(message.getPayload(), "UTF-8");
          } catch (Exception e) {
            payload = "";
          }
          MqttMessage(h.id, topic == null ? "" : topic, payload);
        }
        public void deliveryComplete(IMqttDeliveryToken token) {
          // abaikan
        }
      });
      MqttConnectOptions opts = new MqttConnectOptions();
      opts.setCleanSession(true);
      opts.setAutomaticReconnect(false);
      opts.setConnectionTimeout(15);
      opts.setKeepAliveInterval(30);
      if (h.username != null && h.username.length() > 0) {
        opts.setUserName(h.username);
        opts.setPassword(h.password == null ? new char[0]
            : h.password.toCharArray());
      }
      c.connect(opts);
      h.client = c;
      h.connected = true;
      return true;
    } catch (Exception e) {
      if (c != null) {
        try {
          c.close();
        } catch (Exception ex) {
          // abaikan
        }
      }
      if (!h.errReported) {
        h.errReported = true;
        Shared.err(this, OP, h.id,
            "Mqtt: " + errMsg(e, "gagal tersambung"));
      }
      return false;
    }
  }

  // ================= MQTT: blok =================

  @SimpleFunction(description = "CALL: Mendaftarkan konfigurasi klien "
      + "MQTT ke BrokerUrl (tcp:// atau ssl://) dengan ClientId. Belum "
      + "membuka jaringan — pakai ConnectMqtt. Id yang sudah "
      + "terdaftar di keluarga ini ditolak.")
  public void CreateMqtt(int uniqueId, String brokerUrl, String clientId) {
    if (uniqueId < 1) {
      Shared.err(this, OP, uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    String url = brokerUrl == null ? "" : brokerUrl.trim();
    String cid = clientId == null ? "" : clientId.trim();
    if (url.length() == 0) {
      Shared.err(this, OP, uniqueId, "CreateMqtt: BrokerUrl kosong");
      return;
    }
    if (cid.length() == 0) {
      Shared.err(this, OP, uniqueId, "CreateMqtt: ClientId kosong");
      return;
    }
    synchronized (lock) {
      Integer key = Integer.valueOf(uniqueId);
      if (mqttHolders.containsKey(key)) {
        Shared.err(this, OP, uniqueId, "ID " + uniqueId
            + " sudah terdaftar di keluarga MQTT");
        return;
      }
      MqttHolder h = new MqttHolder();
      h.id = uniqueId;
      h.brokerUrl = url;
      h.clientId = cid;
      mqttHolders.put(key, h);
      mqttOrder.add(key);
    }
  }

  @SimpleFunction(description = "CALL: Menyambung ke broker MQTT "
      + "UniqueId (Username kosong = tanpa auth). Putus tak disengaja "
      + "disambung ulang otomatis dengan backoff sampai "
      + "DisconnectMqtt. Berhasil = MqttConnected.")
  public void ConnectMqtt(int uniqueId, String username, String password) {
    final MqttHolder h = mqttOf(uniqueId);
    if (h == null) {
      Shared.err(this, OP, uniqueId, "klien MQTT tidak terdaftar");
      return;
    }
    h.username = username == null ? "" : username;
    h.password = password == null ? "" : password;
    synchronized (h.stateLock) {
      if (h.thread != null && h.thread.isAlive()) {
        return;
      }
      h.deliberate = false;
      h.errReported = false;
      h.backoffMs = 1000;
      Thread t = new Thread(new Runnable() {
        public void run() {
          mqttLoop(h);
        }
      });
      t.setDaemon(true);
      h.thread = t;
      t.start();
    }
  }

  @SimpleFunction(description = "CALL: Berlangganan Topic "
      + "(wildcards +/# diperbolehkan) pada QoS 0-2. Belum "
      + "terhubung = ErrorOccurred.")
  public void SubscribeMqtt(int uniqueId, String topic, long qos) {
    MqttHolder h = mqttOf(uniqueId);
    if (h == null || !h.connected || h.client == null) {
      Shared.err(this, OP, uniqueId, "MQTT belum terhubung");
      return;
    }
    String tp = topic == null ? "" : topic.trim();
    if (tp.length() == 0) {
      Shared.err(this, OP, uniqueId, "SubscribeMqtt: Topic kosong");
      return;
    }
    if (qos < 0 || qos > 2) {
      Shared.err(this, OP, uniqueId, "SubscribeMqtt: QoS harus 0-2");
      return;
    }
    int q = (int) qos;
    synchronized (h.subs) {
      h.subs.put(tp, Integer.valueOf(q));
    }
    try {
      h.client.subscribe(tp, q);
    } catch (Exception e) {
      synchronized (h.subs) {
        h.subs.remove(tp);
      }
      Shared.err(this, OP, uniqueId,
          "SubscribeMqtt: " + errMsg(e, "gagal berlangganan"));
    }
  }

  @SimpleFunction(description = "CALL: Menerbitkan Payload sebagai "
      + "teks ke Topic pada QoS 0-2; Retained=true menjadikan pesan "
      + "sebagai pesan terakhir yang dipertahankan broker. Belum "
      + "terhubung = ErrorOccurred, pesan tidak terkirim.")
  public void PublishMqtt(int uniqueId, String topic, String payload,
      long qos, boolean retained) {
    MqttHolder h = mqttOf(uniqueId);
    if (h == null || !h.connected || h.client == null) {
      Shared.err(this, OP, uniqueId, "MQTT belum terhubung");
      return;
    }
    String tp = topic == null ? "" : topic.trim();
    if (tp.length() == 0) {
      Shared.err(this, OP, uniqueId, "PublishMqtt: Topic kosong");
      return;
    }
    if (qos < 0 || qos > 2) {
      Shared.err(this, OP, uniqueId, "PublishMqtt: QoS harus 0-2");
      return;
    }
    try {
      byte[] data = (payload == null ? "" : payload).getBytes("UTF-8");
      h.client.publish(tp, data, (int) qos, retained);
    } catch (Exception e) {
      Shared.err(this, OP, uniqueId,
          "PublishMqtt: " + errMsg(e, "gagal menerbitkan"));
    }
  }

  @SimpleFunction(description = "SET: Memutus klien MQTT UniqueId "
      + "secara disengaja dan mematikan sambung-ulang otomatis. "
      + "Langganan dibuang; ConnectMqtt berikutnya mulai bersih.")
  public void DisconnectMqtt(int uniqueId) {
    final MqttHolder h = mqttOf(uniqueId);
    if (h == null) {
      return;
    }
    h.deliberate = true;
    h.connected = false;
    synchronized (h.stateLock) {
      h.stateLock.notifyAll();
    }
    Thread t = h.thread;
    if (t != null) {
      t.interrupt();
    }
    synchronized (h.subs) {
      h.subs.clear();
    }
    final MqttClient c = h.client;
    h.client = null;
    if (c != null) {
      AsynchUtil.runAsynchronously(new Runnable() {
        public void run() {
          try {
            c.disconnect();
          } catch (Exception e) {
            // abaikan
          }
          try {
            c.close();
          } catch (Exception e) {
            // abaikan
          }
        }
      });
    }
  }

  @SimpleFunction(description = "IS: True bila klien MQTT UniqueId "
      + "tersambung ke broker.")
  public boolean IsMqttConnected(int uniqueId) {
    MqttHolder h = mqttOf(uniqueId);
    if (h == null || !h.connected || h.client == null) {
      return false;
    }
    try {
      return h.client.isConnected();
    } catch (Exception e) {
      return h.connected;
    }
  }


  // ================= TCP: mesin + blok =================

  private static final class TcpHolder {
    int id;
    String host = "";
    int port;
    volatile Socket socket = null;
    volatile OutputStream out = null;
    volatile boolean connected = false;
    volatile boolean deliberate = true;
    final Object writeLock = new Object();
  }

  private TcpHolder tcpOf(int id) {
    synchronized (lock) {
      return tcpHolders.get(Integer.valueOf(id));
    }
  }

  @SimpleFunction(description = "CALL: Mendaftarkan konfigurasi soket "
      + "TCP ke Host:Port. Belum membuka jaringan — pakai "
      + "ConnectTcpSocket. Id yang sudah terdaftar di keluarga ini "
      + "ditolak.")
  public void CreateTcpSocket(int uniqueId, String host, long port) {
    if (uniqueId < 1) {
      Shared.err(this, OP, uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    String hs = host == null ? "" : host.trim();
    if (hs.length() == 0) {
      Shared.err(this, OP, uniqueId, "CreateTcpSocket: Host kosong");
      return;
    }
    if (port < 1 || port > 65535) {
      Shared.err(this, OP, uniqueId, "CreateTcpSocket: Port harus 1-65535");
      return;
    }
    synchronized (lock) {
      Integer key = Integer.valueOf(uniqueId);
      if (tcpHolders.containsKey(key)) {
        Shared.err(this, OP, uniqueId, "ID " + uniqueId
            + " sudah terdaftar di keluarga TCP");
        return;
      }
      TcpHolder h = new TcpHolder();
      h.id = uniqueId;
      h.host = hs;
      h.port = (int) port;
      tcpHolders.put(key, h);
      tcpOrder.add(key);
    }
  }

  @SimpleFunction(description = "CALL: Menyambung soket TCP UniqueId. "
      + "Tidak ada sambung-ulang otomatis; putus di tengah jalan "
      + "ditandai TcpMessage berhenti dan IsTcpConnected=false. "
      + "Berhasil = TcpConnected.")
  public void ConnectTcpSocket(final int uniqueId) {
    final TcpHolder h = tcpOf(uniqueId);
    if (h == null) {
      Shared.err(this, OP, uniqueId, "soket TCP tidak terdaftar");
      return;
    }
    if (h.connected) {
      return;
    }
    h.deliberate = false;
    AsynchUtil.runAsynchronously(new Runnable() {
      public void run() {
        Socket s = new Socket();
        boolean established = false;
        try {
          s.connect(new InetSocketAddress(h.host, h.port), 15000);
          s.setTcpNoDelay(true);
          h.socket = s;
          h.out = s.getOutputStream();
          h.connected = true;
          established = true;
          TcpConnected(uniqueId);
          InputStream in = s.getInputStream();
          byte[] buf = new byte[4096];
          int n;
          while ((n = in.read(buf)) != -1) {
            if (n > 0) {
              TcpMessage(uniqueId, new String(buf, 0, n, "UTF-8"));
            }
          }
        } catch (Exception e) {
          if (!established && !h.deliberate) {
            Shared.err(Tools_Net.this, OP, uniqueId,
                "TcpSocket: " + errMsg(e, "gagal tersambung"));
          }
        } finally {
          h.connected = false;
          if (h.socket == s) {
            h.socket = null;
            h.out = null;
          }
          closeQuietSocket(s);
        }
      }
    });
  }

  @SimpleFunction(description = "CALL: Mengirim Text lewat soket TCP "
      + "UniqueId apa adanya (tanpa tambahan newline). Belum "
      + "terhubung = ErrorOccurred, data tidak terkirim.")
  public void SendTcp(int uniqueId, String text) {
    TcpHolder h = tcpOf(uniqueId);
    if (h == null || !h.connected || h.out == null) {
      Shared.err(this, OP, uniqueId, "soket TCP belum terhubung");
      return;
    }
    try {
      byte[] data = (text == null ? "" : text).getBytes("UTF-8");
      synchronized (h.writeLock) {
        h.out.write(data);
        h.out.flush();
      }
    } catch (Exception e) {
      Shared.err(this, OP, uniqueId,
          "SendTcp: " + errMsg(e, "gagal mengirim"));
      h.connected = false;
      closeQuietSocket(h.socket);
    }
  }

  @SimpleFunction(description = "SET: Menutup soket TCP UniqueId. "
      + "Registrasi tetap; ConnectTcpSocket dapat membuka lagi.")
  public void CloseTcpSocket(int uniqueId) {
    TcpHolder h = tcpOf(uniqueId);
    if (h == null) {
      return;
    }
    h.deliberate = true;
    Socket s = h.socket;
    h.socket = null;
    h.out = null;
    h.connected = false;
    closeQuietSocket(s);
  }

  @SimpleFunction(description = "IS: True bila soket TCP UniqueId "
      + "tersambung.")
  public boolean IsTcpConnected(int uniqueId) {
    TcpHolder h = tcpOf(uniqueId);
    return h != null && h.connected;
  }

  // ================= UDP: mesin + blok =================

  private static final class UdpHolder {
    int id;
    int port;
    volatile DatagramSocket socket = null;
  }

  private UdpHolder udpOf(int id) {
    synchronized (lock) {
      return udpHolders.get(Integer.valueOf(id));
    }
  }

  @SimpleFunction(description = "CALL: Membuat soket UDP yang "
      + "langsung terikat pada port lokal Port (0 = port bebas "
      + "pilihan sistem) dan mulai mendengarkan. Gagal ikat (port "
      + "terpakai) = ErrorOccurred dan ID tidak terdaftar.")
  public void CreateUdpSocket(final int uniqueId, long port) {
    if (uniqueId < 1) {
      Shared.err(this, OP, uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    if (port < 0 || port > 65535) {
      Shared.err(this, OP, uniqueId, "CreateUdpSocket: Port harus 0-65535");
      return;
    }
    final UdpHolder h = new UdpHolder();
    h.id = uniqueId;
    h.port = (int) port;
    synchronized (lock) {
      Integer key = Integer.valueOf(uniqueId);
      if (udpHolders.containsKey(key)) {
        Shared.err(this, OP, uniqueId, "ID " + uniqueId
            + " sudah terdaftar di keluarga UDP");
        return;
      }
      udpHolders.put(key, h);
      udpOrder.add(key);
    }
    AsynchUtil.runAsynchronously(new Runnable() {
      public void run() {
        final DatagramSocket ds;
        try {
          ds = new DatagramSocket(h.port);
        } catch (Exception e) {
          synchronized (lock) {
            Integer key = Integer.valueOf(uniqueId);
            if (udpHolders.get(key) == h) {
              udpHolders.remove(key);
              udpOrder.remove(key);
            }
          }
          Shared.err(Tools_Net.this, OP, uniqueId,
              "CreateUdpSocket: " + errMsg(e, "gagal mengikat port"));
          return;
        }
        h.socket = ds;
        Thread t = new Thread(new Runnable() {
          public void run() {
            byte[] buf = new byte[65535];
            while (true) {
              DatagramPacket p = new DatagramPacket(buf, buf.length);
              try {
                ds.receive(p);
              } catch (Exception e) {
                break;
              }
              String text = "";
              try {
                text = new String(p.getData(), p.getOffset(),
                    p.getLength(), "UTF-8");
              } catch (Exception e) {
                text = "";
              }
              String fromHost = p.getAddress() == null ? ""
                  : p.getAddress().getHostAddress();
              UdpMessage(uniqueId, fromHost, p.getPort(), text);
            }
          }
        });
        t.setDaemon(true);
        t.start();
      }
    });
  }

  @SimpleFunction(description = "CALL: Mengirim satu datagram teks "
      + "ke Host:Port dari soket UDP UniqueId. UDP tanpa jaminan "
      + "tiba dan tanpa urutan — perilaku itu memang sifat "
      + "protokolnya.")
  public void SendUdp(int uniqueId, String host, long port, String text) {
    UdpHolder h = udpOf(uniqueId);
    if (h == null || h.socket == null) {
      Shared.err(this, OP, uniqueId, "soket UDP belum terikat");
      return;
    }
    String hs = host == null ? "" : host.trim();
    if (hs.length() == 0) {
      Shared.err(this, OP, uniqueId, "SendUdp: Host kosong");
      return;
    }
    if (port < 0 || port > 65535) {
      Shared.err(this, OP, uniqueId, "SendUdp: Port harus 0-65535");
      return;
    }
    final DatagramSocket ds = h.socket;
    final String fHost = hs;
    final int fPort = (int) port;
    final String fText = text == null ? "" : text;
    final int fId = uniqueId;
    AsynchUtil.runAsynchronously(new Runnable() {
      public void run() {
        try {
          InetAddress addr = InetAddress.getByName(fHost);
          byte[] data = fText.getBytes("UTF-8");
          DatagramPacket p = new DatagramPacket(data, data.length,
              addr, fPort);
          ds.send(p);
        } catch (Exception e) {
          Shared.err(Tools_Net.this, OP, fId,
              "SendUdp: " + errMsg(e, "gagal mengirim"));
        }
      }
    });
  }

  @SimpleFunction(description = "SET: Menutup soket UDP UniqueId "
      + "dan melepaskan port lokalnya.")
  public void CloseUdpSocket(int uniqueId) {
    UdpHolder h = udpOf(uniqueId);
    if (h == null) {
      return;
    }
    DatagramSocket ds = h.socket;
    h.socket = null;
    if (ds != null) {
      try {
        ds.close();
      } catch (Exception e) {
        // abaikan
      }
    }
  }

  // ================= SSE: mesin + blok =================

  private static final class SseHolder {
    int id;
    String url = "";
    volatile boolean connected = false;
    volatile boolean deliberate = true;
    volatile HttpURLConnection conn = null;
    volatile Thread thread = null;
  }

  private SseHolder sseOf(int id) {
    synchronized (lock) {
      return sseHolders.get(Integer.valueOf(id));
    }
  }

  @SimpleFunction(description = "CALL: Mendaftarkan konfigurasi "
      + "klien Server-Sent Events ke Url. Belum membuka jaringan — "
      + "pakai ConnectSse. Id yang sudah terdaftar di keluarga ini "
      + "ditolak.")
  public void CreateSse(int uniqueId, String url) {
    if (uniqueId < 1) {
      Shared.err(this, OP, uniqueId,
          "id harus >= 1 (pakai CreateUniqueId dari Tools_Base)");
      return;
    }
    String u = url == null ? "" : url.trim();
    if (u.length() == 0) {
      Shared.err(this, OP, uniqueId, "CreateSse: Url kosong");
      return;
    }
    synchronized (lock) {
      Integer key = Integer.valueOf(uniqueId);
      if (sseHolders.containsKey(key)) {
        Shared.err(this, OP, uniqueId, "ID " + uniqueId
            + " sudah terdaftar di keluarga SSE");
        return;
      }
      SseHolder h = new SseHolder();
      h.id = uniqueId;
      h.url = u;
      sseHolders.put(key, h);
      sseOrder.add(key);
    }
  }

  private void sseRun(final SseHolder h) {
    HttpURLConnection c = null;
    try {
      c = (HttpURLConnection) new URL(h.url).openConnection();
      c.setRequestMethod("GET");
      c.setRequestProperty("Accept", "text/event-stream");
      c.setRequestProperty("Cache-Control", "no-cache");
      c.setConnectTimeout(15000);
      c.setReadTimeout(0);
      int code = c.getResponseCode();
      if (code < 200 || code >= 300) {
        throw new Exception("HTTP " + code);
      }
      if (h.deliberate) {
        return;
      }
      h.conn = c;
      h.connected = true;
      SseOpened(h.id);
      BufferedReader r = new BufferedReader(
          new InputStreamReader(c.getInputStream(), "UTF-8"), 8192);
      String eventType = null;
      StringBuilder data = new StringBuilder();
      String line;
      while ((line = r.readLine()) != null) {
        if (h.deliberate) {
          break;
        }
        if (line.length() == 0) {
          if (data.length() > 0 || eventType != null) {
            String dval = data.length() > 0
                ? data.substring(0, data.length() - 1) : "";
            SseMessage(h.id,
                eventType == null || eventType.length() == 0
                    ? "message" : eventType,
                dval);
          }
          data.setLength(0);
          eventType = null;
        } else if (line.startsWith("data:")) {
          String v = line.substring(5);
          if (v.startsWith(" ")) {
            v = v.substring(1);
          }
          data.append(v).append('\n');
        } else if (line.startsWith("event:")) {
          String v = line.substring(6);
          if (v.startsWith(" ")) {
            v = v.substring(1);
          }
          eventType = v.trim();
        }
      }
    } catch (Exception e) {
      if (!h.deliberate) {
        Shared.err(this, OP, h.id,
            "Sse: " + errMsg(e, "aliran gagal"));
      }
    } finally {
      h.connected = false;
      if (h.conn == c) {
        h.conn = null;
      }
      if (c != null) {
        try {
          c.disconnect();
        } catch (Exception e) {
          // abaikan
        }
      }
    }
  }

  @SimpleFunction(description = "CALL: Membuka aliran SSE UniqueId "
      + "(HTTP chunked). Tidak ada sambung-ulang otomatis; putus di "
      + "tengah jalan ditandai IsSseConnected=false. Berhasil = "
      + "SseOpened.")
  public void ConnectSse(int uniqueId) {
    final SseHolder h = sseOf(uniqueId);
    if (h == null) {
      Shared.err(this, OP, uniqueId, "aliran SSE tidak terdaftar");
      return;
    }
    synchronized (h) {
      if (h.thread != null && h.thread.isAlive()) {
        return;
      }
      h.deliberate = false;
      Thread t = new Thread(new Runnable() {
        public void run() {
          sseRun(h);
        }
      });
      t.setDaemon(true);
      h.thread = t;
      t.start();
    }
  }

  @SimpleFunction(description = "SET: Menutup aliran SSE UniqueId "
      + "secara disengaja. Registrasi tetap; ConnectSse dapat "
      + "membuka lagi.")
  public void CloseSse(int uniqueId) {
    SseHolder h = sseOf(uniqueId);
    if (h == null) {
      return;
    }
    h.deliberate = true;
    HttpURLConnection c = h.conn;
    h.conn = null;
    h.connected = false;
    if (c != null) {
      try {
        c.disconnect();
      } catch (Exception e) {
        // abaikan
      }
    }
  }

  @SimpleFunction(description = "IS: True bila aliran SSE UniqueId "
      + "terbuka.")
  public boolean IsSseConnected(int uniqueId) {
    SseHolder h = sseOf(uniqueId);
    return h != null && h.connected;
  }


  // ================= manajemen registry: WebSocket =================

  @SimpleFunction(description = "GET: Semua ID WebSocket yang terdaftar.")
  public List<Integer> GetListWebSocketIds() {
    return listIds(FAM_WS);
  }

  @SimpleFunction(description = "GET: ID WebSocket pertama; -1 bila "
      + "belum ada yang terdaftar.")
  public int GetFirstWebSocketId() {
    return firstId(FAM_WS);
  }

  @SimpleFunction(description = "GET: ID WebSocket yang terakhir "
      + "dibuat dan masih terdaftar; -1 bila tidak ada.")
  public int GetCurrentActiveWebSocketId() {
    return currentActiveId(FAM_WS);
  }

  @SimpleFunction(description = "GET: ID WebSocket sebelum UniqueId "
      + "dalam urutan registrasi; -1 bila pertama atau tak terdaftar.")
  public int GetPreviousWebSocketId(int uniqueId) {
    return previousId(FAM_WS, uniqueId);
  }

  @SimpleFunction(description = "IS: True bila UniqueId adalah "
      + "WebSocket yang masih terdaftar (keadaan hubungannya ditanya "
      + "lewat IsWebSocketConnected).")
  public boolean IsWebSocketIdActive(int uniqueId) {
    return isRegistered(FAM_WS, uniqueId);
  }

  @SimpleFunction(description = "SET: Menutup hubungan WebSocket "
      + "UniqueId bila terbuka (sama seperti CloseWebSocket) lalu "
      + "membatalkan registrasinya.")
  public void RemoveWebSocketId(int uniqueId) {
    CloseWebSocket(uniqueId);
    flatRemove(FAM_WS, uniqueId);
  }

  // ================= manajemen registry: MQTT =================

  @SimpleFunction(description = "GET: Semua ID klien MQTT yang "
      + "terdaftar.")
  public List<Integer> GetListMqttIds() {
    return listIds(FAM_MQTT);
  }

  @SimpleFunction(description = "GET: ID klien MQTT pertama; -1 bila "
      + "belum ada yang terdaftar.")
  public int GetFirstMqttId() {
    return firstId(FAM_MQTT);
  }

  @SimpleFunction(description = "GET: ID klien MQTT yang terakhir "
      + "dibuat dan masih terdaftar; -1 bila tidak ada.")
  public int GetCurrentActiveMqttId() {
    return currentActiveId(FAM_MQTT);
  }

  @SimpleFunction(description = "GET: ID klien MQTT sebelum UniqueId "
      + "dalam urutan registrasi; -1 bila pertama atau tak terdaftar.")
  public int GetPreviousMqttId(int uniqueId) {
    return previousId(FAM_MQTT, uniqueId);
  }

  @SimpleFunction(description = "IS: True bila UniqueId adalah klien "
      + "MQTT yang masih terdaftar (keadaan sambungannya ditanya "
      + "lewat IsMqttConnected).")
  public boolean IsMqttIdActive(int uniqueId) {
    return isRegistered(FAM_MQTT, uniqueId);
  }

  @SimpleFunction(description = "SET: Memutus klien MQTT UniqueId "
      + "bila tersambung (sama seperti DisconnectMqtt) lalu "
      + "membatalkan registrasinya.")
  public void RemoveMqttId(int uniqueId) {
    DisconnectMqtt(uniqueId);
    flatRemove(FAM_MQTT, uniqueId);
  }

  // ================= manajemen registry: TCP =================

  @SimpleFunction(description = "GET: Semua ID soket TCP yang "
      + "terdaftar.")
  public List<Integer> GetListTcpIds() {
    return listIds(FAM_TCP);
  }

  @SimpleFunction(description = "GET: ID soket TCP pertama; -1 bila "
      + "belum ada yang terdaftar.")
  public int GetFirstTcpId() {
    return firstId(FAM_TCP);
  }

  @SimpleFunction(description = "GET: ID soket TCP yang terakhir "
      + "dibuat dan masih terdaftar; -1 bila tidak ada.")
  public int GetCurrentActiveTcpId() {
    return currentActiveId(FAM_TCP);
  }

  @SimpleFunction(description = "GET: ID soket TCP sebelum UniqueId "
      + "dalam urutan registrasi; -1 bila pertama atau tak terdaftar.")
  public int GetPreviousTcpId(int uniqueId) {
    return previousId(FAM_TCP, uniqueId);
  }

  @SimpleFunction(description = "IS: True bila UniqueId adalah soket "
      + "TCP yang masih terdaftar (keadaan hubungannya ditanya "
      + "lewat IsTcpConnected).")
  public boolean IsTcpIdActive(int uniqueId) {
    return isRegistered(FAM_TCP, uniqueId);
  }

  @SimpleFunction(description = "SET: Menutup soket TCP UniqueId bila "
      + "terbuka (sama seperti CloseTcpSocket) lalu membatalkan "
      + "registrasinya.")
  public void RemoveTcpId(int uniqueId) {
    CloseTcpSocket(uniqueId);
    flatRemove(FAM_TCP, uniqueId);
  }

  // ================= manajemen registry: UDP =================

  @SimpleFunction(description = "GET: Semua ID soket UDP yang "
      + "terdaftar.")
  public List<Integer> GetListUdpIds() {
    return listIds(FAM_UDP);
  }

  @SimpleFunction(description = "GET: ID soket UDP pertama; -1 bila "
      + "belum ada yang terdaftar.")
  public int GetFirstUdpId() {
    return firstId(FAM_UDP);
  }

  @SimpleFunction(description = "GET: ID soket UDP yang terakhir "
      + "dibuat dan masih terdaftar; -1 bila tidak ada.")
  public int GetCurrentActiveUdpId() {
    return currentActiveId(FAM_UDP);
  }

  @SimpleFunction(description = "GET: ID soket UDP sebelum UniqueId "
      + "dalam urutan registrasi; -1 bila pertama atau tak terdaftar.")
  public int GetPreviousUdpId(int uniqueId) {
    return previousId(FAM_UDP, uniqueId);
  }

  @SimpleFunction(description = "IS: True bila UniqueId adalah soket "
      + "UDP yang masih terdaftar dan terikat.")
  public boolean IsUdpIdActive(int uniqueId) {
    UdpHolder h = udpOf(uniqueId);
    return h != null && h.socket != null;
  }

  @SimpleFunction(description = "SET: Menutup soket UDP UniqueId "
      + "bila masih terikat (sama seperti CloseUdpSocket) lalu "
      + "membatalkan registrasinya.")
  public void RemoveUdpId(int uniqueId) {
    CloseUdpSocket(uniqueId);
    flatRemove(FAM_UDP, uniqueId);
  }

  // ================= manajemen registry: SSE =================

  @SimpleFunction(description = "GET: Semua ID aliran SSE yang "
      + "terdaftar.")
  public List<Integer> GetListSseIds() {
    return listIds(FAM_SSE);
  }

  @SimpleFunction(description = "GET: ID aliran SSE pertama; -1 bila "
      + "belum ada yang terdaftar.")
  public int GetFirstSseId() {
    return firstId(FAM_SSE);
  }

  @SimpleFunction(description = "GET: ID aliran SSE yang terakhir "
      + "dibuat dan masih terdaftar; -1 bila tidak ada.")
  public int GetCurrentActiveSseId() {
    return currentActiveId(FAM_SSE);
  }

  @SimpleFunction(description = "GET: ID aliran SSE sebelum UniqueId "
      + "dalam urutan registrasi; -1 bila pertama atau tak terdaftar.")
  public int GetPreviousSseId(int uniqueId) {
    return previousId(FAM_SSE, uniqueId);
  }

  @SimpleFunction(description = "IS: True bila UniqueId adalah aliran "
      + "SSE yang masih terdaftar (keadaan alirannya ditanya lewat "
      + "IsSseConnected).")
  public boolean IsSseIdActive(int uniqueId) {
    return isRegistered(FAM_SSE, uniqueId);
  }

  @SimpleFunction(description = "SET: Menutup aliran SSE UniqueId "
      + "bila terbuka (sama seperti CloseSse) lalu membatalkan "
      + "registrasinya.")
  public void RemoveSseId(int uniqueId) {
    CloseSse(uniqueId);
    flatRemove(FAM_SSE, uniqueId);
  }

  // ================= error + operasi =================

  @SimpleFunction(description = "GET: Pesan error terakhir operasi "
      + "ini (polling). Pasangan event: ErrorOccurred.")
  public String LastError(String operation) {
    return Shared.lastError(operation == null ? "" : operation);
  }

  @SimpleProperty(description = "Nama operasi Tools_Net untuk if di "
      + "ErrorOccurred.",
      category = PropertyCategory.BEHAVIOR)
  public String OpNet() {
    return "Net";
  }

  // ================= EVENTS =================

  @SimpleEvent(description = "Hubungan WebSocket terbuka (termasuk "
      + "setelah sambung-ulang otomatis): UniqueId.")
  public void WebSocketOpened(int uniqueId) {
    Shared.fire(this, "WebSocketOpened", Integer.valueOf(uniqueId));
  }

  @SimpleEvent(description = "Satu pesan teks masuk pada WebSocket "
      + "UniqueId: UniqueId + Text.")
  public void WebSocketMessage(int uniqueId, String text) {
    Shared.fire(this, "WebSocketMessage", Integer.valueOf(uniqueId),
        text == null ? "" : text);
  }

  @SimpleEvent(description = "Hubungan WebSocket tertutup final: "
      + "UniqueId + Code + Reason. Penutupan setelah CloseWebSocket "
      + "yang disengaja ikut terpicu di sini; putus tak disengaja "
      + "yang akan disambung ulang otomatis tidak memicu event ini.")
  public void WebSocketClosed(int uniqueId, int code, String reason) {
    Shared.fire(this, "WebSocketClosed", Integer.valueOf(uniqueId),
        Integer.valueOf(code), reason == null ? "" : reason);
  }

  @SimpleEvent(description = "Klien MQTT UniqueId tersambung ke "
      + "broker (termasuk setelah sambung-ulang otomatis): "
      + "UniqueId.")
  public void MqttConnected(int uniqueId) {
    Shared.fire(this, "MqttConnected", Integer.valueOf(uniqueId));
  }

  @SimpleEvent(description = "Pesan masuk pada topik langganan MQTT "
      + "UniqueId: UniqueId + Topic + Payload.")
  public void MqttMessage(int uniqueId, String topic, String payload) {
    Shared.fire(this, "MqttMessage", Integer.valueOf(uniqueId),
        topic == null ? "" : topic, payload == null ? "" : payload);
  }

  @SimpleEvent(description = "Soket TCP UniqueId tersambung: "
      + "UniqueId.")
  public void TcpConnected(int uniqueId) {
    Shared.fire(this, "TcpConnected", Integer.valueOf(uniqueId));
  }

  @SimpleEvent(description = "Data teks masuk pada soket TCP "
      + "UniqueId (dapat merupakan potongan dari satu kiriman): "
      + "UniqueId + Text.")
  public void TcpMessage(int uniqueId, String text) {
    Shared.fire(this, "TcpMessage", Integer.valueOf(uniqueId),
        text == null ? "" : text);
  }

  @SimpleEvent(description = "Satu datagram masuk pada soket UDP "
      + "UniqueId, lengkap dengan alamat pengirimnya: UniqueId + "
      + "Host + Port + Text.")
  public void UdpMessage(int uniqueId, String host, int port, String text) {
    Shared.fire(this, "UdpMessage", Integer.valueOf(uniqueId),
        host == null ? "" : host, Integer.valueOf(port),
        text == null ? "" : text);
  }

  @SimpleEvent(description = "Aliran SSE UniqueId terbuka: "
      + "UniqueId.")
  public void SseOpened(int uniqueId) {
    Shared.fire(this, "SseOpened", Integer.valueOf(uniqueId));
  }

  @SimpleEvent(description = "Satu event SSE masuk: UniqueId + Type "
      + "(nama event; message untuk event tanpa nama) + Data (banyak "
      + "baris data digabung newline).")
  public void SseMessage(int uniqueId, String type, String data) {
    Shared.fire(this, "SseMessage", Integer.valueOf(uniqueId),
        type == null ? "" : type, data == null ? "" : data);
  }

  @SimpleEvent(description = "SATU-SATUNYA error Tools_Net. "
      + "Component = OpNet untuk if. UniqueId = ID protokol terkait "
      + "bila ada, 0 bila global. Pasangan get: LastError.")
  public void ErrorOccurred(String component, int uniqueId,
      String message) {
    Shared.fire(this, "ErrorOccurred",
        component == null ? "" : component, Integer.valueOf(uniqueId),
        message == null ? "" : message);
  }
}
