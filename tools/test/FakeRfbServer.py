#!/usr/bin/env python3
"""Tiny fake QEMU-style VNC server used to test RfbClient on a plain JVM.
usage: FakeRfbServer.py PORT [password]"""
import socket, struct, sys

port = int(sys.argv[1])
want_password = len(sys.argv) > 2

def px(r, g, b):
    return bytes([b, g, r, 0])

def recv(c, n):
    buf = b""
    while len(buf) < n:
        d = c.recv(n - len(buf))
        if not d:
            raise EOFError
        buf += d
    return buf

def log(*a):
    print(*a, flush=True)

srv = socket.socket()
srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
srv.bind(("127.0.0.1", port))
srv.listen(1)
log("READY")
c, _ = srv.accept()
try:
    c.sendall(b"RFB 003.008\n")
    recv(c, 12)
    if want_password:
        c.sendall(bytes([1, 2]))          # only VNC auth offered
        recv(c, 1)
        log("CLOSED-AUTH")
        c.close()
        sys.exit(0)
    c.sendall(bytes([1, 1]))              # security: None
    recv(c, 1)
    c.sendall(struct.pack(">I", 0))       # SecurityResult OK
    recv(c, 1)                            # ClientInit
    name = b"QEMU test"
    pf = struct.pack(">BBBBHHHBBB3x", 32, 24, 0, 1, 255, 255, 255, 16, 8, 0)
    c.sendall(struct.pack(">HH", 8, 4) + pf + struct.pack(">I", len(name)) + name)
    requests = 0
    while True:
        t = recv(c, 1)[0]
        if t == 0:
            d = recv(c, 19)
            log("PF", d[3], d[4], d[5], d[6], d[13], d[14], d[15])   # bpp depth be tc rshift gshift bshift
        elif t == 2:
            _, n = struct.unpack(">BH", recv(c, 3))
            encs = struct.unpack(">" + "i" * n, recv(c, 4 * n))
            log("ENC", *encs)
        elif t == 3:
            inc, x, y, w, h = struct.unpack(">BHHHH", recv(c, 9))
            requests += 1
            log("REQ", inc, w, h)
            if requests == 1:
                data = b"".join(px(x * 10, y * 20, 200) for y in range(4) for x in range(8))
                c.sendall(struct.pack(">BxH", 0, 1) + struct.pack(">HHHHi", 0, 0, 8, 4, 0) + data)
            elif requests == 2:
                msg = struct.pack(">BxH", 0, 2)
                msg += struct.pack(">HHHHi", 0, 0, 4, 2, -223)              # DesktopSize -> 4x2
                msg += struct.pack(">HHHHi", 1, 1, 2, 1, 0) + px(255, 1, 2) * 2
                c.sendall(msg)
        elif t == 4:
            d = recv(c, 7)
            log("KEY", d[0], struct.unpack(">I", d[3:7])[0])
        elif t == 5:
            d = recv(c, 5)
            log("PTR", d[0], struct.unpack(">HH", d[1:5])[0], struct.unpack(">HH", d[1:5])[1])
except EOFError:
    log("CLOSED")
