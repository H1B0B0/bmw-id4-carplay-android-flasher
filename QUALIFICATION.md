# Qualification ID4 · Décision avant essai

**GO pour identifier et enregistrer un rapport. NO-GO pour installer, mettre à jour ou désinstaller un module sur un poste réel.** L’APK ne contient aucune fonction capable d’effectuer ces opérations. Un futur déploiement nécessitera du code supplémentaire et des essais matériels.

## Cinq minutes à l’arrêt

1. Apporter le téléphone Android 11 ou plus récent chargé, un adaptateur USB-C Ethernet compatible mode hôte et un câble ENET–OBD dédié. Stationner, maintenir une alimentation stable et utiliser uniquement le véhicule autorisé.
2. Dans **Véhicule → Identifier sans SSH → Vérifier l’adaptateur sans SSH**, attendre une IPv4 locale 169.254/16 et une route directe. Sans adresse, conserver le rapport d’erreur et relever la version affichée par iDrive. Aucun réglage réseau automatique.
3. Sur cette liaison isolée, choisir **Trouver la passerelle → Envoyer une fois**, vérifier l’adresse proposée puis choisir **Confirmer et lire**. Sans réponse unique ni adresse déjà vérifiée, arrêter. Ne pas deviner d’adresse.
4. Choisir **Exporter le rapport de compatibilité**, relire l’aperçu puis **Choisir la destination**. Pour rester hors ligne, enregistrer le fichier sous **Téléchargements** sur le téléphone (par exemple `enet.json`). Le rapport ENET n’exige aucun secret. Sans SSH déjà autorisé, l’essai s’arrête ici.
5. Seulement si le poste Evo ID4 est confirmé séparément et que vous disposez déjà d’une autorisation root et d’une empreinte de confiance, ouvrir **Diagnostic guidé → J’ai confirmé NBT Evo ID4 → Vérifier l’adaptateur sans SSH → Accès autorisé · Vérifier SSH**. Saisir l’empreinte vérifiée et le mot de passe uniquement dans l’application puis **Lire via Ethernet**. Après la lecture, enregistrer ce deuxième rapport séparément (`ssh.json`). Un refus de clé ou d’accès met fin à l’essai. Ne jamais joindre un VIN, une clé, une empreinte ou un mot de passe.

### Si la détection s’arrête

- `NO_ADAPTER` indique qu’Android n’expose aucun réseau Ethernet à l’application lors du contrôle. La bêta interroge les réseaux connus du système. Elle ne mesure ni la présence physique de l’adaptateur USB ni la continuité du câble. Pour distinguer ces cas, tester séparément l’adaptateur sur un port LAN connu avec un câble ordinaire, partage désactivé. Ne jamais lancer la découverte véhicule sur ce réseau.
- Si le rapport indique `ethernet=true`, `route=false` et `NO_IPV4`, l’application a détecté une interface Ethernet. Au moment du contrôle, elle n’y a trouvé aucune IPv4 locale de liaison en `169.254.x.x/16`. Ce résultat peut aussi correspondre à une IPv4 d’une autre plage ou à un préfixe différent. Il ne prouve ni une panne de la passerelle ni une incompatibilité du poste.
- Sur la liaison dédiée, vérifier que le partage Ethernet est désactivé et que le système iDrive est allumé. Rebrancher l’adaptateur côté téléphone, attendre la stabilisation du lien, puis relancer **Vérifier l’adaptateur sans SSH**. Si le refus persiste, regarder si Android affiche une IPv4 Ethernet et son préfixe, sans saisir une passerelle supposée. Noter la présence éventuelle d’un voyant de liaison. Une adresse Wi-Fi ou mobile ne renseigne pas sur l’interface Ethernet.
- Conserver le rapport **avant de quitter l’écran**. L’application ne tient aucun historique permanent. Si le premier test échoue, le bouton d’export permet de garder la cause du refus.
- La vérification de l’adaptateur contrôle la route locale. Elle ne prouve pas que la passerelle répond. La découverte refuse notamment un deuxième adaptateur Ethernet, une passerelle réseau par défaut ou une interface qu’Android marque comme capable d’accéder à Internet, même sans accès Internet réel.
- Ne pas utiliser le partage Ethernet, un autre réseau ou une adresse au hasard. Si le lien dédié et l’adresse de la passerelle sont déjà vérifiés indépendamment, l’adresse peut être saisie manuellement. Sinon, photographier seulement la version affichée dans iDrive en masquant tout identifiant personnel.
- Aucun accès Internet n’est nécessaire pour la lecture ou l’export vers le stockage local. Les pages web externes sont facultatives. Éviter de les ouvrir pendant l’essai.

## Ce que permet de conclure chaque observation

| Observation | Conclusion admissible | Limite |
|---|---|---|
| ENET F197 répond HU_NBT | NBT classique déclaré, exclu | Réponse non authentifiée |
| ENET F197 répond HU_NBT2 ou HU_NBT_EVO | Famille Evo déclarée | Aucune certitude sur ID4, ID5 ou ID6 |
| ENET F189 répond par une version Evo reconnue | Chaîne exacte, si disponible | Ne prouve ni intégrité ni HWEL |
| Clé SSH conforme et authentification réussie | Identité de l’hôte connu et session autorisée | Ne prouve pas les droits effectifs sur la partition OMAP |
| Répertoires ID4 et version Evo cohérente sur OMAP | Arborescence ID4 présente et logiciel observé | L’interface active pourrait différer |
| QNX et architecture du point d’entrée SSH | Environnement du nœud interrogé | N’établit ni version HMI ni RAM du nœud OMAP |
| Aucun résultat ou valeur ambiguë | Inconnu | Ne jamais déduire un profil du véhicule d’un ami |

Dans le rapport version 2, `type` prend les valeurs `CLASSIC`, `EVO` ou `UNKNOWN`. `id4PathsObserved` décrit l’arborescence. `activeHmi`, `hmiVersion`, `HWEL`, `SWFL`, `BTLD`, `CAFD`, `ramMiB` et `firmwareHash` restent inconnus. La chaîne de version acceptée occupe tout le champ, hormis un éventuel retour à la ligne. Les rapports de la bêta 3 peuvent indiquer `NBT_EVO_ID4` sur la seule présence des dossiers et extraire un préfixe de version. Ne pas utiliser ce libellé comme preuve.

## État exact du projet

| Fonction | APK | Tests isolés | Manque avant déploiement |
|---|---|---|---|
| Diagnostic | ENET limité et SSH épinglé, lecture seule | Entrée Android, sockets locales, succès et refus, aperçu et enregistrement JSON | Liaison Ethernet réelle et profil vérifié |
| Paquet | ZIP intégré, 26 empreintes, plan de 9 ou 16 fichiers | Choix reproduit avec données inertes, archive intacte vérifiée séparément | Qualification du comportement des programmes natifs |
| Sauvegarde | Aucune sauvegarde du poste | Copie temporaire contrôlée sur le banc | Copie durable indépendante, liée au poste et à la transaction, récupération si le téléphone ou le disque est perdu |
| Installation | Aucune voie d’écriture, aucun bouton caché | Transfert et renommages SFTP sur serveur local, état et synchronisation sur Linux | Transport applicatif de production, contrôle des propriétaires, espace réel et sémantique QNX |
| Restauration et suppression | Absentes sur la voiture | Reprise et rejeu sur les profils synthétiques | Gestion des réglages, des versions antérieures, des programmes ouverts et de la restauration du point d’accès |
| Redémarrage et vérification du service | Aucun redémarrage | Relance du serveur SSH et arrêt brutal d’une JVM de test | Redémarrage matériel, état du menu et du service, scénario de récupération indépendant |

Le [programme de Kordoff](https://github.com/cars-done/NBT-EVO-ID4-AACP/blob/55ecde617c2fc496a0893a643c98ee1f75e1bea6/installer/headunit.py) utilise une connexion SSH à Jacinto et des opérations sur OMAP. Il prépare les fichiers modifiés à côté des originaux, les relit, les renomme individuellement, publie les manifestes en dernier et compare le résultat. Le banc Android utilise des dossiers temporaires et des séquences de renommages, sans garantie d’atomicité entre deux dossiers. SFTP est un choix de banc. La disponibilité de ce sous-système sur le poste n’a pas été établie. Le banc ne prouve ni l’équivalence des deux méthodes ni leur comportement sur QNX.

## Critères à satisfaire sur un banc autorisé

1. Établir sur **le même poste** le modèle, la référence matérielle exacte HWEL, la mémoire, le logiciel et la version du HMI effectivement chargé. Conserver un relevé technique expurgé provenant d’une source autorisée. Une photo de version peut orienter la recherche sans remplacer les références matérielles.
2. Confirmer le rôle des nœuds Jacinto et OMAP, les volumes, la place disponible, la propriété et les droits des deux dossiers applicatifs. Vérifier les fonctions vidéo, ACP, audio et Bluetooth. Refuser conflits, versions ambiguës et dossiers non attribuables.
3. Sur une cible récupérable, vérifier une copie indépendante et un moyen de retour éprouvé. Définir un consentement explicite lié à l’unité, à sa clé, au plan, à l’archive et à la sauvegarde. Requalifier ce consentement si l’un de ces éléments change.
4. Comparer après interruption chaque fichier et métadonnée, puis les réglages et l’état réel du service. Inclure perte réseau, coupure d’alimentation maîtrisée sur banc, redémarrage, stockage saturé, client perdu, accusé perdu et interruption de la restauration. Vérifier la suppression sans perte des données étrangères.
5. Conserver le profil non approuvé tant que toutes ces preuves ne sont pas disponibles. Ne toucher ni au firmware, ni aux FSC, ni aux licences OEM ou paramètres de conduite.

Voir [BANC.md](BANC.md) pour les prérequis d’émulation et les limites de la validation locale.
