package com.techenglish.identity;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techenglish.common.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthServiceTest {

    private final AppUserRepository userRepository = mock(AppUserRepository.class);
    private final LearnerProfileRepository profileRepository = mock(LearnerProfileRepository.class);
    private final RefreshTokenRepository refreshTokenRepository = mock(RefreshTokenRepository.class);
    private final org.springframework.security.crypto.password.PasswordEncoder passwordEncoder =
            mock(org.springframework.security.crypto.password.PasswordEncoder.class);
    private final JwtService jwtService = mock(JwtService.class);
    private final AuthService service = new AuthService(
            userRepository, profileRepository, refreshTokenRepository, passwordEncoder, jwtService,
            new ObjectMapper());

    @Test
    void registerCreatesAccountEvenWhenAnAccountAlreadyExists() {
        when(userRepository.countByEmailIncludingDeleted("new@example.com")).thenReturn(0L);
        when(passwordEncoder.encode("password123")).thenReturn("hashed");
        when(userRepository.save(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser user = invocation.getArgument(0);
            user.setId(2L);
            return user;
        });
        when(jwtService.createAccessToken(any(AppUser.class))).thenReturn("access-token");
        when(profileRepository.findByUserId(2L)).thenReturn(Optional.empty());

        IdentityDtos.AuthResponse response = service.register(
                new IdentityDtos.SetupRequest(" New@Example.com ", "password123", "  "),
                new MockHttpServletResponse());

        assertThat(response.accessToken()).isEqualTo("access-token");
        assertThat(response.user().id()).isEqualTo(2L);
        assertThat(response.user().email()).isEqualTo("new@example.com");
        assertThat(response.user().displayName()).isEqualTo("new");
        verify(passwordEncoder).encode("password123");
        verify(profileRepository).save(any(LearnerProfile.class));
    }

    @Test
    void registerRejectsEmailUsedByAnotherAccount() {
        when(userRepository.countByEmailIncludingDeleted("taken@example.com")).thenReturn(1L);

        assertThatThrownBy(() -> service.register(
                new IdentityDtos.SetupRequest("taken@example.com", "password123", null),
                new MockHttpServletResponse()))
                .isInstanceOfSatisfying(ApiException.class, ex ->
                        assertThat(ex.getCode()).isEqualTo("EMAIL_TAKEN"));
        verify(userRepository, never()).save(any(AppUser.class));
    }

    @Test
    void setupStillRefusesOnceAnAccountExists() {
        when(userRepository.count()).thenReturn(1L);

        assertThatThrownBy(() -> service.setup(
                new IdentityDtos.SetupRequest("first@example.com", "password123", null),
                new MockHttpServletResponse()))
                .isInstanceOfSatisfying(ApiException.class, ex ->
                        assertThat(ex.getCode()).isEqualTo("SETUP_COMPLETED"));
    }
}
