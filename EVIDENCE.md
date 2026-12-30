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

The in-memory simulator models two directory switches and a recovery snapshot. It does not emulate QNX, SSH, flash durability, free space, plugin execution or the actual ZIP.
