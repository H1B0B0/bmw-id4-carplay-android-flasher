# Publication Android · Android releases

## ID4 Studio Lab

Après la bêta 2, le tag `lab-v0.1.0-beta.3` est une prépublication de diagnostic autonome. Le paquet `org.id4.studio.lab` utilise sa propre clé à usage unique, sans autorisation de demander l’installation d’autres applications. Il est séparé du canal `org.id4.studio`, qui continue d’exiger les secrets du propriétaire pour les futurs tags. Le client de mise à jour de ce canal ignore les tags Lab. Les deux clés de test sont distinctes et ne permettent pas une mise à jour sur place.

The standalone Lab APK does not self-update. To reproduce the unsigned binary and run its tests, [stage the intact upstream ZIP from the source bundle](OFFLINE.md), then run `gradle --no-daemon -Pid4Name=0.1.0-beta.3 -Pid4Code=100003 :app:testLabUnitTest :app:assembleLab`. Only the binary with the published SHA-256 and signing certificate is the distributed APK.

## Pour le propriétaire

La bêta de diagnostic initiale porte une signature jetable. Vérifiez la note de sa publication. Avec cette signature, aucune mise à jour sur place ne sera possible après la bêta 1. Après vérification de la provenance et du certificat de la nouvelle version, il faudra désinstaller la première application puis installer la nouvelle. La désinstallation efface les données locales. Les versions suivantes doivent conserver la même clé propriétaire.

**Avant le prochain tag**, sur un poste de confiance avec JDK et GitHub CLI, hors du dépôt, créez une clé de publication dédiée. Réservez le nom d’alias `id4`. Utilisez un mot de passe long et unique, identique pour le magasin et la clé. Conservez séparément une sauvegarde chiffrée et le mot de passe. Ne partagez rien dans le fil et ne placez aucun de ces fichiers dans Git.

```sh
umask 077
keytool -genkeypair -keystore id4.p12 -storetype PKCS12 -alias id4 -keyalg RSA -keysize 3072 -validity 10000
keytool -list -v -keystore id4.p12 -alias id4
```

Dans **Settings → Secrets and variables → Actions** du dépôt H1B0B0/bmw-id4-carplay-android-flasher, créez la variable publique `ID4_CERT_SHA256` avec les 64 caractères hexadécimaux minuscules du certificat affiché par keytool, sans espaces ni deux-points. Pour les deux secrets Actions, utilisez la saisie masquée et le flux standard de GitHub CLI vers ce seul dépôt. Ne copiez jamais la clé dans une issue, une conversation ou un journal.

```sh
repo=H1B0B0/bmw-id4-carplay-android-flasher
gh secret set ID4_KEYSTORE_PASSWORD --repo "$repo"
openssl base64 -A -in id4.p12 | gh secret set ID4_KEYSTORE_BASE64 --repo "$repo"
```

Limitez aux responsables de confiance les droits de modification des workflows, de création de tags et d’accès aux secrets. Protégez main et les tags de publication. Vérifiez la configuration des permissions Actions pour autoriser la publication des releases sur ce seul dépôt.

## Release rules

Only deliberately pushed tags such as `v0.1.0-beta.2` or `v0.1.0` request publication after the one-off bootstrap. Tag a reviewed commit already on main. Use a lightweight tag. Never move a published tag. A stable channel here refers to the Android application only. It does not authorize vehicle installation.

The workflow runs the JVM checks, Linux disk lab on the pinned ZIP, debug and release tests, then builds the unsigned release APK. A separate job with no source checkout signs it, checks its package, version, signer and APK signatures, and publishes the APK with its SHA-256. The signing step needs both encrypted repository secrets and the public certificate fingerprint. Missing or inconsistent configuration stops publication. APK versions use major × 10,000,000 + minor × 100,000 + patch × 100 + build. Major and minor range from 0 to 99, patch from 0 to 999, beta from 1 to 98 and stable uses 99. Every publication must increase the code.

To rebuild the unsigned variant on Linux, use the SDK and Gradle versions in README and set the tag explicitly.

```sh
tag=v0.1.0-beta.1
code=$(python3 checks/version.py "$tag")
gradle --no-daemon "-Pid4Name=${tag#v}" "-Pid4Code=$code" :app:testReleaseUnitTest :app:assembleRelease
```

Build steps are repeatable. Bit-for-bit equality across machines is unverified. Debug APKs from Actions are not distribution builds. Verify public APKs with `apksigner verify --verbose --print-certs FILE.apk` and compare the certificate with an independently trusted fingerprint before first install.

The main channel Android updater requests up to 50 public releases from this repository over HTTPS on a validated non-Ethernet default network. GitHub receives normal connection metadata. The app sends no vehicle details, credentials, device identifiers or logs. Only the exact release URL and expected APK asset are accepted. The GitHub asset digest checks download integrity. Trust for upgrades comes from matching the installed signer, verifying signed JAR entries and Android’s own package installer. Installation is always user initiated. The first signing-key transition requires manual review and reinstall. No automated key rotation.
