# Snotch

Appli Android qui bloque les applis qui te font perdre du temps, seul ou à plusieurs. Inspirée de Snitch.

## Ce qu'elle fait

- **Blocage** des applis que tu choisis (Instagram, TikTok, YouTube…). Quand une règle s'applique, un écran « Refusé. » passe devant l'appli.
- **Temps autorisé par jour**, cumulé sur toutes les applis bloquées. À 0, elles restent fermées toute la journée.
- **Plage bloquée** (par exemple 22:00 → 07:00, jours au choix).
- **Session de concentration** de 25 min, 1 h ou 2 h.
- **Ouvrir quand même** : 15 secondes d'attente, puis 5 minutes d'accès. Le compteur de craquages du jour augmente, et le groupe est prévenu.
- **Temps d'écran du jour**, total et par appli.
- **Groupe** : un temps commun pour tout le monde, la liste des membres avec leur temps du jour, et une notification quand quelqu'un craque.

## Installer l'APK

Chaque push sur `main` compile l'appli avec GitHub Actions et met à jour la release **latest**. Sur le téléphone : onglet *Releases* du dépôt, `snotch.apk`, puis autoriser l'installation depuis le navigateur.

Au premier lancement, l'appli liste ce qu'il faut autoriser :

1. **Accès aux données d'utilisation**, pour savoir quelle appli est ouverte et mesurer le temps passé.
2. **Affichage par-dessus les autres applis**, pour faire passer l'écran de blocage devant.
3. **Installation d'applis**, pour les mises à jour automatiques.
4. **Batterie sans restriction**, pour que le téléphone ne coupe pas Snotch (utile sur realme, OPPO, Xiaomi…).

Snotch n'utilise pas de service d'accessibilité : Play Protect bloque l'installation hors Play Store des applis qui en déclarent un.

Une notification discrète « Snotch surveille tes applis » reste affichée : Android l'exige pour qu'un service tourne en arrière-plan. On peut la masquer dans les réglages de notification de l'appli.

## Mises à jour

L'appli vérifie toutes les 6 heures (et à chaque ouverture, au plus toutes les 30 minutes) le fichier `version.txt` de la release **latest**. Si une version plus récente existe, elle la télécharge et l'installe. La première mise à jour demande une confirmation ; les suivantes passent sans rien demander sur Android 12 et plus. Le dépôt doit être public pour que le téléchargement fonctionne.

## Mode groupe : le serveur

Le groupe passe par un petit serveur PHP, un seul fichier : `server/api.php`. Il tourne sur un hébergement mutualisé classique (OVH Perso, PHP 7.4 ou plus).

1. Copier le dossier `server/` sur l'hébergement, par exemple dans `www/snotch/`.
2. C'est tout : sans configuration, il crée une base SQLite dans `server/data/`, protégée par le `.htaccess`. Pour utiliser MySQL à la place, copier `config.sample.php` en `config.php` et remplir les accès.
3. Dans l'appli, écran Groupe, indiquer l'adresse complète, par exemple `https://carreras.fr/snotch/api.php`.

L'adresse doit être en **https** : Android refuse le http simple.

Une personne crée le groupe et choisit le temps commun. Les autres le rejoignent avec le code à 6 caractères (bouton *Inviter*).

## Compiler soi-même

Android Studio, ou en ligne de commande avec le SDK Android installé :

```
./gradlew assembleRelease
```

L'APK est signé avec la clé `app/snotch.keystore` (mot de passe `snotch`), versionnée exprès pour que chaque nouvelle version s'installe par-dessus la précédente. C'est une clé de dépannage, pas une clé de publication sur le Play Store.

## Organisation du code

- `BlockService.kt` : service de premier plan. Écran allumé, il regarde chaque seconde l'appli au premier plan et lance l'écran de blocage ; écran éteint, il s'arrête. Synchronise le groupe toutes les 5 min.
- `Updater.kt` : mise à jour automatique depuis la release GitHub.
- `Rules.kt` : décide si une appli doit être bloquée (concentration, plage, temps épuisé, passe de 5 min).
- `Usage.kt` : temps passé par appli depuis minuit, à partir des événements d'utilisation d'Android.
- `Group.kt` : échanges avec le serveur et notifications.
- `MainActivity`, `AppsActivity`, `RulesActivity`, `GroupActivity`, `BlockActivity` : les écrans, construits en code sans bibliothèque externe.
