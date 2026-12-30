# Ce que le banc vérifie

La bêta 9 Lab propose une préparation par profil et des essais de copie sur le téléphone. Le diagnostic ENET reste en lecture seule. Le déploiement sur véhicule est indisponible. [Publications Lab](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases) · [Critères de qualification](QUALIFICATION.md)

## Préparation persistante

**Préparer les fichiers locaux** extrait les entrées retenues du ZIP de référence dans le stockage de l’application. Le plan du profil fixe les chemins relatifs. L’application vérifie les tailles, les SHA-256 et les en-têtes ELF attendus avant de rendre le dossier préparé disponible par renommage. Elle vérifie à nouveau les fichiers à la réouverture et détecte les entrées inattendues.

Les préparations du NBT classique, d’Evo ID4, d’Evo ID5 et d’Evo ID6 utilisent chacune leur propre dossier. Pour vérifier ou retirer une préparation après avoir retiré le ZIP actif, restaurez d’abord le ZIP. **Retirer les fichiers préparés** conserve le ZIP et sa sauvegarde. [Sélections par profil](README.fr.md#préparer-les-fichiers-locaux)

## Essai de copie dans le cache Android

**Gérer le paquet → Tester la copie des composants** utilise le ZIP vérifié. Dans **Examiner le paquet Evo ID4**, l’essai suit la case **Inclure Apple CarPlay**. Depuis **Gérer le paquet**, il utilise la sélection combinée pour Evo ID4.

Le test contrôle la taille et le SHA-256 de chaque composant ainsi que les en-têtes ELF32 attendus. Il concatène les octets sélectionnés dans un fichier de test non exécutable. Après vérification d’une seconde copie, le test retire le fichier initial, le restaure par renommage, le relit et nettoie le cache. L’empreinte affichée couvre les octets dans l’ordre du plan. Les deux copies de test se trouvent sur le même support. [Sélections et volumes](README.fr.md#tester-la-copie-des-composants)

## Diagnostic et tests reproductibles

Dans le diagnostic, **Demander Ethernet à Android** lance une demande explicite. Lorsque le bouton **Réglages avec maintien Ethernet (2 min max.)** est proposé, il ouvre les réglages Android et maintient temporairement cette demande. Studio vérifie la liaison et la route locale après le retour. La découverte exige toujours une action explicite.

Après la [préparation des sources et la mise en cache des dépendances](OFFLINE.md), les tests Lab couvrent les profils, les ZIP, la préparation, la copie locale et le diagnostic avec des réponses synthétiques.

~~~sh
gradle --offline --no-daemon :modules:test :app:testLabUnitTest
~~~

Les suites hôte sous Linux exercent les transactions et la reprise sur des fichiers inertes. Certains tests Android utilisent également un serveur de test sur la boucle locale.

~~~sh
sh checks/run.sh
sh validation/run.sh
~~~

Le chargement sous QNX, la compatibilité des périphériques, la restauration du poste et la tenue du stockage à une coupure d’alimentation exigent un banc matériel autorisé. [Critères de qualification](QUALIFICATION.md)
