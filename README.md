# Denial Mobile Emulator (unofficial)

Android app that runs the real **Denial Mobile** image (https://manual.denialwm.org/docs/install-on-a-phone/)
in QEMU and shows its screen inside the app. Not affiliated with the Denial project.

How it works: the app drives **Termux** (which runs QEMU + the bundled `denial-mobile-vm.sh`) and draws the
VM screen itself with a built-in VNC client (127.0.0.1:5901). Touch = mouse, "Keyboard" button = soft keyboard.

## Get the APK (no Android Studio needed)
1. Create a GitHub repository and upload this whole folder (keep the `.github` folder).
2. Open the **Actions** tab -> **Build APK** -> **Run workflow**.
3. When it finishes, download the artifact **DenialMobileEmulator-apk**, unzip it, install `DenialMobileEmulator.apk`.
   (Pushing a tag such as `v1.0` also publishes it under Releases.)

Phone only? In Termux: `pkg install git unzip`, `termux-setup-storage`, unzip this project, then
`git init && git add . && git commit -m init && git remote add origin <your repo URL> && git push -u origin main`
(use a GitHub personal access token as the password).

## First run
1. Install **Termux** from F-Droid or GitHub (not the Play Store).
2. In this app: **Copy Termux fix command**, open Termux, paste it, press Enter. Then tap **Allow Termux control**.
3. **Install QEMU**, then **Download Denial Mobile** (both open a Termux window; wait until they finish).
4. **Start emulator**. The screen opens when the VM is up.
5. In Android developer options enable "Disable child process restrictions" so the VM is not killed.

## Version 1.1: easy mode + VM kernel
* **Install + Start (automatic)** does everything that is still missing: QEMU, image, kernel, boot. The screen opens
  by itself when you come back to the app.
* The phone image has no kernel that works inside a VM. Run **Actions -> Build VM kernel -> Run workflow** once
  (~30-45 min, repo must be Public). The script then downloads `Image` from the release `kernel-v1` automatically.
  Or download `Image` yourself and put its path in the app's "Custom kernel" field.
* **Check status** prints a checklist and the next step.

## Version 1.2: Denial start fix
* In a VM, `denial.service` aborted (exit 134) because the phone image configures Denial for a phone GPU/CPU.
  The script now patches the image once (software GLES, no Vulkan, no phone CPU placement) and recreates the
  overlay. Boot output and service errors are forwarded to the screen and `serial.log`.
* `bash denial-mobile-vm.sh errors` prints the Denial/graphics related lines of the console log.

## Known limits
* No KVM on most phones: everything is emulated, so expect it to be slow.
* The phone image ships without a generic kernel. If **Start** fails, run **Diagnostics** and, if needed, set a
  custom ARM64 kernel path (virtio support built in) in the app.
* Untested on real hardware at the time of writing.

Built with help from Claude (Anthropic).

## Tests (plain JVM, no Android needed)
`cd tools/test && javac -d /tmp/t ../../app/src/main/java/org/denialemu/mobile/RfbClient.java RfbClientTest.java && java -cp /tmp/t RfbClientTest`
