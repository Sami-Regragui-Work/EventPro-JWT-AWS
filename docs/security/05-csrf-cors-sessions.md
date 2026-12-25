# 05 — CSRF, CORS et sessions

Ce chapitre explique trois mécanismes souvent confondus, leur état dans EventPro, et comment les vérifier.

## 1. CSRF (Cross-Site Request Forgery)

Un site malveillant force le navigateur de la victime à envoyer une requête authentifiée vers l'API cible. Le navigateur ajoute **automatiquement** les cookies de la victime ; l'attaquant n'a pas besoin de lire la réponse.

```mermaid
sequenceDiagram
    participant V as Victime (navigateur)
    participant M as Site malveillant
    participant A as API EventPro
    V->>M: visite
    M-->>V: <img src="https://api/.../action">
    V->>A: requête + cookie JSESSIONID
    A-->>V: action exécutée (si aucune protection CSRF)
```

Contre-mesures classiques : jeton CSRF synchronisé, `SameSite` sur les cookies, ou **absence de cookie** pour l'authentification.

### Dans EventPro

Le projet est sans état et utilise l'en-tête `Authorization`. Un site tiers ne peut pas lire cet en-tête ni le fabriquer pour la victime. CSRF est donc désactivé, avec justification dans `SecurityConfig`. Si un cookie de session était introduit plus tard, il faudrait réactiver CSRF et protéger les formulaires.

## 2. CORS (Cross-Origin Resource Sharing)

Le CORS est une **protection du navigateur**, pas du serveur : il empêche un site d'origine A de lire les réponses d'une origine B, sauf autorisation explicite.

- **Origine** = schéma + hôte + port (`http://localhost:4200`).
- **Requête simple** : méthode/headers limités, envoyée directement.
- **Préflight** : `OPTIONS` envoyé avant une requête non simple (ex. `Authorization`, `PATCH`, `Content-Type: application/json`).

```mermaid
sequenceDiagram
    participant SPA as Angular (4200)
    participant API as API (8080)
    SPA->>API: OPTIONS /api/v1/events (Origin, Access-Control-Request-Method)
    API-->>SPA: 200 + Access-Control-Allow-Origin/Methods/Headers
    SPA->>API: POST /api/v1/events + Authorization
    API-->>SPA: 201 + Access-Control-Allow-Origin
```

### Configuration du projet

| Réglage | Valeur | Raison |
| --- | --- | --- |
| `allowedOrigins` | `app.cors.allowed-origins` (`CORS_ALLOWED_ORIGINS`, défaut `http://localhost:4200`) | origine du front, surchargeable par environnement |
| `allowedMethods` | GET, POST, PUT, PATCH, DELETE, OPTIONS | usage REST complet |
| `allowedHeaders` | `Authorization`, `Content-Type` | Bearer + JSON |
| `exposedHeaders` | `WWW-Authenticate` | le JS peut lire le challenge 401 |
| `allowCredentials` | non | pas de cookie |

Le préflight `OPTIONS` doit être autorisé même quand la route exige un rôle : Spring Security et le CORS se combinent pour laisser passer `OPTIONS`.

## 3. Sessions

| Aspect | EventPro |
| --- | --- |
| Création de session | aucune (`STATELESS`) |
| Cookie | aucun |
| Contexte de sécurité | recréé à chaque requête |
| Révocation | refresh token révocable ; access token expire en 15 min |

En mode session classique, `SecurityContextHolderFilter` restaure l'`Authentication` depuis la session, et un `JSESSIONID` circule. En mode sans état, ce stockage n'existe pas : chaque requête doit prouver son identité.

### Pourquoi ce choix

- Moins d'état serveur → déploiement horizontal simple.
- Pas de fixation de session ni de vol de cookie.
- Coût : vérification de signature à chaque requête ; BCrypt n'est utilisé qu'au login. HTTPS et limitation de débit restent indispensables.

## 4. Matrice de décision

| Authentification | Cookie ? | CSRF requis ? | Session ? |
| --- | --- | --- | --- |
| Bearer (EventPro) | non | non | non |
| Formulaire + session | oui | oui | oui |
| JWT en cookie | oui | oui | non |
| JWT en header | non | non | non |

## 5. Vérifications

```bash
# Le préflight CORS répond avec les bons en-têtes
curl -si -X OPTIONS http://localhost:8080/api/v1/events \
  -H 'Origin: http://localhost:4200' \
  -H 'Access-Control-Request-Method: POST' \
  -H 'Access-Control-Request-Headers: authorization,content-type'

# Une origine non autorisée ne reçoit pas Access-Control-Allow-Origin
curl -si -X OPTIONS http://localhost:8080/api/v1/events \
  -H 'Origin: http://evil.example' \
  -H 'Access-Control-Request-Method: POST'

# Aucun cookie de session dans la réponse
curl -si http://localhost:8080/api/v1/auth/me | grep -i set-cookie
```

Un test automatisé vérifie aussi que les sous-ressources d'événements ne sont pas publiques et que le 401 porte bien `WWW-Authenticate`.

## 6. À retenir

1. CSRF n'a de sens qu'avec un cookie envoyé automatiquement ; ici, pas de cookie.
2. CORS protège le navigateur : configurer l'origine exacte, les méthodes et `Authorization`.
3. Sans état = pas de session serveur = identité prouvée à chaque requête.
4. `OPTIONS` doit rester autorisé pour les appels du front.
