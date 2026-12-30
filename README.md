# ID4 Studio for Android

[Français](README.fr.md) · [Sources](SOURCES.md) · [Tests and limits](EVIDENCE.md)

**[Download ID4 Studio Lab · Beta 2 · Android 11+ APK](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/lab-v0.1.0-beta.2/ID4-Studio-Lab-0.1.0-beta.2.apk)**

Read-only diagnostics and archive inspection for [Kordoff / Cars Done’s CarPlay and Android Auto project](https://github.com/cars-done/NBT-EVO-ID4-AACP). No vehicle files are modified. No head unit software is bundled.

Lab has its own package, `org.id4.studio.lab`. [Beta 1](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/tag/v0.1.0-beta.1) can stay installed. If you have an older Lab build signed with a different key, export your reports and uninstall only Lab before changing signers. Lab beta 2 has a one-time test certificate and no self-update. Check the [certificate and SHA-256](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/tag/lab-v0.1.0-beta.2) before installing.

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
</p>

*App screens from the [Robolectric Android tests](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/runs/52770112775) with no vehicle connected.*

## If SSH is already authorized

Confirm your unit is NBT Evo with iDrive 4. In **Guided diagnostic**, check prerequisites. Stop without existing root authorization and an independently trusted OpenSSH SHA256 fingerprint. The greeting check contacts 169.254.199.99 port 22 only and sends no credentials. A reply does not establish identity.

**Read via Ethernet** pins the host key before authentication, checks QNX, ID4 paths, firmware, decoder, ACP, available disk space and the presence of the two plugin folders where supported. The session closes afterwards. Failed logins may be recorded by the unit. Do not keep retrying. Each method generates a separate report. Save it before leaving.

The [Bavarian website](https://ssh.bavarian-aa.uk/) is available in the browser on request. [OSBimmer](https://osbimmer.com/about/) says the code is private. The client and its external service have not been audited here. ID4 Studio neither integrates nor controls them and cannot change SSH availability.

## Modules

In **Modules**, open the [Cars Done release](https://github.com/cars-done/NBT-EVO-ID4-AACP/releases/tag/v1.7.2-beta), then select the original `NBT-Evo-ID4-1.7.2-beta-manual.zip`. The app checks size, SHA-256, all 26 paths and file hashes, including 18 plugin files and both manifests. It removes the temporary copy. Nothing is extracted or executed.

**Vehicle installation is locked.** Even a matching ZIP and NBTevo_E15413A cannot prove HWEL, memory, directory permissions, binary behavior or QNX recovery after interruption. No physical validation. This project does not modify firmware, bootloader, FSC, OEM licenses or driving settings.

## Build

Use JDK 17, Gradle 8.10.2, Android SDK 35 and build tools 35.0.0. Run `sh checks/run.sh` then `gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug`. [CI](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/workflows/android.yml) also verifies the upstream ZIP. Recovery and failure injection remain Linux-only tests. See [signing](SIGNING.md).

## Credits and terms

Read-only logic adapted from [installer/headunit.py](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/installer/headunit.py), Copyright (C) 2026 Kordoff @ Cars Done. Changes here include Kotlin/Java Android UI, strict host pinning, narrower checks and compatibility reporting. Android project source is distributed under [GPL-3.0-only](upstream/LICENSE-GPL-3.0.txt), without warranty. No Cars Done branding assets are used.

Upstream Android Auto and menu components remain under [PolyForm Noncommercial 1.0.0](upstream/LICENSE.md). CarPlay and the installer are GPLv3. Other components have separate terms. Read the original [notices](upstream/NOTICE.md) and [third-party licenses](upstream/THIRD-PARTY-LICENSES.txt). Keep them with any permitted redistribution. This project grants no additional rights over upstream packages.
