# 02 — Architecture Spring Security

Ce chapitre décrit comment une requête traverse Spring Security dans EventPro, quels objets interviennent, et comment le projet les câble.

## 1. La chaîne de filtres

Spring Security s'installe comme un `Filter` dans le conteneur servlet (`DelegatingFilterProxy`). Ce filtre délègue à une **chaîne de filtres** construite par `SecurityFilterChain`. Une requête traverse les filtres dans l'ordre, jusqu'au `DispatcherServlet` (contrôleurs) si elle est autorisée.

```mermaid
flowchart LR
    C[Client] --> DF[DelegatingFilterProxy]
    DF --> SF[SecurityFilterChain]
    SF --> A[AuthenticationFilter]
    A --> AZ[AuthorizationFilter]
    AZ -->|autorisé| DS[DispatcherServlet]
    AZ -->|401| EP[RestAuthenticationEntryPoint]
    AZ -->|403| AD[RestAccessDeniedHandler]
    DS --> C
    EP --> C
    AD --> C
```

Les filtres importants pour EventPro :

| Filtre | Rôle |
| --- | --- |
| `BasicAuthenticationFilter` | lit l'en-tête `Authorization: Basic …`, authentifie |
| `SecurityContextHolderFilter` | expose le contexte de sécurité de la requête |
| `AuthorizationFilter` | applique les règles de la `SecurityFilterChain` |
| `ExceptionTranslationFilter` | convertit les exceptions en 401/403 via les handlers |

## 2. Le contexte de sécurité

Après authentification, l'`Authentication` (principal + autorités) est stockée dans le `SecurityContextHolder`. Elle est accessible dans les contrôleurs via `CurrentUserArgumentResolver`, qui expose un `CurrentUser` (id, nom, email, rôle) au lieu du `UserDetails` brut.

```mermaid
sequenceDiagram
    participant C as Client
    participant F as BasicAuthenticationFilter
    participant U as DatabaseUserDetailsService
    participant P as DaoAuthenticationProvider
    participant S as SecurityContextHolder
    participant Ctrl as Contrôleur

    C->>F: GET /api/v1/auth/me + Basic
    F->>U: loadUserByUsername(email)
    U-->>F: EventProUserDetails
    F->>P: authenticate(token)
    P-->>F: Authentication + ROLE_*
    F->>S: stocke pour la requête
    F->>Ctrl: requête autorisée
    Ctrl->>S: CurrentUser (id, rôle)
```

En mode sans état, ce contexte est **recréé à chaque requête** : il n'y a pas de session à restaurer.

## 3. Authentification vs autorisation dans Spring Security

- **`AuthenticationManager` / `DaoAuthenticationProvider`** : vérifie les identifiants (mot de passe BCrypt) et construit l'`Authentication`.
- **`AuthorizationFilter` + matchers** : décide si le chemin/méthode est accessible au rôle.
- **Services** : EventPro ajoute le contrôle de **propriété** (BOLA), que Spring Security ne peut pas exprimer par simple matcher.

Cette séparation est volontaire : le filtre protège l'entrée, le service protège la ressource.

## 4. Classes du projet

| Classe | Responsabilité |
| --- | --- |
| `config/SecurityConfig` | construit la `SecurityFilterChain`, le `PasswordEncoder`, le CORS |
| `security/EventProUserDetails` | adapte un `User` JPA en `UserDetails` (id + rôle) |
| `security/DatabaseUserDetailsService` | charge l'utilisateur par email (insensible à la casse) |
| `security/Role` | mappe la sous-classe JPA vers `ADMIN`, `ORGANIZER`, `AGENT_CONTROLE`, `CLIENT` |
| `security/CurrentUser` + resolver | injecte l'identité utile dans les contrôleurs |
| `security/OwnerScope` | trouve le client d'une réservation, y compris le cas admin (lecture) |
| `security/RestAuthenticationEntryPoint` | écrit le 401 JSON + `WWW-Authenticate` |
| `security/RestAccessDeniedHandler` | écrit le 403 JSON |
| `security/SecurityErrorResponseWriter` | sérialise l'`ErrorResponse` commun |

## 5. Flux complet d'une requête protégée

```mermaid
flowchart TD
    R[Requête HTTP] --> B{En-tête Authorization ?}
    B -->|non| P{Chemin public ?}
    P -->|oui| OK[Contrôleur]
    P -->|non| E401[401 JSON]
    B -->|oui| AUTH[Vérifier l'utilisateur + BCrypt]
    AUTH -->|échec| E401
    AUTH -->|succès| ROLE{Rôle autorisé ?}
    ROLE -->|non| E403[403 JSON]
    ROLE -->|oui| OWN{Propriétaire de l'objet ?}
    OWN -->|non| E404[404 JSON]
    OWN -->|oui| OK
```

Le 404 (et non 403) sur une ressource étrangère est un choix : il **cache l'existence** de la ressource aux autres utilisateurs.

## 6. Erreurs et handlers

Les erreurs du filtre de sécurité ne passent pas par `@RestControllerAdvice` (elles se produisent avant le contrôleur). EventPro les écrit directement avec `SecurityErrorResponseWriter`, ce qui garantit un contrat JSON identique aux erreurs métier :

```json
{
  "timestamp": "2026-12-08T12:00:00Z",
  "status": 401,
  "error": "Unauthorized",
  "message": "Authentication is required or the credentials are invalid",
  "path": "/api/v1/auth/me"
}
```

## 7. À retenir

1. Une requête traverse des filtres ; le `SecurityFilterChain` est le point de configuration central.
2. L'`Authentication` vit dans le `SecurityContextHolder`, le temps d'une requête en mode sans état.
3. Spring Security gère rôle et authentification ; les services gèrent la propriété.
4. Les handlers de sécurité écrivent le JSON hors du `@RestControllerAdvice`.
