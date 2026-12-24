Denial Emulator v2.0 (unofficial)

What's new
- Completely redesigned app in a Material 3 Expressive style: hero status card, setup checklist, quick actions, wavy progress and a glowing neon logo.
- Dark (default, pure black) and light mode, plus a custom accent colour (presets, hue slider or hex code). Default accent: neon blue.
- Settings (top-right gear): appearance, language (English / Indonesian), virtual machine (CPU cores, RAM, resolution, kernel), Termux link and updates.
- Guided "connect Termux" step: the one line that must be pasted into Termux is copied for you, and the app tests the connection by itself.
- In-app updates: the app checks GitHub Releases and shows an Update / Ignore pop-up. Updates install over the old version, no uninstall needed (from v2.0 on).
- New app icon.
- Boot diagnostics: the VM now logs why the Denial session does not start (run "bash denial-mobile-vm.sh diag" in Termux, about 2-5 minutes after the VM starts).

Upgrading from v1.x
- Uninstall the old version one last time: v2.0 is signed with a new permanent key. Later updates will install in place.

Requirements
- Android 8.0 or newer
- Termux from F-Droid or GitHub (not the Play Store)
- About 12 GB of free storage

Known limitations
- Early release, not widely tested. Most phones have no KVM for apps, so everything is emulated and slow.
- Getting the Denial shell to appear on screen is still experimental.

Not affiliated with the Denial project.
Denial Mobile documentation: https://manual.denialwm.org/docs/install-on-a-phone/
