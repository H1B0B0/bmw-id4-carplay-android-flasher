# ID4 Studio pour Android

[English](README.md) · [Sources](SOURCES.md) · [Tests et limites](EVIDENCE.md)

**[Télécharger ID4 Studio Lab · Bêta 2 · APK Android 11+](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/download/lab-v0.1.0-beta.2/ID4-Studio-Lab-0.1.0-beta.2.apk)**

Diagnostic en lecture seule et vérification du paquet CarPlay + Android Auto de [Kordoff / Cars Done](https://github.com/cars-done/NBT-EVO-ID4-AACP). Cette application ne modifie aucun fichier du véhicule. Elle ne contient pas les programmes à installer sur le poste.

Lab porte le nom de paquet `org.id4.studio.lab`. La [bêta 1](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/tag/v0.1.0-beta.1) peut rester installée. Si une ancienne version **Lab** signée autrement est présente, sauvegardez vos rapports et désinstallez uniquement Lab avant de changer de signature. La bêta 2 Lab utilise une clé de test à usage unique et ne se met pas à jour automatiquement. Vérifiez le [certificat et le SHA-256](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/tag/lab-v0.1.0-beta.2) avant installation.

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
</p>

*Écrans de l’application rendus par les [tests Android](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/runs/52770112775) sous Robolectric, sans connexion au véhicule.*

## Si SSH est déjà autorisé

Confirmez d’abord que **votre** poste est bien un NBT Evo avec iDrive 4. Dans **Diagnostic guidé**, lisez les prérequis. Sans autorisation root existante et empreinte OpenSSH SHA256 obtenue par une source indépendante de confiance, arrêtez-vous. Le bouton de vérification cible uniquement 169.254.199.99 sur le port 22, sans mot de passe. Une réponse ne suffit pas à prouver l’identité.

**Lire via Ethernet** vérifie la clé avant l’authentification puis contrôle QNX, les chemins ID4, la version logicielle, le décodeur vidéo, le chemin ACP, l’espace libre et la présence des deux dossiers applicatifs si disponibles. La session se ferme après lecture. Un refus peut être journalisé par le poste. Ne répétez pas les tentatives. Chaque méthode génère son propre rapport. Enregistrez-le avant de quitter l’application.

La [page officielle de Bavarian](https://ssh.bavarian-aa.uk/) est accessible sur demande dans le navigateur. [OSBimmer](https://osbimmer.com/about/) indique que son code est privé. Le client et son service externe n’ont pas été audités ici. ID4 Studio ne les intègre pas, ne les pilote pas et n’active ni ne désactive SSH.

## Modules

Dans **Modules**, ouvrez la [publication de Cars Done](https://github.com/cars-done/NBT-EVO-ID4-AACP/releases/tag/v1.7.2-beta), puis choisissez le ZIP manuel original `NBT-Evo-ID4-1.7.2-beta-manual.zip`. Le téléphone contrôle la taille, le SHA-256, les chemins et les empreintes des 26 fichiers, dont les 18 fichiers des deux modules et leurs manifestes. Il supprime la copie temporaire. Aucun fichier extrait ni exécuté.

**L’installation dans la voiture est bloquée.** Même un ZIP conforme et la version NBTevo_E15413A ne prouvent pas la variante HWEL, la mémoire, les droits sur les dossiers, le comportement des programmes ni la restauration après coupure sur QNX. Aucun matériel physique validé. Ce projet ne touche ni au firmware, ni au démarrage, ni aux FSC, ni aux licences OEM, ni aux réglages de conduite.

## Compiler

Utilisez JDK 17, Gradle 8.10.2, Android SDK 35 et build tools 35.0.0. Lancez `sh checks/run.sh` puis `gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug`. La [CI](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/workflows/android.yml) vérifie également le ZIP original. Les essais de panne et de récupération restent dans les tests Linux. [Signature des versions](SIGNING.md).

## Crédits et licences

Adaptation en lecture seule de [installer/headunit.py](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/installer/headunit.py), Copyright (C) 2026 Kordoff @ Cars Done. Cette adaptation apporte une interface Kotlin/Java, une vérification stricte de clé, des contrôles plus restrictifs et un rapport de compatibilité. Le code Android est diffusé sous [GPL-3.0-only](upstream/LICENSE-GPL-3.0.txt), sans garantie. Aucun logo de Cars Done repris.

Android Auto et les menus d’origine restent sous [PolyForm Noncommercial 1.0.0](upstream/LICENSE.md). CarPlay et l’installateur sont sous GPLv3. Consultez et conservez les [notices](upstream/NOTICE.md) et [licences tierces](upstream/THIRD-PARTY-LICENSES.txt). Aucun droit supplémentaire n’est accordé sur les paquets d’origine.
