# NBT Studio for Android

**[NBT Studio Lab releases for Android 11+](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases)** · [Français](README.fr.md)

From Lab beta 5 onwards, install updates over your previous version. If you have Lab beta 2, 3 or 4, export your reports first and uninstall that Lab build once before moving to the long-term signing key. Compare the APK's SHA-256 and signing certificate with the values on the release page. [Signing and migration](SIGNING.md)

The launcher is **NBT Studio**. Android still identifies the app as `org.id4.studio.lab`. The release files retain the names `ID4-Studio-Lab-<version>.apk` and `ID4-Studio-Sources.tar`.

If beta 14 reported `NET_ETH_LOCAL_VALIDATED`, tap **Connect** in beta 15. Android validated Ethernet without advertising Internet access on that interface. Studio now checks that the private address matches, the /24 route is direct and the socket is pinned to the cable, even with mobile data active on a separate network. This local check sends no packets.

In the report, `LOCAL_ROUTE_VERIFIED` with `route=true` confirms the route on the phone. `ENET_UNKNOWN` means the head unit remains unidentified. Gateway discovery stays disabled on this network. `CABLE_ROUTE` indicates a missing or unsuitable route and `PIN_FAILED` means the interface pin failed. Captive portals and validated Internet on the cable still stop the check. Diagnostics do not test SSH. Vehicle writes and activation remain disabled.

In beta 16, **Connect** checks for a private address again if the automatic Android Ethernet request times out after 25 seconds. This catches tethering that starts after the initial two seconds, even if Android never exposes it as an available network. Studio makes no second automatic request.

If Android reports an interrupted or temporarily unavailable interface binding (`EINTR` or `EAGAIN`), Studio closes the socket and retries only the local check on the same cable for up to 20 seconds. Persistent temporary errors result in `PIN_TIMEOUT`. Permission denial (`PIN_DENIED`), unsupported options (`PIN_UNSUPPORTED`), unverifiable interface identity (`PIN_INTERFACE`) and unavailable socket descriptors (`PIN_DESCRIPTOR`) stop the check immediately. Unclassified failures remain `PIN_FAILED`. Discovery and head unit reads are never replayed.

## Identify your head unit

Without a cable, tap **Enter the iDrive version** and copy only the software code from the iDrive **Version** screen, such as `NBT_A12345Z` or `NBTevo_A12345Z`. Then select the interface displayed on the head unit, or **Unsure**. You can also use **Read a local report** to open an original v2 compatibility report. An Evo software code identifies the family. The iDrive 4, 5 or 6 choice is based on the interface you report seeing. If the information is missing or conflicts, review the result before selecting a package.

If ENET identifies a classic NBT, `firmware` can still be empty. Enter the code shown on the iDrive screen, then tap **View profile** and **Export with screen reference**. The v2 report retains the original diagnostic and stores the entered code in `screenReference`. A standalone entry uses `SCREEN_ONLY`. It cannot verify connectivity or compatibility. Annotated reports require beta 13 or later.

### Diagnostics with Ethernet tethering

1. While parked with the owner's permission, close other diagnostic apps and connect the dedicated ENET–OBD cable using the USB-C Ethernet adapter. Turn Wi-Fi off and enable Ethernet tethering. Airplane mode is optional.
2. Tap **Connect**. Studio checks for a single cable on a private `/24` within `10.0.0.0/8`, `172.16.0.0/12` or `192.168.0.0/16`. When mobile data is also active or Android does not expose a network for the tethered interface, Studio requires the system to pin each socket to the cable. The check stops on refusal or ambiguity. Export the compatibility report to see the reason.
3. Approve a single discovery request. If one gateway responds on this cable, confirm the read. No manual address is required. Restore your usual settings after the test.

An older report with `ROUTE` and `OTHER_NETWORK` means the Android network check stopped before gateway discovery. That code alone cannot pinpoint the cause. Starting with beta 13, `networkDetail` identifies the failed check, such as `NET_METADATA` for missing Android network details or `NET_MOBILE_ROUTE` when a mobile route points to another interface. Interface names and addresses stay on the phone. Use beta 13 or later to open reports with these new details.

The local destination check cannot confirm vehicle presence. ENET model identification works without SSH. Tests used Android emulator loopback and simulated networks. Phone and vehicle compatibility still require confirmation.

### Direct ENET diagnostics without tethering

1. While parked with stable power and the owner's permission, connect the USB host phone to a USB-C Ethernet adapter and a dedicated ENET–OBD cable. Keep Ethernet tethering off.
2. On the home screen, tap **Check direct Ethernet without tethering**. This optional check reads Android's network state. No messages are sent to the vehicle. Discovery requires a direct Ethernet route and a link-local IPv4 address in `169.254.x.x/16`. If Ethernet is visible without suitable IPv4, use the offline version entry. A local route alone does not confirm a gateway.
3. On the home screen tap **Direct Ethernet without tethering · Options → Check adapter without SSH**. If a profile is already selected, use **About → Open ENET diagnostics**. If Android drops the link, tap **Request Ethernet from Android**. When offered, **Settings with Ethernet held (up to 2 min)** opens Android settings and keeps the request active temporarily. Studio checks the local link on your return.
4. On a suitable link, tap **Find the gateway** and authorize one identification request. Review the suggested address from a single valid response, or enter an address you have already verified. Tap **Confirm and read**.
5. Choose **View profile** to use the result immediately, or **Export compatibility report** to preview and save a v2 report to a location you choose. Direct mode distinguishes a missing IPv4 address (`NO_IPV4`), an unexpected range (`IPV4_WRONG_RANGE`) and an incorrect prefix (`IPV4_WRONG_PREFIX`). Review the report before sharing. Keep VINs, credentials, network addresses and raw logs out of public issues.

ENET reads the reported head-unit family and, for recognized Evo, the available software version. The response is unauthenticated. The report keeps the diagnostic observation separate from your interface selection. The exact HWEL, installed RAM and active interface still need confirmation.

The new Lab launcher no longer offers the previous SSH guide.

## Profiles and package management

Open the identified profile and choose **Manage package**. Each profile accepts only its reference archive. For a ZIP already on your phone, **Import local ZIP** works offline and checks the exact file size and SHA-256 before keeping a private copy.

| Profile | Package and scope |
| --- | --- |
| **Classic NBT (HU_NBT)** | Import the [original valinet Python ZIP, release 154](https://github.com/valinet/nbt-aacp/releases/tag/v2026.12.25.154-0d6c4616), or choose **Download from GitHub** and confirm the 5.7 MB download over Wi-Fi or mobile data with Ethernet disconnected. The download sends no diagnostics. Lab reads the verified ZIP index and lists the Android Auto and CarPlay components it finds. |
| **NBT Evo · iDrive 4** | Choose **Use included package** to make a local copy of the intact [Cars Done 1.7.2-beta archive](https://github.com/cars-done/NBT-EVO-ID4-AACP/releases/tag/v1.7.2-beta). The archive check verifies size, SHA-256, paths and hashes of all 26 files. The existing preview lists 9 Android Auto files, or 16 with CarPlay. The two optional USB Wi-Fi adapter files stay outside this selection. |
| **NBT Evo · iDrive 5** | Import the reference ZIP for [st1ng / CarPlay Advanced 1.5.3](https://github.com/st1ng/nbtevo-carplay-advanced/releases/tag/v1.5.3). The upstream options require existing CarPlay and a supported interface. |
| **NBT Evo · iDrive 6** | Import the reference ZIP for [Sq00ky / NBT-AAD 1.9.134](https://github.com/Sq00ky/Supra-iDrive6-Android-Auto/releases/tag/v1.9.134). This is the Android Auto plugin ZIP. The upstream project requires existing CarPlay and separate components, with reports on the Supra J29 and some BMW models. |

Use **Back up package** to keep a second verified ZIP copy in the app. Once the backup is verified, **Remove local copy** deletes the active copy. **Restore package** restores it from the verified backup. Uninstalling the app deletes both copies. These actions affect only ZIP files on the phone and require no vehicle connection or restart.

If the exact software code matches a published positive report, the profile shows whether it covers Android Auto, CarPlay or both. The index covers **19 distinct Classic NBT versions**. Beta 8 expands the NBT Evo ID4 index from four to **seven versions**. Results can vary between vehicles with the same version. [Classic NBT reports](https://github.com/valinet/nbt-aacp/blob/8335a3a701dc3208a65b350b2723714e38d8bf9a/docs/COMPATIBILITY.md#all-reports-by-car) · [Evo ID4 reports](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/6bd263e0c9ea4a02de4010b08c1ca7ca34ef78d6/README.md#reports)

### Prepare local files

Open a profile and select **Prepare local files → Prepare on this device**. The app includes the ID4 ZIP. Other profiles require importing or restoring their reference ZIP in **Manage package**. Each profile has its own private Android folder. Reopening the screen verifies the files again.

| Profile | Prepared files | Bytes |
|---|---:|---:|
| Classic NBT application files | 15 | 9,570,613 |
| Evo ID4 Android Auto and CarPlay without USB Wi-Fi | 13 | 3,186,309 |
| Evo ID5 standard CarPlay Advanced menu | 5 | 212,840 |
| Evo ID6 Android Auto plugin | 5 | 314,415 |

**Remove prepared files** requires confirmation and leaves the original ZIP and its backup intact. Preparation runs no components and writes no head unit installation markers. Vehicle installation remains unavailable. [Scope and checks](BANC.md#préparation-persistante)

### Test component copy

After verifying the ZIP in **Manage package**, tap **Test component copy**. For Evo ID4, the package screen uses the combined selection. Open **Inspect the Evo ID4 package** to test the Android Auto selection, or select **Include Apple CarPlay** to test the combined selection there.

The app copies the selected bytes into a single non-executable file in its private cache. It checks each component’s size and SHA-256 and verifies the native files’ little-endian ELF32 headers. It checks a second copy, removes the test file, restores it by renaming the second copy and reads it back before cleaning up. The displayed SHA-256 covers the concatenated bytes in plan order. [Test scope](BANC.md#essai-de-copie-dans-le-cache-android)

| Selection | Files | Bytes | ELF32 headers |
| --- | ---: | ---: | --- |
| Classic NBT · valinet v154 | 8 of the 43 files checked by the manifest | 8,570,832 | 4 x86 |
| Evo ID4 · Android Auto | 9 | 1,392,804 | 2 ARM |
| Evo ID4 · Android Auto and CarPlay | 16 | 3,186,336 | 4 ARM |
| Evo ID5 · standard CarPlay Advanced menu | 5 | 212,840 | 1 ARM |
| Evo ID6 · NBT-AAD Android Auto plugin | 5 | 314,415 | 1 ARM |

The test runs offline in the phone’s cache. Vehicle backups, QNX installation, license compliance and hardware compatibility are outside its scope.

### Other Lab features

- **Classic NBT.** The v154 manifest verifies 43 package files individually. Keys and certificates are excluded from the individual checks. Under **Manage package**, **Test local A/B rollback** uses a synthetic ZIP in slot A and the verified v154 ZIP in slot B in the private cache. On expiry, the trial returns to A. After confirmation and reopening, B remains selected.
- **NBT Evo ID4.** The preview calculates the space needed for the selection and lists the offline bench prerequisites. Evo family, ID4 interface, video decoder, Bluetooth, destination state, free space and an independent backup still need confirmation. The CarPlay selection also requires the Apple chip. The preview takes no hardware measurements.
- **NBT Evo ID5 and ID6.** After verifying the reference archive, the inventory lists 92 CarPlay Advanced project files for ID5 and 5 NBT-AAD plugin files for ID6. These checks cover files in the ZIP.
- **Passive USB diagnostics.** In **Check direct Ethernet without tethering**, when Android shows no Ethernet network or has not obtained IPv4, NBT Studio reads USB descriptors Android already enumerated to look for a network adapter. This check sends no messages to the head unit.
- **Optional NBT Manager panel.** NBTFoundry’s companion is offered for Classic NBT, which the companion lists as experimental, and Evo ID6. After confirmation, NBT Studio opens the installed app if its signing certificate matches the Google Play build, or opens its Play listing if the app is absent. NBT Studio sends no report or vehicle data and initiates no pairing.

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
gradle --no-daemon :modules:test :app:testLabUnitTest :app:assembleLab
```

The module and Android Lab tests cover archive validation, local backup and restore, and rejection of unsuitable download networks or redirects. Set `NBT_CLASSIC_ZIP` to the path of a local copy of the original valinet v154 archive to also run the real-archive checks offline. For the offline Evo inventory checks, set `NBT_ID5_ZIP` and `NBT_ID6_ZIP` to the paths of the reference ZIPs in the table.

The [Android workflow](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/workflows/android.yml) also verifies the embedded archive. The [Linux host validation](BANC.md) runs outside the APK. Each release provides `ID4-Studio-Sources.tar` and its checksum. [Source inventory](SOURCES.md)

## Credits and terms

Read-only logic adapted from [installer/headunit.py](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/installer/headunit.py), Copyright © 2026 Kordoff @ Cars Done. Changes include the Kotlin/Java Android interface, narrower checks and compatibility reporting. Android project source is distributed under [GPL-3.0-only](upstream/LICENSE-GPL-3.0.txt), without warranty. No Cars Done branding assets are used.

Distribution is noncommercial. The intact Cars Done archive is bundled as a separate work. Its Android Auto and menu components remain under [PolyForm Noncommercial 1.0.0](upstream/LICENSE.md). CarPlay and the installer are GPLv3. Code from FAAD2 is copyright © Nero AG, www.nero.com. Keep the [original notices](upstream/NOTICE.md) and [third-party licenses](upstream/THIRD-PARTY-LICENSES.txt) with any permitted redistribution.
