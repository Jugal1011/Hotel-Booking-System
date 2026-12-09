package com.hotelBookingSystem.service;

import com.hotelBookingSystem.dto.*;
import com.hotelBookingSystem.entity.Hotel;
import com.hotelBookingSystem.entity.Room;
import com.hotelBookingSystem.entity.User;
import com.hotelBookingSystem.exception.ResourceNotFoundException;
import com.hotelBookingSystem.exception.UnAuthorisedException;
import com.hotelBookingSystem.repository.HotelRepository;
import com.hotelBookingSystem.repository.InventoryRepository;
import com.hotelBookingSystem.repository.RoomRepository;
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
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HotelServiceImplTest {

    @Mock
    private HotelRepository hotelRepository;
    @Spy
    private ModelMapper modelMapper = new ModelMapper();
    @Mock
    private InventoryService inventoryService;
    @Mock
    private RoomRepository roomRepository;
    @Mock
    private InventoryRepository inventoryRepository;

    @InjectMocks
    private HotelServiceImpl hotelService;

    private User owner;
    private User otherUser;
    private Hotel hotel;

    @BeforeEach
    void setUp() {
        owner = new User();
        owner.setId(1L);
        otherUser = new User();
        otherUser.setId(2L);

        hotel = new Hotel();
        hotel.setId(10L);
        hotel.setName("Grand Palace");
        hotel.setCity("Jaipur");
        hotel.setActive(false);
        hotel.setOwner(owner);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(owner, null)
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createNewHotel_setsInactiveAndCurrentOwner() {
        HotelDto dto = new HotelDto();
        dto.setName("Grand Palace");
        dto.setCity("Jaipur");
        dto.setActive(true); // service should override to false

        when(hotelRepository.save(any(Hotel.class))).thenAnswer(inv -> {
            Hotel saved = inv.getArgument(0);
            saved.setId(10L);
            return saved;
        });

        HotelDto created = hotelService.createNewHotel(dto);

        assertThat(created.getId()).isEqualTo(10L);
        assertThat(created.getActive()).isFalse();
        verify(hotelRepository).save(argThat(h -> owner.equals(h.getOwner()) && !h.getActive()));
    }

    @Test
    void getHotelById_owner_returnsHotelDto() {
        when(hotelRepository.findById(10L)).thenReturn(Optional.of(hotel));

        HotelDto result = hotelService.getHotelById(10L);

        assertThat(result.getId()).isEqualTo(10L);
        assertThat(result.getName()).isEqualTo("Grand Palace");
    }

    @Test
    void getHotelById_notOwner_throwsUnAuthorisedException() {
        hotel.setOwner(otherUser);
        when(hotelRepository.findById(10L)).thenReturn(Optional.of(hotel));

        assertThatThrownBy(() -> hotelService.getHotelById(10L))
                .isInstanceOf(UnAuthorisedException.class);
    }

    @Test
    void getHotelById_notFound_throwsResourceNotFoundException() {
        when(hotelRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> hotelService.getHotelById(99L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateHotelById_owner_updatesAndSaves() {
        HotelDto updateDto = new HotelDto();
        updateDto.setName("Updated Palace");
        updateDto.setCity("Udaipur");

        when(hotelRepository.findById(10L)).thenReturn(Optional.of(hotel));
        when(hotelRepository.save(any(Hotel.class))).thenAnswer(inv -> inv.getArgument(0));

        HotelDto updated = hotelService.updateHotelById(10L, updateDto);

        assertThat(updated.getId()).isEqualTo(10L);
        assertThat(updated.getName()).isEqualTo("Updated Palace");
        assertThat(updated.getCity()).isEqualTo("Udaipur");
    }

    @Test
    void deleteHotelById_owner_deletesInventoriesRoomsAndHotel() {
        Room room = new Room();
        room.setId(20L);
        hotel.setRooms(List.of(room));

        when(hotelRepository.findById(10L)).thenReturn(Optional.of(hotel));

        hotelService.deleteHotelById(10L);

        verify(inventoryService).deleteAllInventories(room);
        verify(roomRepository).deleteById(20L);
        verify(hotelRepository).deleteById(10L);
    }

    @Test
    void activateHotel_owner_setsActiveTrueAndInitializesRoomInventory() {
        Room room = new Room();
        room.setId(20L);
        hotel.setRooms(List.of(room));

        when(hotelRepository.findById(10L)).thenReturn(Optional.of(hotel));

        hotelService.activateHotel(10L);

        assertThat(hotel.getActive()).isTrue();
        verify(inventoryService).initializeRoomForAYear(room);
    }

    @Test
    void getHotelInfoById_returnsHotelAndRoomPrices() {
        Room room = new Room();
        room.setId(20L);
        room.setType("Deluxe");

        HotelInfoRequestDto req = new HotelInfoRequestDto();
        req.setStartDate(LocalDate.now());
        req.setEndDate(LocalDate.now().plusDays(2));
        req.setRoomsCount(1L);

        when(hotelRepository.findById(10L)).thenReturn(Optional.of(hotel));
        when(inventoryRepository.findRoomAveragePrice(eq(10L), eq(req.getStartDate()), eq(req.getEndDate()), eq(1L), eq(3L)))
                .thenReturn(List.of(new RoomPriceDto(room, 4500.0)));

        HotelInfoDto info = hotelService.getHotelInfoById(10L, req);

        assertThat(info.getHotel().getName()).isEqualTo("Grand Palace");
        assertThat(info.getRooms()).hasSize(1);
        assertThat(info.getRooms().get(0).getPrice()).isEqualTo(4500.0);
    }

    @Test
    void getAllHotels_returnsOwnerHotels() {
        when(hotelRepository.findByOwner(owner)).thenReturn(List.of(hotel));

        List<HotelDto> result = hotelService.getAllHotels();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getName()).isEqualTo("Grand Palace");
    }
}
