# NBT Studio for Android

**[Download NBT Studio Lab for Android 11+](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases)** · [Français](README.fr.md)

Choose Lab beta 6 or newer from the releases page when available. Beta 5 is the first Lab release signed with the project's long-term key. Install beta 6 or newer over beta 5. If you have Lab beta 2, 3 or 4, export your reports first and uninstall that Lab build once before moving to the long-term signing key. Compare the APK's SHA-256 and signing certificate with the values on the release page. [Signing and migration](SIGNING.md)

The launcher is **NBT Studio**. Android still identifies the app as `org.id4.studio.lab`. The release files retain the names `ID4-Studio-Lab-<version>.apk` and `ID4-Studio-Sources.tar`.

NBT Studio provides read-only ENET diagnostics, an offline package catalog and a simulation for Classic NBT. Vehicle activation and flashing are unavailable for all four profiles.

## Identify your head unit

Without a cable, tap **Enter the iDrive version** and copy only the software code from the iDrive **Version** screen, such as `NBT_A12345Z` or `NBTevo_A12345Z`. Then select the interface displayed on the head unit, or **Unsure**. You can also use **Read a local report** to open an original v2 compatibility report. An Evo software code identifies the family. The iDrive 4, 5 or 6 choice is based on the interface you report seeing. If the information is missing or conflicts, review the result before selecting a package.

### Direct ENET diagnostics

1. While parked with stable power and the owner's permission, connect the USB host phone to a USB-C Ethernet adapter and a dedicated ENET–OBD cable. Keep Ethernet tethering off.
2. On the home screen, tap **Check Ethernet on this phone**. This optional check reads Android's network state. No messages are sent to the vehicle. Discovery requires a direct Ethernet route and a link-local IPv4 address in `169.254.x.x/16`. If Ethernet is visible without suitable IPv4, use the offline version entry. A local route alone does not confirm a gateway.
3. On the home screen tap **Identify without SSH → Check adapter without SSH**. If a profile is already selected, use **About → Open ENET diagnostics**. Tap **Find the gateway** and authorize one identification request on the dedicated link. Review the suggested address from a single valid response, or enter an address you have already verified. Tap **Confirm and read**.
4. Choose **View profile** to use the result immediately, or **Export compatibility report** to preview and save a v2 report to a location you choose. A failed IPv4 check can be recorded as `NO_IPV4`. Review the report before sharing. Keep VINs, credentials, network addresses and raw logs out of public issues.

ENET reads the reported head-unit family and, for recognized Evo, the available software version. The response is unauthenticated. The report keeps the diagnostic observation separate from your interface selection. The exact HWEL, installed RAM and active interface still need confirmation.

The new Lab launcher no longer offers the previous SSH guide.

## Profiles and packages

| Profile | Available in Lab |
| --- | --- |
| **Classic NBT (HU_NBT)** | **Check a local NBT ZIP** compares the raw file's size and SHA-256 against the [valinet Python ZIP, release 154](https://github.com/valinet/nbt-aacp/releases/tag/v2026.12.25.154-0d6c4616). The ZIP is supplied separately and the check neither extracts nor runs it. **Simulate a flash** runs three scenarios with synthetic data in memory. |
| **NBT Evo · iDrive 4** | **Inspect the Evo ID4 package** verifies the intact [Kordoff / Cars Done 1.7.2-beta archive](https://github.com/cars-done/NBT-EVO-ID4-AACP/releases/tag/v1.7.2-beta) bundled with the app. **View selected files** previews 9 files for Android Auto, or 16 with **Include Apple CarPlay** enabled. |
| **NBT Evo · iDrive 5** | Dedicated profile. Lab has yet to verify a suitable package. |
| **NBT Evo · iDrive 6** | Android Auto reference for the Toyota Supra J29. No package is bundled for this profile. |

The Evo ID4 check covers the archive size, SHA-256, paths and hashes of all 26 files. The preview excludes the two optional USB Wi-Fi adapter files. CarPlay uses the shared Android Auto folder. The upstream installation guide describes Bluetooth audio and calls even when Android Auto is connected by USB. [Cars Done documentation](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/INSTALL.md)

<p>
  <img src="docs/nbt-home.png" height="402" alt="NBT Studio home showing the Ethernet check and offline identification">
  <img src="docs/nbt-classic.png" height="402" alt="Classic NBT profile showing local ZIP verification and simulation">
  <img src="docs/nbt-bench.png" height="402" alt="Classic NBT simulation showing the three scenario results">
</p>

## Tests and limits

The Classic NBT simulation exercises a complete cycle with backup and restore, journal recovery after an interruption, and refusal to continue with a damaged backup. It uses synthetic values in memory. The Android tests cover profile selection, package inspection and ENET with synthetic responses. Separate host tests exercise file transfers over loopback and backup and rollback on synthetic files, including the 9- and 16-file Evo ID4 selections.

These checks leave real iDrive execution, hardware compatibility, audio, video and recovery after a QNX storage power cut unverified. A matching archive or a recognized software code provides diagnostic context only. [Test evidence](EVIDENCE.md) · [Qualification criteria (French)](QUALIFICATION.md)

## Build

Use JDK 17, Gradle 8.10.2, Android SDK 35 and Build Tools 35.0.0. Get the [corresponding source bundle and upstream ZIP](OFFLINE.md). Run the following commands.

```sh
sh checks/embed.sh /path/to/NBT-Evo-ID4-1.7.2-beta-manual.zip
gradle --no-daemon :app:testLabUnitTest :app:assembleLab
```

The [Android workflow](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/workflows/android.yml) also verifies the embedded archive. The [Linux host validation](BANC.md) runs outside the APK. Each release provides `ID4-Studio-Sources.tar` and its checksum. [Source inventory](SOURCES.md)

## Credits and terms

Read-only logic adapted from [installer/headunit.py](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/installer/headunit.py), Copyright © 2026 Kordoff @ Cars Done. Changes include the Kotlin/Java Android interface, narrower checks and compatibility reporting. Android project source is distributed under [GPL-3.0-only](upstream/LICENSE-GPL-3.0.txt), without warranty. No Cars Done branding assets are used.

Distribution is noncommercial. The intact Cars Done archive is bundled as a separate work. Its Android Auto and menu components remain under [PolyForm Noncommercial 1.0.0](upstream/LICENSE.md). CarPlay and the installer are GPLv3. Code from FAAD2 is copyright © Nero AG, www.nero.com. Keep the [original notices](upstream/NOTICE.md) and [third-party licenses](upstream/THIRD-PARTY-LICENSES.txt) with any permitted redistribution.
