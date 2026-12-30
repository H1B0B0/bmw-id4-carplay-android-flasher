# ID4 Studio pour Android

[English](README.md) · [Sources](SOURCES.md) · [Tests et limites](EVIDENCE.md)

**[Télécharger ID4 Studio Lab · Bêta 4 · APK Android 11+](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/lab-v0.1.0-beta.4/ID4-Studio-Lab-0.1.0-beta.4.apk)**

Diagnostic en lecture seule et préparation du paquet Android Auto avec CarPlay facultatif de [Kordoff / Cars Done](https://github.com/cars-done/NBT-EVO-ID4-AACP). Cette application ne modifie aucun fichier du véhicule. Le paquet complet est inclus dans l’APK et reste indépendant du client. Usage non commercial.

Lab porte le nom de paquet `org.id4.studio.lab`. La [bêta 1](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/tag/v0.1.0-beta.1) peut rester installée. **Si vous avez déjà Lab bêta 2 ou 3**, exportez vos rapports puis désinstallez uniquement ID4 Studio Lab avant d’installer la bêta 4. La bêta 4 Lab utilise une clé de test à usage unique et ne se met pas à jour automatiquement. Vérifiez le [certificat et le SHA-256](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/tag/lab-v0.1.0-beta.4) avant installation.

**Rapport v2.** La famille déclarée et les dossiers ID4 observés sont distingués de l’interface active. Le rapport garde la version logicielle si un contrôle ultérieur échoue. Le HWEL et la version du HMI actif restent inconnus. Les fonctions d’installation, de sauvegarde et de restauration du poste restent à développer pour Android. [Parcours en cinq minutes et critères de qualification](QUALIFICATION.md).

**Prochaines mises à jour Lab.** Gardez la bêta 4 jusqu’à la première publication signée par le propriétaire. Cette transition nécessite une dernière réinstallation. Les versions suivantes devront conserver le certificat et augmenter le numéro de version. [Configuration et migration](SIGNING.md).

## Avant de rejoindre la voiture

Dès la première ouverture, même en mode avion, choisissez **Préparer Android Auto** ou **Modules**. Le contrôle se fait sur le téléphone. Aucun compte, ZIP à choisir ou téléchargement supplémentaire. Laissez **Inclure Apple CarPlay** désactivé pour voir uniquement les fichiers prévus pour Android Auto.

## Premier essai en cinq minutes

1. **À l’arrêt, alimentation stable.** Avec l’autorisation du propriétaire, reliez le téléphone en mode hôte USB à un adaptateur USB-C Ethernet puis à un câble ENET–OBD dédié au véhicule. Aucun réseau partagé.
2. **Véhicule → Identifier sans SSH → Vérifier l’adaptateur sans SSH.** Si le téléphone n’obtient pas une adresse 169.254.x.x/16 et une route directe, arrêtez-vous. L’application ne change pas les réglages réseau et ne crée pas de partage Ethernet.
3. **Trouver la passerelle.** Confirmez l’envoi d’une seule demande d’identification sur le câble isolé. Une réponse peut contenir le VIN et l’adresse MAC. Ces champs ne sont ni extraits ni conservés. Une seule réponse valide propose une adresse. Confirmez-la avant **Confirmer et lire**. Vous pouvez aussi saisir une adresse de passerelle déjà vérifiée. Ne devinez pas l’adresse.
4. **Lire le résultat.** Un NBT classique est exclu. Une réponse Evo ne confirme pas ID4. Si la réponse manque ou paraît incohérente, gardez le statut inconnu. Relevez la version dans iDrive ou sur un rapport existant. Si vous la photographiez, masquez les données personnelles.
5. **Exporter le rapport de compatibilité.** Vérifiez l’aperçu puis choisissez la destination Android. Les champs inconnus ont la valeur `null`. Aucun ticket, mail ou partage automatique. GitHub est public. N’ajoutez aucun VIN, mot de passe, clé, empreinte, adresse réseau ou journal brut.

Le diagnostic ENET ne demande ni accès SSH ni archive. Il interroge le nom du poste et, si Evo est reconnu, sa version logicielle. La réponse n’est pas authentifiée. Une unité peut ne pas fournir ces informations. Les tests de transport ont utilisé des réponses synthétiques.

[Modèle de ticket facultatif](.github/ISSUE_TEMPLATE/compatibility.yml) pour un rapport relu et anonymisé.

<p>
  <img src="docs/vehicle-fr.png" height="402" alt="Accueil Material 3 en français, thème clair">
  <img src="docs/vehicle-en-night.png" height="402" alt="Accueil en anglais sur petit écran, thème sombre">
  <img src="docs/modules-fr.png" height="402" alt="Catalogue intégré avec Android Auto sélectionné et CarPlay en option">
</p>

*Écrans de l’application rendus par les [tests Android](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/runs/52773577149) sous Robolectric, sans connexion au véhicule.*

## Si SSH est déjà autorisé

Confirmez d’abord que **votre** poste est bien un NBT Evo avec iDrive 4. Dans **Diagnostic guidé**, lisez les prérequis. Sans autorisation root existante et empreinte OpenSSH SHA256 obtenue par une source indépendante de confiance, arrêtez-vous. Le bouton de vérification cible uniquement 169.254.199.99 sur le port 22, sans mot de passe. Une réponse ne suffit pas à prouver l’identité.

**Lire via Ethernet** vérifie la clé avant l’authentification puis contrôle QNX, les chemins ID4, la version logicielle, le décodeur vidéo, le chemin ACP, l’espace libre et la présence des deux dossiers applicatifs si disponibles. La session se ferme après lecture. Un refus peut être journalisé par le poste. Ne répétez pas les tentatives. Chaque méthode génère son propre rapport. Enregistrez-le avant de quitter l’application.

La [page officielle de Bavarian](https://ssh.bavarian-aa.uk/) est accessible sur demande dans le navigateur. [OSBimmer](https://osbimmer.com/about/) indique que son code est privé. Le client et son service externe n’ont pas été audités ici. ID4 Studio ne les intègre pas, ne les pilote pas et n’active ni ne désactive SSH.

## Modules

La bêta 4 contient le [paquet intact de Kordoff / Cars Done](https://github.com/cars-done/NBT-EVO-ID4-AACP/releases/tag/v1.7.2-beta). Le téléphone vérifie la taille de 3 171 886 octets, le SHA-256, les chemins et les empreintes des 26 fichiers, dont les 18 fichiers des deux modules et leurs manifestes. Le contrôle est réalisé à chaque ouverture de **Modules** et la copie temporaire est ensuite supprimée. Aucun programme tiers n’est exécuté. Le catalogue fonctionne sans connexion au dépôt d’origine.

**Voir les fichiers prévus** affiche 9 fichiers pour Android Auto, 16 avec CarPlay. Le plan exclut les deux fichiers de l’adaptateur Wi-Fi USB facultatif. Le choix reste local et ne modifie pas le ZIP. D’après le [guide de Kordoff](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/INSTALL.md), Android Auto utilise le Bluetooth du véhicule pour l’audio et les appels, même en USB. CarPlay dépend du dossier partagé avec Android Auto.

**L’installation dans la voiture est bloquée.** Même un ZIP conforme et la version NBTevo_E15413A ne prouvent pas la variante HWEL, la mémoire, les droits sur les dossiers, le comportement des programmes ni la restauration après coupure sur QNX. Aucun matériel physique validé. Ce projet ne touche ni au firmware, ni au démarrage, ni aux FSC, ni aux licences OEM, ni aux réglages de conduite.

## Idée pour la suite

Un module de températures pourrait afficher séparément l’huile moteur et le liquide de refroidissement, en °C, si des mesures documentées et fiables sont disponibles. Chaque valeur absente ou périmée resterait indisponible. Cette version ne lit aucun calculateur moteur et ne modifie aucun menu iDrive.

## Compiler

Utilisez JDK 17, Gradle 8.10.2, Android SDK 35 et build tools 35.0.0. Récupérez les [sources correspondantes et le ZIP inclus](OFFLINE.md). Lancez `sh checks/embed.sh /chemin/vers/NBT-Evo-ID4-1.7.2-beta-manual.zip` puis `gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug`. La [CI](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/workflows/android.yml) vérifie également le ZIP original. Le [banc SSH/SFTP et les essais de restauration](BANC.md) utilisent des cibles locales isolées et restent hors APK. [Signature des versions](SIGNING.md).

## Crédits et licences

Adaptation en lecture seule de [installer/headunit.py](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/installer/headunit.py), Copyright (C) 2026 Kordoff @ Cars Done. Cette adaptation apporte une interface Kotlin/Java, une vérification stricte de clé, des contrôles plus restrictifs et un rapport de compatibilité. Le code Android est diffusé sous [GPL-3.0-only](upstream/LICENSE-GPL-3.0.txt), sans garantie. [Sources de la bêta 4](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/lab-v0.1.0-beta.4/ID4-Studio-Sources.tar). Aucun logo de Cars Done repris.

Android Auto et les menus d’origine restent sous [PolyForm Noncommercial 1.0.0](upstream/LICENSE.md). CarPlay et l’installateur sont sous GPLv3. Consultez et conservez les [notices](upstream/NOTICE.md) et [licences tierces](upstream/THIRD-PARTY-LICENSES.txt). Aucun droit supplémentaire n’est accordé sur les paquets d’origine.
