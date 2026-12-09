package com.hotelBookingSystem.config;

import com.hotelBookingSystem.entity.User;
import com.hotelBookingSystem.enums.Role;
import com.hotelBookingSystem.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DefaultAdminInitializerTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    @Test
    void run_blankCredentials_skipsCreation() {
        DefaultAdminInitializer initializer = new DefaultAdminInitializer(userRepository, passwordEncoder, "", "");
        initializer.run(new DefaultApplicationArguments());

        verifyNoInteractions(userRepository);
    }

    @Test
    void run_existingAdmin_skipsCreation() {
        when(userRepository.findByEmail("admin@test.com")).thenReturn(Optional.of(new User()));
        DefaultAdminInitializer initializer = new DefaultAdminInitializer(userRepository, passwordEncoder, "admin@test.com", "secret123");

        initializer.run(new DefaultApplicationArguments());

        verify(userRepository, never()).save(any());
    }

    @Test
    void run_missingAdmin_createsHotelManagerAccount() {
        when(userRepository.findByEmail("admin@test.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("secret123")).thenReturn("hashed");
        DefaultAdminInitializer initializer = new DefaultAdminInitializer(userRepository, passwordEncoder, "admin@test.com", "secret123");

        initializer.run(new DefaultApplicationArguments());

        verify(userRepository).save(argThat(user ->
                "admin@test.com".equals(user.getEmail())
                        && "hashed".equals(user.getPassword())
                        && Set.of(Role.HOTEL_MANAGER).equals(user.getRoles())
        ));
    }
}
