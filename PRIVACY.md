# Politique de confidentialité de Snotch

Dernière mise à jour : 13 décembre 2026 (version 1.2.1). Éditeur : byMdS.

## Ce qui reste sur le téléphone

Snotch lit les statistiques d'utilisation d'Android pour savoir quelle appli est ouverte et combien de temps tu y passes. Ces données, la liste des applis bloquées et tes règles restent sur ton téléphone. Elles ne sont envoyées nulle part, sauf ce qui est décrit plus bas pour le mode groupe.

L'appli ne contient ni publicité, ni outil de mesure d'audience, ni bibliothèque tierce. L'éditeur ne reçoit aucune donnée, sauf en mode groupe (voir plus bas).

## Mode groupe

Le mode groupe est facultatif. Si tu rejoins ou crées un groupe, l'appli envoie au serveur de Snotch :

- le prénom ou pseudo que tu as choisi ;
- le nom du groupe et ses règles (temps commun, plage horaire), si tu crées le groupe ou modifies ses règles ;
- chaque jour, le nombre de minutes passées sur les applis que tu as choisi de bloquer ;
- le nom de l'appli quand tu forces un blocage.

Le serveur renvoie ces mêmes informations aux autres membres du groupe. Ce serveur est celui de l'éditeur, hébergé chez tarkalys.com. Comme pour tout site web, il voit aussi ton adresse IP.

Avant de créer ou de rejoindre un groupe, l'appli liste ces informations et demande ton accord.

Quand tu quittes le groupe, l'appli demande au serveur de te retirer : ton prénom, tes temps et tes lignes d'activité sont effacés (si le serveur est à jour). S'il ne répond pas, l'appli te le dit ; si tu quittes quand même, ces données restent sur le serveur. Après un code de groupe erroné, le serveur garde une empreinte de ton adresse IP pour limiter les essais ; elle est effacée à la première requête reçue passé une heure. Pour une suppression complète des données d'un groupe, écris à l'adresse ci-dessous.

## Supprimer tes données

Dans l'appli : Groupe > Quitter le groupe. Ton prénom ou pseudo, tes temps et ton activité sont alors effacés du serveur, et ton prénom disparaît de l'historique. Tout le reste est stocké uniquement sur ton téléphone : désinstalle l'appli ou vide ses données dans les réglages Android pour l'effacer. Seules les données du mode groupe, si tu l'utilises, sont conservées sur le serveur de l'éditeur.

Si tu n'as plus l'appli ou si le serveur n'a pas répondu, écris à contactsnotch@gmail.com en indiquant le nom du groupe et ton pseudo. Réponse sous 30 jours ; la demande est traitée directement sur le serveur.

## Service d'accessibilité

La version distribuée sur Google Play utilise l'API AccessibilityService d'Android pour une seule fonction : détecter quelle appli passe au premier plan, afin d'afficher l'écran de blocage quand une règle choisie par l'utilisateur s'applique.

- Le service reçoit uniquement les changements de fenêtre et n'en garde que le nom de l'appli (par exemple `com.instagram.android`).
- Il n'a pas accès au contenu de l'écran (`canRetrieveWindowContent` désactivé) : il ne lit ni texte, ni saisie, ni messages, ni mots de passe.
- Ce nom d'appli reste sur le téléphone, sauf en mode groupe : quand tu forces un blocage, le nom de l'appli bloquée est envoyé au serveur du groupe, qui le montre aux autres membres.
- L'appli explique cet usage et demande l'accord de l'utilisateur avant d'ouvrir les réglages d'accessibilité. Le service se désactive à tout moment dans Réglages > Accessibilité, et l'appli ne bloque jamais sa désinstallation.

## Autorisations

- Accès aux données d'utilisation : mesurer le temps passé sur chaque appli.
- Service d'accessibilité (version Google Play) : voir ci-dessus.
- Affichage par-dessus les autres applis (version GitHub uniquement) : faire passer l'écran de blocage devant l'appli bloquée.
- Notifications : les alertes du groupe, et la notification permanente du service dans la version GitHub.
- Internet : uniquement pour le mode groupe.

## Contact

Questions ou demandes : contactsnotch@gmail.com, ou https://github.com/michelcarreras/snotch/issues pour un signalement public.
