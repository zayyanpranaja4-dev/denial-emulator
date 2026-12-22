import org.denialemu.mobile.RfbClient;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Plain-JVM test: java RfbClientTest  (needs python3 and FakeRfbServer.py in the same folder). */
public class RfbClientTest {
    static int failures = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) failures++;
    }

    static class Events implements RfbClient.Listener {
        final CountDownLatch connected = new CountDownLatch(1);
        final CountDownLatch frame1 = new CountDownLatch(1);
        final CountDownLatch resized = new CountDownLatch(1);
        final CountDownLatch frame2 = new CountDownLatch(1);
        final CountDownLatch closed = new CountDownLatch(1);
        volatile String name = "";
        volatile String closeReason = "";
        final List<String> frames = new CopyOnWriteArrayList<>();

        public void onConnected(RfbClient s, int w, int h, String n) { name = n + " " + w + "x" + h; connected.countDown(); }
        public void onFrame(RfbClient s, int x, int y, int w, int h) {
            frames.add(x + "," + y + "," + w + "," + h);
            if (frames.size() == 1) frame1.countDown(); else frame2.countDown();
        }
        public void onResize(RfbClient s, int w, int h) { resized.countDown(); }
        public void onClosed(RfbClient s, String r) { closeReason = r; closed.countDown(); }
    }

    static Process server(int port, String... extra) throws Exception {
        String[] cmd = new String[2 + 1 + extra.length];
        cmd[0] = "python3"; cmd[1] = "FakeRfbServer.py"; cmd[2] = String.valueOf(port);
        System.arraycopy(extra, 0, cmd, 3, extra.length);
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
        if (!"READY".equals(r.readLine())) throw new RuntimeException("server did not start");
        serverOut = r;
        return p;
    }
    static BufferedReader serverOut;

    static String readUntil(String prefix, long ms) throws Exception {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            if (serverOut.ready()) {
                String l = serverOut.readLine();
                if (l == null) return null;
                if (l.startsWith(prefix)) return l;
            } else Thread.sleep(20);
        }
        return null;
    }

    public static void main(String[] a) throws Exception {
        // 1) normal session
        Process p = server(45901);
        Events ev = new Events();
        RfbClient c = new RfbClient("127.0.0.1", 45901, ev);
        c.start();
        check(ev.connected.await(5, TimeUnit.SECONDS), "connects and parses ServerInit");
        check(ev.name.equals("QEMU test 8x4"), "server name/size = '" + ev.name + "'");
        check(ev.frame1.await(5, TimeUnit.SECONDS), "first full Raw update arrives");
        synchronized (c.lock) {
            int expect = 0xFF000000 | (30 << 16) | (40 << 8) | 200;
            check(c.fb[2 * 8 + 3] == expect, String.format("pixel (3,2) = 0x%08X (expected 0x%08X)", c.fb[2 * 8 + 3], expect));
            check(c.fb[0] == (0xFF000000 | 200), "pixel (0,0) BGRX -> ARGB");
        }
        check(ev.resized.await(5, TimeUnit.SECONDS), "DesktopSize pseudo-rectangle handled");
        check(ev.frame2.await(5, TimeUnit.SECONDS), "Raw rect after resize arrives");
        synchronized (c.lock) {
            check(c.width == 4 && c.height == 2 && c.fb.length == 8, "framebuffer resized to 4x2");
            check(c.fb[1 * 4 + 1] == (0xFF000000 | (255 << 16) | (1 << 8) | 2), "pixel (1,1) after resize");
            check(c.fb[0] == 0xFF000000, "pixel (0,0) black after resize");
        }
        c.pointer(1, 5, 3);
        check("PTR 1 5 3".equals(readUntil("PTR", 3000)), "pointer event reaches server");
        c.key(0x41, true);
        check("KEY 1 65".equals(readUntil("KEY", 3000)), "key event reaches server");
        c.tap(0xFF0D);
        check("KEY 1 65293".equals(readUntil("KEY", 3000)), "Enter keysym down");
        check("KEY 0 65293".equals(readUntil("KEY", 3000)), "Enter keysym up");
        c.stop();
        check(ev.closed.await(5, TimeUnit.SECONDS), "onClosed fires after stop()");
        p.destroy();

        // 2) pixel format + encodings announced to the server
        p = server(45902);
        Events ev2 = new Events();
        RfbClient c2 = new RfbClient("127.0.0.1", 45902, ev2);
        c2.start();
        check(readUntil("PF", 4000) != null, "SetPixelFormat sent");
        c2.stop();
        p.destroy();
        p = server(45905);
        Events ev5 = new Events();
        RfbClient c5 = new RfbClient("127.0.0.1", 45905, ev5);
        c5.start();
        String pf = readUntil("PF", 4000);
        String enc = readUntil("ENC", 4000);
        check("PF 32 24 0 1 16 8 0".equals(pf), "pixel format = 32bpp little-endian true-colour shifts 16/8/0: " + pf);
        check("ENC 0 -223".equals(enc), "encodings = Raw + DesktopSize: " + enc);
        c5.stop();
        p.destroy();

        // 3) password-protected server is reported clearly
        p = server(45903, "pw");
        Events ev3 = new Events();
        RfbClient c3 = new RfbClient("127.0.0.1", 45903, ev3);
        c3.start();
        check(ev3.closed.await(5, TimeUnit.SECONDS), "auth-required server closes the session");
        check(ev3.closeReason.contains("password"), "reason mentions password: " + ev3.closeReason);
        p.destroy();

        // 4) nothing listening
        Events ev4 = new Events();
        RfbClient c4 = new RfbClient("127.0.0.1", 45904, ev4);
        c4.start();
        check(ev4.closed.await(5, TimeUnit.SECONDS), "connection refused reported via onClosed: " + ev4.closeReason);

        System.out.println(failures == 0 ? "ALL TESTS PASSED" : failures + " FAILURE(S)");
        System.exit(failures == 0 ? 0 : 1);
    }
}
