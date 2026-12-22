#!/data/data/com.termux/files/usr/bin/bash
# denial-mobile-vm.sh — emulate Denial Mobile (the real phone image) in QEMU, from Termux.
#
# Source: https://manual.denialwm.org/docs/install-on-a-phone/
#   denial-mobile-<ver>.zip holds userdata.img (the Arch Linux ARM system with Denial, apps, Droidloom).
#   On a phone the kernel lives in a per-device boot image; QEMU has no such device, so this script
#   boots userdata.img directly (QEMU "virt" machine, 720x1440 virtio-gpu, VNC on localhost:5901).
#
# Usage:
#   bash denial-mobile-vm.sh setup     # install QEMU + tools
#   bash denial-mobile-vm.sh fetch     # download (2.4 GB), verify sha256, unpack, convert, inspect
#   bash denial-mobile-vm.sh boot      # start the VM      (then: VNC viewer -> localhost:5901)
#   bash denial-mobile-vm.sh log       # follow the console log
#   bash denial-mobile-vm.sh report    # print a diagnostic report (paste it to Claude if something fails)
#   bash denial-mobile-vm.sh stop | reset
#
# Needs ~12 GB free storage. Untested on the real image: the kernel is the big unknown
# (see "find_kernel"). Set KERNEL=/path/to/Image to use your own ARM64 kernel.

set -euo pipefail

DIR="${DENIAL_VM_DIR:-$HOME/denial-mobile-vm}"
VER="${DENIAL_MOBILE_VERSION:-2026.12.06}"
ZIP="denial-mobile-$VER.zip"
BASE_URL="${DENIAL_IMAGE_URL:-https://packages.denialwm.org/images}"
RAW="$DIR/system.raw"
OVERLAY="$DIR/overlay.qcow2"
PIDFILE="$DIR/qemu.pid"
SERIAL="$DIR/serial.log"

VM_CPUS="${VM_CPUS:-4}"
VM_RAM="${VM_RAM:-3072}"                   # MiB
VM_CPU_MODEL="${VM_CPU_MODEL:-cortex-a72}" # 'max' enables slow pointer-auth emulation; avoid
RES_X="${RES_X:-720}"
RES_Y="${RES_Y:-1440}"
VNC_DISPLAY="${VNC_DISPLAY:-1}"            # VNC port = 5900 + this
TB_SIZE="${TB_SIZE:-512}"                  # TCG translation cache, MiB
KERNEL_APPEND="${KERNEL_APPEND:-root=/dev/vda rw rootwait console=ttyAMA0 earlycon loglevel=6}"

die() { echo "error: $*" >&2; exit 1; }

write_helper() {
  mkdir -p "$DIR"
  cat > "$DIR/sparse2raw.py" <<'PY'
#!/usr/bin/env python3
"""Convert an Android sparse image (what fastboot flashes) to a raw image. No external tools needed.
Exit codes: 0 converted, 3 input is not a sparse image."""
import struct, sys

SPARSE_MAGIC = 0xED26FF3A
RAW, FILL, DONT_CARE, CRC32 = 0xCAC1, 0xCAC2, 0xCAC3, 0xCAC4
BUF = 8 << 20

def convert(src, dst):
    with open(src, "rb") as f:
        hdr = f.read(28)
        if len(hdr) < 28:
            return 3
        magic, major, minor, fhs, chs, blk, tblks, tchunks, _crc = struct.unpack("<IHHHHIIII", hdr)
        if magic != SPARSE_MAGIC:
            return 3
        if fhs > 28:
            f.seek(fhs - 28, 1)
        with open(dst, "wb") as o:
            for _ in range(tchunks):
                ch = f.read(12)
                if len(ch) < 12:
                    raise SystemExit("truncated sparse image")
                ctype, _r, csz, _tsz = struct.unpack("<HHII", ch)
                if chs > 12:
                    f.seek(chs - 12, 1)
                n = csz * blk
                if ctype == RAW:
                    left = n
                    while left:
                        buf = f.read(min(left, BUF))
                        if not buf:
                            raise SystemExit("truncated RAW chunk")
                        o.write(buf)
                        left -= len(buf)
                elif ctype == FILL:
                    pat = f.read(4)
                    if pat == b"\0\0\0\0":
                        o.seek(n, 1)
                    else:
                        block = pat * (BUF // 4)
                        left = n
                        while left:
                            take = min(left, len(block))
                            o.write(block[:take])
                            left -= take
                elif ctype == DONT_CARE:
                    o.seek(n, 1)
                elif ctype == CRC32:
                    f.read(4)
                else:
                    raise SystemExit("unknown chunk type 0x%04x" % ctype)
            o.truncate(tblks * blk)
    return 0

if __name__ == "__main__":
    sys.exit(convert(sys.argv[1], sys.argv[2]))
PY
}

setup() {
  mkdir -p "$DIR"
  pkg update -y
  pkg install -y qemu-system-aarch64-headless qemu-utils python wget unzip e2fsprogs file coreutils \
    || pkg install -y qemu-system-aarch64 qemu-utils python wget unzip e2fsprogs file coreutils
  write_helper
  echo "Setup done. Next: bash $0 fetch"
}

fetch() {
  mkdir -p "$DIR"; write_helper
  cd "$DIR"
  wget -c -O "$ZIP" "$BASE_URL/$ZIP"
  wget -q -O "$ZIP.sha256" "$BASE_URL/$ZIP.sha256" || echo "(no .sha256 file found; skipping zip check)"
  if [ -s "$ZIP.sha256" ]; then sha256sum -c "$ZIP.sha256"; fi
  unzip -o -q "$ZIP"
  local img
  img="$(find "$DIR" -name userdata.img | head -n1)"
  [ -n "$img" ] || die "userdata.img not found after unzip"
  local sums; sums="$(dirname "$img")/SHA256SUMS"
  if [ -f "$sums" ]; then (cd "$(dirname "$img")" && sha256sum -c SHA256SUMS); fi

  echo "Converting $img ..."
  rm -f "$RAW"
  if python "$DIR/sparse2raw.py" "$img" "$RAW"; then
    echo "converted sparse -> raw"
  else
    echo "image is already raw; linking"
    ln -sf "$img" "$RAW"
  fi
  rm -f "$OVERLAY"
  qemu-img create -f qcow2 -F raw -b "$RAW" "$OVERLAY" >/dev/null
  inspect
  echo "Next: bash $0 boot"
}

inspect() {
  [ -e "$RAW" ] || die "no image yet; run: bash $0 fetch"
  {
    echo "== file =="; file -L "$RAW" || true
    echo "== filesystem =="; dumpe2fs -h "$RAW" 2>&1 | grep -E 'Filesystem (volume name|features|state)|Block count|Block size' || echo "(not ext2/3/4)"
    echo "== / =="; debugfs -R 'ls /' "$RAW" 2>&1 | head -n 30 || true
    echo "== /boot =="; debugfs -R 'ls -l /boot' "$RAW" 2>&1 | head -n 30 || true
    echo "== /usr/lib/modules =="; debugfs -R 'ls /usr/lib/modules' "$RAW" 2>&1 | head -n 10 || true
    echo "== /etc/fstab =="; debugfs -R 'cat /etc/fstab' "$RAW" 2>&1 | head -n 20 || true
  } > "$DIR/inspect.txt" 2>&1
  cat "$DIR/inspect.txt"
}

# Kernel lookup order: $KERNEL, a cached copy, then common locations inside the image (ext4 only).
# Phone kernels normally live in the per-device boot image, so there may be none inside userdata.img.
find_kernel() {
  if [ -n "${KERNEL:-}" ]; then [ -r "$KERNEL" ] || die "KERNEL=$KERNEL not readable"; echo "$KERNEL"; return 0; fi
  if [ -s "$DIR/vm-kernel" ]; then echo "$DIR/vm-kernel"; return 0; fi
  [ -e "$RAW" ] || die "no image yet; run: bash $0 fetch"
  local cand v
  for cand in /boot/Image /boot/Image.gz /boot/vmlinuz-linux /boot/vmlinuz; do
    if debugfs -R "stat $cand" "$RAW" 2>/dev/null | grep -q '^Inode:'; then
      debugfs -R "dump $cand $DIR/vm-kernel" "$RAW" >/dev/null 2>&1 || true
      if [ -s "$DIR/vm-kernel" ]; then echo "$DIR/vm-kernel"; return 0; fi
    fi
  done
  for v in $(debugfs -R 'ls -p /usr/lib/modules' "$RAW" 2>/dev/null | awk -F/ 'NF>6 && $6!="" && $6!="." && $6!=".." {print $6}'); do
    if debugfs -R "stat /usr/lib/modules/$v/vmlinuz" "$RAW" 2>/dev/null | grep -q '^Inode:'; then
      debugfs -R "dump /usr/lib/modules/$v/vmlinuz $DIR/vm-kernel" "$RAW" >/dev/null 2>&1 || true
      if [ -s "$DIR/vm-kernel" ]; then echo "$DIR/vm-kernel"; return 0; fi
    fi
  done
  return 1
}

boot() {
  [ -e "$OVERLAY" ] || die "no disk yet; run: bash $0 fetch"
  if [ -f "$PIDFILE" ] && kill -0 "$(cat "$PIDFILE")" 2>/dev/null; then die "VM already running"; fi
  local kernel
  if ! kernel="$(find_kernel)"; then
    cat >&2 <<EOF
No kernel found inside userdata.img (phone kernels ship in the per-device boot image).
The VM needs an ARM64 kernel with virtio (PCI, block, net, GPU, input), ext4/f2fs and systemd support
built in. Provide one with:   KERNEL=/path/to/Image bash $0 boot
Run 'bash $0 report' and send the output to Claude to pick or build a suitable kernel.
EOF
    exit 2
  fi
  if command -v termux-wake-lock >/dev/null 2>&1; then termux-wake-lock || true; fi
  : > "$SERIAL"

  qemu-system-aarch64 \
    -machine virt -accel "tcg,thread=multi,tb-size=$TB_SIZE" -cpu "$VM_CPU_MODEL" \
    -smp "$VM_CPUS" -m "$VM_RAM" \
    -kernel "$kernel" -append "$KERNEL_APPEND" \
    -drive "file=$OVERLAY,if=none,id=hd0,format=qcow2,cache=writeback" -device virtio-blk-pci,drive=hd0 \
    -netdev user,id=n0 -device virtio-net-pci,netdev=n0 \
    -device "virtio-gpu-pci,xres=$RES_X,yres=$RES_Y" \
    -device qemu-xhci -device usb-kbd -device usb-tablet \
    -device virtio-rng-pci \
    -display none -vnc "127.0.0.1:$VNC_DISPLAY" \
    -serial "file:$SERIAL" \
    -pidfile "$PIDFILE" -daemonize

  echo "VM started with kernel: $kernel"
  echo "VNC viewer -> localhost:$((5900 + VNC_DISPLAY))   |   console log: bash $0 log"
  echo "First start shows Denial's setup (language, Wi-Fi, name, password...)."
}

stop() {
  [ -f "$PIDFILE" ] || { echo "not running"; return 0; }
  local pid; pid="$(cat "$PIDFILE")"
  kill "$pid" 2>/dev/null || true
  rm -f "$PIDFILE"
  echo "stopped (abrupt power-off; the system image itself is untouched, changes live in overlay.qcow2)"
}

reset() {
  stop || true
  [ -e "$RAW" ] || die "no image yet; run: bash $0 fetch"
  rm -f "$OVERLAY"
  qemu-img create -f qcow2 -F raw -b "$RAW" "$OVERLAY" >/dev/null
  echo "overlay reset: fresh install state"
}

report() {
  {
    echo "== denial-mobile-vm report =="
    echo "date: $(date -u +%FT%TZ)  version: $VER"
    echo "device: $(getprop ro.product.model 2>/dev/null || true) / android $(getprop ro.build.version.release 2>/dev/null || true)"
    echo "host arch: $(uname -m)"
    qemu-system-aarch64 --version 2>&1 | head -n1 || true
    echo "free space:"; df -h "$DIR" | tail -n1
    echo "kernel used: $(find_kernel 2>/dev/null || echo none)"
    echo; [ -f "$DIR/inspect.txt" ] && cat "$DIR/inspect.txt"
    echo; echo "== last 80 console lines =="; tail -n 80 "$SERIAL" 2>/dev/null || echo "(no log yet)"
  } 2>&1
}

main() {
  case "${1:-help}" in
    setup)   setup ;;
    fetch)   fetch ;;
    inspect) inspect ;;
    boot)    boot ;;
    stop)    stop ;;
    reset)   reset ;;
    log)     tail -f "$SERIAL" ;;
    report)  report ;;
    *)       sed -n '2,20p' "$0" ;;
  esac
}

if [ "${BASH_SOURCE[0]}" = "$0" ]; then main "$@"; fi
