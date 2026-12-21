# Politique de confidentialité de Snotch

Dernière mise à jour : 21 décembre 2026 (version 1.5). Éditeur : byMdS.

## Ce qui reste sur le téléphone

Snotch lit les statistiques d'utilisation d'Android pour savoir quelle appli est ouverte et combien de temps tu y passes. Ces données, la liste des applis bloquées et tes règles restent sur ton téléphone. Elles ne sont envoyées nulle part, sauf ce qui est décrit plus bas pour le mode groupe.

L'appli ne contient ni publicité ni outil de mesure d'audience. La version Google Play intègre une bibliothèque de Google, qui demande au Play Store si une mise à jour existe. L'éditeur ne reçoit aucune donnée, sauf en mode groupe (voir plus bas).

## Mode groupe

Le mode groupe est facultatif. Si tu rejoins ou crées un groupe, l'appli envoie au serveur de Snotch :

- le prénom ou pseudo que tu as choisi ;
- le nom du groupe et ses règles (temps commun ou limite par personne, plage horaire), si tu crées le groupe ou modifies ses règles ;
- le nom des applis que tu fais compter dans chaque groupe (tes applis surveillées ou celles que tu as choisies pour ce groupe), pour que les autres membres sachent ce que tu limites ; si tu choisis « tout le téléphone », aucun nom n'est envoyé ;
- les icônes de ces applis, pour les montrer aux membres qui ne les ont pas installées ;
- chaque jour, le temps total passé sur ces applis et le nombre de fois où tu as forcé un blocage ;
- le fait que tu as forcé un blocage, sans le nom de l'appli.

Le temps passé sur une appli en particulier n'est jamais envoyé.

Le serveur renvoie ces mêmes informations aux autres membres du groupe. Ce serveur est celui de l'éditeur, hébergé chez tarkalys.com. Comme pour tout site web, il voit aussi ton adresse IP.

Avant de créer ou de rejoindre un groupe, l'appli liste ces informations et demande ton accord.

Quand tu quittes le groupe, l'appli demande au serveur de te retirer : ton prénom, tes temps et tes lignes d'activité sont effacés (si le serveur est à jour). S'il ne répond pas, l'appli te le dit ; si tu quittes quand même, ces données restent sur le serveur. Le membre le plus ancien d'un groupe peut en retirer un autre : les données de la personne retirée sont effacées de la même façon, et le serveur ne garde que son identifiant technique pour le lui signaler. Quand le dernier membre quitte un groupe, le groupe, son activité et ses icônes sont effacés. Après un code de groupe erroné ou la création d'un groupe, le serveur garde une empreinte de ton adresse IP pour limiter les abus ; elle est effacée à la première requête reçue passé une heure. Pour une suppression complète des données d'un groupe, écris à l'adresse ci-dessous.

## Supprimer tes données

Dans l'appli : Groupe > Quitter le groupe. Ton prénom ou pseudo, tes temps et ton activité sont alors effacés du serveur, et ton prénom disparaît de l'historique. Tout le reste est stocké uniquement sur ton téléphone : désinstalle l'appli ou vide ses données dans les réglages Android pour l'effacer. Seules les données du mode groupe, si tu l'utilises, sont conservées sur le serveur de l'éditeur.

Si tu n'as plus l'appli ou si le serveur n'a pas répondu, écris à contactsnotch@gmail.com en indiquant le nom du groupe et ton pseudo. Réponse sous 30 jours ; la demande est traitée directement sur le serveur.

## Service d'accessibilité

La version distribuée sur Google Play utilise l'API AccessibilityService d'Android pour détecter quelle appli passe au premier plan, afin d'afficher l'écran de blocage quand une règle choisie par l'utilisateur s'applique, et pour compter le temps passé sur chaque appli quand l'accès aux données d'utilisation n'est pas accordé.

- Le service reçoit uniquement les changements de fenêtre et n'en garde que le nom de l'appli (par exemple `com.instagram.android`) et l'heure. Ce journal reste dans l'appli, sur le téléphone, et s'efface au bout de 9 jours ; seuls les totaux par jour sont gardés plus longtemps.
- Il n'a pas accès au contenu de l'écran (`canRetrieveWindowContent` désactivé) : il ne lit ni texte, ni saisie, ni messages, ni mots de passe.
- Ce nom d'appli reste sur le téléphone, y compris en mode groupe : le groupe ne reçoit que les noms des applis que l'utilisateur a lui-même choisi de faire compter, jamais celle qui est ouverte.
- L'appli explique cet usage et demande l'accord de l'utilisateur avant d'ouvrir les réglages d'accessibilité. Le service se désactive à tout moment dans Réglages > Accessibilité, et l'appli ne bloque jamais sa désinstallation.

## Autorisations

- Accès aux données d'utilisation : mesurer le temps passé sur chaque appli (facultatif dans la version Google Play, où le service d'accessibilité s'en charge).
- Service d'accessibilité (version Google Play) : voir ci-dessus.
- Affichage par-dessus les autres applis (version GitHub uniquement) : faire passer l'écran de blocage devant l'appli bloquée.
- Notifications : les alertes du groupe, et la notification permanente du service dans la version GitHub.
- Vibration : signaler la fin d'un pomodoro.
- Alarmes et rappels (facultatif, Android 12 et plus) : sonner à l'heure à la fin d'un pomodoro.
- Internet : le mode groupe, et dans la version GitHub la recherche des mises à jour.

## Contact

Questions ou demandes : contactsnotch@gmail.com, ou https://github.com/michelcarreras/snotch/issues pour un signalement public.
