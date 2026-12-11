# 06 — Form Login

EventPro n'utilise pas le formulaire de connexion : c'est une API REST stateless authentifiée par jeton Bearer (JWT). Ce chapitre explique néanmoins le Form Login, par comparaison, car il s'agit du mécanisme par défaut de Spring Security et du modèle le plus courant des applications web rendues côté serveur.

## 1. Fonctionnement

```mermaid
sequenceDiagram
    participant B as Navigateur
    participant S as Serveur
    B->>S: GET /private
    S-->>B: 302 /login (si non authentifié)
    B->>S: GET /login
    S-->>B: formulaire HTML + jeton CSRF
    B->>S: POST /login (username, password, _csrf)
    S->>S: AuthenticationManager
    S-->>B: 302 /private + Set-Cookie: JSESSIONID
    B->>S: GET /private + cookie
    S-->>B: 200
```

Caractéristiques :

- page de login générée par défaut (`/login`), personnalisable ;
- **session serveur** créée après succès, identifiée par `JSESSIONID` ;
- CSRF **obligatoire** sur le formulaire ;
- succès → redirection, échec → retour au formulaire avec `?error`.

## 2. Activation minimale

```java
http
    .formLogin(form -> form
        .loginPage("/login")       // page personnalisée
        .defaultSuccessUrl("/", true)
        .permitAll())
    .logout(logout -> logout
        .logoutUrl("/logout")
        .logoutSuccessUrl("/login?logout"));
```

Il faut alors :

1. une route/`ViewController` pour `/login` ;
2. laisser `csrf` **activé** ;
3. accepter les sessions (`SessionCreationPolicy.IF_REQUIRED`, le défaut) ;
4. penser à la fixation de session (Spring Security la prévient par défaut).

## 3. Bearer vs Form Login

| Critère | Form Login | JWT Bearer |
| --- | --- | --- |
| Public visé | navigateur humain | client API, SPA, cURL |
| Session | oui | non |
| Cookie | `JSESSIONID` | aucun |
| CSRF | indispensable | sans objet |
| Déconnexion | bouton + invalidation de session | révocation du refresh + expiration courte |
| Erreur d'authentification | redirection vers le formulaire | 401 JSON |
| Stockage du secret | session serveur | jeton signé dans l'en-tête |

## 4. Pourquoi pas Form Login dans EventPro

- Le client cible est une **SPA Angular** ou un outil comme Postman/cURL : pas de rendu HTML côté serveur.
- Le brief exige une API **stateless** ; une page de login et une session contrediraient ce modèle.
- Les réponses doivent être du **JSON** (`ErrorResponse`), pas des redirections 302.
- Le front gère l'écran de connexion, appelle `POST /auth/login` et envoie le jeton Bearer.

## 5. Peut-on combiner les deux ?

Oui, mais avec prudence : une API et un back-office web peuvent coexister. On peut par exemple :

- garder le jeton Bearer pour `/api/**` ;
- ajouter `formLogin` pour un espace d'administration rendu côté serveur ;
- dans ce cas, **réactiver CSRF** et isoler les sessions.

La configuration actuelle ne le fait pas : une seule chaîne, un seul modèle (stateless). Toute évolution doit être une décision explicite, testée.

## 6. Erreurs fréquentes

- Oublier CSRF → `403` sur le `POST /login`.
- Laisser les redirections par défaut sur une API → clients qui reçoivent du HTML au lieu de JSON.
- Mélanger sessions et jeton Bearer sans comprendre quel filtre s'applique.
- Croire que Form Login chiffre le mot de passe : il ne fait que le transporter ; **HTTPS reste requis**.

## 7. À retenir

1. Form Login = session + cookie + CSRF + redirections.
2. Bearer = sans état, adapté aux API et aux tests automatisés.
3. EventPro choisit le jeton Bearer ; le formulaire n'est décrit ici que comme référence.
4. Ne jamais mélanger les deux modèles sans une décision de sécurité explicite.
