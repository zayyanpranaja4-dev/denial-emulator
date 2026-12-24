#!/data/data/com.termux/files/usr/bin/bash
# denial-mobile-vm.sh (v3.2) — emulate Denial Mobile (the real phone image) in QEMU, from Termux.
#
# Source: https://manual.denialwm.org/docs/install-on-a-phone/
#   denial-mobile-<ver>.zip holds userdata.img (the Arch Linux ARM system with Denial, apps, Droidloom).
#   Phone kernels live in per-device boot images, so this script boots userdata.img with a generic ARM64
#   "VM kernel" (built by the "Build VM kernel" workflow of this project) in a QEMU "virt" machine.
#
# Usage:
#   bash denial-mobile-vm.sh up        # EASY MODE: does everything that is still missing, then starts the VM
#   bash denial-mobile-vm.sh doctor    # checklist + what to do next
#   bash denial-mobile-vm.sh setup|fetch|kernel|boot|stop|reset|log|errors|diag|report|clean
#
# Needs ~12 GB free storage. VNC display: localhost:5901 (the app shows it for you).
# Override the kernel with: KERNEL=/path/to/Image bash denial-mobile-vm.sh boot

set -euo pipefail

DIR="${DENIAL_VM_DIR:-$HOME/denial-mobile-vm}"
VER="${DENIAL_MOBILE_VERSION:-2026.12.06}"
ZIP="denial-mobile-$VER.zip"
BASE_URL="${DENIAL_IMAGE_URL:-https://packages.denialwm.org/images}"
KERNEL_REPO="${DENIAL_KERNEL_REPO:-zayyanpranaja4-dev/denial-emulator}"
KERNEL_URL="${KERNEL_URL:-https://github.com/$KERNEL_REPO/releases/download/kernel-v1/Image}"
RAW="$DIR/system.raw"
OVERLAY="$DIR/overlay.qcow2"
PIDFILE="$DIR/qemu.pid"
SERIAL="$DIR/serial.log"
VMFIX_MARK="$DIR/.vmfix-v3"

VM_CPUS="${VM_CPUS:-4}"
VM_RAM="${VM_RAM:-3072}"                   # MiB
VM_CPU_MODEL="${VM_CPU_MODEL:-cortex-a72}" # 'max' enables slow pointer-auth emulation; avoid
RES_X="${RES_X:-540}"
RES_Y="${RES_Y:-1080}"
VNC_DISPLAY="${VNC_DISPLAY:-1}"            # VNC port = 5900 + this
VNC_PORT=$((5900 + VNC_DISPLAY))
TB_SIZE="${TB_SIZE:-512}"                  # TCG translation cache, MiB
# fstab=no: ignore the phone's /etc/fstab (its partitions do not exist in a VM).
# forward_to_kmsg: service output (e.g. why denial.service crashes) ends up in serial.log and on screen.
KERNEL_APPEND="${KERNEL_APPEND:-root=/dev/vda rw rootwait console=tty0 console=ttyAMA0 consoleblank=0 loglevel=7 fstab=no systemd.journald.forward_to_kmsg=1 systemd.journald.max_level_kmsg=info systemd.setenv=LIBGL_ALWAYS_SOFTWARE=1 systemd.setenv=DENIAL_NO_VULKAN=1}"

if [ -n "${KERNEL:-}" ]; then KERNEL="${KERNEL/#\~/$HOME}"; fi

say() { printf '%s\n' "$*"; }
die() { printf 'error: %s\n' "$*" >&2; exit 1; }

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

# ---- small checks ---------------------------------------------------------------

tools_ok() {
  local c
  for c in qemu-system-aarch64 qemu-img python wget unzip debugfs; do
    command -v "$c" >/dev/null 2>&1 || return 1
  done
  return 0
}

port_open() { (exec 3<>"/dev/tcp/127.0.0.1/$1") 2>/dev/null; }

vm_running() { [ -f "$PIDFILE" ] && kill -0 "$(cat "$PIDFILE")" 2>/dev/null; }

avail_gb() { df -Pk "$1" 2>/dev/null | awk 'NR==2 {print int($4/1048576)}'; }

# ---- setup -------------------------------------------------------------------------

setup() {
  mkdir -p "$DIR"; write_helper
  local i ok=0
  for i in 1 2 3 4 5; do
    if pkg update -y; then ok=1; break; fi
    say "pkg update failed (attempt $i/5). Termux picks a random mirror each time; retrying..."
    sleep 4
  done
  [ "$ok" = 1 ] || die "pkg update keeps failing. Run 'termux-change-repo', choose Mirrors in Asia, then retry."
  pkg upgrade -y || true
  ok=0
  for i in 1 2 3; do
    if pkg install -y qemu-system-aarch64-headless qemu-utils python wget unzip e2fsprogs file coreutils \
       || pkg install -y qemu-system-aarch64 qemu-utils python wget unzip e2fsprogs file coreutils; then
      ok=1; break
    fi
    say "install failed (attempt $i/3); retrying..."
    sleep 4
  done
  [ "$ok" = 1 ] || die "could not install QEMU. If you see 'lock', close other Termux sessions and retry."
  tools_ok || die "QEMU installed but some tools are missing. Run: bash $0 doctor"
  say "Setup done."
}

# ---- image ---------------------------------------------------------------------------

inspect_to_file() {
  {
    echo "== file =="; file -L "$RAW" || true
    echo "== filesystem =="; dumpe2fs -h "$RAW" 2>&1 | grep -E 'Filesystem (volume name|features|state)|Block count|Block size' || echo "(not ext2/3/4)"
    echo "== / =="; debugfs -R 'ls /' "$RAW" 2>&1 | head -n 30 || true
    echo "== /boot =="; debugfs -R 'ls -l /boot' "$RAW" 2>&1 | head -n 30 || true
    echo "== /usr/lib/modules =="; debugfs -R 'ls /usr/lib/modules' "$RAW" 2>&1 | head -n 10 || true
    echo "== /etc/fstab =="; debugfs -R 'cat /etc/fstab' "$RAW" 2>&1 | head -n 20 || true
  } > "$DIR/inspect.txt" 2>&1
}

inspect() {
  [ -e "$RAW" ] || die "no image yet; run: bash $0 fetch"
  inspect_to_file
  cat "$DIR/inspect.txt"
}

fetch() {
  mkdir -p "$DIR"; write_helper
  tools_ok || die "tools missing; run: bash $0 setup"
  local free; free="$(avail_gb "$DIR")"
  if [ -n "$free" ] && [ "$free" -lt 8 ]; then
    say "WARNING: only ${free} GB free; about 10-12 GB are needed. Free some space if this fails."
  fi
  cd "$DIR"
  wget -c -O "$ZIP" "$BASE_URL/$ZIP"
  wget -q -O "$ZIP.sha256" "$BASE_URL/$ZIP.sha256" || say "(no .sha256 file found; skipping zip check)"
  if [ -s "$ZIP.sha256" ]; then sha256sum -c "$ZIP.sha256"; fi
  unzip -o -q "$ZIP"
  local img
  img="$(find "$DIR" -name userdata.img | head -n1)"
  [ -n "$img" ] || die "userdata.img not found after unzip"
  local sums; sums="$(dirname "$img")/SHA256SUMS"
  if [ -f "$sums" ]; then (cd "$(dirname "$img")" && sha256sum -c SHA256SUMS); fi

  say "Converting $img ..."
  rm -f "$RAW"
  local rc=0
  python "$DIR/sparse2raw.py" "$img" "$RAW" || rc=$?
  case "$rc" in
    0) say "converted sparse -> raw"; rm -f "$img" ;;   # the raw copy replaces the original (saves space)
    3) say "image is already raw; linking"; ln -sf "$img" "$RAW" ;;
    *) die "image conversion failed (code $rc)" ;;
  esac
  rm -f "$OVERLAY" "$VMFIX_MARK"
  qemu-img create -f qcow2 -F raw -b "$RAW" "$OVERLAY" >/dev/null
  inspect_to_file
  say "Image ready."
}

# ---- kernel ---------------------------------------------------------------------------

download_kernel() {
  say "Downloading the VM kernel from $KERNEL_URL" >&2
  rm -f "$DIR/vm-kernel.part"
  if wget -q --show-progress -O "$DIR/vm-kernel.part" "$KERNEL_URL" && [ -s "$DIR/vm-kernel.part" ]; then
    mv "$DIR/vm-kernel.part" "$DIR/vm-kernel"
    return 0
  fi
  rm -f "$DIR/vm-kernel.part"
  say "Could not download the VM kernel (is the GitHub repo public, and has 'Build VM kernel' finished?)." >&2
  return 1
}

# Last resort: a kernel stored inside the image itself (ext4 only). Phone kernels usually will not boot in QEMU.
extract_image_kernel() {
  [ -e "$RAW" ] || return 1
  local cand v
  rm -f "$DIR/image-kernel"
  for cand in /boot/Image /boot/Image.gz /boot/vmlinuz-linux /boot/vmlinuz; do
    if debugfs -R "stat $cand" "$RAW" 2>/dev/null | grep -q '^Inode:'; then
      debugfs -R "dump $cand $DIR/image-kernel" "$RAW" >/dev/null 2>&1 || true
      if [ -s "$DIR/image-kernel" ]; then return 0; fi
    fi
  done
  for v in $(debugfs -R 'ls -p /usr/lib/modules' "$RAW" 2>/dev/null | awk -F/ 'NF>6 && $6!="" && $6!="." && $6!=".." {print $6}'); do
    if debugfs -R "stat /usr/lib/modules/$v/vmlinuz" "$RAW" 2>/dev/null | grep -q '^Inode:'; then
      debugfs -R "dump /usr/lib/modules/$v/vmlinuz $DIR/image-kernel" "$RAW" >/dev/null 2>&1 || true
      if [ -s "$DIR/image-kernel" ]; then return 0; fi
    fi
  done
  rm -f "$DIR/image-kernel"
  return 1
}

# Order: $KERNEL, cached VM kernel, download (if $1=1), kernel found inside the image.
resolve_kernel() {
  if [ -n "${KERNEL:-}" ]; then
    [ -r "$KERNEL" ] || { say "KERNEL=$KERNEL is not readable" >&2; return 1; }
    echo "$KERNEL"; return 0
  fi
  if [ -s "$DIR/vm-kernel" ]; then echo "$DIR/vm-kernel"; return 0; fi
  if [ "${1:-0}" = 1 ] && download_kernel; then echo "$DIR/vm-kernel"; return 0; fi
  if extract_image_kernel; then echo "$DIR/image-kernel"; return 0; fi
  return 1
}

kernel() {
  mkdir -p "$DIR"
  download_kernel && say "Kernel saved: $DIR/vm-kernel" || die "kernel download failed"
}

no_kernel_help() {
  cat >&2 <<EOF

No usable kernel yet. The phone image has none that works in a VM, so this project builds one:
  1. On GitHub, open your repo -> Actions -> "Build VM kernel" -> Run workflow (takes ~30-45 min).
  2. When it finishes, run again:  bash $0 up
     (the kernel is downloaded automatically; the repo must be Public)
Or download the "Image" file from the repo's Releases page and use:
  KERNEL=~/storage/downloads/Image bash $0 boot
EOF
}

# ---- boot ---------------------------------------------------------------------------------


# ---- VM fixes inside the image ---------------------------------------------------------------
# The phone image configures Denial for a phone GPU/CPU. In a VM, denial.service aborted (status 134), so we
# force software GLES and switch off the phone CPU placement. Applied to the base image with debugfs, then
# the overlay is recreated (the overlay depends on the base image, so it must be rebuilt after a patch).
apply_vmfix() {
  [ -e "$RAW" ] || return 1
  if vm_running; then say "stop the VM first: bash $0 stop" >&2; return 1; fi
  local w="$DIR/vmfix"
  rm -rf "$w"; mkdir -p "$w"
  debugfs -R "dump /etc/denial/session.conf $w/session.conf" "$RAW" >/dev/null 2>&1 || : > "$w/session.conf"
  if [ -s "$w/session.conf" ]; then sed -i '/^# --- Denial Mobile Emulator VM overrides ---$/,$d' "$w/session.conf"; fi
  cat >> "$w/session.conf" <<'CONF'
# --- Denial Mobile Emulator VM overrides ---
LIBGL_ALWAYS_SOFTWARE=1
DENIAL_NO_VULKAN=1
CONF
  cat > "$w/zz-vm.conf" <<'CONF'
[Service]
Environment=DENIAL_CPU_PLACEMENT=0
Environment=DENIAL_RENDER_AHEAD=0
Environment=DENIAL_NO_VULKAN=1
Environment=LIBGL_ALWAYS_SOFTWARE=1
CONF
  cat > "$w/denial-diag.sh" <<'DIAG'
#!/bin/sh
# Denial Mobile Emulator: explain why denial.service is not up, a few times after boot.
for delay in 90 200 400 800; do
  sleep "$delay"
  echo "=== DENIAL-DIAG uptime=$(cut -d' ' -f1 /proc/uptime) ==="
  systemctl show denial.service -p ActiveState -p SubState -p NRestarts -p ExecMainStatus -p User 2>&1
  journalctl -b -u denial.service --no-pager -n 40 -o cat 2>&1 | tail -n 40
  U=$(systemctl show denial.service -p User --value 2>/dev/null)
  if [ -n "$U" ] && command -v denial-session >/dev/null 2>&1; then
    echo "--- denial-session --check as $U ---"
    timeout 60 runuser -u "$U" -- denial-session --check 2>&1 | head -n 40
  fi
  echo "--- devices ---"
  ls -l /dev/dri /dev/input /dev/fb0 /dev/tty1 2>&1 | head -n 30
  for c in /sys/class/drm/card*-*; do
    [ -e "$c/status" ] && echo "$c: $(cat "$c/status") $(head -n1 "$c/modes" 2>/dev/null)"
  done
  echo "--- udev / seat ---"
  for n in /dev/dri/card0 /dev/dri/renderD128; do
    [ -e "$n" ] && udevadm info -q property -n "$n" 2>&1 | grep -E 'DEVNAME|ID_SEAT|TAGS|ID_PATH|DRIVER'
  done
  loginctl seat-status seat0 --no-pager 2>&1 | head -n 40
  loginctl list-sessions --no-legend 2>&1 | head -n 5
  free -m | sed -n '1,2p'
done
DIAG
  cat > "$w/denial-diag.service" <<'UNIT'
[Unit]
Description=Denial Mobile Emulator diagnostics
After=multi-user.target

[Service]
Type=simple
ExecStart=/bin/sh /usr/local/bin/denial-diag.sh
StandardOutput=journal+console
StandardError=journal+console

[Install]
WantedBy=multi-user.target
UNIT
  {
    echo "rm /etc/denial/session.conf"
    echo "write $w/session.conf /etc/denial/session.conf"
    echo "set_inode_field /etc/denial/session.conf mode 0100644"
    echo "mkdir /etc/systemd"
    echo "mkdir /etc/systemd/system"
    echo "mkdir /etc/systemd/system/denial.service.d"
    echo "rm /etc/systemd/system/denial.service.d/zz-vm.conf"
    echo "write $w/zz-vm.conf /etc/systemd/system/denial.service.d/zz-vm.conf"
    echo "set_inode_field /etc/systemd/system/denial.service.d/zz-vm.conf mode 0100644"
    echo "mkdir /usr/local"
    echo "mkdir /usr/local/bin"
    echo "rm /usr/local/bin/denial-diag.sh"
    echo "write $w/denial-diag.sh /usr/local/bin/denial-diag.sh"
    echo "set_inode_field /usr/local/bin/denial-diag.sh mode 0100755"
    echo "rm /etc/systemd/system/denial-diag.service"
    echo "write $w/denial-diag.service /etc/systemd/system/denial-diag.service"
    echo "set_inode_field /etc/systemd/system/denial-diag.service mode 0100644"
    echo "mkdir /etc/systemd/system/multi-user.target.wants"
    echo "rm /etc/systemd/system/multi-user.target.wants/denial-diag.service"
    echo "symlink /etc/systemd/system/multi-user.target.wants/denial-diag.service /etc/systemd/system/denial-diag.service"
  } > "$w/cmds"
  debugfs -w -f "$w/cmds" "$RAW" > "$w/debugfs.log" 2>&1 || true
  if debugfs -R "cat /etc/systemd/system/denial.service.d/zz-vm.conf" "$RAW" 2>/dev/null | grep -q 'DENIAL_CPU_PLACEMENT=0' \
     && debugfs -R "cat /etc/denial/session.conf" "$RAW" 2>/dev/null | grep -q '^DENIAL_NO_VULKAN=1' \
     && debugfs -R "stat /etc/systemd/system/multi-user.target.wants/denial-diag.service" "$RAW" 2>/dev/null | grep -q 'symlink'; then
    say "Checking the patched image (can take a minute)..."
    e2fsck -fy "$RAW" >/dev/null 2>&1 || true
    rm -f "$OVERLAY"
    qemu-img create -f qcow2 -F raw -b "$RAW" "$OVERLAY" >/dev/null
    touch "$VMFIX_MARK"
    say "VM fix applied to the image (fresh start state)."
    return 0
  fi
  say "WARNING: could not patch the image. Details: $w/debugfs.log" >&2
  tail -n 5 "$w/debugfs.log" >&2 || true
  return 1
}

diag() {
  say "== Denial diagnostics collected inside the VM (appear 1.5, 5, 12 and 25 minutes after boot) =="
  awk '/DENIAL-DIAG/{p=1} p' "$SERIAL" 2>/dev/null | tail -n 120 || true
  [ -s "$SERIAL" ] || say "(no log yet; is the VM running?)"
}

errors() {
  say "== lines about Denial / graphics in the console log =="
  grep -iE "denial|abort|panic|vulkan|EGL|GBM|flutter|wayland|segfault|core dumped|drm" "$SERIAL" 2>/dev/null | tail -n 60 \
    || say "(nothing yet; is the VM running? try: bash $0 log)"
}

DEVHELP=""
DEV_KNOWN=0
load_devices() {
  DEVHELP="$(qemu-system-aarch64 -device help 2>&1 || true)"
  if grep -q 'name "' <<<"$DEVHELP"; then DEV_KNOWN=1; else DEV_KNOWN=0; fi
}
has_dev() { [ "$DEV_KNOWN" = 0 ] || grep -q "name \"$1\"" <<<"$DEVHELP"; }

boot() {
  [ -e "$OVERLAY" ] || die "no disk yet; run: bash $0 fetch"
  if vm_running; then die "VM already running"; fi
  if [ ! -f "$VMFIX_MARK" ]; then apply_vmfix || say "WARNING: continuing without the VM fix." >&2; fi
  local kernel
  if ! kernel="$(resolve_kernel 1)"; then no_kernel_help; exit 2; fi

  load_devices
  local gpu input=()
  if has_dev virtio-gpu-pci; then gpu="virtio-gpu-pci,xres=$RES_X,yres=$RES_Y"
  elif has_dev VGA; then gpu="VGA"
  elif has_dev bochs-display; then gpu="bochs-display"
  else die "this QEMU build has no usable display device (virtio-gpu-pci / VGA)"; fi
  if has_dev virtio-keyboard-pci && has_dev virtio-tablet-pci; then
    input=(-device virtio-keyboard-pci -device virtio-tablet-pci)
  else
    input=(-device qemu-xhci -device usb-kbd -device usb-tablet)
  fi

  if command -v termux-wake-lock >/dev/null 2>&1; then termux-wake-lock || true; fi
  : > "$SERIAL"

  qemu-system-aarch64 \
    -machine virt -accel "tcg,thread=multi,tb-size=$TB_SIZE" -cpu "$VM_CPU_MODEL" \
    -smp "$VM_CPUS" -m "$VM_RAM" \
    -kernel "$kernel" -append "$KERNEL_APPEND" \
    -drive "file=$OVERLAY,if=none,id=hd0,format=qcow2,cache=writeback" -device virtio-blk-pci,drive=hd0 \
    -netdev user,id=n0 -device virtio-net-pci,netdev=n0 \
    -device "$gpu" \
    "${input[@]}" \
    -device virtio-rng-pci \
    -display none -vnc "127.0.0.1:$VNC_DISPLAY" \
    -serial "file:$SERIAL" \
    -pidfile "$PIDFILE" -daemonize

  say "VM started with kernel: $kernel"
  say "Screen: localhost:$VNC_PORT (the app opens it)  |  console log: bash $0 log"
}

wait_boot() {
  local i
  say "Waiting for the kernel to start (up to 90 s)..."
  for i in $(seq 1 45); do
    if grep -qE 'Kernel panic|VFS: Unable to mount|not syncing' "$SERIAL" 2>/dev/null; then
      say "Boot failed:"; tail -n 20 "$SERIAL"; return 1
    fi
    if grep -q 'Linux version' "$SERIAL" 2>/dev/null; then
      say "Kernel started. Under emulation Denial needs a few more minutes before the screen shows something."
      return 0
    fi
    if ! vm_running; then say "QEMU exited unexpectedly:"; tail -n 20 "$SERIAL" 2>/dev/null || true; return 1; fi
    sleep 2
  done
  say "No kernel output yet. Check: bash $0 log"
  return 1
}

up() {
  tools_ok || setup
  [ -e "$OVERLAY" ] || fetch
  if vm_running || port_open "$VNC_PORT"; then
    say "The emulator is already running. Open the screen from the app."
    return 0
  fi
  boot
  if ! wait_boot; then
    say ""; say "Run 'bash $0 report' and send the output to Claude."
    return 1
  fi
  say "Done. Go back to the app: the screen opens automatically."
}

stop() {
  [ -f "$PIDFILE" ] || { say "not running"; return 0; }
  local pid; pid="$(cat "$PIDFILE")"
  kill "$pid" 2>/dev/null || true
  rm -f "$PIDFILE"
  say "stopped (abrupt power-off; the system image is untouched, changes live in overlay.qcow2)"
}

reset() {
  stop || true
  [ -e "$RAW" ] || die "no image yet; run: bash $0 fetch"
  rm -f "$OVERLAY"
  qemu-img create -f qcow2 -F raw -b "$RAW" "$OVERLAY" >/dev/null
  say "overlay reset: fresh install state"
}

clean() {
  rm -f "$DIR/$ZIP" "$DIR/$ZIP.sha256"
  say "Removed the downloaded zip (the converted system image is kept)."
}

# ---- diagnostics -------------------------------------------------------------------------

doctor() {
  local ok="[OK]  " no="[--]  " next=""
  if tools_ok; then say "${ok}QEMU and tools installed"; else say "${no}QEMU/tools missing"; next="${next:-bash $0 setup}"; fi
  if [ -e "$RAW" ]; then say "${ok}Denial Mobile image ready"; else say "${no}image not ready (download/convert)"; next="${next:-bash $0 fetch}"; fi
  if [ -s "$DIR/vm-kernel" ]; then say "${ok}VM kernel present"
  elif [ -n "${KERNEL:-}" ] && [ -r "${KERNEL:-}" ]; then say "${ok}custom kernel: $KERNEL"
  else say "${no}VM kernel missing"; next="${next:-bash $0 kernel   (after the 'Build VM kernel' workflow finished)}"; fi
  if [ -f "$VMFIX_MARK" ]; then say "${ok}VM fix applied to the image"; else say "${no}VM fix not applied yet (done automatically on boot)"; fi
  if vm_running; then say "${ok}VM process running"; else say "${no}VM not running"; fi
  if port_open "$VNC_PORT"; then say "${ok}screen server answers on port $VNC_PORT"; else say "${no}nothing on port $VNC_PORT"; fi
  local free; free="$(avail_gb "$HOME")"
  say "free storage: ${free:-?} GB"
  [ -n "$next" ] && say "NEXT: $next" || say "NEXT: bash $0 up"
  return 0
}

report() {
  {
    echo "== denial-mobile-vm report (v2) =="
    echo "date: $(date -u +%FT%TZ)  version: $VER"
    echo "device: $(getprop ro.product.model 2>/dev/null || true) / android $(getprop ro.build.version.release 2>/dev/null || true)"
    echo "host arch: $(uname -m)"
    qemu-system-aarch64 --version 2>&1 | head -n1 || true
    doctor
    echo "kernel: $(resolve_kernel 0 2>/dev/null || echo none)"
    echo; [ -f "$DIR/inspect.txt" ] && cat "$DIR/inspect.txt"
    echo; echo "== last 80 console lines =="; tail -n 80 "$SERIAL" 2>/dev/null || echo "(no log yet)"
  } 2>&1
}

main() {
  case "${1:-help}" in
    up)      up ;;
    doctor)  doctor ;;
    setup)   setup ;;
    fetch)   fetch ;;
    inspect) inspect ;;
    kernel)  kernel ;;
    boot)    boot ;;
    stop)    stop ;;
    reset)   reset ;;
    clean)   clean ;;
    log)     tail -f "$SERIAL" ;;
    errors)  errors ;;
    diag)    diag ;;
    ping)    say "termux-link-ok" ;;
    version) say "denial-mobile-vm v3.2" ;;
    fixup)   stop || true; rm -f "$VMFIX_MARK"; apply_vmfix ;;
    report)  report ;;
    *)       sed -n '2,15p' "$0" ;;
  esac
}

if [ "${BASH_SOURCE[0]}" = "$0" ]; then main "$@"; fi
