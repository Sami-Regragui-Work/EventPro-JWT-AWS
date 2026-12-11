# 04 — Authentification HTTP Basic

HTTP Basic est le mécanisme retenu par le brief. Ce chapitre explique son fonctionnement, son câblage dans EventPro, et ses limites.

## 1. Le protocole (RFC 7617)

1. Le client envoie une requête sans identifiants.
2. Le serveur répond `401 Unauthorized` avec :
   ```http
   WWW-Authenticate: Basic realm="EventPro"
   ```
3. Le client renvoie la requête avec :
   ```http
   Authorization: Basic base64(email:motdepasse)
   ```
4. Le serveur décode, vérifie le mot de passe, puis répond normalement.

**Base64 n'est pas du chiffrement** : c'est un encodage réversible. Sans TLS, n'importe qui sur le réseau lit le couple email/mot de passe. HTTPS est donc une exigence de sécurité, pas une option.

## 2. Pourquoi Basic pour EventPro

| Critère | Basic | Session + formulaire | JWT |
| --- | --- | --- | --- |
| Sans état | oui | non | oui |
| Simplicité de mise en œuvre | élevée | moyenne | élevée |
| Révocation immédiate | non | oui | difficile |
| Adapté à une API/SPA | oui | non | oui |

Le brief impose une API REST stateless, démontrée via cURL et Postman. Basic est le choix le plus direct et le plus vérifiable. Ses limites (pas de révocation centralisée, secret à chaque appel) sont acceptables dans le périmètre du projet et documentées.

## 3. Câblage dans le projet

```mermaid
sequenceDiagram
    participant C as Client
    participant B as BasicAuthenticationFilter
    participant D as DaoAuthenticationProvider
    participant U as DatabaseUserDetailsService
    participant E as BCryptPasswordEncoder
    participant R as Contrôleur

    C->>B: Authorization: Basic ...
    B->>B: décoder email:motdepasse
    B->>U: loadUserByUsername(email)
    U-->>B: EventProUserDetails (hash)
    B->>D: authenticate
    D->>E: matches(motdepasse, hash)
    E-->>D: true/false
    D-->>B: Authentication(ROLE_*)
    B->>R: requête autorisée
```

Points clés :

- `DatabaseUserDetailsService` cherche par `findByEmailIgnoreCase`, donc la casse de l'email n'a pas d'importance.
- Le principal (`EventProUserDetails`) porte l'`id` et le `Role`, indispensables aux contrôleurs et aux contrôles de propriété.
- Le mot de passe n'est jamais stocké en clair : la colonne `users.password` contient un hash BCrypt.

## 4. 401 vs 403

| Situation | Statut | Handler |
| --- | --- | --- |
| Pas d'en-tête `Authorization` | 401 | `RestAuthenticationEntryPoint` |
| Email inconnu | 401 | `RestAuthenticationEntryPoint` |
| Mauvais mot de passe | 401 | `RestAuthenticationEntryPoint` |
| Authentifié mais rôle insuffisant | 403 | `RestAccessDeniedHandler` |
| Authentifié, bon rôle, ressource d'autrui | 404 | exception métier (`ResourceNotFoundException`) |

Le 404 pour une ressource étrangère est volontaire : il évite de révéler son existence (BOLA).

## 5. Pas d'énumération d'utilisateurs

Un email inconnu et un mauvais mot de passe produisent **le même** corps :

```json
{
  "timestamp": "...",
  "status": 401,
  "error": "Unauthorized",
  "message": "Authentication is required or the credentials are invalid",
  "path": "/api/v1/auth/me"
}
```

Seul `timestamp` varie. Le test `BasicAuthChallengeIT` compare les deux réponses normalisées pour prouver l'absence de fuite. Un attaquant ne peut donc pas distinguer un compte existant d'un compte inexistant.

## 6. Tester avec cURL

```bash
# 401 avec challenge
curl -si http://localhost:8080/api/v1/auth/me

# 200 avec les bons identifiants
curl -si -u 'client@eventpro.dev:Client@123' http://localhost:8080/api/v1/auth/me

# mot de passe incorrect -> 401
curl -si -u 'client@eventpro.dev:Wrong@123' http://localhost:8080/api/v1/auth/me
```

Avec Postman : onglet **Authorization** → type **Basic Auth** → email/mot de passe. Le header est généré automatiquement.

## 7. Limites et évolutions

- **Pas de révocation** : changer le mot de passe n'invalide pas les requêtes déjà parties ; il n'y a pas de liste de jetons.
- **Coût** : BCrypt est volontairement lent ; à fort trafic, envisager un cache d'authentification ou un token signé à courte durée.
- **Force brute** : ajouter une limitation de débit (par IP et par compte) en production.
- **Alternative** : JWT (access + refresh) ou OAuth2/OIDC pour une fédération d'identité. La structure actuelle (principal porteur d'id, rôles, `OwnerScope`) resterait valable ; seule la stratégie d'authentification changerait.

## 8. À retenir

1. Basic = identifiants à chaque requête, encodés en Base64, **toujours sous HTTPS**.
2. Le serveur vérifie un hash BCrypt, jamais un mot de passe stocké.
3. 401 pour l'authentification, 403 pour l'autorisation, 404 pour ne pas révéler une ressource d'autrui.
4. Des réponses 401 identiques empêchent l'énumération des comptes.
