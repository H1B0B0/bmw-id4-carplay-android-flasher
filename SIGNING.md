# Publication Android · Android releases

## Configurer Lab une seule fois

Les versions Lab 2, 3 et 4 utilisent chacune un certificat jetable. Si vous utilisez déjà Lab, **gardez votre version jusqu’à la première publication signée par le propriétaire**. Exportez vos rapports puis désinstallez une seule fois l’ancien Lab avant cette transition. Les données locales de l’application sont effacées lors de la désinstallation. La bêta 1 du canal principal peut rester installée.

Le premier APK Lab signé avec la clé durable sera à télécharger manuellement. Ensuite, dans **À propos → Mises à jour**, recherchez une mise à jour ou téléchargez l’APK depuis la page officielle. Confirmez l’installation dans Android. Le même paquet `org.id4.studio.lab` avec un code supérieur et le même certificat doit pouvoir remplacer la version précédente. L’application ne vérifie rien en arrière-plan. La recherche est facultative et nécessite Internet. Le diagnostic et le catalogue restent disponibles hors ligne.

### Sur la machine privée du propriétaire

Utilisez Bash, le JDK, OpenSSL et GitHub CLI connecté au compte propriétaire. Travaillez **hors du dépôt** dans un répertoire privé sur un disque chiffré. Si une clé Lab durable existe déjà, restaurez-la depuis sa sauvegarde. Ne la régénérez pas. Ne réutilisez ni la clé principale ni une clé de débogage.

```bash
set -euo pipefail
set +x
umask 077
test ! -e id4-lab.p12
keytool -genkeypair -storetype PKCS12 -keystore id4-lab.p12 -alias id4-lab \
  -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=ID4 Studio Lab"
```

Saisissez un mot de passe long, unique et identique pour la clé et le magasin. **Sauvegardez le fichier PKCS12 sur un support chiffré indépendant et le mot de passe séparément.** Vérifiez que la copie s’ouvre avec `keytool -list -storetype PKCS12 -keystore CHEMIN_DE_LA_COPIE -alias id4-lab`. GitHub ne permet pas de récupérer la valeur d’un secret. En cas de perte de la clé, Android ne pourra plus mettre à jour ces installations avec ce canal.

### Associer le dépôt

Exécutez ensuite ces commandes depuis le même dossier. La première invite de mot de passe correspond au magasin local. Lorsque GitHub CLI demande la valeur du secret, saisissez le même mot de passe en mode masqué. Le fichier chiffré passe directement dans GitHub CLI. Ne l’affichez jamais et n’ajoutez pas de journal de débogage.

```bash
set -euo pipefail
set +x
repo=H1B0B0/bmw-id4-carplay-android-flasher
cert=$(keytool -exportcert -storetype PKCS12 -keystore id4-lab.p12 -alias id4-lab \
  | openssl dgst -sha256 -r | cut -d' ' -f1)
[[ "$cert" =~ ^[a-f0-9]{64}$ ]]
gh secret set ID4_LAB_KEYSTORE_PASSWORD --repo "$repo"
openssl base64 -A -in id4-lab.p12 | gh secret set ID4_LAB_KEYSTORE_BASE64 --repo "$repo"
gh variable set ID4_LAB_CERT_SHA256 --repo "$repo" --body "$cert"
```

Dans [Settings → Secrets and variables → Actions](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/settings/secrets/actions), les deux secrets sont privés. La [variable publique](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/settings/variables/actions) contient les 64 chiffres hexadécimaux minuscules du SHA-256 du certificat DER. Le format est sans espace et sans séparateur. Ne partagez jamais le fichier, sa représentation Base64 ou son mot de passe dans une conversation, un ticket ou un artefact.

Protégez les branches et tags de publication et limitez la modification des workflows aux mainteneurs de confiance. Les secrets Actions du dépôt sont accessibles aux workflows autorisés. Vérifiez le commit sur `main` avant de pousser un tag léger `lab-vX.Y.Z-beta.N`. Le premier exemple admissible est `lab-v0.1.0-beta.5`, code `100005`. **Un tag explicite lance la publication.** La configuration seule ne la lance pas. Aucun tag Lab stable sans suffixe bêta n’est admis.

La publication contrôle la dernière version du même canal et son APK public. Si le certificat du dernier APK diffère du certificat configuré après la première transition, restaurez la clé d’origine. N’effacez pas les anciennes versions ou leurs tags. L’absence d’un secret ou un mauvais alias arrête la publication. La CI ne crée aucune clé de secours.

## Lab owner signing

Use a dedicated PKCS12 key with alias `id4-lab`. Keep an encrypted, independently restorable owner backup before setting the two repository secrets and the public fingerprint above. Only explicit `lab-vX.Y.Z-beta.N` pushes can request Lab publication. The first owner-signed version requires a one-time reinstall after beta 4. Later Lab builds accept only newer Lab APKs signed by the installed certificate. Retain all prior releases. There is no fallback signer. To reproduce the unsigned variant, [stage the upstream ZIP](OFFLINE.md) and run the following commands.

```sh
tag=lab-v0.1.0-beta.5
code=$(python3 checks/version.py "$tag")
gradle --no-daemon "-Pid4Name=${tag#lab-v}" "-Pid4Code=$code" :app:testLabUnitTest :app:assembleLab
```

## Canal principal uniquement · org.id4.studio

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

For the main channel only, deliberately pushed tags such as `v0.1.0-beta.2` or `v0.1.0` request publication after the one-off bootstrap. Tag a reviewed commit already on main. Use a lightweight tag. Never move a published tag. A stable channel here refers to the Android application only. It does not authorize vehicle installation.

The workflow runs the JVM checks, Linux disk lab on the pinned ZIP, debug and Lab tests, plus main-channel tests for main tags, then builds the unsigned release APK. A separate job with no source checkout signs it, checks its package, version, signer and APK signatures, and publishes the APK with its SHA-256. The signing step needs both encrypted repository secrets and the public certificate fingerprint. Missing or inconsistent configuration stops publication. APK versions use major × 10,000,000 + minor × 100,000 + patch × 100 + build. Major and minor range from 0 to 99, patch from 0 to 999, beta from 1 to 98 and stable uses 99. Each channel must independently increase the code. A change to the opposite channel never authorizes a downgrade.

To rebuild the unsigned variant on Linux, use the SDK and Gradle versions in README and set the tag explicitly.

```sh
tag=v0.1.0-beta.1
code=$(python3 checks/version.py "$tag")
gradle --no-daemon "-Pid4Name=${tag#v}" "-Pid4Code=$code" :app:testReleaseUnitTest :app:assembleRelease
```

Build steps are repeatable. Bit-for-bit equality across machines is unverified. Main branch runs do not distribute debug APKs. Verify public APKs with `apksigner verify --verbose --print-certs FILE.apk` and compare the certificate with an independently trusted fingerprint before first install.

Each channel’s Android updater requests up to 50 public releases from this repository over HTTPS on a validated non-Ethernet default network. GitHub receives normal connection metadata. The app sends no vehicle details, credentials, device identifiers or logs. Only the exact release URL and expected APK asset are accepted. The GitHub asset digest checks download integrity. Trust for upgrades comes from matching the installed signer, verifying signed JAR entries and Android’s own package installer. Installation is always user initiated. The first signing-key transition requires manual review and reinstall. No automated key rotation.
