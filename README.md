# ID4 Studio for Android

[Français](README.fr.md) · [Android builds](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/workflows/android.yml)

**Read-only prototype. No vehicle installation, removal, backup or recovery is available.** This project explores replacing the laptop with an Android phone for [Kordoff / Cars Done’s NBT Evo ID4 project](https://github.com/cars-done/NBT-EVO-ID4-AACP). Only CarPlay and Android Auto are in the catalog. No BMW firmware, bootloader, FSC, driving settings or OEM licenses are touched. No affiliation with the manufacturers.

**[Download beta 1 APK](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/v0.1.0-beta.1/ID4-Studio-v0.1.0-beta.1.apk)** · Android 11+ · [Notes and checksums](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/tag/v0.1.0-beta.1)

This diagnostic beta has a one-time signing key. Moving to an owner-signed build requires a manual reinstall after verifying its new certificate.

## ID4 Studio Lab · Five-minute check

**[Download ID4 Studio Lab for Android](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/runs/52768046270/artifacts/18248477040)** · Temporary GitHub artifact, sign-in required.

Lab installs alongside beta 1. Download **ID4-Studio-Lab.apk** in [Android Actions](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/workflows/android.yml) while signed into GitHub. Test signatures can change. Lab does not self-update.

- **Before leaving** · Obtain the authorized vehicle gateway IPv4 from a trusted report. This is distinct from the head unit SSH address. Do not guess. Without this address ENET identification is unavailable.
- **0–2 min** · Park with stable power. Use dedicated USB-C Ethernet and ENET–OBD. In **Identify without SSH**, check the adapter. Android may lack a link-local 169.254.x.x/16 address. Stop if no route is available. No automatic network changes.
- **2–3 min** · Confirm the gateway and consent to the targeted read. Only the radio system name and, for Evo, software version are requested. Replies may be unavailable. Evo alone cannot establish ID4 or HWEL. Classic NBT is excluded.
- **3–4 min** · Only follow the SSH guide with independent confirmation of Evo ID4, existing root authorization and a trusted fingerprint.
- **4–5 min** · Choose **Export compatibility report**, review and save the JSON. Null means unknown. Each diagnostic produces a separate report. No automatic submission. Review before public sharing. Disconnect after the session ends.

**All current configurations block installation.** Hardware variant, HWEL, memory, software behavior, folder permissions and physical backup and recovery still require evidence. A known software string is insufficient.

**Optional local plan** · Select the manual ZIP from home or after SSH. Lab checks all 26 entries including 18 plugin files. It keeps the ZIP privately and journals two virtual plugin states with a previous snapshot. Simulate a drop and choose **Open saved plan** after reopening. No binary execution or vehicle backup. Linux separately tests real directory moves. [Sources and limits](SOURCES.md).

## Guided diagnostic on main

This development flow is absent from the published beta 1. Tap **Guided diagnostic**, confirm the model and check the local route. At step 3, **About temporary access** optionally opens the official information page in the browser after confirmation. Use Back to return. No action runs on return.

With authorization and an independent fingerprint, **Authorized · Check SSH** reads only the start of the greeting at the fixed endpoint. A response does not prove identity. **Read via Ethernet** checks the host key before authentication, reads identification data and closes the session. Disconnecting does not revoke third-party access. No automatic activation, installation or vehicle writes. Any external integration would require an officially documented interface and authorization from its author.

## Published beta 1 · Nothing Phone check

**Before connecting anything**, check an existing service or identification report for your own head unit. Confirm NBT Evo with iDrive 4. Classic NBT is excluded. If uncertain, have a qualified technician confirm the part number and stay in the offline demo.

1. **0–1 min** · Park safely, maintain stable power and try **Offline demo** without a cable. The Cars Done ZIP is optional for diagnostics.
2. **1–3 min** · Connect the phone in USB host mode through a USB-C Ethernet adapter and ENET–OBD cable. Tap **Check adapter without SSH**. This only checks the phone’s local route. It cannot identify the car or verify the cable.
3. **3–4 min** · **Stop unless root SSH is already authorized and the fingerprint is independently verified.** Otherwise review the prerequisites below before **Read via Ethernet**. Do not keep retrying a refusal.

4. **4–5 min** · Note the result. After reading finishes, exit the app and unplug the cable. Stop after a missing route or refusal. No package, flash or third-party tool needed.

Share only the adapter model and route result, head unit family (NBT or NBT Evo ID4), firmware and HWEL/DAB if known, and authorization status (yes/no/unknown). Leave unknowns blank. No VIN, credentials, keys, fingerprints, raw logs or unredacted pictures. ID4 alone cannot establish compatibility.

### If SSH is not already authorized

ID4 Studio does not grant access. Ask the owner or responsible technician to confirm authorization, existing root SSH availability and the host fingerprint through an independent channel. Never share credentials here. Stop if any prerequisite is missing.

The [official Bavarian client site, Android section](https://ssh.bavarian-aa.uk/) lists Android 0.2.3 and describes temporary access until reboot. One [428i owner running E15413A](https://github.com/cars-done/NBT-EVO-ID4-AACP/discussions/9) reported using it. That report cannot establish compatibility elsewhere. [OSBimmer](https://osbimmer.com/about/) says its code is not public. Neither the client nor its reported external signing service has been audited here. ID4 Studio neither bundles nor contacts them. This reference is not an activation recommendation.

## Lab and updates

The [Linux lab](EVIDENCE.md) uses temporary files and tests recovery after simulated disconnection and process death. Physical testing is required for QNX permissions, compatibility, binary behavior and hardware recovery. The lab is excluded from the APK.

**Check for updates** contacts GitHub on demand when SSH is idle and no demo recovery is pending. Beta users can receive previews or stable releases. Stable users only see stable releases. Confirm the download and then the Android installer. A different signing certificate blocks the update. Check the [official releases](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases) and [signing notes](SIGNING.md) if verification fails.

## Try it without a car

Open **Offline demo**. Cancel an installation, simulate a network loss, then undo the interrupted operation. Try installing, removing and restoring. Each change needs confirmation. The disk, files and backup are fictional and disappear when the activity is recreated. The demo never opens a socket.

On the main screen, select the unmodified `NBT-Evo-ID4-1.7.2-beta-manual.zip` from the [upstream release](https://github.com/cars-done/NBT-EVO-ID4-AACP/releases/tag/v1.7.2-beta). Beta 1 reads up to 128 MiB using the Android document picker. It compares all bytes against the publisher’s SHA-256, without extracting or running anything.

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

The JVM checks cover rejection and simulated recovery. Robolectric launches the activity and tests the demo. Successful CI uploads a debug APK under **ID4-Studio-Lab.apk**. No phone, Ethernet adapter or physical head unit has been validated. See [engineering notes](EVIDENCE.md) for what remains.

## Credits and terms

Read-only logic adapted from [installer/headunit.py](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/installer/headunit.py), Copyright (C) 2026 Kordoff @ Cars Done. Changes here include Kotlin/Java Android UI, strict host pinning, narrower checks and an isolated simulator. Android project source is distributed under [GPL-3.0-only](upstream/LICENSE-GPL-3.0.txt), without warranty. No Cars Done branding assets are used.

Upstream Android Auto and menu components remain under [PolyForm Noncommercial 1.0.0](upstream/LICENSE.md). CarPlay and the installer are GPLv3. Other components have separate terms. Read the original [notices](upstream/NOTICE.md) and [third-party licenses](upstream/THIRD-PARTY-LICENSES.txt). Keep them with any permitted redistribution. This project grants no additional rights over upstream packages.
