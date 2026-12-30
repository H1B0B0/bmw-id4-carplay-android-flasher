# ID4 Studio for Android

[Français](README.fr.md) · [Sources](SOURCES.md) · [Tests and limits](EVIDENCE.md)

**[Download ID4 Studio Lab · Beta 4 · Android 11+ APK](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/lab-v0.1.0-beta.4/ID4-Studio-Lab-0.1.0-beta.4.apk)**

Read-only diagnostics and on-device preparation for [Kordoff / Cars Done’s Android Auto project with optional CarPlay](https://github.com/cars-done/NBT-EVO-ID4-AACP). No vehicle files are modified. The intact module archive is included in the APK as an independent work. Noncommercial distribution.

Lab has its own package, `org.id4.studio.lab`. [Beta 1](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/tag/v0.1.0-beta.1) can stay installed. **If Lab beta 2 or 3 is already installed**, export your reports and uninstall only ID4 Studio Lab before installing beta 4. Lab beta 4 has a one-time test certificate and no self-update. Check the [certificate and SHA-256](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/tag/lab-v0.1.0-beta.4) before installing.

**Report v2** distinguishes the reported family and observed ID4 paths from the active interface. A full software version may be reported even if subsequent audio or video checks fail. HWEL and the active HMI version remain unknown. The Android app has no installation, backup or rollback implementation for vehicles. See [qualification criteria in French](QUALIFICATION.md) and [test boundaries](EVIDENCE.md#qualification-of-the-diagnostic-path).

**Upcoming Lab updates.** Keep beta 4 until the first owner-signed Lab is published. That transition requires one last reinstall. Subsequent Lab updates require the same signing key and a higher version code. [Owner setup and migration](SIGNING.md).

## Before getting into the car

From the first launch, even in airplane mode, tap **Prepare Android Auto** or **Modules**. Checks run on the phone without an account, ZIP picker or additional download. Keep **Include Apple CarPlay** off to view the Android Auto plan alone.

## Five-minute check

1. **Park and maintain stable power.** With the owner’s permission, connect the USB host phone to a USB-C Ethernet adapter and a dedicated ENET–OBD cable. Do not use shared networks.
2. **Vehicle → Identify without SSH → Check adapter without SSH.** Stop without a direct Ethernet route and a link-local 169.254.x.x/16 address. No network reconfiguration or tethering by the app.
3. **Find the gateway.** Authorize a single identification request on the isolated link. A reply may include the VIN and MAC address. Those fields are neither extracted nor kept. Only one valid response suggests an address. Review it before **Confirm and read**. Alternatively enter a previously verified gateway address. Do not guess.
4. **Read the result.** Classic NBT is unsupported. An Evo response cannot prove ID4. If ambiguous, leave the status unknown. Note the version displayed by iDrive or an existing service report. Redact personal details from any photograph.
5. **Export compatibility report.** Review the preview and choose an Android destination. Unknown fields are `null`. No issue, email or submission is sent. GitHub is public. Do not attach a VIN, credentials, fingerprint, network address or raw logs.

ENET identification does not require SSH or a ZIP. It requests the system name and, for recognized Evo, software version only. The data is unauthenticated and may be unavailable. Transport tests use synthetic responses.

[Optional issue template](.github/ISSUE_TEMPLATE/compatibility.yml) for a reviewed, anonymized report.

<p>
  <img src="docs/vehicle-en-night.png" height="402" alt="Material 3 home screen on a small display in dark mode">
  <img src="docs/vehicle-fr.png" height="402" alt="French home screen in light mode">
  <img src="docs/modules-fr.png" height="402" alt="Offline catalog with Android Auto selected and optional CarPlay">
</p>

*App screens from the [Robolectric Android tests](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/runs/52773577149) with no vehicle connected.*

## If SSH is already authorized

Confirm your unit is NBT Evo with iDrive 4. In **Guided diagnostic**, check prerequisites. Stop without existing root authorization and an independently trusted OpenSSH SHA256 fingerprint. The greeting check contacts 169.254.199.99 port 22 only and sends no credentials. A reply does not establish identity.

**Read via Ethernet** pins the host key before authentication, checks QNX, ID4 paths, firmware, decoder, ACP, available disk space and the presence of the two plugin folders where supported. The session closes afterwards. Failed logins may be recorded by the unit. Do not keep retrying. Each method generates a separate report. Save it before leaving.

The [Bavarian website](https://ssh.bavarian-aa.uk/) is available in the browser on request. [OSBimmer](https://osbimmer.com/about/) says the code is private. The client and its external service have not been audited here. ID4 Studio neither integrates nor controls them and cannot change SSH availability.

## Modules

Beta 4 bundles the [original Kordoff / Cars Done archive](https://github.com/cars-done/NBT-EVO-ID4-AACP/releases/tag/v1.7.2-beta). The phone checks the 3,171,886-byte size, SHA-256, paths and hashes of all 26 files, including the 18 module files and both manifests. Each visit to **Modules** rechecks the archive, then deletes the temporary copy. No upstream software is executed. The catalog works without contacting the publisher.

**View selected files** lists nine Android Auto files, or 16 with CarPlay. The two optional USB Wi-Fi adapter files stay outside this plan. Selection is local and never modifies the ZIP. [Kordoff’s guide](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/INSTALL.md) notes that Android Auto uses Bluetooth for audio and calls even on USB. CarPlay depends on the shared Android Auto folder.

**Vehicle installation is locked.** Even a matching ZIP and NBTevo_E15413A cannot prove HWEL, memory, directory permissions, binary behavior or QNX recovery after interruption. No physical validation. This project does not modify firmware, bootloader, FSC, OEM licenses or driving settings.

## Future idea

A read-only temperature module could show separate engine oil and coolant temperatures in °C, subject to reliable documented measurements. Missing or stale readings would be unavailable. This version does not query any engine controller or modify any iDrive menu.

## Build

Use JDK 17, Gradle 8.10.2, Android SDK 35 and build tools 35.0.0. Get the [source bundle and included ZIP](OFFLINE.md). Run `sh checks/embed.sh /path/to/NBT-Evo-ID4-1.7.2-beta-manual.zip` then `gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug`. [CI](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/workflows/android.yml) also verifies the upstream ZIP. [Loopback SSH/SFTP and recovery tests](EVIDENCE.md#host-only-ssh-and-recovery-tests) run on Linux outside the APK. See [signing](SIGNING.md).

[Corresponding sources for beta 4](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/lab-v0.1.0-beta.4/ID4-Studio-Sources.tar)

## Credits and terms

Read-only logic adapted from [installer/headunit.py](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/installer/headunit.py), Copyright (C) 2026 Kordoff @ Cars Done. Changes here include Kotlin/Java Android UI, strict host pinning, narrower checks and compatibility reporting. Android project source is distributed under [GPL-3.0-only](upstream/LICENSE-GPL-3.0.txt), without warranty. No Cars Done branding assets are used.

Upstream Android Auto and menu components remain under [PolyForm Noncommercial 1.0.0](upstream/LICENSE.md). CarPlay and the installer are GPLv3. Other components have separate terms. Read the original [notices](upstream/NOTICE.md) and [third-party licenses](upstream/THIRD-PARTY-LICENSES.txt). Keep them with any permitted redistribution. This project grants no additional rights over upstream packages.
