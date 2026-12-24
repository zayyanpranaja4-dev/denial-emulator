# Denial Emulator (unofficial)

Android app that runs the real **Denial Mobile** image (https://manual.denialwm.org/docs/install-on-a-phone/)
in QEMU through Termux and shows the VM screen inside the app (built-in VNC viewer).
Not affiliated with the Denial project.

## One-time setup of the repository (signing key)
1. GitHub repo -> **Settings -> Secrets and variables -> Actions -> New repository secret**.
2. Name: `SIGNING_PASSPHRASE`, value: any long random text (keep a copy somewhere safe).
3. Push to `main`. The workflow creates a permanent signing key, stores it **encrypted** in
   `signing/keystore.enc`, builds the APK and publishes release `v<versionName>`.
   Because the workflow commits that key file, run `git pull --rebase origin main` before your next push.

## Releasing a new version
Raise `versionName` / `versionCode` in `app/build.gradle`, edit `RELEASE_NOTES.md`, push. The app of every
user shows an Update / Ignore pop-up and installs the new APK over the old one.

## First run on the phone
1. Install Termux (F-Droid or GitHub, not the Play Store).
2. Open the app and follow the Setup card: allow control, paste the copied line into Termux, then
   **Install & start**. The VM kernel comes from the `Build VM kernel` workflow (run it once; repo must be public).

## Settings
Gear icon: theme (dark / light / system, AMOLED), accent colour, language, CPU/RAM/resolution, custom kernel,
Termux link test, updates.

## Tests (plain JVM)
`tools/test/` has a fake VNC server and a client test; the palette and version helpers are pure Java.
