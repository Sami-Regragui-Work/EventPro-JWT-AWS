# 01 — Fondamentaux de la sécurité web

Ce chapitre pose le vocabulaire et les principes appliqués dans le reste de la documentation, puis fait le lien avec EventPro.

## 1. Les trois propriétés à protéger

| Propriété | Question | Exemple EventPro |
| --- | --- | --- |
| Confidentialité | Qui peut lire la donnée ? | Un client ne voit que ses réservations |
| Intégrité | Qui peut la modifier, et comment ? | Seul l'organisateur propriétaire publie son événement |
| Disponibilité | Le service résiste-t-il à l'abus ? | Le stock de tickets est décrémenté sous verrou |

La sécurité applicative ne « rajoute » pas une couche : elle vérifie ces propriétés à chaque frontière (réseau, authentification, autorisation, données).

## 2. Identification, authentification, autorisation

- **Identification** : déclarer qui on est (`client@eventpro.dev`).
- **Authentification** : prouver cette identité (mot de passe vérifié contre un hash BCrypt).
- **Autorisation** : décider ce que cette identité peut faire (`ROLE_CLIENT`, propriété de la ressource).

Une erreur classique consiste à confondre les deux : un utilisateur authentifié n'est pas forcément autorisé. Dans EventPro, l'authentification est gérée par Spring Security (login + JWT, base de données) et l'autorisation par deux niveaux :

1. **rôle** dans la chaîne de filtres (`hasRole("ADMIN")`, etc.) ;
2. **propriété** dans les services (un organisateur ne touche que son événement, un client que sa réservation).

## 3. Sessions, cookies et modèles sans état

| Modèle | Où vit l'identité | Avantage | Risque principal |
| --- | --- | --- | --- |
| Session serveur + cookie | `JSESSIONID` | révocation immédiate | CSRF, vol de cookie |
| Jeton Bearer à chaque requête | en-tête `Authorization` | simple, sans état | le jeton circule à chaque appel (vol = accès 15 min) |

EventPro est **sans état** : aucune session n'est créée, le client renvoie son jeton d'accès à chaque requête. Cela simplifie le déploiement horizontal et supprime le CSRF par cookie, mais impose **HTTPS** (voir §6).

## 4. Mots de passe : ne jamais stocker le secret

- On stocke un **hash lent et salé** (BCrypt en EventPro), jamais le mot de passe ni un hash rapide (MD5/SHA-1).
- Le **sel** rend deux hashs différents pour deux mots de passe identiques et bloque les tables précalculées.
- Le **coût** (facteur BCrypt) rend les attaques par force brute coûteuses.
- La vérification utilise une comparaison en temps constant (`PasswordEncoder.matches`).

Le mot de passe ne doit **jamais** réapparaître dans une réponse JSON. Un test dédié (`PasswordNotExposedIT`) vérifie les endpoints `/auth/me`, profils et listes d'utilisateurs.

## 5. Menaces courantes et contre-mesures

| Menace | Description | Contre-mesure EventPro |
| --- | --- | --- |
| Force brute | essayer des milliers de mots de passe | hash lent + limitation de débit (`RateLimitFilter`) |
| Énumération d'utilisateurs | distinguer « inconnu » de « mauvais mot de passe » | réponses 401 identiques |
| Injection SQL | manipuler les requêtes | JPA/requêtes paramétrées, pas de SQL concaténé |
| XSS | injecter du script | API JSON, pas de rendu HTML ; en-têtes à durcir côté client |
| CSRF | forcer une action avec le cookie de la victime | pas de session cookie + CSRF désactivé avec justification |
| BOLA / IDOR | changer l'id d'une ressource dans l'URL | ids dérivés du principal + comparaison de propriétaire → 404 |
| Fuite de données | renvoyer trop de champs | DTO dédiés, pas d'entité brute |

Le **BOLA** (*Broken Object Level Authorization*, OWASP API #1) est le risque le plus spécifique aux API : il ne suffit pas d'être authentifié, il faut vérifier que l'objet demandé appartient au demandeur. C'est la raison du modèle de propriété décrit en 02 et 03.

## 6. Transport et exploitation

- **HTTPS obligatoire** : le jeton Bearer circule dans l'en-tête (base64url, non chiffré). Sans TLS, un intermédiaire le lit et le rejoue.
- **Moindre privilège** : un compte a un seul rôle ; l'admin ne peut pas créer d'événement au nom d'un organisateur.
- **Défense en profondeur** : rôle au niveau HTTP **et** propriété au niveau service ; ne jamais se reposer sur un seul contrôle.
- **Journalisation** : ne jamais logger d'identifiants ni de hash ; logger les refus (401/403) sans donnée sensible.
- **Erreurs** : un message générique côté client, un détail côté logs. EventPro renvoie un `ErrorResponse` stable (`timestamp`, `status`, `error`, `message`, `path`).

## 7. À retenir pour la suite

1. Authentifier ≠ autoriser.
2. Un hash lent et salé, jamais un mot de passe en clair.
3. Sans état ⇒ jeton Bearer à chaque requête ⇒ HTTPS et CSRF par cookie sans objet.
4. Vérifier la **propriété** de chaque objet, pas seulement le rôle.
5. Réponses d'erreur identiques pour ne pas fuiter d'information.
