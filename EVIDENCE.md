# Why vehicle writes are unavailable

Reviewed reference [v1.7.2-beta, 55ecde6](https://github.com/cars-done/NBT-EVO-ID4-AACP/tree/55ecde617c2fc496a0893a643c98ee1f75e1bea6). The publisher's manual ZIP digest is pinned in Catalog.java. [CI inventory](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/runs/52761957485) recorded [26 file digests](upstream/manual.sha256). Subsequent checks compare paths and individual hashes after validating the whole ZIP. See also [additional upstream GPL permissions](upstream/GPL-PERMISSIONS.md). Binary behavior has not been independently audited. A matching digest does not authorize deployment.

- [Positive 428i report](https://github.com/cars-done/NBT-EVO-ID4-AACP/discussions/9) and [Android Auto failure in a related project](https://github.com/kdrcoding/bmw-headunit-carplay/issues/8) are anecdotal, with different software contexts. The firmware string alone cannot identify HWEL.
- [NBTFoundry’s procedure](https://github.com/NBTFoundry/manager/blob/main/docs/in-car-procedure.md) is a transport reference only. Confirm Android routing and host key support on a controlled bench. No fallback to legacy algorithms or unverified keys.
- [Upstream installer](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/installer/headunit.py) reaches hu-jacinto over SSH. The OMAP writable root is /net/hu-omap/fs/sda1/opt/hmi/data/ID4/Plugins, corresponding to /var/opt/hmi/data/rw/Plugins on hu-omap. Only NbtAad4 and NbtCarPlay4 are in scope. The Windows package layout must not be assumed for the manual ZIP.

## Evidence required before adding any writer

1. Obtain a reproducible read-only hardware identifier and validate exact model, HWEL, memory, firmware, ACP, filesystem and available space against a tested bench configuration. There are currently zero approved configurations.
2. Review individual archive entries, scripts, permissions, hashes and license obligations. Reject extra paths, traversal, links, third-party modules and unowned targets. Preserve settings, logs and pending hotspot restoration (ap.bak). Require the upstream ownership marker .installed-by-nbt-aad and independent inventory verification before replacing existing folders.
3. Validate a durable backup and recovery journal bound to the same unit and key. Stage and read back bytes on the same filesystem. Test rename semantics and publish manifests last. Two separate directory renames are not a single atomic transaction.
4. Exercise every interruption point, including lost acknowledgements and phone process death, with explicit consent and verified restoration after reconnect. Verify removal preserves unrelated data. Until these tests pass, the Android SSH interface exposes only the fixed queries in Probe.java.


## Linux disk lab

Run `sh checks/run.sh` on Linux/JDK 17+ for inert fixtures or pass the absolute path to the original manual ZIP as the only argument. CI exercises the latter. The lab lives in checks/, outside Android source sets. The private temporary tree is removed when the parent test exits. A child JVM halts abruptly inside the transaction. Reopening the same directory models reconnection.

Only an empty pair or two pristine pinned folders are accepted. The archive check compares the outer digest and all 26 paths and hashes. Only the 18 entries under the two plugin folders are staged as regular files. The scripts and native programs never run. The lab checks the ownership marker, local owner/group, no links, exact content, directory modes 0755, programs 0755 and data 0644. Unexpected settings, logs, hotspot backup or other files inside those folders cause refusal. Unrelated siblings survive.

A file lock serializes transactions. A read-back verified backup precedes a checksummed journal bound to the fake unit UUID and inventory. Files and directories are synced. Folder moves use same-filesystem atomic rename. Both manifests are hidden before removal and published last on installation. There is no atomic pair rename. Pending operations converge back to the original state after confirmed recovery. A committed operation with lost acknowledgement returns its recorded result on replay. Sequence numbers reject stale requests.

The checks include insufficient simulated capacity, tampering, real missing source at second rename, mid-switch disconnects, interruption during undo and a killed child JVM. The lab retains transaction directories until test teardown. It cannot model sudden loss of device power, QNX storage guarantees, untrusted concurrent hardware writers or actual SSH reconnection. The journal checksum detects accidental corruption and is not a signature.

## Android diagnostic · beta 2

Lab beta 2 uses the separate package `org.id4.studio.lab`. The installation and failure-injection tests reside in checks/ only. Real Android operations are Ethernet inspection, a single opt-in HSFZ request with user-confirmed follow-up, pinned SSH diagnostics, report export and local ZIP verification. No phone, USB adapter or head unit was used for these tests.

The discovery parser requires one valid response within 1.6 seconds. It may return no suggestion on some gateways. An address or firmware string is not a trusted hardware profile. Compare the reported family against independent service documentation and never assume another car has the same hardware.

## Lab beta 2 release record

[Publication and tests](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/runs/52770944367) for [lab-v0.1.0-beta.2](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/tag/lab-v0.1.0-beta.2) at [c9e6af7](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/commit/c9e6af7214b52fd76fbe00b57e7db3183d1d5c07). This build passed 175 JVM checks, exercised 51 expected faults or refusals on disk and passed nine Android tests on each of the debug and standalone Lab variants. The Android tests use Robolectric. The physical Nothing Phone, USB-C adapter, cable and vehicle remain untested.

The publication job fetched the APK without authentication, compared it byte for byte with the signed output and verified the Android v3 signature. [Repeat the public checks](.github/workflows/verify-beta.yml) on either diagnostic release with read-only permissions. The one-time signing job has been retired from main.

- Android 11+, `org.id4.studio.lab`, version `0.1.0-beta.2-lab`, code `100002`
- [APK](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/lab-v0.1.0-beta.2/ID4-Studio-Lab-0.1.0-beta.2.apk) · 10,510,933 bytes · [checksum](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/lab-v0.1.0-beta.2/ID4-Studio-Lab-0.1.0-beta.2.apk.sha256)
- APK SHA-256 `c445ab056d0eea38e31e5a7dd3f3fc286d20f0e6d83b53e953844330d26974ac`
- Certificate SHA-256 `de6f229883480a98676df46c10227c2dc9e6df0fbf9d5a8333269f2988abd904`

## Lab beta 3 · Offline catalog

The APK includes the unmodified Cars Done manual ZIP, SHA-256 `48e5e56c31e22937bc0c421a8cbdf399b0e7732d78e187a47f5b5f64e947fdf5`, as an independent asset with [licensing and build instructions](OFFLINE.md). There is no catalog download, online lookup, picker, SSH operation, executable loading or vehicle transfer when opening Modules. Each opening verifies the packaged archive and all 26 entries before showing a local selection. Android Auto starts selected. The optional CarPlay selection adds six menu files plus the shared CarPlay program. The optional USB Wi-Fi adapter pair stays unselected. The plan is an inventory for review. It grants no installation permission.

The [catalog test build](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/runs/52773577149) verifies the APK asset hash, Android Auto selection, CarPlay toggle and persistence, truncated and altered input, interrupted reads, temporary cleanup, and a fresh verification after reopening. The screenshots are Robolectric renders. This is software-only evidence.

[Published Lab beta 3](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/tag/lab-v0.1.0-beta.3) at [03afa2c](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/commit/03afa2c4079a23d5abd27e4a7908893325827829). The [publishing job](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/runs/52774207943) downloaded both public assets without credentials and compared their bytes with the build outputs. Eleven Android tests passed on each variant.

- Android 11+, `org.id4.studio.lab`, version `0.1.0-beta.3-lab`, code `100003`
- [APK](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/lab-v0.1.0-beta.3/ID4-Studio-Lab-0.1.0-beta.3.apk) · 13,652,651 bytes · [checksum](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/lab-v0.1.0-beta.3/ID4-Studio-Lab-0.1.0-beta.3.apk.sha256)
- APK SHA-256 `4c5745c6b3a3f962e287112cb91911f34e80eb581dfb2cc260875198550b1284`
- Certificate SHA-256 `eb088d2643d72497b8f4e380fdad574c2f3011c9f0002a70bcc746e2148d07db`
- [Accompanying source bundle](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/lab-v0.1.0-beta.3/ID4-Studio-Sources.tar) · SHA-256 `8e2c763ac4c64a9df5d09ce033e444f57c670cd595ce592ac4908e7270d1cf34`

## Host-only SSH and recovery tests

These post-release tests do not change the Lab beta 3 binary. The host test source set contains Apache MINA SSHD and Linux-only transaction classes. CI checks the APK DEX files for accidental inclusion. Run `gradle --no-daemon :app:testDebugUnitTest` on Linux after preparing the [offline package](OFFLINE.md). No BMW firmware, QNX files, real accounts or car connections are needed.

- The production Android `EthernetReader` and JSch client use a Robolectric network socket redirected exclusively to the ephemeral loopback server. The server answers only known read-only queries from synthetic Jacinto and OMAP data. A mismatched host key must prevent authentication. Failed authentication and an unapproved version must not change the application tree. A matching software string never authorizes installation.
- Test-only SFTP uses an isolated ID4 directory with 18 inert files. The client verifies content, UID, GID and modes on read-back. The disk engine runs locally in that directory. The tests cover interrupted upload, a closed connection after the first rename, a restarted local SSH server, a lost acknowledgement, idempotent replay, removal and restoration. Network failures at these points complement the separate per-step disk faults. No production SFTP installer is exposed.
- Independent POSIX checks compare the complete directory inventory, bytes, modes, numeric user and group. Refusals additionally compare inodes and timestamps. The [pinned archive CI run](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/runs/52775105919) exercised 16 restore interruptions, 16 no-change refusals and 68 tree comparisons. The suite does not establish QNX ACLs, power-loss behavior or recovery on a physical device.

[Emulator prerequisites and limits (French)](BANC.md). Available public simulator documentation targets other firmware profiles. A licensed QNX environment, authorized exact ID4 files and separate hardware tests remain necessary.

## Qualification of the diagnostic path

Lab beta 4 accepts a single full SSH software identifier, without treating prefixes such as `NBTevo_E15413A-test` as known versions. The report uses schema `id4-compatibility/2`. An ENET system name only suggests a family. Pinned SSH can establish the endpoint and presence of ID4 paths. Neither verifies the active HMI, its version, hardware element or RAM. No approved installation configuration exists.

The [Android entry-point run](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/runs/52778456369) tests the real Activity and EthernetReader. Only Android routing and system document delivery are substituted by Robolectric. Local TCP responses cover classic, unknown and Evo names. The Activity reads from a local SSH server, generates the report and compares its preview with the saved JSON bytes. A version with an unrecognized suffix remains unknown, and an ACP failure after the version read retains the observed software. All production results remain NO-GO and leave the synthetic installation tree unchanged.

The real APK asset and the two lists displayed by the Android UI are checked offline. Only the two verified **lists of names** reach a separate, test-only transaction engine. Synthetic fixtures with the same paths are used for the 9-file and 16-file plans. The 18-file archive also has separate Linux disk tests. No payload program is executed. In the loopback tests the SFTP client performs the directory and manifest moves. A successful first directory rename is kept from the coordinator to model a missing acknowledgement. Backup copying, locking, durable journal storage and directory synchronization are performed locally on Linux. This does not prove remote atomicity, QNX durability, SFTP availability on a real unit, or support for restoring arbitrary existing installations. [Full scope and qualification procedure](QUALIFICATION.md).

The [loopback move and offline replay run](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/runs/52778985882) tests disconnection during the transfer and after the first directory move. The coordinator reopens a pending transaction after reconnecting. The same tests run again with Gradle offline once dependencies are cached. This is a host test, without a physical Ethernet adapter.

## Lab beta 4 release record

[Release lab-v0.1.0-beta.4](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/tag/lab-v0.1.0-beta.4) at [7fbc4e6](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/commit/7fbc4e64f52555f21f80992bb6129c309562cb86). The [publication run](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/runs/52779682670) passed 183 checks and 153 expected refusals or faults on the full disk suite. Eighteen Android and integration tests passed on both debug and standalone Lab builds. Seven network and recovery tests passed a second time with Gradle offline. The runner verified the signed artifact and compared anonymous downloads of the APK and source archive byte for byte.

- Android 11+, `org.id4.studio.lab`, version `0.1.0-beta.4-lab`, code `100004`
- [APK](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/lab-v0.1.0-beta.4/ID4-Studio-Lab-0.1.0-beta.4.apk) · 13,652,651 bytes · [checksum](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/lab-v0.1.0-beta.4/ID4-Studio-Lab-0.1.0-beta.4.apk.sha256)
- APK SHA-256 `0c951bf4e1cd3ef3751749a3fb64a87d487d4641bf3d2d17dfaecb75128c52a4`
- Certificate SHA-256 `2a85520ffd3dbf6dcd9d8e4b70e366a5ae75a3c1dcaf112fd19fbb7f38615be0`
- [Accompanying source bundle](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/lab-v0.1.0-beta.4/ID4-Studio-Sources.tar) · SHA-256 `e2d46bbde7d03166fc7b2036fa015c80fbc6c14d1bfe9e6f1bcaf751dceabef7`

No real Ethernet adapter, vehicle, OEM software or QNX hardware was involved in these tests. A real installer, backup and recovery workflow is absent from the APK. See [qualification criteria](QUALIFICATION.md).
