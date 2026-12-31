# Sources and scope

## Adapted and preserved

- [Kordoff / Cars Done, 55ecde6](https://github.com/cars-done/NBT-EVO-ID4-AACP/tree/55ecde617c2fc496a0893a643c98ee1f75e1bea6). The read-only QNX/ID4 checks adapt the GPLv3 installer. See [notices](upstream/NOTICE.md), [additional permissions](upstream/GPL-PERMISSIONS.md), [GPL](upstream/LICENSE-GPL-3.0.txt), [PolyForm Noncommercial](upstream/LICENSE.md) and [third-party terms](upstream/THIRD-PARTY-LICENSES.txt). Manual 1.7.2-beta archive identified by published digest. Starting with Lab beta 3, the original ZIP is carried unchanged as a separate archive. It is never executed by the Android client. [Terms and corresponding source instructions](OFFLINE.md).
- The Android client is independent. Existing upstream restrictions remain in effect.

## Protocol references, no source copied

- [diagwire](https://github.com/derekmwright/diagwire/tree/main/crates/hsfz), [klartext](https://github.com/HadiCherkaoui/klartext/blob/main/crates/semantic/src/did.rs) and [ENET notes](https://github.com/emdzej/ediabasx-docs/blob/main/reference/interfaces/xenet32-analysis.md) describe framing and diagnostic field names. They do not prove a particular BMW returns these strings.
- The ENET experiment uses only a manually confirmed link-local gateway on dedicated Ethernet. One TCP connection, one infotainment address, system name F197 and optionally software version F189 for an Evo response. No request for serial numbers, other ECUs, writes, security sessions, resets or routines. An optional [HSFZ identification request](https://github.com/HadiCherkaoui/klartext/blob/main/crates/hsfz/src/discover.rs) uses one directed broadcast on one isolated wired link after explicit authorization. Only one response in the expected format can suggest an address. The buffer may contain a VIN and MAC, which are discarded without decoding. No follow-up is automatic. The parser recognizes exact HU_NBT, HU_NBT2 and HU_NBT_EVO labels as unauthenticated hints. ID4 and HWEL stay unknown. Unsupported formats, correlation failures or missing evidence block installation. These are synthetic fixtures, not a capture from the intended car.

## Design references only

- [EdiabasLib](https://github.com/uholeschak/ediabaslib) and [NBTFoundry installer](https://github.com/NBTFoundry/installer) inform Android Ethernet handling. Android may lack a link-local address. The current app does not provide DHCP or configure tethering. The direct discovery path uses an isolated 169.254/16 route without a default gateway. The experimental Android tethering path checks for a single isolated 192.168.x.x/24 Ethernet interface. The [BimmerCode Android ENET guide](https://bimmercode.app/manual/) describes the user settings for this setup.
- [NBTFoundry manager](https://github.com/NBTFoundry/manager) describes iDrive 6 package and recovery concepts. No compatibility inferred for ID4.
- [myNBT](https://github.com/Kammelleon/myNBT-iD4-Apps) targets original NBT. Its mixed GPL and noncommercial terms are separate. No methods or packages imported.
- [NBTApps](https://github.com/tom-pryor/nbtapps) and [its catalog](https://github.com/tom-pryor/nbtapps-packages) describe an iDrive 6 marketplace. No source, packages or signing infrastructure reused.
- [Bavarian](https://ssh.bavarian-aa.uk/) is a separate, unaudited third-party product. ID4 Studio can hand its homepage to the browser on request. It does not acquire access, download that app, invoke its signing service or automate its interface.
