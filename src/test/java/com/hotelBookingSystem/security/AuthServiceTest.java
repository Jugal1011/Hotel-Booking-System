package com.hotelBookingSystem.security;

import com.hotelBookingSystem.dto.LoginRequestDto;
import com.hotelBookingSystem.dto.SignUpRequestDto;
import com.hotelBookingSystem.dto.UserDto;
import com.hotelBookingSystem.entity.User;
import com.hotelBookingSystem.enums.Role;
import com.hotelBookingSystem.exception.ResourceNotFoundException;
import com.hotelBookingSystem.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;
    @Spy
    private ModelMapper modelMapper = new ModelMapper();
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private JWTService jwtService;

    @InjectMocks
    private AuthService authService;

    @Test
    void signUp_newEmail_savesGuestWithEncodedPassword() {
        SignUpRequestDto request = new SignUpRequestDto();
        request.setEmail("alice@example.com");
        request.setPassword("secret123");
        request.setName("Alice");

        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("secret123")).thenReturn("encoded-pass");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User saved = inv.getArgument(0);
            saved.setId(1L);
            return saved;
        });

        UserDto result = authService.signUp(request);

        assertThat(result.getId()).isEqualTo(1L);
        assertThat(result.getEmail()).isEqualTo("alice@example.com");
        assertThat(result.getName()).isEqualTo("Alice");
        verify(userRepository).save(argThat(u ->
                "encoded-pass".equals(u.getPassword()) && u.getRoles().equals(Set.of(Role.GUEST))
        ));
    }

    @Test
    void signUp_existingEmail_throwsRuntimeException() {
        SignUpRequestDto request = new SignUpRequestDto();
        request.setEmail("alice@example.com");
        request.setPassword("secret123");
        request.setName("Alice");

        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(new User()));

        assertThatThrownBy(() -> authService.signUp(request))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("already present");
    }

    @Test
    void login_validCredentials_returnsAccessAndRefreshTokens() {
        LoginRequestDto request = new LoginRequestDto();
        request.setEmail("alice@example.com");
        request.setPassword("secret123");

        User user = new User();
        user.setId(5L);
        Authentication auth = mock(Authentication.class);
        when(auth.getPrincipal()).thenReturn(user);
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class))).thenReturn(auth);
        when(jwtService.generateAccessToken(user)).thenReturn("access-token");
        when(jwtService.generateRefreshToken(user)).thenReturn("refresh-token");

        String[] tokens = authService.login(request);

        assertThat(tokens).containsExactly("access-token", "refresh-token");
    }

    @Test
    void refreshToken_validToken_returnsNewAccessToken() {
        User user = new User();
        user.setId(5L);
        when(jwtService.getUserIdFromToken("refresh-token")).thenReturn(5L);
        when(userRepository.findById(5L)).thenReturn(Optional.of(user));
        when(jwtService.generateAccessToken(user)).thenReturn("new-access-token");

        String token = authService.refreshToken("refresh-token");

        assertThat(token).isEqualTo("new-access-token");
    }

    @Test
    void refreshToken_userNotFound_throwsResourceNotFoundException() {
        when(jwtService.getUserIdFromToken("refresh-token")).thenReturn(99L);
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.refreshToken("refresh-token"))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
