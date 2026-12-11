package com.eventpro.security;

import com.eventpro.entity.users.Administrator;
import com.eventpro.entity.users.Client;
import com.eventpro.entity.users.ControlAgent;
import com.eventpro.entity.users.Organizer;
import com.eventpro.entity.users.User;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithSecurityContext;
import org.springframework.security.test.context.support.WithSecurityContextFactory;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@WithSecurityContext(factory = WithEventProUser.Factory.class)
public @interface WithEventProUser {
    long id() default 1L;

    String name() default "Test User";

    String email() default "user@eventpro.dev";

    Role role() default Role.CLIENT;

    class Factory implements WithSecurityContextFactory<WithEventProUser> {
        @Override
        public SecurityContext createSecurityContext(WithEventProUser annotation) {
            User user = Factory.user(annotation);
            EventProUserDetails principal = new EventProUserDetails(user);

            Authentication authentication = new UsernamePasswordAuthenticationToken(
                    principal, principal.getPassword(), principal.getAuthorities());

            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            return context;
        }

        private static User user(WithEventProUser annotation) {
            return switch (annotation.role()) {
                case ADMIN -> Administrator.builder()
                        .id(annotation.id())
                        .name(annotation.name())
                        .email(annotation.email())
                        .password("test-password")
                        .build();
                case ORGANIZER -> Organizer.builder()
                        .id(annotation.id())
                        .name(annotation.name())
                        .email(annotation.email())
                        .password("test-password")
                        .organisationName("EventPro")
                        .build();
                case AGENT_CONTROLE -> ControlAgent.builder()
                        .id(annotation.id())
                        .name(annotation.name())
                        .email(annotation.email())
                        .password("test-password")
                        .build();
                case CLIENT -> Client.builder()
                        .id(annotation.id())
                        .name(annotation.name())
                        .email(annotation.email())
                        .password("test-password")
                        .build();
            };
        }
    }
}
