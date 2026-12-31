# Qualification NBT Studio Lab · Bêta 10

**Diagnostic en lecture seule, préparation locale par profil et essais de copie sur le téléphone.** Les profils couvrent le NBT classique et les NBT Evo iDrive 4, 5 et 6. Le déploiement sur véhicule et la sauvegarde des données du poste sont indisponibles.

## Identifier un profil hors ligne

1. Dans l’accueil, toucher **Saisir la version iDrive**. Recopier uniquement le **Code logiciel** affiché sur l’écran **Version** d’iDrive. Un code `NBT_` désigne la famille classique et un code `NBTevo_` désigne la famille Evo.
2. Indiquer l’interface observée (**iDrive 4**, **iDrive 5**, **iDrive 6** ou **Je ne sais pas**), puis toucher **Voir le profil**. Le choix de l’interface est déclaratif. Un code Evo seul laisse l’interface inconnue.
3. Pour utiliser un rapport **id4-compatibility/2** d’origine, choisir **Lire un rapport local** depuis l’accueil. Un rapport sans famille reconnue permet de saisir le code manuellement. Des indications contradictoires laissent le profil à clarifier avant de sélectionner un paquet.

## Tester le partage Ethernet à l’arrêt

Sur le câble dédié au véhicule autorisé, activez le mode avion, coupez le Wi-Fi et activez le partage Ethernet. Choisissez **Me connecter**. Sur un câble isolé en `192.168.x.x/24`, seule une demande explicitement confirmée peut partir. Une réponse unique sur ce sous-réseau est nécessaire avant **Confirmer et lire**. Toute modification de l’interface détectée impose de recommencer. Seuls des essais avec interfaces et réponses simulées ont été réalisés.

## Vérifier la liaison ENET directe sans partage à l’arrêt

1. Sur le véhicule autorisé et stationné, maintenir une alimentation stable et relier le téléphone Android 11 ou plus récent à l’adaptateur USB-C Ethernet en mode hôte et au câble ENET–OBD dédié. Laisser le partage Ethernet désactivé.
2. Dans l’accueil, **Tester le mode direct sans partage** effectue un contrôle local passif, sans trafic vers le poste. Si Android ne signale aucun réseau Ethernet ou si l’Ethernet est dépourvu d’adresse IPv4, NBT Studio lit les descripteurs des périphériques USB déjà détectés par Android pour donner un indice supplémentaire. Certains adaptateurs utilisent des interfaces propres au fabricant.
3. Depuis l’accueil, toucher **Mode direct sans partage · Options**. Avec un profil déjà sélectionné, passer par **À propos → Ouvrir le diagnostic ENET**. Toucher **Vérifier l’adaptateur sans SSH**. La lecture exige une adresse IPv4 Ethernet locale en `169.254.x.x/16` et une route directe.
4. Sur cette liaison isolée, choisir **Trouver la passerelle → Envoyer une fois**. Vérifier l’adresse proposée par une réponse unique, ou saisir une adresse déjà vérifiée indépendamment, puis choisir **Confirmer et lire**. Si aucune adresse ne peut être vérifiée, conserver le résultat d’échec et utiliser la saisie hors ligne.
5. Si une famille a été reconnue, **Voir le profil** ouvre la vérification hors ligne. Pour conserver le résultat, choisir **Exporter le rapport de compatibilité** avant de quitter le diagnostic, relire l’aperçu JSON puis toucher **Choisir la destination**. Dans le sélecteur Android, choisir un emplacement local, par exemple **Téléchargements**. Le nom proposé est `id4-compatibility.json`. Écarter les VIN, identifiants réseau et secrets de tout fichier partagé.

L’ancien guide SSH n’est plus accessible depuis le lanceur Lab. Le parcours de diagnostic disponible passe par ENET.

### Si la détection s’arrête

- `NO_ADAPTER` indique qu’Android n’expose aucun réseau Ethernet à l’application lors du contrôle. Le résultat reste compatible avec un adaptateur USB présent. Pour vérifier l’adaptateur séparément, utiliser un port LAN connu et un câble Ethernet ordinaire, partage désactivé. Sur ce réseau, utiliser uniquement **Tester le mode direct sans partage**.
- Si le rapport indique `ethernet=true`, `route=false` et `NO_IPV4`, l’application a détecté une interface Ethernet. Au moment du contrôle, elle n’y a trouvé aucune IPv4 locale de liaison en `169.254.x.x/16`. Les rapports antérieurs à la bêta 10 incluent sous ce même motif les cas `IPV4_WRONG_RANGE` et `IPV4_WRONG_PREFIX`. Il ne prouve ni une panne de la passerelle ni une incompatibilité du poste.
- Sur la liaison dédiée, vérifier que le partage Ethernet est désactivé et que le système iDrive est allumé. Rebrancher l’adaptateur côté téléphone, attendre la stabilisation du lien, puis relancer **Vérifier l’adaptateur sans SSH**. Si le refus persiste, regarder si Android affiche une IPv4 Ethernet et son préfixe, sans saisir une passerelle supposée. Noter la présence éventuelle d’un voyant de liaison. Une adresse Wi-Fi ou mobile ne renseigne pas sur l’interface Ethernet.
- Le contrôle passif de l’accueil affiche un état temporaire. Pour conserver une cause de refus, refaire le contrôle via **Vérifier l’adaptateur sans SSH** et exporter le rapport depuis cet écran. L’application ne tient aucun historique permanent.
- Si Android perd Ethernet, toucher **Demander Ethernet à Android** depuis le diagnostic. Lorsque le bouton **Réglages avec maintien Ethernet (2 min max.)** est proposé, il ouvre les réglages Android et maintient temporairement la demande. Studio vérifie la liaison, l’adresse IPv4 et la route locale au retour. La découverte exige toujours une action explicite.
- Une route locale permet de tenter la découverte. La réponse de la passerelle reste à vérifier. La découverte refuse notamment un deuxième réseau Ethernet, une route par défaut et une interface qu’Android marque comme capable d’accéder à Internet.
- La lecture ENET, la saisie manuelle et l’export vers le stockage local fonctionnent sans accès Internet.

## Ce que permet de conclure chaque observation

| Observation | Conclusion admissible | Limite |
|---|---|---|
| ENET F197 répond HU_NBT | NBT classique déclaré. Diagnostic en lecture seule | Réponse non authentifiée. Paquet Evo incompatible avec ce profil |
| ENET F197 répond HU_NBT2 ou HU_NBT_EVO | Famille Evo déclarée | Aucune certitude sur ID4, ID5 ou ID6 |
| ENET F189 répond par une version Evo reconnue | Chaîne exacte, si disponible | Ne prouve ni intégrité ni HWEL |
| Code Evo saisi et interface indiquée par l’utilisateur | Profil Evo déclaré pour consulter un paquet | HWEL, mémoire et interface active restent à vérifier |
| Aucun résultat ou valeur ambiguë | Famille ou interface inconnue | Vérification nécessaire sur le même poste |

Dans le rapport version 2, `type` prend les valeurs `CLASSIC`, `EVO` ou `UNKNOWN`. Le rapport ENET laisse inconnus `activeHmi`, `hmiVersion`, `HWEL`, `SWFL`, `BTLD`, `CAFD`, `ramMiB` et `firmwareHash`. La chaîne de version acceptée occupe tout le champ, hormis un éventuel retour à la ligne. Dans certains rapports plus anciens, un libellé ID4 ou le champ `id4PathsObserved` décrit des dossiers observés. L’interface active reste à établir.

## Examiner les paquets sur le téléphone

Depuis **Détail du profil → Gérer le paquet**, chaque profil utilise son ZIP de référence. La vérification porte sur sa taille et son SHA-256. Les copies et leur restauration restent dans le stockage privé du téléphone. Désinstaller l’application efface les deux copies. Les programmes du ZIP ne sont pas exécutés.

| Profil | Vérification disponible |
|---|---|
| NBT classique | **Importer un ZIP local** pour le paquet Python valinet v154. Le manifeste contrôle 43 fichiers individuellement et exclut les clés et certificats de ce contrôle. **Tester le retour arrière A/B en local** utilise le cache privé. **Simuler un flash** depuis le profil utilise des données fictives en mémoire. |
| NBT Evo iDrive 4 | **Utiliser le paquet inclus** pour conserver le ZIP Cars Done 1.7.2-beta. **Examiner le paquet Evo ID4** vérifie ses 26 fichiers et présente une sélection de 9 fichiers pour Android Auto ou 16 avec CarPlay. **Conditions du plan Evo ID4** calcule l’espace minimal et liste les vérifications en attente, dont le décodeur vidéo, le Bluetooth et la puce Apple si CarPlay est sélectionné. |
| NBT Evo iDrive 5 | **Importer un ZIP local** pour CarPlay Advanced 1.5.3. L’inventaire porte sur 92 fichiers du projet. Les options du projet exigent déjà CarPlay et une interface prise en charge. |
| NBT Evo iDrive 6 | **Importer un ZIP local** pour NBT-AAD 1.9.134. L’inventaire porte sur 5 fichiers de l’extension Android Auto. Le projet exige déjà CarPlay et des composants supplémentaires. |

La sélection de 9 fichiers est un aperçu Android Auto propre à NBT Studio. L’installateur PC de Cars Done prévoit les composants CarPlay dans les deux cas. Il peut écarter la paire Wi-Fi USB sous certaines conditions. Les 16 entrées de l’aperçu combiné regroupent alors les 13 fichiers restants et trois métadonnées du ZIP manuel. L’espace affiché dépend de la sélection. L’espace réellement libre sur le poste reste à mesurer. [Installateur Cars Done 1.7.2-beta](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/installer/headunit.py#L233-L255)

**Préparer les fichiers locaux** vérifie et conserve la sélection du profil dans le stockage de l’application. **Tester la copie des composants** exerce la copie, le contrôle d’intégrité et la restauration dans le cache. Dans **Examiner le paquet Evo ID4**, l’essai suit la case **Inclure Apple CarPlay**. Depuis **Gérer le paquet**, il utilise la sélection combinée pour Evo ID4. [Sélections par profil](README.fr.md#tester-la-copie-des-composants)

## Portée des essais

Les tests Android couvrent l’ouverture des profils, le diagnostic avec des réponses synthétiques, l’export JSON et la vérification des ZIP. L’essai de copie travaille sur les octets sélectionnés et vérifie leur relecture après restauration locale. Le banc sur ordinateur exerce la préparation de fichiers synthétiques, le retour arrière et la reprise après interruption. Il utilise un serveur SFTP local pour certains scénarios. La disponibilité de SFTP, le comportement des renommages sous QNX et la reprise après coupure de courant restent à vérifier sur un poste récupérable.

La liaison avec un vrai poste, son matériel, les fonctions audio et vidéo, la projection, les conditions de licence et la restauration des données du poste restent à valider avant tout déploiement. Une sauvegarde de ZIP dans l’application sert à restaurer ce ZIP sur le téléphone.

## Critères à satisfaire sur un banc autorisé

1. Établir sur **le même poste** le modèle, la référence matérielle exacte HWEL, la mémoire, le logiciel et la version du HMI effectivement chargé. Conserver un relevé technique expurgé provenant d’une source autorisée. Une photo de version peut orienter la recherche sans remplacer les références matérielles.
2. Vérifier l’architecture et les emplacements du profil concerné. Sur Evo ID4, confirmer le rôle des nœuds Jacinto et OMAP ainsi que la propriété et les droits des dossiers applicatifs. Contrôler les volumes, la place disponible et les fonctions vidéo, ACP, audio et Bluetooth. Refuser conflits, versions ambiguës et dossiers non attribuables.
3. Sur une cible récupérable, vérifier une copie indépendante et un moyen de retour éprouvé. Définir un consentement explicite lié à l’unité, à sa clé, au plan, à l’archive et à la sauvegarde. Requalifier ce consentement si l’un de ces éléments change.
4. Comparer après interruption chaque fichier et métadonnée, puis les réglages et l’état réel du service. Inclure perte réseau, coupure d’alimentation maîtrisée sur banc, redémarrage, stockage saturé, client perdu, accusé perdu et interruption de la restauration. Vérifier la suppression sans perte des données étrangères.
5. Conserver le profil non approuvé tant que toutes ces preuves ne sont pas disponibles. Ne toucher ni au firmware, ni aux FSC, ni aux licences OEM ou paramètres de conduite.

Voir [BANC.md](BANC.md) pour reproduire les essais locaux et en connaître les limites.
