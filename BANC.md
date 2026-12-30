# Ce que le banc vérifie

La [bêta 4](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/releases/tag/lab-v0.1.0-beta.4) reste en lecture seule. Les essais suivants s’exécutent sur Linux, en dehors de l’APK. Le serveur SSH de test n’est jamais déployé. [Décision et critères de qualification](QUALIFICATION.md). Ce banc ne démarre pas le logiciel iDrive de BMW.

## Trois contrôles complémentaires

1. **Lecture depuis Android.** Robolectric remplace la route Ethernet par une socket exclusivement locale. Le client de production `EthernetReader` utilise JSch et une vraie session SSH chiffrée. Apache MINA SSHD écoute sur `127.0.0.1`, sur un port éphémère. Le serveur génère en mémoire sa clé et son mot de passe à chaque essai. Il n’exécute aucun shell. Il reconnaît seulement les requêtes de lecture prédéfinies dans `Probe`. Depuis l’accueil de MainActivity, les tests rejouent l’identification ENET sur une passerelle synthétique, la lecture SSH et l’export Android. Le contenu enregistré est comparé à l’aperçu. Une mauvaise clé doit arrêter la connexion avant authentification. Une version différente doit être refusée. Même un cas favorable ne valide aucun HWEL.
2. **Transfert de test.** Le rôle Jacinto reçoit la connexion. Le modèle OMAP fournit les dossiers de test de l’interface et de la partition de données. Le serveur SFTP isole la racine du dossier ID4 dans un répertoire temporaire privé. Un client de test envoie des fichiers inertes par SFTP et contrôle la relecture. Il rejoue les deux listes affichées par le catalogue Android, avec 9 ou 16 fichiers, sur des cibles distinctes. Le profil complet de 18 fichiers sert à d’autres essais. Les renommages des dossiers et des manifestes passent aussi par SFTP. Le moteur Linux réalise localement la copie de sauvegarde, le journal, les synchronisations et les décisions de reprise. Le test de perte d’accusé masque au moteur la réussite du premier renommage après la réponse du serveur. Une interruption force la fermeture du serveur et la réouverture de la même arborescence. Les contrôles comparent par SFTP les octets, les modes et les identifiants de propriétaire et de groupe. Aucune commande de modification distante n’est ajoutée au client Android.
3. **Transactions sur disque.** `sh checks/run.sh` fonctionne sans réseau avec des données synthétiques. `sh checks/embed.sh /chemin/vers/NBT-Evo-ID4-1.7.2-beta-manual.zip` vérifie le ZIP officiel puis teste ses fichiers sans les exécuter. Le moteur traite la création d’une sauvegarde, la préparation, le journal, les deux renommages, les manifestes, la vérification finale et la perte d’accusé de réception. La suite couvre aussi un espace insuffisant, un échec réel du deuxième renommage, la mort brutale de la JVM, une seconde interruption du retour arrière, le refus d’une sauvegarde altérée et le rejet d’un profil ou d’une clé inattendus. Les fichiers étrangers restent en place. Une comparaison indépendante porte sur les octets, les modes, les UID et les GID. Elle ne prouve pas les ACL ni les attributs étendus de QNX.

La sélection reste liée au journal de la transaction. Une autre sélection et la présence d’un dossier exclu provoquent un refus avant modification. Les tests n’acceptent que des données synthétiques pour les sélections de 9 et 16 fichiers.

Pour exécuter les tests Android et SSH, préparez [les sources hors ligne](OFFLINE.md), puis lancez `gradle --no-daemon :app:testDebugUnitTest`. Après mise en cache des dépendances du SDK et de Gradle, la cible de test n’utilise que la boucle locale. Les clés et identifiants de test sont éphémères. N’entrez jamais de données de véhicule.

## Ce qui exige un environnement sous licence

[NBTFoundry Simulator](https://github.com/NBTFoundry/simulator/blob/389534efc6849ed4494d04489ca81218efe59206/README.md#L31-L46) (MPL-2.0) demande un hôte Linux x86-64, X11 ou XWayland, Python 3.9, QNX SDP 6.5 SP1 et des copies autorisées des répertoires `/opt` et `/etc` du firmware correspondant. Son [profil documenté](https://github.com/NBTFoundry/simulator/blob/389534efc6849ed4494d04489ca81218efe59206/docs/how-it-works.md#L187-L192) vise iDrive 6. La [vidéo est simulée et Bluetooth absent](https://github.com/NBTFoundry/simulator/blob/389534efc6849ed4494d04489ca81218efe59206/README.md#L150-L161). [nbte-emulator](https://github.com/nbte-online/nbte-emulator/blob/457f4134e90e6d0f2483f421130c0bb893be462d/README.md#L1-L24) cible ID6. [IDEmuEx](https://github.com/wizardengineer/IDEmuEx/blob/f3af168d0ffd2f52948f84f16e28c91a4cf310a5/docs/OUTRAS_GERACOES.md#L12-L20) indique une ancienne version avec des fichiers ID4 non testée. Aucun de ces projets ne démontre à lui seul la compatibilité avec NBTevo_E15413A.

Aucun firmware propriétaire, logiciel QNX ni fichier privé du véhicule n’a été obtenu. Ne les joignez pas à une issue publique. La suite de validation nécessiterait le démarrage du vrai HMI ID4 sur une cible autorisée, la confirmation du HWEL exact, de la RAM, du firmware et des droits, le contrôle du chargement des modules et la restauration démontrée après interruption. Les périphériques réels, le décodage vidéo, l’ACP, l’audio Bluetooth et la tenue du stockage à une coupure d’alimentation exigent toujours un banc matériel.

## Reproduire le parcours hors ligne

Après un premier passage de compilation et la mise en cache des dépendances de test, utilisez la même commande que la [CI hors ligne](https://github.com/H1B0B0/bmw-id4-carplay-android-flasher/actions/runs/52778985882).

```sh
gradle --offline --no-daemon :app:testDebugUnitTest --rerun \
  --tests org.id4.studio.EthernetLoopbackTest --tests org.id4.studio.SftpRecoveryTest
```

Le poste synthétique d’identification garde son arborescence intacte. Aucun résultat de diagnostic n’autorise un transfert. La séquence de test crée des cibles indépendantes, chacune avec une clé éphémère, pour éprouver les deux sélections.

## Accusés de renommage perdus sur les deux sélections

La commande `sh validation/run.sh` nécessite un JDK 17+ sous Linux et fonctionne sans réseau. Sur les profils de 9 et 16 fichiers, elle provoque une erreur juste après chaque renommage réussi, y compris le déplacement individuel des manifestes. Elle couvre installation, suppression et restauration dans les deux sens. Chaque scénario interrompt aussi la première reprise, vérifie la sauvegarde avant et après, puis compare les octets, les modes, UID et GID. Un dernier rejeu doit laisser l’arborescence intacte. Il s’agit d’une injection locale de panne sur des fichiers inertes. La durabilité après coupure électrique du stockage QNX reste à démontrer.
