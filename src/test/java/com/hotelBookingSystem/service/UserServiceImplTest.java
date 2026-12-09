package com.hotelBookingSystem.service;

import com.hotelBookingSystem.dto.ProfileUpdateRequestDto;
import com.hotelBookingSystem.dto.UserDto;
import com.hotelBookingSystem.entity.User;
import com.hotelBookingSystem.enums.Gender;
import com.hotelBookingSystem.exception.ResourceNotFoundException;
import com.hotelBookingSystem.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private UserRepository userRepository;
    @Spy
    private ModelMapper modelMapper = new ModelMapper();

    @InjectMocks
    private UserServiceImpl userService;

    private User currentUser;

    @BeforeEach
    void setUp() {
        currentUser = new User();
        currentUser.setId(1L);
        currentUser.setEmail("user@example.com");
        currentUser.setName("Original Name");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(currentUser, null)
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getUserById_found_returnsUser() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(currentUser));

        assertThat(userService.getUserById(1L)).isEqualTo(currentUser);
    }

    @Test
    void getUserById_notFound_throwsResourceNotFoundException() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getUserById(99L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateProfile_updatesProvidedFieldsAndSaves() {
        ProfileUpdateRequestDto dto = new ProfileUpdateRequestDto();
        dto.setName("Updated Name");
        dto.setGender(Gender.MALE);
        dto.setDateOfBirth(LocalDate.of(1998, 5, 12));

        userService.updateProfile(dto);

        assertThat(currentUser.getName()).isEqualTo("Updated Name");
        assertThat(currentUser.getGender()).isEqualTo(Gender.MALE);
        assertThat(currentUser.getDateOfBirth()).isEqualTo(LocalDate.of(1998, 5, 12));
        verify(userRepository).save(currentUser);
    }

    @Test
    void getMyProfile_returnsMappedDto() {
        UserDto profile = userService.getMyProfile();

        assertThat(profile.getId()).isEqualTo(1L);
        assertThat(profile.getEmail()).isEqualTo("user@example.com");
        assertThat(profile.getName()).isEqualTo("Original Name");
    }

    @Test
    void loadUserByUsername_returnsUserOrNull() {
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(currentUser));
        when(userRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        assertThat(userService.loadUserByUsername("user@example.com")).isEqualTo(currentUser);
        assertThat(userService.loadUserByUsername("missing@example.com")).isNull();
    }
}
