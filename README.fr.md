# NBT Studio pour Android

**[Télécharger NBT Studio Lab pour Android 11+](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases)** · [English](README.md)

Choisissez **Lab bêta 7 ou ultérieure** dans les publications pour gérer les paquets et consulter les retours par version logicielle. La [bêta 6](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/tag/lab-v0.1.0-beta.6) comprend déjà NBT Studio, le diagnostic ENET en lecture seule, le catalogue de profils hors ligne et la simulation NBT classique.

La bêta 5 est la première version Lab signée avec la clé pérenne du projet. Installez la bêta 6 ou une version plus récente par-dessus la bêta 5. Si vous avez Lab bêta 2, 3 ou 4, exportez vos rapports puis désinstallez cette version Lab une seule fois avant de passer à la clé pérenne. Comparez le SHA-256 de l’APK et son certificat avec les valeurs indiquées sur la page de publication. [Signature et migration](SIGNING.md)

L’application s’affiche sous le nom **NBT Studio**. Son identifiant Android reste `org.id4.studio.lab`. Les fichiers publiés conservent les noms `ID4-Studio-Lab-<version>.apk` et `ID4-Studio-Sources.tar`.

NBT Studio propose un diagnostic ENET en lecture seule, un catalogue hors ligne et une simulation pour le NBT classique. L’activation et le flash sur le véhicule sont indisponibles pour les quatre profils.

## Identifier votre poste

Sans câble, touchez **Saisir la version iDrive** et recopiez uniquement le code logiciel affiché sur l’écran **Version** d’iDrive, par exemple `NBT_A12345Z` ou `NBTevo_A12345Z`. Sélectionnez ensuite l’interface affichée sur le poste, ou **Je ne sais pas**. Vous pouvez aussi choisir **Lire un rapport local** pour ouvrir un rapport de compatibilité v2 d’origine. Un code logiciel Evo identifie la famille. Le choix entre iDrive 4, 5 et 6 repose sur l’interface que vous déclarez voir. Si les informations manquent ou se contredisent, vérifiez le résultat avant de sélectionner un paquet.

### Diagnostic ENET direct

1. À l’arrêt, avec une alimentation stable et l’accord du propriétaire, reliez le téléphone en mode hôte USB à un adaptateur USB-C Ethernet puis à un câble ENET–OBD dédié. Laissez le partage Ethernet désactivé.
2. Depuis l’accueil, touchez **Tester l’Ethernet du téléphone**. Ce contrôle facultatif lit l’état réseau d’Android. Aucun message n’est envoyé au véhicule. La recherche exige une route Ethernet directe et une adresse IPv4 locale dans la plage `169.254.x.x/16`. Si Android voit l’Ethernet sans IPv4 adaptée, utilisez la saisie hors ligne. Une route locale seule ne confirme pas la passerelle.
3. Depuis l’accueil, touchez **Identifier sans SSH → Vérifier l’adaptateur sans SSH**. Si un profil est déjà sélectionné, passez par **À propos → Ouvrir le diagnostic ENET**. Touchez **Trouver la passerelle** et autorisez une seule demande d’identification sur le câble dédié. Vérifiez l’adresse proposée à partir d’une réponse valide unique ou saisissez une adresse déjà vérifiée. Touchez **Confirmer et lire**.
4. Choisissez **Voir le profil** pour exploiter le résultat directement, ou **Exporter le rapport de compatibilité** pour prévisualiser puis enregistrer le rapport v2 à l’emplacement de votre choix. L’absence d’IPv4 adaptée peut être consignée sous `NO_IPV4`. Relisez le rapport avant tout partage. Évitez de publier des VIN, identifiants, adresses réseau ou journaux bruts.

Le nouveau lanceur Lab ne propose plus l’ancien guide SSH. Le diagnostic ENET lit la famille annoncée par le poste et, si Evo est reconnu, la version logicielle disponible. La réponse n’est pas authentifiée. Le rapport distingue l’observation issue du diagnostic de l’interface que vous déclarez. Le HWEL exact, la RAM installée et l’interface active restent à confirmer.

## Profils et gestion des paquets

Ouvrez le profil identifié et choisissez **Gérer le paquet**. Chaque profil accepte uniquement son archive de référence. Si vous avez déjà le fichier sur le téléphone, **Importer un ZIP local** fonctionne hors ligne. L’application vérifie la taille exacte et le SHA-256 avant de conserver une copie privée. Ce contrôle porte sur l’intégrité du fichier. Aucun contenu du ZIP n’est extrait ni exécuté.

| Profil | Paquet et portée du contrôle |
| --- | --- |
| **NBT classique (HU_NBT)** | Importez le [ZIP Python d’origine de valinet, version 154](https://github.com/valinet/nbt-aacp/releases/tag/v2026.12.25.154-0d6c4616) ou choisissez **Télécharger depuis GitHub**, puis confirmez le téléchargement de 5,7 Mo en Wi-Fi ou données mobiles, câble Ethernet débranché. Aucun diagnostic n’est envoyé. Lab lit l’index du ZIP vérifié et indique les composants Android Auto et CarPlay qu’il y trouve. |
| **NBT Evo · iDrive 4** | Choisissez **Utiliser le paquet inclus** pour créer une copie locale de l’[archive intacte de Cars Done 1.7.2-beta](https://github.com/cars-done/NBT-EVO-ID4-AACP/releases/tag/v1.7.2-beta). Le contrôle porte sur la taille et le SHA-256 de l’archive, ainsi que sur les chemins et les empreintes des 26 fichiers. L’aperçu existant affiche 9 fichiers Android Auto ou 16 avec CarPlay. Les deux fichiers de l’adaptateur Wi-Fi USB facultatif restent hors de cette sélection. |
| **NBT Evo · iDrive 5** | Importez le ZIP de référence de [st1ng / CarPlay Advanced 1.5.3](https://github.com/st1ng/nbtevo-carplay-advanced/releases/tag/v1.5.3). Les options du projet d’origine nécessitent CarPlay déjà actif et une interface prise en charge. Lab vérifie uniquement le ZIP. |
| **NBT Evo · iDrive 6** | Importez le ZIP de référence de [Sq00ky / NBT-AAD 1.9.134](https://github.com/Sq00ky/Supra-iDrive6-Android-Auto/releases/tag/v1.9.134). Ce ZIP contient le plugin Android Auto. Le projet d’origine nécessite CarPlay déjà actif et des composants séparés. Il rapporte des essais sur la Supra J29 et certaines BMW. Lab vérifie uniquement le ZIP. |

**Sauvegarder le paquet** conserve une deuxième copie vérifiée du ZIP dans l’application. Une fois la sauvegarde vérifiée, **Retirer la copie locale** efface la copie active. **Restaurer le paquet** la rétablit à partir de la sauvegarde vérifiée. Désinstaller l’application efface les deux copies. Ces opérations portent uniquement sur les ZIP du téléphone et ne nécessitent ni connexion ni redémarrage du véhicule.

Si le code logiciel correspond exactement à un retour positif publié, le profil précise s’il concerne Android Auto, CarPlay ou les deux. L’index couvre **19 versions distinctes du NBT classique** et **quatre versions du NBT Evo ID4**. Deux véhicules équipés de la même version peuvent donner des résultats différents. [Retours NBT classique](https://github.com/valinet/nbt-aacp/blob/8335a3a701dc3208a65b350b2723714e38d8bf9a/docs/COMPATIBILITY.md#all-reports-by-car) · [Retours Evo ID4](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/README.md#reports-from-owners)

<p>
  <img src="docs/nbt-home.png" height="402" alt="Accueil de NBT Studio avec test Ethernet et identification hors ligne">
  <img src="docs/nbt-classic.png" height="402" alt="Profil NBT classique avec contrôle du ZIP local et simulation">
  <img src="docs/nbt-bench.png" height="402" alt="Résultats des trois scénarios de simulation du NBT classique">
</p>

## Tests et limites

La simulation NBT classique couvre un cycle complet avec sauvegarde et restauration, une reprise depuis le journal après interruption et un refus de poursuivre avec une sauvegarde altérée. Elle utilise des données fictives en mémoire. Les tests Android couvrent la sélection des profils, le contrôle des paquets et le parcours ENET avec des réponses synthétiques. Des tests distincts sur ordinateur vérifient le transfert de fichiers sur la boucle locale, la sauvegarde et la restauration de fichiers synthétiques, dont les sélections Evo ID4 de 9 et 16 fichiers.

L’exécution sur iDrive, la compatibilité matérielle, l’audio, la vidéo et la reprise après coupure de courant sur le stockage QNX restent à vérifier. Un ZIP conforme ou un code logiciel reconnu apporte un élément de diagnostic. [Essais du banc](BANC.md) · [Critères de qualification](QUALIFICATION.md)

## Compiler

Utilisez JDK 17, Gradle 8.10.2, Android SDK 35 et Build Tools 35.0.0. Récupérez les [sources correspondantes et le ZIP d’origine](OFFLINE.md). Exécutez les commandes suivantes.

```sh
sh checks/embed.sh /chemin/vers/NBT-Evo-ID4-1.7.2-beta-manual.zip
gradle --no-daemon :modules:test :app:testLabUnitTest :app:assembleLab
```

Les tests des modules et de Lab Android couvrent la validation des archives, la sauvegarde et la restauration locales ainsi que le rejet des réseaux ou redirections de téléchargement inadaptés. Définissez `NBT_CLASSIC_ZIP` avec le chemin d’une copie locale du ZIP valinet v154 d’origine pour vérifier aussi cette archive hors ligne.

[La CI Android](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/workflows/android.yml) vérifie également l’archive embarquée. La [validation sur hôte Linux](BANC.md) s’exécute en dehors de l’APK. Chaque publication fournit `ID4-Studio-Sources.tar` et sa somme de contrôle. [Inventaire des sources](SOURCES.md)

## Crédits et licences

Adaptation en lecture seule de [installer/headunit.py](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/installer/headunit.py), Copyright © 2026 Kordoff @ Cars Done. Cette adaptation apporte une interface Kotlin/Java, des contrôles plus restrictifs et un rapport de compatibilité. Le code Android est diffusé sous [GPL-3.0-only](upstream/LICENSE-GPL-3.0.txt), sans garantie. Aucun logo de Cars Done n’est repris.

La distribution est non commerciale. L’archive intacte de Cars Done est incluse en tant qu’œuvre indépendante. Android Auto et les menus d’origine restent sous [PolyForm Noncommercial 1.0.0](upstream/LICENSE.md). CarPlay et l’installateur sont sous GPLv3. Le code de FAAD2 est copyright © Nero AG, www.nero.com. Conservez les [notices d’origine](upstream/NOTICE.md) et les [licences tierces](upstream/THIRD-PARTY-LICENSES.txt) avec toute redistribution autorisée.
