package com.eventpro.service;

import com.eventpro.config.JwtProperties;
import com.eventpro.domain.enums.RegistrableRole;
import com.eventpro.dto.request.auth.RegisterRequest;
import com.eventpro.dto.response.auth.RegisteredUserResponse;
import com.eventpro.dto.response.auth.TokenResponse;
import com.eventpro.entity.users.Client;
import com.eventpro.entity.users.Organizer;
import com.eventpro.entity.users.User;
import com.eventpro.exception.badrequest.ValidationException;
import com.eventpro.exception.conflict.DuplicateEmailException;
import com.eventpro.repository.ClientRepository;
import com.eventpro.repository.OrganizerRepository;
import com.eventpro.repository.UserRepository;
import com.eventpro.security.EventProUserDetails;
import com.eventpro.security.JwtService;
import com.eventpro.security.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.BeanPropertyBindingResult;

import java.util.Locale;

@Service
@RequiredArgsConstructor
@Transactional(rollbackFor = Exception.class)
public class AuthService {
    private static final String TOKEN_TYPE = "Bearer";

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final UserRepository userRepository;
    private final ClientRepository clientRepository;
    private final OrganizerRepository organizerRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtProperties properties;

    public TokenResponse login(String email, String password) {
        Authentication authentication = this.authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(email, password));
        EventProUserDetails principal = (EventProUserDetails) authentication.getPrincipal();
        User user = this.userRepository.findById(principal.getId())
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));

        return this.tokenResponse(principal, this.refreshTokenService.issue(user));
    }

    public TokenResponse refresh(String rawRefreshToken) {
        RefreshTokenService.RotatedToken rotated = this.refreshTokenService.rotate(rawRefreshToken);
        EventProUserDetails principal = new EventProUserDetails(rotated.user());

        return this.tokenResponse(principal, rotated.rawToken());
    }

    public void logout(String rawRefreshToken) {
        this.refreshTokenService.revoke(rawRefreshToken);
    }

    public RegisteredUserResponse register(RegisterRequest dto) throws ValidationException {
        String email = dto.getEmail().trim().toLowerCase(Locale.ROOT);
        if (this.userRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateEmailException();
        }

        String passwordHash = this.passwordEncoder.encode(dto.getPassword());
        User saved;
        try {
            saved = switch (dto.getRole()) {
                case CLIENT -> this.clientRepository.saveAndFlush(Client.builder()
                        .name(dto.getName())
                        .email(email)
                        .password(passwordHash)
                        .phone(dto.getPhone())
                        .build());
                case ORGANIZER -> this.organizerRepository.saveAndFlush(Organizer.builder()
                        .name(dto.getName())
                        .email(email)
                        .password(passwordHash)
                        .organisationName(this.requiredOrganisationName(dto))
                        .build());
            };
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateEmailException();
        }

        return RegisteredUserResponse.builder()
                .id(saved.getId())
                .name(saved.getName())
                .email(saved.getEmail())
                .role(Role.of(saved))
                .build();
    }

    private String requiredOrganisationName(RegisterRequest dto) throws ValidationException {
        if (dto.getOrganisationName() == null || dto.getOrganisationName().isBlank()) {
            BeanPropertyBindingResult binding = new BeanPropertyBindingResult(dto, "registerRequest");
            binding.rejectValue("organisationName", "NotBlank",
                    "Organisation name is required for organizers");
            throw new ValidationException("Validation failed", binding);
        }
        return dto.getOrganisationName().trim();
    }

    private TokenResponse tokenResponse(EventProUserDetails principal, String refreshToken) {
        return TokenResponse.builder()
                .accessToken(this.jwtService.generateAccessToken(principal))
                .refreshToken(refreshToken)
                .tokenType(TOKEN_TYPE)
                .expiresIn(this.properties.accessExpirationMs() / 1000)
                .build();
    }
}
