# 04 — Authentification JWT Bearer

EventPro authentifie les requêtes avec un jeton d'accès JWT passé dans l'en-tête `Authorization: Bearer …`. Les identifiants ne circulent qu'une fois, sur `POST /api/v1/auth/login`.

## 1. Le protocole

1. Le client s'authentifie avec `POST /api/v1/auth/login` (email + mot de passe).
2. Le serveur répond `200` avec un `accessToken` (JWT, 15 minutes) et un `refreshToken` opaque (7 jours).
3. Le client envoie ensuite sur chaque requête protégée :
   ```http
   Authorization: Bearer <accessToken>
   ```
4. Sans jeton valide, le serveur répond `401 Unauthorized` avec :
   ```http
   WWW-Authenticate: Bearer realm="EventPro"
   ```

Le JWT est **signé** (HS256), pas chiffré : son contenu (subject = id, email, rôle, expiration) est lisible, mais toute altération invalide la signature. Le secret doit faire au moins 32 octets et rester hors du dépôt.

## 2. Pourquoi Bearer pour EventPro

| Critère | JWT Bearer | Identifiants à chaque requête | Session + cookie |
| --- | --- | --- | --- |
| Sans état | oui | oui | non |
| Révocation immédiate | difficile (courte durée) | oui | oui |
| Adapté à une API/SPA | oui | oui | non |
| Coût par requête | vérification de signature | BCrypt à chaque appel | lecture de session |

Le brief impose une API REST stateless, démontrée via cURL et Postman. Le jeton d'accès évite de renvoyer le mot de passe à chaque appel, et le refresh token permet une session longue sans allonger la durée de vie de l'access token.

## 3. Câblage dans le projet

```mermaid
sequenceDiagram
    participant C as Client
    participant F as JwtAuthenticationFilter
    participant J as JwtService
    participant U as UserRepository
    participant S as SecurityContextHolder
    participant R as Contrôleur

    C->>F: Authorization: Bearer <jwt>
    F->>J: extractUserId(token)
    J-->>F: id (ou vide si signature/expiration invalide)
    F->>U: findById(id)
    U-->>F: User
    F->>S: Authentication(ROLE_*)
    F->>R: requête autorisée
```

Points clés :

- `JwtAuthenticationFilter` s'exécute après `SecurityContextHolderFilter`, avant `AuthorizationFilter`.
- Un jeton absent, mal signé ou expiré laisse le contexte vide : `RestAuthenticationEntryPoint` répond 401.
- L'utilisateur est rechargé en base à chaque requête : un compte supprimé perd immédiatement l'accès, même avec un jeton encore valide.
- Le principal (`EventProUserDetails`) porte l'`id` et le `Role`, indispensables aux contrôleurs et aux contrôles de propriété.
- La connexion passe par `AuthService` et `AuthenticationManager` ; le mot de passe est vérifié avec BCrypt uniquement au login.

## 4. Access token et refresh token

| Jeton | Format | Durée | Stockage serveur |
| --- | --- | --- | --- |
| Access | JWT signé HS256 | 15 min | aucun (stateless) |
| Refresh | 64 octets aléatoires, base64url | 7 jours | SHA-256 du jeton en base |

Le refresh est **à rotation** : chaque `POST /api/v1/auth/refresh` révoque l'ancien jeton et en émet un nouveau. Réutiliser l'ancien renvoie 401. Le logout révoque le refresh courant ; l'access token déjà émis reste valide jusqu'à son expiration, d'où sa courte durée.

## 5. 401 vs 403

| Situation | Statut | Handler |
| --- | --- | --- |
| Pas d'en-tête `Authorization` | 401 | `RestAuthenticationEntryPoint` |
| Jeton invalide ou expiré | 401 | `RestAuthenticationEntryPoint` |
| Mauvais mot de passe au login | 401 | `AuthService` → handler |
| Authentifié mais rôle insuffisant | 403 | `RestAccessDeniedHandler` |
| Authentifié, bon rôle, ressource d'autrui | 404 | exception métier (`ResourceNotFoundException`) |

Le 404 pour une ressource étrangère est volontaire : il évite de révéler son existence (BOLA).

## 6. Pas d'énumération d'utilisateurs

Un email inconnu et un mauvais mot de passe produisent **le même** corps sur `POST /api/v1/auth/login` :

```json
{
  "timestamp": "...",
  "status": 401,
  "error": "Unauthorized",
  "message": "Authentication is required or the credentials are invalid",
  "path": "/api/v1/auth/login"
}
```

Seul `timestamp` varie. Le test `BearerAuthChallengeIT` compare les réponses normalisées pour prouver l'absence de fuite.

## 7. Tester avec cURL

```bash
# Login -> accessToken + refreshToken
curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"client@eventpro.dev","password":"Client@123"}'

# 401 sans jeton (challenge Bearer)
curl -si http://localhost:8080/api/v1/auth/me

# 200 avec le jeton
ACCESS=$(curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"client@eventpro.dev","password":"Client@123"}' | jq -r .accessToken)
curl -si -H "Authorization: Bearer $ACCESS" http://localhost:8080/api/v1/auth/me
```

Avec Postman : lancer une requête de login, récupérer `accessToken`, puis choisir **Authorization** → type **Bearer Token**. La collection fournie stocke les jetons par rôle.

Les routes publiques (`/auth/login`, `/auth/refresh`, `/auth/register`, liste/détail des événements, Swagger, health) sont limitées en débit : au-delà de 5 logins par minute et par IP, la réponse est `429` avec `Retry-After`.

## 8. Limites et évolutions

- **Révocation** : un access token reste valide jusqu'à expiration ; le refresh, lui, est révocable et tourne à chaque usage.
- **Vol de jeton** : un access token volé est exploitable 15 minutes. HTTPS est obligatoire, et un stockage côté client doit éviter `localStorage` quand un cookie `HttpOnly` est possible.
- **Force brute** : `RateLimitFilter` limite login/refresh/register par IP ; en multi-instance, remplacer le cache local par un store partagé (Redis).
- **Rotation des clés** : le secret HS256 est unique ; une rotation planifiée invaliderait tous les jetons à la fois, à coupler avec un `kid` et plusieurs clés si le besoin apparaît.

## 9. À retenir

1. Bearer = le jeton est envoyé à chaque requête, **toujours sous HTTPS**.
2. Le serveur vérifie une signature HMAC, jamais un mot de passe stocké en clair.
3. 401 pour l'authentification, 403 pour l'autorisation, 404 pour ne pas révéler une ressource d'autrui.
4. Des réponses 401 identiques empêchent l'énumération des comptes.
5. Access token court + refresh token révocable à rotation = compromis stateless/sécurité.
