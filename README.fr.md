# ID4 Studio pour Android

[English](README.md) · [Compilations Android](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/workflows/android.yml)

**Prototype en lecture seule. L’installation, la désinstallation, la sauvegarde et la restauration sur véhicule sont bloquées.** Le projet vise à remplacer le PC par un téléphone Android pour [NBT Evo ID4 de Kordoff / Cars Done](https://github.com/cars-done/NBT-EVO-ID4-AACP). Le catalogue se limite à CarPlay et Android Auto. Aucune intervention sur le firmware, le démarrage, les FSC, les licences constructeur ou la conduite. Projet indépendant des constructeurs.

**[Télécharger directement l’APK bêta 1](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/v0.1.0-beta.1/ID4-Studio-v0.1.0-beta.1.apk)** · Android 11+ · [Notes et empreintes](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/tag/v0.1.0-beta.1)

Cette première bêta a une signature à usage unique. Pour passer à la version signée par le propriétaire, il faudra une réinstallation manuelle après vérification de la nouvelle signature.

## ID4 Studio Lab · Essai en cinq minutes

**[Télécharger ID4 Studio Lab pour Android](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/runs/52768046270/artifacts/18248477040)** · Artefact temporaire GitHub, connexion requise.

Lab est une application de test distincte de la bêta 1. Téléchargez **ID4-Studio-Lab.apk** dans les artefacts de la [CI Android](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/workflows/android.yml) avec un compte GitHub. Sa signature de test peut changer. Les deux applications peuvent cohabiter. Lab ne propose aucune mise à jour automatique.

- **Avant le départ** · Si possible, relevez dans un rapport fiable l’IPv4 locale de la passerelle ENET de votre propre véhicule. Ce n’est pas l’adresse SSH du poste. Ne la devinez pas. Sans cette adresse, la lecture ENET est indisponible.
- **0–2 min** · Véhicule à l’arrêt et sous alimentation stable, sur une liaison dédiée autorisée, branchez USB-C Ethernet puis ENET–OBD. Dans **Identifier sans SSH**, touchez **Vérifier l’adaptateur sans SSH**. Android peut ne pas obtenir d’IPv4 169.254.x.x/16. Aucun changement réseau automatique. Si la route manque, arrêtez-vous.
- **2–3 min** · Confirmez la passerelle et autorisez la lecture. Le nom du poste et éventuellement la version Evo sont les seules données demandées. Les réponses peuvent être absentes. Une indication Evo ne valide ni ID4 ni le HWEL. Le NBT classique est exclu.
- **3–4 min** · Uniquement si Evo ID4 est confirmé indépendamment et SSH root déjà autorisé avec empreinte fiable, ouvrez le diagnostic guidé. Sinon arrêtez-vous au résultat ENET.
- **4–5 min** · Touchez **Exporter le rapport de compatibilité**, vérifiez l’aperçu et choisissez la destination. Le JSON contient un résumé et des champs limités. null signifie inconnu. Les deux méthodes produisent des rapports distincts. Aucun envoi ni ticket automatique. Vérifiez le contenu avant tout partage public. Débranchez après la fin de la session.

**Installation réelle refusée** sur toutes les configurations actuelles. Il manque une identification matérielle probante (variante, HWEL, mémoire), la validation du logiciel et des droits sur les deux dossiers, ainsi qu’une preuve de sauvegarde et récupération sur banc physique. Même une version connue n’autorise pas l’installation.

**Plan local facultatif** · Depuis l’accueil ou le résultat SSH, sélectionnez le ZIP manuel d’origine. Lab en vérifie les 26 fichiers, dont les 18 des modules. Le ZIP est conservé dans le stockage privé. Le journal persistant représente les deux dossiers virtuels et leur état précédent. Une coupure simulée peut être récupérée après réouverture via **Reprendre le plan local**. Aucun binaire exécuté et aucune sauvegarde réelle de la voiture. Les tests Linux vérifient séparément les renommages sur disque. [Sources et limites](SOURCES.md).

## Diagnostic guidé sur la branche main

Ce parcours est en développement, absent de la bêta 1 publiée. Touchez **Diagnostic guidé**, confirmez le modèle puis vérifiez la liaison locale. À l’étape 3, **Comprendre l’accès temporaire** propose d’ouvrir uniquement la page officielle dans le navigateur. Ce choix est facultatif. Revenez avec Retour. Aucune action automatique au retour.

Avec autorisation et empreinte indépendante, **Accès autorisé · Vérifier SSH** lit uniquement le début du message SSH sur la destination fixe. Une réponse ne prouve pas l’identité. **Lire via Ethernet** contrôle la clé avant authentification, lit les informations du poste puis ferme la session. La fermeture ne révoque pas un accès tiers. Aucune activation automatique, installation ni écriture. Une intégration externe demanderait une interface officiellement documentée et autorisée par son auteur.

## Bêta 1 publiée · Premier essai sur Nothing Phone

**Avant tout branchement**, vérifiez sur le dossier d’entretien ou un rapport d’identification existant si votre propre unité est un NBT classique ou un NBT Evo avec iDrive 4. En cas de doute, faites confirmer la référence matérielle par un professionnel et restez en démo. Un NBT classique est exclu.

1. **0–1 min** · À l’arrêt et sous alimentation stable, ouvrez la **Démo hors ligne** sans câble. Le ZIP Cars Done est facultatif pour le diagnostic.
2. **1–3 min** · Reliez le Nothing Phone en mode hôte à un adaptateur USB-C Ethernet, puis au câble ENET–OBD. Touchez **Vérifier l’adaptateur sans SSH**. Le résultat décrit la route locale du téléphone. Il ne confirme ni le câble ni le modèle BMW.
3. **3–4 min** · **Sans accès SSH root déjà autorisé et empreinte vérifiée séparément, arrêtez-vous ici.** Sinon, lisez les prérequis ci-dessous avant **Lire via Ethernet**. Ne réessayez pas en boucle après un refus.

4. **4–5 min** · Notez le résultat puis quittez l’application et débranchez le câble une fois la lecture terminée. Une route absente ou un refus suffit pour arrêter l’essai. Aucun paquet, flash ou outil tiers nécessaire.

À communiquer seulement : modèle de l’adaptateur et résultat Ethernet, unité NBT classique ou NBT Evo ID4, firmware et HWEL/DAB si connus, accès autorisé oui/non/inconnu. Indiquez « inconnu » en cas de doute. Aucune photo non masquée, aucun VIN, identifiant, mot de passe, clé, empreinte ou journal. ID4 seul ne confirme pas la famille. La version d’une autre BMW ne permet pas de conclure.

### Si SSH n’est pas déjà autorisé

ID4 Studio ne fournit aucun accès. Demandez au propriétaire ou au professionnel responsable de l’unité de confirmer l’autorisation, la disponibilité de SSH root et l’empreinte de l’hôte par un canal indépendant. Ne communiquez aucun secret ici. Si l’un des trois éléments manque, arrêtez-vous.

Le [site officiel du client externe Bavarian, rubrique Android](https://ssh.bavarian-aa.uk/) annonce une version Android 0.2.3 et un accès temporaire jusqu’au redémarrage. Un [propriétaire de 428i avec E15413A](https://github.com/cars-done/NBT-EVO-ID4-AACP/discussions/9) rapporte l’avoir utilisé. Ce témoignage ne valide aucune autre unité. [OSBimmer](https://osbimmer.com/about/) indique que son code n’est pas public. Nous n’avons audité ni le client ni le service externe de signature signalé. ID4 Studio ne les embarque pas et ne les contacte pas. Cette mention ne constitue pas une recommandation d’activation.

## Banc et mises à jour

Le [banc de test Linux](EVIDENCE.md) utilise des fichiers temporaires. Il simule une perte de liaison et vérifie la reprise après arrêt du processus. Seul un banc physique peut établir les droits QNX, la compatibilité réelle, le comportement des programmes et la récupération matérielle. L’APK ne contient pas ce moteur.

**Rechercher une mise à jour** consulte GitHub sur demande, hors session SSH et récupération en attente. Une version bêta peut recevoir des bêtas ou des versions stables. Une stable ne propose que des stables. Vous confirmez le téléchargement puis l’ouverture de l’installateur Android. Si la signature change, la mise à jour est refusée. Consultez [les versions officielles](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases) et les [règles de signature](SIGNING.md). Ne désactivez aucun contrôle.

## Essayer sans voiture

Ouvrez **Démo hors ligne**. Annulez une installation, simulez une coupure réseau puis annulez l’opération interrompue. Essayez ensuite une installation, une désinstallation et une restauration. Chaque changement demande confirmation. Le disque et les sauvegardes sont fictifs, en mémoire, et disparaissent à la recréation de l’activité. La démo ne se connecte à aucun appareil.

Sur l’accueil, choisissez le fichier original `NBT-Evo-ID4-1.7.2-beta-manual.zip` de la [publication de Cars Done](https://github.com/cars-done/NBT-EVO-ID4-AACP/releases/tag/v1.7.2-beta). Le sélecteur de documents Android donne accès au fichier choisi. La bêta 1 compare son SHA-256 à celui de l’auteur, sans extraction ni exécution, avec une limite de 128 Mio.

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

Les contrôles JVM couvrent les refus et la récupération simulée. Robolectric ouvre l’application et teste la démo. Si la CI réussit, elle dépose l’APK de débogage dans **ID4-Studio-Lab.apk**. Aucun essai physique sur téléphone, adaptateur ou unité. Voir les [limites techniques](EVIDENCE.md).

## Crédits et licences

Adaptation en lecture seule de [installer/headunit.py](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/installer/headunit.py), Copyright (C) 2026 Kordoff @ Cars Done. Cette adaptation apporte une interface Kotlin/Java, une vérification stricte de clé, des contrôles plus restrictifs et un simulateur isolé. Le code Android est diffusé sous [GPL-3.0-only](upstream/LICENSE-GPL-3.0.txt), sans garantie. Aucun logo de Cars Done repris.

Android Auto et les menus d’origine restent sous [PolyForm Noncommercial 1.0.0](upstream/LICENSE.md). CarPlay et l’installateur sont sous GPLv3. Consultez et conservez les [notices](upstream/NOTICE.md) et [licences tierces](upstream/THIRD-PARTY-LICENSES.txt). Aucun droit supplémentaire n’est accordé sur les paquets d’origine.
