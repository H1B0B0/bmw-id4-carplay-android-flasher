# ID4 Studio for Android

[Français](README.fr.md) · [Android builds](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/workflows/android.yml)

**Read-only prototype. No vehicle installation, removal, backup or recovery is available.** This project explores replacing the laptop with an Android phone for [Kordoff / Cars Done’s NBT Evo ID4 project](https://github.com/cars-done/NBT-EVO-ID4-AACP). Only CarPlay and Android Auto are in the catalog. No BMW firmware, bootloader, FSC, driving settings or OEM licenses are touched. No affiliation with the manufacturers.

## Try it without a car

Open **Offline demo**. Cancel an installation, simulate a network loss, then undo the interrupted operation. Try installing, removing and restoring. Each change needs confirmation. The disk, files and backup are fictional and disappear when the activity is recreated. The demo never opens a socket.

On the main screen, select the unmodified `NBT-Evo-ID4-1.7.2-beta-manual.zip` from the [upstream release](https://github.com/cars-done/NBT-EVO-ID4-AACP/releases/tag/v1.7.2-beta). The app reads up to 128 MiB using the Android document picker. It compares all bytes against the publisher’s SHA-256, without extracting or running anything.

```
48e5e56c31e22937bc0c421a8cbdf399b0e7732d78e187a47f5b5f64e947fdf5
```

A match identifies that archive. It cannot certify its behavior or the hardware. No payload is bundled. There is no automatic update to 1.7.3-beta.

## Read-only identification

Use only with permission, parked with stable power. Start with an isolated bench. Android 11+, USB host support, a USB-C Ethernet adapter and an ENET–OBD cable are required. The unit must **already** provide authorized root SSH. Obtain its OpenSSH SHA256 fingerprint independently from a trusted record. Stop if unavailable. The app does not open SSH access or trust first use.

1. Use a dedicated Ethernet link with one IPv4 link-local address in 169.254.0.0/16, a direct route and no default route. The phone must have a different address from the unit. Android adapter and static addressing support varies. The app cannot configure it.
2. Enter the verified fingerprint and root password, then choose **Read via Ethernet**. Only 169.254.199.99 port 22 is attempted, on a single matching Ethernet network. No discovery, Wi-Fi or cellular fallback. The password is not saved. A failed authentication can still be logged by the unit.
3. The app requires QNX, root, OMAP ID4 paths, video decoder, Apple chip path and exactly `NBTevo_E15413A`. These checks identify a candidate only. Harman HW2.3, RAM and the exact DAB HWEL remain unverified. Unknown results and missing evidence keep installation blocked.

On failure, stop and check the adapter, address, fingerprint and authorization independently. Never weaken SSH checks. There are no vehicle changes to undo from this build. If another tool left an incomplete installation, preserve its backups and consult its [recovery instructions](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/v1.7.2-beta/INSTALL.md) before deleting or replacing anything. Demo recovery cannot repair a vehicle.

## Build and evidence

Use JDK 17, Gradle 8.10.2, Android SDK 35 and build tools 35.0.0. From the repository root run

```sh
sh checks/run.sh
gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug
```

The JVM checks cover rejection and simulated recovery. Robolectric launches the activity and tests the demo. Successful CI uploads a debug APK under **id4-read-only-debug**. No phone, Ethernet adapter or physical head unit has been validated. See [engineering notes](EVIDENCE.md) for what remains.

## Credits and terms

Read-only logic adapted from [installer/headunit.py](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/installer/headunit.py), Copyright (C) 2026 Kordoff @ Cars Done. Changes here include Kotlin/Java Android UI, strict host pinning, narrower checks and an isolated simulator. Android project source is distributed under [GPL-3.0-only](upstream/LICENSE-GPL-3.0.txt), without warranty. No Cars Done branding assets are used.

Upstream Android Auto and menu components remain under [PolyForm Noncommercial 1.0.0](upstream/LICENSE.md). CarPlay and the installer are GPLv3. Other components have separate terms. Read the original [notices](upstream/NOTICE.md) and [third-party licenses](upstream/THIRD-PARTY-LICENSES.txt). Keep them with any permitted redistribution. This project grants no additional rights over upstream packages.
