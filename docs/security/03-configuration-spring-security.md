# 03 — Configuration Spring Security

Ce chapitre commente la configuration réelle du projet (`src/main/java/com/eventpro/config/SecurityConfig.java`) et explique chaque décision.

## 1. Vue d'ensemble

```java
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(DevAccountsProperties.class)
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
            RestAuthenticationEntryPoint entryPoint,
            RestAccessDeniedHandler accessDeniedHandler) throws Exception {
        http
            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .csrf(csrf -> csrf.disable())
            .cors(cors -> cors.configurationSource(this.corsConfigurationSource()))
            .addFilterBefore(rateLimitFilter, SecurityContextHolderFilter.class)
            .addFilterAfter(jwtAuthenticationFilter, SecurityContextHolderFilter.class)
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint(entryPoint)
                .accessDeniedHandler(accessDeniedHandler))
            .authorizeHttpRequests(auth -> auth /* règles ordonnées */);
        return http.build();
    }
}
```

## 2. Authentification Bearer

- Aucun filtre d'identifiants n'est activé : seuls `POST /api/v1/auth/login` et `/refresh` délivrent des jetons.
- `JwtAuthenticationFilter` est ajouté après `SecurityContextHolderFilter` ; il vérifie la signature, recharge l'utilisateur et remplit le contexte.
- `RateLimitFilter` est ajouté avant `SecurityContextHolderFilter` pour limiter login/refresh/register avant toute authentification.
- `authenticationEntryPoint(entryPoint)` produit le **401 JSON** avec `WWW-Authenticate: Bearer realm="EventPro"`.

## 3. Sessions sans état

`SessionCreationPolicy.STATELESS` : Spring Security ne crée ni n'utilise de session HTTP. Conséquences :

- pas de `JSESSIONID`, donc pas de CSRF par cookie ;
- l'identité est renvoyée à chaque requête ;
- l'application se scale horizontalement sans réplication de session.

## 4. CSRF désactivé — la justification

`csrf.disable()` est sûr **ici** parce que :

1. le client s'authentifie par en-tête `Authorization`, non par cookie ;
2. aucune session n'est créée ;
3. le formulaire HTML de login par défaut n'existe pas.

Un attaquant CSRF ne peut pas lire/ajouter l'en-tête `Authorization` d'une victime depuis un autre site. En revanche, si un cookie de session était introduit, il faudrait réactiver CSRF. La raison est commentée dans le code pour éviter une désactivation « copiée-colée ».

## 5. CORS

Le CORS est nécessaire car le front Angular (`http://localhost:4200`) est une **autre origine** que l'API.

```java
configuration.setAllowedOrigins(corsProperties.allowedOrigins());
configuration.setAllowedMethods(List.of("GET","POST","PUT","PATCH","DELETE","OPTIONS"));
configuration.setAllowedHeaders(List.of("Authorization","Content-Type"));
configuration.setExposedHeaders(List.of("WWW-Authenticate"));
```

- Les origines autorisées viennent de `app.cors.allowed-origins` (liste liée par `CorsProperties`, surchargeable via `CORS_ALLOWED_ORIGINS`, défaut `http://localhost:4200`).
- `Authorization` doit être autorisé pour que le navigateur envoie le jeton Bearer.
- `WWW-Authenticate` est **exposé** pour que le client JS puisse lire l'en-tête du 401.
- Pas de `allowCredentials(true)` : sans cookie, inutile, et cela évite d'ouvrir le CORS aux credentials.

## 6. Ordre des règles d'autorisation

`authorizeHttpRequests` évalue **du haut vers le bas** et s'arrête à la première correspondance. L'ordre est donc une décision de sécurité, pas du style.

| # | Règle | Pourquoi ici |
| --- | --- | --- |
| 1 | `GET /api/v1/events`, `GET /api/v1/events/{id:\d+}` permitAll | seuls les deux chemins exacts sont publics |
| 2 | Swagger UI + `/v3/api-docs/**` | documentation publique |
| 3 | `/actuator/health` public, puis `/actuator/**` ADMIN | santé ouverte, le reste réservé |
| 4 | `/api/v1/auth/me` authenticated | identité pour tout compte connecté |
| 5 | `/api/v1/admin/**` ADMIN | administration |
| 6 | `/api/v1/ticket-categories/**` ORGANIZER/ADMIN | catalogue |
| 7 | `/api/v1/events/**` ORGANIZER/ADMIN | gestion (protégée après la règle 1) |
| 8 | `/api/v1/organizers/me/**` ORGANIZER | profil et ventes |
| 9 | `/api/v1/clients/me/**` CLIENT | profil client |
| 10 | `POST /api/v1/reservations`, `POST …/payment/**` CLIENT | création et paiement |
| 11 | `GET /api/v1/reservations/**`, `POST …/cancel` CLIENT/ADMIN | lecture et annulation |
| 12 | `/api/v1/check-in/**` AGENT_CONTROLE/ADMIN | contrôle d'accès |
| 13 | `anyRequest()` authenticated | ferme par défaut |

### Piège corrigé : `events/**`

Si la règle 1 utilisait `/api/v1/events/**`, alors `GET /api/v1/events/{id}/promotions` et `…/ticket-categories` deviendraient publics. Les chemins **exacts** avec contrainte `{id:\d+}` évitent cette fuite. Un test de la matrice vérifie explicitement que ces sous-ressources répondent 401/403.

### Piège corrigé : lecture vs écriture des paiements

- `GET …/payment` doit être accessible au CLIENT et à l'ADMIN (règle 11 évaluée avant ? non : POST est en règle 10, GET tombe en règle 11).
- `POST …/payment` et `…/payment/confirm` sont réservés au CLIENT (règle 10).

La combinaison méthode + chemin rend ces deux comportements explicites et testables.

## 7. Beans annexes

```java
@Bean
PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
}
```

- Un seul `UserDetailsService` (`DatabaseUserDetailsService`) et ce `PasswordEncoder` suffisent à Spring Boot pour créer un `DaoAuthenticationProvider`.
- `CorsConfigurationSource` est un bean séparé pour rester testable et réutilisable.

## 8. Ce qu'il ne faut pas faire

- Désactiver CSRF sans documenter pourquoi.
- Mettre `/api/**` en `permitAll`.
- Utiliser `hasRole("ROLE_ADMIN")` (double préfixe) : `hasRole` ajoute `ROLE_` lui-même.
- Compter sur l'ordre d'un `Set` de matchers au lieu d'écrire des règles ordonnées.
- Mettre la logique de propriété dans la chaîne de filtres : elle appartient aux services.

## 9. Vérification

```bash
./mvnw -B -ntp -Dtest=RouteAccessMatrixIT,BearerAuthChallengeIT verify
```

Les tests couvrent chaque règle de la matrice, l'absence de fuite des sous-ressources publiques, et le 401/403 JSON.
