# ID4 Studio · Offline package and corresponding sources

## Français

L’APK de la bêta 4 contient le ZIP manuel **inchangé** de Cars Done 1.7.2-beta, dans `assets/NBT-Evo-ID4-1.7.2-beta-manual.zip`. Le catalogue n’utilise aucun service externe, même au premier démarrage. Il contrôle l’archive intégrée et les 26 empreintes avant d’afficher les fichiers retenus. Aucun programme tiers n’est exécuté sur le téléphone. Les fichiers de la voiture restent inchangés.

**Usage et diffusion non commerciaux uniquement pour l’ensemble distribué.** Copyright (C) 2026 Kordoff @ Cars Done et auteurs cités dans les notices. Android Auto et les menus relèvent de PolyForm Noncommercial 1.0.0. Le client Android, CarPlay et les autres éléments GPL conservent leurs droits respectifs. Les fichiers des adaptateurs sont inchangés et conservent leurs propres licences. Le logo de l’installateur Windows n’est pas repris. Dans l’application, ouvrez **Modules → Licences et crédits**. Les cinq textes complets sont disponibles hors ligne. Aucune garantie.

Le fichier **ID4-Studio-Sources.tar**, proposé gratuitement à côté de l’APK, contient le client, le ZIP vérifié et les sources correspondantes. Pour reconstruire le client, décompressez l’archive puis celle du client et utilisez les commandes ci-dessous. Les bibliothèques et outils de compilation Android doivent être disponibles séparément.

## English

**Noncommercial use and distribution of the combined download only.** The GPL-3.0-only Android client and the intact Cars Done ZIP are separate works. Each component keeps its own license. No rights to proprietary car software are included. No warranty. See the [original notices](upstream/NOTICE.md), [PolyForm terms](upstream/LICENSE.md), [GPL](upstream/LICENSE-GPL-3.0.txt), [additional permissions](upstream/GPL-PERMISSIONS.md) and [third-party licenses](upstream/THIRD-PARTY-LICENSES.txt). These texts are also in the APK under **Modules → Licences and credits**.

The accompanying source archive includes these independent works.

- `id4-studio.tar.gz` contains the Android source and build scripts for this release.
- `cars-done.tar.gz` contains the application tree, build and ZIP packaging scripts, terms and notices from [Kordoff / Cars Done at 55ecde6](https://github.com/cars-done/NBT-EVO-ID4-AACP/tree/55ecde617c2fc496a0893a643c98ee1f75e1bea6). It excludes the separate Windows installer artwork.
- Mbed TLS 3.6.7, Monocypher 4.0.2, lwIP 2.2.1, Opus 1.5.2 and FAAD2 2.11.2 source archives match the versions named in Cars Done’s BUILDING.md. See REVISIONS for exact commits. The upstream preparation script contains the Mbed TLS changes. No third-party build script is executed by the Android build. Building the QNX programs separately requires the original licensed toolchain and device libraries described in BUILDING.md, which are excluded from this distribution.
- The original `NBT-Evo-ID4-1.7.2-beta-manual.zip` provides the Android build input without needing access to any publisher repository. SHA-256 `48e5e56c31e22937bc0c421a8cbdf399b0e7732d78e187a47f5b5f64e947fdf5`.

Use JDK 17, Gradle 8.10.2, Android SDK 35 and Build Tools 35.0.0 for the Android build.

```sh
sha256sum -c ID4-Studio-Sources.tar.sha256
tar -xf ID4-Studio-Sources.tar
cd sources
sha256sum -c SHA256SUMS
tar -xzf id4-studio.tar.gz
cd id4-studio
sh checks/embed.sh "$PWD/../NBT-Evo-ID4-1.7.2-beta-manual.zip"
gradle --no-daemon -Pid4Name=0.1.0-beta.4 -Pid4Code=100004 :app:testLabUnitTest :app:assembleLab
```

This produces an unsigned APK. Gradle requires downloaded or cached dependencies. Keep the corresponding sources available alongside any further permitted distribution. Keep all notices and the individual licenses intact.

## Pinned baseline for future builds

After beta 3, CI uses this repository’s [source bundle](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/lab-v0.1.0-beta.3/ID4-Studio-Sources.tar) instead of fetching the external project again. The baseline SHA-256 is `8e2c763ac4c64a9df5d09ce033e444f57c670cd595ce592ac4908e7270d1cf34`. The asset itself and all 26 file hashes are checked independently. The offline catalog never calls GitHub. A developer rebuilding from the downloaded bundle needs a local Android build environment and the cached Gradle dependencies.
