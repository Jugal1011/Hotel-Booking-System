package com.hotelBookingSystem.service;

import com.hotelBookingSystem.dto.GuestDto;
import com.hotelBookingSystem.entity.Guest;
import com.hotelBookingSystem.entity.User;
import com.hotelBookingSystem.enums.Gender;
import com.hotelBookingSystem.repository.GuestRepository;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GuestServiceImplTest {

    @Mock
    private GuestRepository guestRepository;
    @Spy
    private ModelMapper modelMapper = new ModelMapper();

    @InjectMocks
    private GuestServiceImpl guestService;

    private User owner;
    private User otherUser;

    @BeforeEach
    void setUp() {
        owner = new User();
        owner.setId(1L);
        otherUser = new User();
        otherUser.setId(2L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(owner, null)
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getAllGuests_returnsMappedGuestsForCurrentUser() {
        Guest guest = new Guest();
        guest.setId(10L);
        guest.setName("John Doe");
        guest.setUser(owner);
        when(guestRepository.findByUser(owner)).thenReturn(List.of(guest));

        List<GuestDto> result = guestService.getAllGuests();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getName()).isEqualTo("John Doe");
    }

    @Test
    void addNewGuest_setsCurrentUserAndSaves() {
        GuestDto dto = new GuestDto();
        dto.setName("Jane");
        dto.setGender(Gender.FEMALE);
        dto.setDateOfBirth(LocalDate.of(1995, 3, 10));

        when(guestRepository.save(any(Guest.class))).thenAnswer(inv -> {
            Guest saved = inv.getArgument(0);
            saved.setId(11L);
            return saved;
        });

        GuestDto saved = guestService.addNewGuest(dto);

        assertThat(saved.getId()).isEqualTo(11L);
        assertThat(saved.getName()).isEqualTo("Jane");
        verify(guestRepository).save(argThat(g -> owner.equals(g.getUser())));
    }

    @Test
    void updateGuest_owner_updatesFields() {
        Guest existing = new Guest();
        existing.setId(10L);
        existing.setUser(owner);
        existing.setName("Old");

        GuestDto dto = new GuestDto();
        dto.setName("New");
        dto.setGender(Gender.MALE);

        when(guestRepository.findById(10L)).thenReturn(Optional.of(existing));

        guestService.updateGuest(10L, dto);

        verify(guestRepository).save(argThat(g -> "New".equals(g.getName()) && Long.valueOf(10L).equals(g.getId())));
    }

    @Test
    void updateGuest_notOwner_throwsAccessDeniedException() {
        Guest existing = new Guest();
        existing.setId(10L);
        existing.setUser(otherUser);
        when(guestRepository.findById(10L)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> guestService.updateGuest(10L, new GuestDto()))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void deleteGuest_notFound_throwsEntityNotFoundException() {
        when(guestRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> guestService.deleteGuest(99L))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void deleteGuest_owner_deletesById() {
        Guest existing = new Guest();
        existing.setId(10L);
        existing.setUser(owner);
        when(guestRepository.findById(10L)).thenReturn(Optional.of(existing));

        guestService.deleteGuest(10L);

        verify(guestRepository).deleteById(10L);
    }
}
