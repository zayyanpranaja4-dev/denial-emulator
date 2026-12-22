package org.denialemu.mobile;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Minimal VNC (RFB 3.3/3.7/3.8) client for QEMU's built-in VNC server.
 * Supports security type "None", Raw rectangles and the DesktopSize pseudo-encoding.
 * No Android dependencies, so it can be tested on a plain JVM.
 */
public class RfbClient {

    public interface Listener {
        void onConnected(RfbClient src, int width, int height, String name);

        /** Called from the reader thread after pixels in fb were updated. */
        void onFrame(RfbClient src, int x, int y, int w, int h);

        void onResize(RfbClient src, int width, int height);

        void onClosed(RfbClient src, String reason);
    }

    /** Guards fb/width/height. */
    public final Object lock = new Object();
    public volatile int width;
    public volatile int height;
    /** ARGB pixels, width*height. Read/write only while holding {@link #lock}. */
    public int[] fb = new int[0];

    private static final int MAX_BYTES = 64 << 20;

    private final String host;
    private final int port;
    private final Listener listener;

    private volatile boolean running;
    private volatile boolean connected;
    private Socket socket;
    private DataInputStream in;
    private DataOutputStream out;
    private ExecutorService writer;
    private byte[] rawBuf = new byte[0];
    private final Object writeLock = new Object();

    public RfbClient(String host, int port, Listener listener) {
        this.host = host;
        this.port = port;
        this.listener = listener;
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        writer = Executors.newSingleThreadExecutor();
        Thread t = new Thread(this::run, "rfb-reader");
        t.setDaemon(true);
        t.start();
    }

    public synchronized void stop() {
        running = false;
        connected = false;
        closeQuietly();
        if (writer != null) writer.shutdownNow();
    }

    public boolean isConnected() {
        return connected;
    }

    // ---- input ------------------------------------------------------------

    /** buttons: bit0 = left, bit1 = middle, bit2 = right, bit3/4 = wheel up/down. */
    public void pointer(int buttons, int x, int y) {
        ByteBuffer b = ByteBuffer.allocate(6);
        b.put((byte) 5).put((byte) buttons).putShort((short) x).putShort((short) y);
        send(b.array());
    }

    public void key(int keysym, boolean down) {
        ByteBuffer b = ByteBuffer.allocate(8);
        b.put((byte) 4).put((byte) (down ? 1 : 0)).putShort((short) 0).putInt(keysym);
        send(b.array());
    }

    public void tap(int keysym) {
        key(keysym, true);
        key(keysym, false);
    }

    // ---- internals --------------------------------------------------------

    private void send(final byte[] msg) {
        final ExecutorService w = writer;
        if (w == null || !connected) return;
        try {
            w.execute(() -> {
                try {
                    synchronized (writeLock) {
                        DataOutputStream o = out;
                        if (o == null) return;
                        o.write(msg);
                        o.flush();
                    }
                } catch (IOException ignored) {
                    // the reader thread notices a dead socket and reports it
                }
            });
        } catch (RuntimeException ignored) {
            // executor already shut down
        }
    }

    private void run() {
        String reason = "closed";
        try {
            Socket s = new Socket();
            s.connect(new InetSocketAddress(host, port), 3000);
            s.setTcpNoDelay(true);
            synchronized (this) {
                socket = s;
                in = new DataInputStream(new BufferedInputStream(s.getInputStream(), 1 << 16));
                out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
            }
            handshake();
            loop();
        } catch (Exception e) {
            reason = e.getMessage() == null ? e.toString() : e.getMessage();
        } finally {
            connected = false;
            closeQuietly();
            listener.onClosed(this, reason);
        }
    }

    private void handshake() throws IOException {
        byte[] ver = new byte[12];
        in.readFully(ver);
        String v = new String(ver, StandardCharsets.US_ASCII);
        if (!v.startsWith("RFB ")) throw new IOException("Not a VNC server");
        int minor = Integer.parseInt(v.substring(8, 11));
        String reply = minor >= 8 ? "RFB 003.008\n" : (minor == 7 ? "RFB 003.007\n" : "RFB 003.003\n");
        writeNow(reply.getBytes(StandardCharsets.US_ASCII));

        if (minor >= 7) {
            int n = in.readUnsignedByte();
            if (n == 0) throw new IOException("VNC refused: " + readReason());
            boolean none = false;
            for (int i = 0; i < n; i++) if (in.readUnsignedByte() == 1) none = true;
            if (!none) throw new IOException("VNC server wants a password (not supported)");
            writeNow(new byte[] {1});
            if (minor >= 8) {
                int res = in.readInt();
                if (res != 0) throw new IOException("VNC security failed: " + readReason());
            }
        } else {
            int sec = in.readInt();
            if (sec != 1) throw new IOException("VNC security type " + sec + " not supported");
        }

        writeNow(new byte[] {1}); // ClientInit: shared
        int w = in.readUnsignedShort();
        int h = in.readUnsignedShort();
        skipFully(16); // server pixel format; we set our own below
        int nameLen = in.readInt();
        if (nameLen < 0 || nameLen > 4096) throw new IOException("bad server name length");
        byte[] nm = new byte[nameLen];
        in.readFully(nm);
        String name = new String(nm, StandardCharsets.UTF_8);

        synchronized (lock) {
            width = w;
            height = h;
            fb = new int[w * h];
            java.util.Arrays.fill(fb, 0xFF000000);
        }

        ByteBuffer pf = ByteBuffer.allocate(20);
        pf.put((byte) 0).put(new byte[3]);                   // SetPixelFormat + pad
        pf.put((byte) 32).put((byte) 24).put((byte) 0).put((byte) 1); // bpp, depth, little-endian, true colour
        pf.putShort((short) 255).putShort((short) 255).putShort((short) 255);
        pf.put((byte) 16).put((byte) 8).put((byte) 0);       // R,G,B shifts -> bytes B,G,R,X
        pf.put(new byte[3]);
        writeNow(pf.array());

        ByteBuffer enc = ByteBuffer.allocate(12);
        enc.put((byte) 2).put((byte) 0).putShort((short) 2).putInt(0).putInt(-223); // Raw, DesktopSize
        writeNow(enc.array());

        connected = true;
        listener.onConnected(this, w, h, name);
        requestUpdate(false);
    }

    private void loop() throws IOException {
        while (running) {
            int type = in.readUnsignedByte();
            switch (type) {
                case 0:
                    readUpdate();
                    break;
                case 1: { // SetColourMapEntries (unused with true colour)
                    in.readUnsignedByte();
                    in.readUnsignedShort();
                    int n = in.readUnsignedShort();
                    skipFully((long) n * 6);
                    break;
                }
                case 2: // Bell
                    break;
                case 3: { // ServerCutText
                    skipFully(3);
                    int len = in.readInt();
                    if (len < 0 || len > MAX_BYTES) throw new IOException("bad cut text length");
                    skipFully(len);
                    break;
                }
                default:
                    throw new IOException("Unknown server message " + type);
            }
        }
    }

    private void readUpdate() throws IOException {
        in.readUnsignedByte();
        int n = in.readUnsignedShort();
        boolean resized = false;
        for (int i = 0; i < n; i++) {
            int x = in.readUnsignedShort();
            int y = in.readUnsignedShort();
            int w = in.readUnsignedShort();
            int h = in.readUnsignedShort();
            int enc = in.readInt();
            if (enc == 0) {
                readRaw(x, y, w, h);
            } else if (enc == -223) {
                synchronized (lock) {
                    width = w;
                    height = h;
                    fb = new int[w * h];
                    java.util.Arrays.fill(fb, 0xFF000000);
                }
                resized = true;
                listener.onResize(this, w, h);
            } else {
                throw new IOException("Unsupported encoding " + enc);
            }
        }
        requestUpdate(!resized);
    }

    private void readRaw(int x, int y, int w, int h) throws IOException {
        long bytes = (long) w * h * 4;
        if (bytes > MAX_BYTES) throw new IOException("rectangle too large");
        int len = (int) bytes;
        if (rawBuf.length < len) rawBuf = new byte[len];
        in.readFully(rawBuf, 0, len);
        synchronized (lock) {
            int fw = width;
            int fh = height;
            if (x < fw && y < fh) {
                int cw = Math.min(w, fw - x);
                int ch = Math.min(h, fh - y);
                for (int row = 0; row < ch; row++) {
                    int src = row * w * 4;
                    int dst = (y + row) * fw + x;
                    for (int col = 0; col < cw; col++) {
                        int b = rawBuf[src] & 0xFF;
                        int g = rawBuf[src + 1] & 0xFF;
                        int r = rawBuf[src + 2] & 0xFF;
                        fb[dst + col] = 0xFF000000 | (r << 16) | (g << 8) | b;
                        src += 4;
                    }
                }
            }
        }
        listener.onFrame(this, x, y, w, h);
    }

    private void requestUpdate(boolean incremental) {
        int w = width;
        int h = height;
        ByteBuffer b = ByteBuffer.allocate(10);
        b.put((byte) 3).put((byte) (incremental ? 1 : 0)).putShort((short) 0).putShort((short) 0)
                .putShort((short) w).putShort((short) h);
        send(b.array());
    }

    private void writeNow(byte[] data) throws IOException {
        synchronized (writeLock) {
            out.write(data);
            out.flush();
        }
    }

    private String readReason() {
        try {
            int len = in.readInt();
            if (len < 0 || len > 4096) return "?";
            byte[] b = new byte[len];
            in.readFully(b);
            return new String(b, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "?";
        }
    }

    private void skipFully(long n) throws IOException {
        byte[] tmp = new byte[4096];
        while (n > 0) {
            int r = in.read(tmp, 0, (int) Math.min(tmp.length, n));
            if (r < 0) throw new IOException("EOF");
            n -= r;
        }
    }

    private synchronized void closeQuietly() {
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {
            // nothing to do
        }
    }
}
