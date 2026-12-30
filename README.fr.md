# ID4 Studio pour Android

[English](README.md) · [Compilations Android](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/workflows/android.yml)

**Prototype en lecture seule. L’installation, la désinstallation, la sauvegarde et la restauration sur véhicule sont bloquées.** Le projet vise à remplacer le PC par un téléphone Android pour [NBT Evo ID4 de Kordoff / Cars Done](https://github.com/cars-done/NBT-EVO-ID4-AACP). Le catalogue se limite à CarPlay et Android Auto. Aucune intervention sur le firmware, le démarrage, les FSC, les licences constructeur ou la conduite. Projet indépendant des constructeurs.

## Essayer sans voiture

Ouvrez **Démo hors ligne**. Annulez une installation, simulez une coupure réseau puis annulez l’opération interrompue. Essayez ensuite une installation, une désinstallation et une restauration. Chaque changement demande confirmation. Le disque et les sauvegardes sont fictifs, en mémoire, et disparaissent à la recréation de l’activité. La démo ne se connecte à aucun appareil.

Sur l’accueil, choisissez le fichier original `NBT-Evo-ID4-1.7.2-beta-manual.zip` de la [publication de Cars Done](https://github.com/cars-done/NBT-EVO-ID4-AACP/releases/tag/v1.7.2-beta). Le sélecteur de documents Android donne accès au fichier choisi. L’application compare son SHA-256 à celui de l’auteur, sans extraction ni exécution, avec une limite de 128 Mio.

```
48e5e56c31e22937bc0c421a8cbdf399b0e7732d78e187a47f5b5f64e947fdf5
```

Cette vérification identifie le fichier. Elle ne garantit ni son fonctionnement ni la compatibilité matérielle. Aucun paquet intégré ni mise à jour automatique vers la 1.7.3-beta.

## Identifier le système en lecture seule

Uniquement avec autorisation, véhicule à l’arrêt et alimentation stable. Commencez sur banc isolé. Il faut Android 11 ou plus récent, le mode hôte USB, un adaptateur USB-C Ethernet et un câble ENET–OBD. L’accès SSH root doit **déjà être autorisé**. Obtenez l’empreinte OpenSSH SHA256 par une source indépendante de confiance. Sans cette preuve, arrêtez-vous. L’application n’ouvre aucun accès et n’accepte pas automatiquement une première clé.

1. Utilisez une liaison Ethernet dédiée avec une IPv4 locale 169.254.0.0/16, différente de celle du système, une route directe et aucune route par défaut. La configuration dépend du téléphone. L’application ne change pas les réglages réseau.
2. Saisissez l’empreinte vérifiée et le mot de passe root puis touchez **Lire via Ethernet**. Seule la destination 169.254.199.99 sur le port 22 est prévue, via une unique interface Ethernet admissible. Aucun balayage ni repli Wi-Fi ou mobile. Le mot de passe n’est pas enregistré. L’unité peut journaliser une authentification refusée.
3. Les contrôles exigent QNX, root, les chemins ID4 sur OMAP, le décodeur vidéo, le chemin de la puce Apple et la version exacte `NBTevo_E15413A`. Cela ne confirme ni Harman HW2.3, ni la RAM, ni le HWEL DAB précis. Toute preuve manquante maintient le blocage.

En cas d’échec, vérifiez séparément le réseau, la clé et les autorisations. Conservez les contrôles SSH. Cette version ne laisse aucune modification à restaurer sur l’unité. Si un autre outil a interrompu une installation, conservez ses sauvegardes et consultez les [instructions de Cars Done](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/v1.7.2-beta/INSTALL.md) avant toute suppression. La récupération en démo ne répare pas une voiture.

## Compiler et vérifier

Utilisez JDK 17, Gradle 8.10.2, Android SDK 35 et les outils de compilation 35.0.0. Depuis la racine du dépôt, lancez

```sh
sh checks/run.sh
gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug
```

Les contrôles JVM couvrent les refus et la récupération simulée. Robolectric ouvre l’application et teste la démo. Si la CI réussit, elle dépose l’APK de débogage dans **id4-read-only-debug**. Aucun essai physique sur téléphone, adaptateur ou unité. Voir les [limites techniques](EVIDENCE.md).

## Crédits et licences

Adaptation en lecture seule de [installer/headunit.py](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/installer/headunit.py), Copyright (C) 2026 Kordoff @ Cars Done. Cette adaptation apporte une interface Kotlin/Java, une vérification stricte de clé, des contrôles plus restrictifs et un simulateur isolé. Le code Android est diffusé sous [GPL-3.0-only](upstream/LICENSE-GPL-3.0.txt), sans garantie. Aucun logo de Cars Done repris.

Android Auto et les menus d’origine restent sous [PolyForm Noncommercial 1.0.0](upstream/LICENSE.md). CarPlay et l’installateur sont sous GPLv3. Consultez et conservez les [notices](upstream/NOTICE.md) et [licences tierces](upstream/THIRD-PARTY-LICENSES.txt). Aucun droit supplémentaire n’est accordé sur les paquets d’origine.
