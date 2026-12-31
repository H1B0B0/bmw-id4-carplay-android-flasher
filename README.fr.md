# NBT Studio pour Android

**[Publications de NBT Studio Lab pour Android 11+](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases)** · [English](README.md)

Depuis la bêta 5, installez la mise à jour par-dessus la version précédente. Si vous avez Lab bêta 2, 3 ou 4, exportez vos rapports puis désinstallez cette ancienne Lab une seule fois avant de passer à la clé pérenne. Comparez le SHA-256 de l’APK et son certificat avec les valeurs indiquées sur la page de publication. [Signature et migration](SIGNING.md)

L’application s’affiche sous le nom **NBT Studio**. Son identifiant Android reste `org.id4.studio.lab`. Les fichiers publiés conservent les noms `ID4-Studio-Lab-<version>.apk` et `ID4-Studio-Sources.tar`.

Si votre rapport bêta 14 indique `NET_ETH_LOCAL_VALIDATED`, touchez **Me connecter** dans la bêta 15. Android a validé Ethernet sans déclarer d’accès Internet sur cette interface. Studio vérifie maintenant la concordance de l’adresse privée, la route directe /24 et la liaison de la socket au câble, même quand les données mobiles restent actives sur un réseau distinct. Le contrôle local n’envoie aucun paquet.

Dans le rapport, `LOCAL_ROUTE_VERIFIED` avec `route=true` confirme la route sur le téléphone. `ENET_UNKNOWN` indique que le poste reste inconnu. La recherche de passerelle reste désactivée sur ce réseau. `CABLE_ROUTE` signale une route absente ou non conforme et `PIN_FAILED` un échec de la liaison à l’interface. Les refus en présence d’un portail captif ou d’Internet validé sur le câble restent en place. Le diagnostic ne teste pas SSH. Aucune écriture ni activation sur le véhicule.

En bêta 16, **Me connecter** revérifie la présence d’une adresse privée si la demande Ethernet automatique expire au bout de 25 secondes. Ce contrôle permet de détecter un partage apparu après les deux premières secondes, même si Android ne le présente pas comme un réseau disponible. Il n’y a pas de deuxième demande automatique.

Si le système signale une interruption ou une indisponibilité temporaire (`EINTR` ou `EAGAIN`) pendant la liaison à l’interface, Studio ferme la socket puis réessaie le contrôle local sur le même câble pendant 20 secondes maximum. Le rapport indique `PIN_TIMEOUT` si le problème persiste. Un refus de permission (`PIN_DENIED`), une option non prise en charge (`PIN_UNSUPPORTED`), un nom ou un numéro d’interface non vérifiable (`PIN_INTERFACE`) ou un descripteur indisponible (`PIN_DESCRIPTOR`) arrêtent le contrôle immédiatement. Une erreur non identifiée reste `PIN_FAILED`. Ni la découverte ni la lecture du poste ne sont rejouées.

## Identifier votre poste

Sans câble, touchez **Saisir la version iDrive** et recopiez uniquement le code logiciel affiché sur l’écran **Version** d’iDrive, par exemple `NBT_A12345Z` ou `NBTevo_A12345Z`. Sélectionnez ensuite l’interface affichée sur le poste, ou **Je ne sais pas**. Vous pouvez aussi choisir **Lire un rapport local** pour ouvrir un rapport de compatibilité v2 d’origine. Un code logiciel Evo identifie la famille. Le choix entre iDrive 4, 5 et 6 repose sur l’interface que vous déclarez voir. Si les informations manquent ou se contredisent, vérifiez le résultat avant de sélectionner un paquet.

Si ENET a reconnu un NBT classique, le champ `firmware` peut rester vide. Recopiez la référence de l’écran puis touchez **Voir le profil** et **Exporter avec la référence iDrive**. Le rapport v2 garde le diagnostic d’origine et place la saisie dans `screenReference`. Une saisie seule porte le motif `SCREEN_ONLY`. Elle ne valide ni le réseau ni la compatibilité. Les rapports annotés nécessitent la bêta 13 ou ultérieure.

### Diagnostic avec partage Ethernet

1. À l’arrêt, avec l’accord du propriétaire, fermez les autres applications de diagnostic et branchez le câble ENET–OBD dédié via l’adaptateur Ethernet–USB-C. Coupez le Wi-Fi et activez le partage Ethernet. Le mode avion est facultatif.
2. Touchez **Me connecter**. Studio vérifie qu’un seul câble utilise un sous-réseau privé `/24` de `10.0.0.0/8`, `172.16.0.0/12` ou `192.168.0.0/16`. Quand le réseau mobile est aussi actif ou que le partage n’apparaît pas comme réseau Android, Studio exige que le système associe chaque socket au câble. En cas de refus ou d’ambiguïté, le diagnostic s’arrête. Utilisez **Exporter le rapport de compatibilité** pour connaître le motif.
3. Choisissez **Envoyer une fois** puis **Confirmer et lire** si une passerelle unique répond sur ce câble. Aucune adresse à saisir. Rétablissez vos réglages habituels après le test.

Si un ancien rapport indique `ROUTE` et `OTHER_NETWORK`, la vérification des réseaux Android a arrêté le diagnostic avant la recherche de la passerelle. Ce code seul ne permet pas de savoir quel réseau est en cause. Depuis la bêta 13, le champ `networkDetail` précise le contrôle qui a échoué, par exemple `NET_METADATA` si des informations Android manquent ou `NET_MOBILE_ROUTE` si une route mobile indique une autre interface. Les noms d’interface et les adresses restent sur le téléphone. Utilisez la bêta 13 ou ultérieure pour relire ces nouveaux détails.

La vérification locale de la destination ne confirme pas la présence du véhicule. La lecture ENET du modèle fonctionne sans SSH. Essais sur émulateur Android en boucle locale et sur réseaux simulés. La compatibilité avec votre téléphone et votre véhicule reste à confirmer.

### Diagnostic ENET direct sans partage

1. À l’arrêt, avec une alimentation stable et l’accord du propriétaire, reliez le téléphone en mode hôte USB à un adaptateur USB-C Ethernet puis à un câble ENET–OBD dédié. Laissez le partage Ethernet désactivé.
2. Depuis l’accueil, touchez **Tester le mode direct sans partage**. Ce contrôle facultatif lit l’état réseau d’Android. Aucun message n’est envoyé au véhicule. La recherche exige une route Ethernet directe et une adresse IPv4 locale dans la plage `169.254.x.x/16`. Si Android voit l’Ethernet sans IPv4 adaptée, utilisez la saisie hors ligne. Une route locale seule ne confirme pas la passerelle.
3. Depuis l’accueil, touchez **Mode direct sans partage · Options → Vérifier l’adaptateur sans SSH**. Si un profil est déjà sélectionné, passez par **À propos → Ouvrir le diagnostic ENET**. Si Android perd la liaison, touchez **Demander Ethernet à Android**. Lorsque le bouton **Réglages avec maintien Ethernet (2 min max.)** est proposé, il ouvre les réglages Android en gardant temporairement la demande active. Studio vérifie la liaison au retour.
4. Sur une liaison adaptée, touchez **Trouver la passerelle** et autorisez une seule demande d’identification. Vérifiez l’adresse proposée à partir d’une réponse valide unique ou saisissez une adresse déjà vérifiée. Touchez **Confirmer et lire**.
5. Choisissez **Voir le profil** pour exploiter le résultat directement, ou **Exporter le rapport de compatibilité** pour prévisualiser puis enregistrer le rapport v2 à l’emplacement de votre choix. Le mode direct distingue une IPv4 absente (`NO_IPV4`), une plage différente (`IPV4_WRONG_RANGE`) et un mauvais préfixe (`IPV4_WRONG_PREFIX`). Relisez le rapport avant tout partage. Évitez de publier des VIN, identifiants, adresses réseau ou journaux bruts.

Le nouveau lanceur Lab ne propose plus l’ancien guide SSH. Le diagnostic ENET lit la famille annoncée par le poste et, si Evo est reconnu, la version logicielle disponible. La réponse n’est pas authentifiée. Le rapport distingue l’observation issue du diagnostic de l’interface que vous déclarez. Le HWEL exact, la RAM installée et l’interface active restent à confirmer.

## Profils et gestion des paquets

Ouvrez le profil identifié et choisissez **Gérer le paquet**. Chaque profil accepte uniquement son archive de référence. Si vous avez déjà le fichier sur le téléphone, **Importer un ZIP local** fonctionne hors ligne. L’application vérifie la taille exacte et le SHA-256 avant de conserver une copie privée du ZIP.

| Profil | Paquet et portée du contrôle |
| --- | --- |
| **NBT classique (HU_NBT)** | Importez le [ZIP Python d’origine de valinet, version 154](https://github.com/valinet/nbt-aacp/releases/tag/v2026.12.25.154-0d6c4616) ou choisissez **Télécharger depuis GitHub**, puis confirmez le téléchargement de 5,7 Mo en Wi-Fi ou données mobiles, câble Ethernet débranché. Aucun diagnostic n’est envoyé. Lab lit l’index du ZIP vérifié et indique les composants Android Auto et CarPlay qu’il y trouve. |
| **NBT Evo · iDrive 4** | Choisissez **Utiliser le paquet inclus** pour créer une copie locale de l’[archive intacte de Cars Done 1.7.2-beta](https://github.com/cars-done/NBT-EVO-ID4-AACP/releases/tag/v1.7.2-beta). Le contrôle porte sur la taille et le SHA-256 de l’archive, ainsi que sur les chemins et les empreintes des 26 fichiers. L’aperçu existant affiche 9 fichiers Android Auto ou 16 avec CarPlay. Les deux fichiers de l’adaptateur Wi-Fi USB facultatif restent hors de cette sélection. |
| **NBT Evo · iDrive 5** | Importez le ZIP de référence de [st1ng / CarPlay Advanced 1.5.3](https://github.com/st1ng/nbtevo-carplay-advanced/releases/tag/v1.5.3). Les options du projet d’origine nécessitent CarPlay déjà actif et une interface prise en charge. |
| **NBT Evo · iDrive 6** | Importez le ZIP de référence de [Sq00ky / NBT-AAD 1.9.134](https://github.com/Sq00ky/Supra-iDrive6-Android-Auto/releases/tag/v1.9.134). Ce ZIP contient le plugin Android Auto. Le projet d’origine nécessite CarPlay déjà actif et des composants séparés. Il rapporte des essais sur la Supra J29 et certaines BMW. |

**Sauvegarder le paquet** conserve une deuxième copie vérifiée du ZIP dans l’application. Une fois la sauvegarde vérifiée, **Retirer la copie locale** efface la copie active. **Restaurer le paquet** la rétablit à partir de la sauvegarde vérifiée. Désinstaller l’application efface les deux copies. Ces opérations portent uniquement sur les ZIP du téléphone et ne nécessitent ni connexion ni redémarrage du véhicule.

Si le code logiciel correspond exactement à un retour positif publié, le profil précise s’il concerne Android Auto, CarPlay ou les deux. L’index couvre **19 versions distinctes du NBT classique**. La bêta 8 porte l’index NBT Evo ID4 de quatre à **sept versions**. Deux véhicules équipés de la même version peuvent donner des résultats différents. [Retours NBT classique](https://github.com/valinet/nbt-aacp/blob/8335a3a701dc3208a65b350b2723714e38d8bf9a/docs/COMPATIBILITY.md#all-reports-by-car) · [Retours Evo ID4](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/6bd263e0c9ea4a02de4010b08c1ca7ca34ef78d6/README.md#reports)

### Préparer les fichiers locaux

Ouvrez un profil et touchez **Préparer les fichiers locaux → Préparer sur cet appareil**. Le ZIP ID4 est intégré. Pour les autres profils, importez ou restaurez d’abord l’archive de référence dans **Gérer le paquet**. Chaque profil dispose de son propre dossier dans le stockage privé Android. L’application relit les fichiers et leurs empreintes à chaque ouverture.

| Profil | Fichiers dans le dossier préparé | Octets |
|---|---:|---:|
| NBT classique · fichiers applicatifs | 15 | 9 570 613 |
| Evo ID4 · Android Auto et CarPlay hors Wi-Fi USB | 13 | 3 186 309 |
| Evo ID5 · menu CarPlay Advanced standard | 5 | 212 840 |
| Evo ID6 · extension Android Auto | 5 | 314 415 |

**Retirer les fichiers préparés** demande confirmation. Le ZIP et sa sauvegarde restent disponibles. La préparation ne lance aucun composant, ne crée aucun marqueur d’installation sur le poste et ne fournit aucune autorisation de déploiement. [Périmètre et contrôles](BANC.md#préparation-persistante)

### Tester la copie des composants

Quand le ZIP a été vérifié dans **Gérer le paquet**, touchez **Tester la copie des composants**. Sur Evo ID4, le coffre utilise la sélection combinée. Ouvrez **Examiner le paquet Evo ID4** pour choisir la sélection Android Auto seule ou cocher **Inclure Apple CarPlay** et essayer la sélection combinée.

L’application copie les octets sélectionnés dans un fichier agrégé non exécutable du cache privé. Elle contrôle la taille, le SHA-256 de chaque composant et les en-têtes ELF32 petit-boutistes des binaires. Elle vérifie une seconde copie, retire le fichier de test, le restaure par renommage et le relit avant de nettoyer les fichiers temporaires. Le SHA-256 affiché couvre les octets concaténés dans l’ordre du plan. [Portée de l’essai](BANC.md#essai-de-copie-dans-le-cache-android)

| Sélection | Fichiers | Octets | En-têtes ELF32 |
| --- | ---: | ---: | --- |
| NBT classique · valinet v154 | 8 sur les 43 fichiers contrôlés par le manifeste | 8 570 832 | 4 x86 |
| Evo ID4 · Android Auto | 9 | 1 392 804 | 2 ARM |
| Evo ID4 · Android Auto et CarPlay | 16 | 3 186 336 | 4 ARM |
| Evo ID5 · menu standard CarPlay Advanced | 5 | 212 840 | 1 ARM |
| Evo ID6 · extension Android Auto NBT-AAD | 5 | 314 415 | 1 ARM |

L’essai s’effectue hors ligne dans le cache du téléphone. La sauvegarde du poste, l’installation sous QNX, la conformité des licences et la compatibilité matérielle restent hors de sa portée.

### Autres fonctions Lab

- **NBT classique.** Le manifeste v154 vérifie individuellement 43 fichiers du paquet. Les clés et certificats sont exclus du contrôle individuel. Depuis **Gérer le paquet**, **Tester le retour arrière A/B en local** utilise un ZIP fictif en A et le ZIP v154 vérifié en B dans le cache privé. À expiration, l’essai retrouve A. Après confirmation et réouverture, B reste sélectionné.
- **NBT Evo ID4.** L’aperçu calcule l’espace requis pour la sélection et affiche les conditions du banc hors ligne. Restent à vérifier la famille Evo, l’interface ID4, le décodeur vidéo, le Bluetooth, l’état des emplacements, l’espace libre et une sauvegarde indépendante. La sélection avec CarPlay ajoute la puce Apple. L’aperçu ne mesure rien sur le matériel.
- **NBT Evo ID5 et ID6.** Après contrôle de l’archive de référence, l’inventaire répertorie 92 fichiers du projet CarPlay Advanced pour ID5 et 5 fichiers du plugin NBT-AAD pour ID6. Ces vérifications portent sur les fichiers du ZIP.
- **Diagnostic USB passif.** Dans **Tester le mode direct sans partage**, si Android ne détecte pas de réseau Ethernet ou si aucune IPv4 n’est disponible, NBT Studio examine les descripteurs USB déjà recensés par Android pour signaler un éventuel adaptateur réseau. Ce contrôle n’envoie aucun message au poste.
- **NBT Manager, en option.** Le volet de l’application tierce de NBTFoundry apparaît sur les profils NBT classique, dont la prise en charge est expérimentale, et Evo ID6. Après confirmation, NBT Studio ouvre l’application si son certificat de signature correspond à celui de la version Google Play ou, si elle est absente, sa fiche Google Play. NBT Studio ne transmet aucun rapport ni donnée du véhicule et ne lance aucun appairage.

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

Les tests des modules et de Lab Android couvrent la validation des archives, la sauvegarde et la restauration locales ainsi que le rejet des réseaux ou redirections de téléchargement inadaptés. Définissez `NBT_CLASSIC_ZIP` avec le chemin d’une copie locale du ZIP valinet v154 d’origine pour vérifier aussi cette archive hors ligne. Pour les contrôles d’inventaire Evo hors ligne, renseignez `NBT_ID5_ZIP` et `NBT_ID6_ZIP` avec les chemins des ZIP de référence du tableau.

[La CI Android](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/workflows/android.yml) vérifie également l’archive embarquée. La [validation sur hôte Linux](BANC.md) s’exécute en dehors de l’APK. Chaque publication fournit `ID4-Studio-Sources.tar` et sa somme de contrôle. [Inventaire des sources](SOURCES.md)

## Crédits et licences

Adaptation en lecture seule de [installer/headunit.py](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/installer/headunit.py), Copyright © 2026 Kordoff @ Cars Done. Cette adaptation apporte une interface Kotlin/Java, des contrôles plus restrictifs et un rapport de compatibilité. Le code Android est diffusé sous [GPL-3.0-only](upstream/LICENSE-GPL-3.0.txt), sans garantie. Aucun logo de Cars Done n’est repris.

La distribution est non commerciale. L’archive intacte de Cars Done est incluse en tant qu’œuvre indépendante. Android Auto et les menus d’origine restent sous [PolyForm Noncommercial 1.0.0](upstream/LICENSE.md). CarPlay et l’installateur sont sous GPLv3. Le code de FAAD2 est copyright © Nero AG, www.nero.com. Conservez les [notices d’origine](upstream/NOTICE.md) et les [licences tierces](upstream/THIRD-PARTY-LICENSES.txt) avec toute redistribution autorisée.
