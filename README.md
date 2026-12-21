# Snotch

Appli Android qui bloque les applis qui te font perdre du temps, seul ou à plusieurs. Inspirée de Snitch.

## Ce qu'elle fait

- **Blocage** des applis que tu choisis (Instagram, TikTok, YouTube…). Quand une règle s'applique, un écran « Refusé. » passe devant l'appli.
- **Règles** pour une appli seule ou pour plusieurs applis ensemble, qui bloquent toujours, après un temps par jour (cumulé sur les applis de la règle) ou à certaines heures (par exemple 22:00 → 07:00, jours au choix). Si plusieurs règles touchent la même appli, la plus stricte bloque.
- **Pomodoro** avec sablier : durées au choix, notifications coupées (Ne pas déranger), toutes les autres applis fermées sauf le téléphone, les SMS et une liste à toi. On en sort en l’arrêtant après un avertissement. Sessions de 50 min, 1 h ou 2 h pour tes applis bloquées.
- **Ouvrir quand même** : 15 secondes d'attente, puis 5 minutes d'accès. Le compteur de craquages du jour augmente, et le groupe est prévenu.
- **Temps d'écran du jour**, total et par appli.
- **Groupes** : on peut en rejoindre plusieurs. Chacun a ses règles (temps commun ou même limite pour chacun, plage bloquée facultative) visibles et modifiables par tous ses membres, la liste des membres avec leur temps du jour, et une notification quand quelqu'un craque (sans dire sur quelle appli). On entre avec un code d'invitation valable 12 h. Les règles des groupes s'ajoutent aux règles perso.

## Installer l'appli

Deux variantes, construites à partir du même code :

- **Play Store** (une fois l'appli publiée) : installée et mise à jour par le Play Store, signée par Google.
- **GitHub** : chaque push sur `main` compile l'appli avec GitHub Actions et met à jour la release **latest**. Sur le téléphone : onglet *Releases* du dépôt, `snotch.apk`, puis autoriser l'installation depuis le navigateur. Cette variante se met à jour toute seule.

Les deux variantes ne sont pas signées avec la même clé : pour passer de l'une à l'autre, il faut désinstaller Snotch d'abord (les réglages sont perdus).

L'identifiant de l'appli est `fr.carreras.snotch` depuis le passage au nom Snotch. Un ancien APK « TP Tempus Fugit » (`fr.carreras.tempusfugit`) ne se met pas à jour vers Snotch : le désinstaller, puis installer `snotch.apk`.

Au premier lancement, l'appli liste ce qu'il faut autoriser. Ce n'est pas la même chose selon la variante.

**Play Store** (une autorisation) :

1. **Service d'accessibilité**, pour voir quelle appli s'ouvre, afficher l'écran de blocage et compter le temps passé. L'appli explique d'abord ce qu'il fait et demande l'accord, comme Google l'exige. Le service ne reçoit que les changements de fenêtre, sans accès au contenu de l'écran. Il tient un journal local (`Journal.kt`, gardé 9 jours) des applis passées au premier plan.

L'accès aux données d'utilisation devient facultatif (Paramètres > Blocage) : avec lui, Snotch lit les chiffres d'Android au lieu de son journal et montre aussi le temps d'avant l'installation.

Les notifications ne sont demandées qu'en rejoignant un groupe, pour ses alertes.

**GitHub** (deux autorisations obligatoires, deux facultatives) :

1. **Accès aux données d'utilisation**, pour savoir quelle appli est ouverte et mesurer le temps passé.
2. **Affichage par-dessus les autres applis**, pour faire passer l'écran de blocage devant.
3. **Installation d'applis** (facultatif), pour les mises à jour automatiques.
4. **Batterie sans restriction** (facultatif), pour que le téléphone ne coupe pas Snotch (utile sur realme, OPPO, Xiaomi…).

La variante GitHub n'utilise pas le service d'accessibilité : installée par APK, Android grise cette option (« paramètres restreints ») et Play Protect peut bloquer l'installation. Depuis Android 15, les données d'utilisation et l'affichage par-dessus sont restreints de la même façon : Infos de l'appli, menu ⋮, « Autoriser les paramètres restreints ». L'accueil le rappelle. Pour des amis, mieux vaut la version Play (test fermé). Elle affiche une notification discrète « Snotch surveille tes applis », exigée par Android pour son service de premier plan. On peut la masquer dans les réglages de notification de l'appli.

## Mises à jour

La variante GitHub vérifie toutes les 6 heures (et à chaque ouverture, au plus toutes les 30 minutes) le fichier `version.txt` de la release **latest**, qui contient le `versionCode` du build. Si ce numéro est plus grand que celui de l'appli installée, elle télécharge l'APK et l'installe. La première mise à jour demande une confirmation ; les suivantes passent sans rien demander sur Android 12 et plus. Le dépôt doit être public pour que le téléchargement fonctionne.

La variante Play Store ne contient pas ce code : ni téléchargement d'APK, ni permission d'installer des applis. Google l'interdit.

## Publier une nouvelle version

1. Dans `app/build.gradle.kts`, changer la base `base` (majeur.mineur) quand on ouvre une nouvelle série. Le `versionCode` (100 + numéro d'exécution) et le numéro affiché (`base`.numéro d'exécution, par exemple 1.5.190) sont calculés par la CI.
2. Ajouter les notes de version dans `fastlane/metadata/android/fr-FR/changelogs/<versionCode>.txt` (et `en-US`), avec le numéro affiché dans le build.
3. Pousser sur `main` : la release GitHub est mise à jour et les téléphones en variante GitHub se mettent à jour.
4. Dans l'onglet *Actions* du dépôt, ouvrir le dernier build de `main` et télécharger `snotch-play-aab`. Dans la Play Console, créer une nouvelle version sur la piste voulue et y déposer le fichier `.aab`.

Chaque build de `main` a un `versionCode` plus grand que le précédent, donc chaque push déclenche la mise à jour des téléphones en variante GitHub.

## Play Store

- Variante `play` : `./gradlew bundlePlayRelease` produit l'AAB à envoyer.
- L'AAB est signé avec la clé d'upload, jamais versionnée. GitHub Actions la lit dans deux secrets du dépôt (*Settings → Secrets and variables → Actions*) : `UPLOAD_KEYSTORE_BASE64` (le fichier `.jks` encodé en base64) et `UPLOAD_KEYSTORE_PASSWORD`. Google re-signe ensuite l'appli avec sa propre clé (Play App Signing).
- Textes, icône 512 px et bannière 1024 × 500 de la fiche : `fastlane/metadata/android/`.
- Politique de confidentialité : `PRIVACY.md`, à donner sous la forme https://github.com/michelcarreras/snotch/blob/main/PRIVACY.md.
- Captures d'écran à ajouter dans `fastlane/metadata/android/fr-FR/images/phoneScreenshots/` (au moins deux).

## Mode groupe : le serveur

Le groupe passe par un petit serveur PHP : `server/api.php` pour l'appli, `server/db.php` pour la base, et `server/stats.php` pour les statistiques anonymes. Il tourne sur un hébergement mutualisé classique (OVH Perso, PHP 7.4 ou plus).

1. Copier le dossier `server/` sur l'hébergement, par exemple dans `www/snotch/`.
2. C'est tout : sans configuration, il crée une base SQLite dans `server/data/`, protégée par le `.htaccess`. Pour utiliser MySQL à la place, copier `config.sample.php` en `config.php` et remplir les accès.
3. L'adresse du serveur est une constante de l'appli (`Store.SERVER_URL`, actuellement `https://tarkalys.com/snotch/api.php`) : les utilisateurs ne la saisissent pas. Pour un serveur à toi, change-la et recompile. Les fichiers PHP modifiés sont envoyés automatiquement (voir plus bas).
4. Statistiques : `stats.php` affiche des chiffres agrégés (nombre de groupes, taille, limites, plages, temps moyen, craquages), sans prénom ni code. Elle reste fermée tant que `config.php` ne contient pas de `stats_password`.

### Envoi automatique

Le workflow *Serveur* (`.github/workflows/server.yml`) envoie `db.php`, `stats.php` et `api.php` par SFTP à chaque fusion sur `main` qui les modifie, puis vérifie que le serveur répond. Il ne touche ni à `config.php` ni à `data/`. Il lui faut, dans *Settings → Secrets and variables → Actions* : les secrets `SFTP_HOST`, `SFTP_USER`, `SFTP_PASSWORD` et, si le dossier n'est pas `www/snotch`, la variable `SFTP_DIR`. Sans les secrets, rien n'est envoyé. Chez OVH, SFTP s'active dans l'espace client : *Hébergements web → FTP-SSH*.

L'adresse doit être en **https** : Android refuse le http simple.

Une personne crée le groupe et choisit la limite : un temps commun, ou la même pour chacun. Pour faire entrer quelqu'un, un membre crée un code d'invitation de 6 caractères, valable 12 h ; un nouveau code remplace l'ancien. C'est la seule façon de rejoindre un groupe. Les membres voient le temps total du jour de chacun et son nombre de craquages, et le nom des applis qu'il fait compter, jamais le temps passé sur l'une d'elles. Le membre le plus ancien peut en retirer un autre (action `kick`). Le serveur limite la création à 10 groupes par heure et par adresse, un groupe à 50 membres et 200 icônes. Tout membre peut ensuite changer les règles du groupe (action `rules`) ; le serveur ajoute lui-même les colonnes de la plage horaire à une base existante.

## Compiler soi-même

Android Studio, ou en ligne de commande avec le SDK Android installé :

```
./gradlew assembleGithubRelease   # APK signé, avec auto-mise à jour
./gradlew bundlePlayRelease       # AAB pour le Play Store
```

La variante GitHub est signée par défaut avec la clé `app/snotch.keystore` (mot de passe `snotch`). Elle est dans un dépôt public : n'importe qui peut signer un APK qu'Android acceptera comme mise à jour. Elle ne sert pas pour le Play Store.

Pour passer à une clé privée, la créer avec `keytool -genkeypair -keystore apk.jks -alias snotch -keyalg RSA -keysize 4096 -validity 10000`, puis ajouter les secrets `APK_KEYSTORE_BASE64` (le fichier encodé en base64 : `base64 -w0 apk.jks`, ou sous PowerShell `[Convert]::ToBase64String([IO.File]::ReadAllBytes("apk.jks"))`) et `APK_KEYSTORE_PASSWORD`. Relancer ensuite le workflow *APK* sur `main` (onglet Actions, *Run workflow*), et garder une copie de `apk.jks` hors du dépôt. Attention : les téléphones déjà équipés devront désinstaller Snotch puis réinstaller le nouvel APK.

## Organisation du code

- `Watcher.kt` : logique commune. Reçoit l'appli au premier plan, lance l'écran de blocage si une règle s'applique, revérifie toutes les 15 s et synchronise le groupe toutes les 5 min.
- `Guard.kt` : autorisations à demander et démarrage de la surveillance, une version par variante.
- `BlockService.kt` (GitHub) : service de premier plan qui lit chaque seconde l'appli au premier plan dans les données d'utilisation ; écran éteint, il s'arrête.
- `WatchService.kt` (Play Store) : service d'accessibilité limité aux changements de fenêtre, sans accès au contenu ; écran éteint, il ne revérifie plus.
- `Updater.kt` : mise à jour automatique depuis la release GitHub (`app/src/github/`). La variante Play Store a sa propre version vide (`app/src/play/`).
- `Rules.kt` : décide si une appli doit être bloquée (concentration, plage, temps épuisé, passe de 5 min).
- `Usage.kt` : temps passé par appli depuis minuit, à partir des événements d'utilisation d'Android.
- `Group.kt` : échanges avec le serveur et notifications.
- `MainActivity`, `AppsActivity`, `RulesActivity`, `GroupActivity`, `BlockActivity` : les écrans, construits en code sans bibliothèque externe.

## Licence

© byMdS. GPL-3.0 ou ultérieure, voir `LICENSE`. Le serveur PHP du dossier `server/` est sous la même licence.
