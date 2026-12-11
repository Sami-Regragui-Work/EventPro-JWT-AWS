# 07 — UserDetails, providers et encoders

Ce chapitre détaille les briques d'authentification utilisées par EventPro : comment un utilisateur de la base devient un `Authentication`, et comment le mot de passe est vérifié.

## 1. Le trio de base

```mermaid
flowchart LR
    U[Requête Basic] --> F[BasicAuthenticationFilter]
    F --> P[DaoAuthenticationProvider]
    P --> S[UserDetailsService]
    S --> DB[(users)]
    S --> D[EventProUserDetails]
    P --> E[PasswordEncoder BCrypt]
    D --> P
    E --> P
    P --> A[Authentication ROLE_*]
```

| Élément | Interface/classe Spring | Rôle |
| --- | --- | --- |
| Chargement | `UserDetailsService` | trouver l'utilisateur par identifiant |
| Représentation | `UserDetails` | id, nom d'utilisateur, hash, autorités |
| Vérification | `PasswordEncoder` | comparer le secret fourni au hash |
| Orchestration | `DaoAuthenticationProvider` | enchaîne chargement + vérification |

## 2. `UserDetailsService` dans le projet

```java
@Service
@RequiredArgsConstructor
public class DatabaseUserDetailsService implements UserDetailsService {
    private final UserRepository userRepository;

    @Override
    public UserDetails loadUserByUsername(String email) {
        return this.userRepository.findByEmailIgnoreCase(email)
                .map(EventProUserDetails::new)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }
}
```

- Recherche **insensible à la casse** : `Client@Example.com` et `client@example.com` désignent le même compte.
- Email inconnu → `UsernameNotFoundException`, convertie en 401 par Spring Security.
- Un seul `UserDetailsService` dans le contexte suffit à Spring Boot pour configurer un `DaoAuthenticationProvider` avec le `PasswordEncoder` déclaré.

## 3. `UserDetails` et le rôle

```java
public class EventProUserDetails implements UserDetails {
    private final Long id;
    private final String name;
    private final String email;
    private final String password; // hash
    private final Role role;       // déduit de la sous-classe JPA

    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority(this.role.authority()));
    }

    public String getUsername() { return this.email; }
}
```

- `Role.of(user)` utilise le type réel de l'entité (`Administrator`, `Organizer`, `ControlAgent`, `Client`) : une seule source de vérité, pas de colonne « rôle » à maintenir.
- `authority()` renvoie `ROLE_ADMIN`, `ROLE_ORGANIZER`, `ROLE_AGENT_CONTROLE` ou `ROLE_CLIENT`.
- L'`id` est porté par le principal : il alimente `CurrentUser` et les contrôles de propriété.

## 4. `PasswordEncoder` et BCrypt

```java
@Bean
PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
}
```

BCrypt :

- intègre un **sel aléatoire** dans le hash ;
- est **volontairement lent** (facteur de coût 10 par défaut) ;
- produit un hash auto-descriptif (`$2a$10$...`) ;
- expose `matches(raw, encoded)` avec une comparaison résistante aux attaques temporelles.

À l'enregistrement (seeder, inscription future), on stocke `encoder.encode(raw)`. À l'authentification, Spring fait `encoder.matches(raw, storedHash)`.

### Ne pas faire

- Stocker `raw` ou un hash MD5/SHA-1.
- Comparer avec `equals` : préférer `matches`.
- Réutiliser un sel global.

## 5. Le seeder et les comptes de développement

`DevAccountSeeder` (profil `local` uniquement) :

- vérifie `existsByEmailIgnoreCase` avant d'insérer (idempotent) ;
- encode le mot de passe avec le `PasswordEncoder` ;
- choisit la **sous-classe** selon le rôle (`ADMIN` → `Administrator`, etc.) ;
- est désactivé en tests et en docker : les tests créent leurs propres lignes.

La configuration `app.dev-accounts` est validée (`@Valid` sur la liste), donc une entrée vide ou un rôle inconnu fait échouer le démarrage.

## 6. Flux complet d'authentification

```mermaid
sequenceDiagram
    participant C as Client
    participant BA as BasicAuthenticationFilter
    participant DAO as DaoAuthenticationProvider
    participant UDS as DatabaseUserDetailsService
    participant REPO as UserRepository
    participant ENC as BCryptPasswordEncoder
    participant SCH as SecurityContextHolder

    C->>BA: Authorization: Basic base64(email:mdp)
    BA->>DAO: UsernamePasswordAuthenticationToken
    DAO->>UDS: loadUserByUsername(email)
    UDS->>REPO: findByEmailIgnoreCase(email)
    REPO-->>UDS: User (hash)
    UDS-->>DAO: EventProUserDetails
    DAO->>ENC: matches(mdp, hash)
    ENC-->>DAO: true
    DAO-->>BA: Authentication + ROLE_*
    BA->>SCH: contexte (durée de la requête)
```

## 7. Tests associés

| Test | Ce qu'il prouve |
| --- | --- |
| `DatabaseUserDetailsServiceTest` | casse ignorée, email inconnu, rôle selon la sous-classe |
| `EventProUserDetailsTest` | id/nom/email, autorité unique `ROLE_*` |
| `RoleTest` | mapping des quatre sous-classes et format d'autorité |
| `DevAccountsPropertiesBindingTest` | liaison des comptes + échec au démarrage si vide |
| `DevAccountSeederTest` | hash stocké ≠ clair, bonnes sous-classes, idempotence |

```bash
./mvnw -B -ntp -Dtest='DatabaseUserDetailsServiceTest,EventProUserDetailsTest,RoleTest,DevAccountsPropertiesBindingTest,DevAccountSeederTest' test
```

## 8. À retenir

1. `UserDetailsService` charge, `UserDetails` représente, `PasswordEncoder` vérifie.
2. Le rôle vient du type JPA, pas d'une chaîne dupliquée.
3. BCrypt : sel automatique, coût ajustable, comparaison via `matches`.
4. Un seul service et un seul encoder suffisent pour un `DaoAuthenticationProvider` complet.
