# Brief du projet pour l'agent de code

Projet : **Lumio TV**, lecteur IPTV personnel pour une Xiaomi Mi Box (Android TV).
Le plan complet est dans PLAN.md. C'est la source de vérité.

## Avant chaque tâche
1. Lire PLAN.md.
2. Trouver l'étape demandée.
3. Vérifier Progress : ne jamais commencer une étape si la précédente n'est pas cochée.
4. Si la demande sort du plan, demander avant de construire et proposer d'ajouter une étape au plan.

## Règles
- Construire uniquement l'étape demandée.
- Respecter « Pas encore ».
- L'application doit compiler, s'installer et fonctionner sur la Mi Box après chaque étape.
- Stack : Kotlin, Compose for TV, Media3/ExoPlayer, Room, coroutines. Pas de nouvelle bibliothèque sans le dire.
- Tout doit se piloter à la télécommande (D-pad, OK, Retour) avec un focus toujours visible.
- Les identifiants IPTV ne vont jamais dans le code, le dépôt, les tests ni les journaux. Pour les tests locaux, ils restent dans un `.env` ou `local.properties` ignoré par git.
- Ne jamais télécharger les contenus d'une langue non retenue ni l'EPG complet (`xmltv.php`).
- Parser le M3U en flux, jamais d'un seul bloc en mémoire.
- La Mi Box a peu de mémoire : images redimensionnées, listes paresseuses.
- Pas d'Android Studio : tout se fait en ligne de commande (Gradle wrapper, adb). Le déploiement passe par `scripts/deploy`.

## Après chaque tâche
1. Déployer sur la Mi Box avec `scripts/deploy`.
2. Ajouter une ligne au Log de PLAN.md et mettre à jour la File map.
3. Donner à Moussa : ce qui a changé, les fichiers modifiés, comment lancer, et le test « Terminé quand » exact à faire à la télécommande.
4. Ne pas cocher Progress : Moussa valide en écrivant « Étape N validée ». Alors seulement, cocher l'étape et passer à la suivante.
5. Si le test échoue, corriger dans le périmètre de l'étape, sans avancer sur la suivante.
