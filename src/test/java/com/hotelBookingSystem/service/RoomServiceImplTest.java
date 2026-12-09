package com.hotelBookingSystem.service;

import com.hotelBookingSystem.dto.RoomDto;
import com.hotelBookingSystem.entity.Hotel;
import com.hotelBookingSystem.entity.Room;
import com.hotelBookingSystem.entity.User;
import com.hotelBookingSystem.exception.ResourceNotFoundException;
import com.hotelBookingSystem.exception.UnAuthorisedException;
import com.hotelBookingSystem.repository.HotelRepository;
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

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RoomServiceImplTest {

    @Mock
    private RoomRepository roomRepository;
    @Mock
    private HotelRepository hotelRepository;
    @Mock
    private InventoryService inventoryService;
    @Spy
    private ModelMapper modelMapper = new ModelMapper();

    @InjectMocks
    private RoomServiceImpl roomService;

    private User owner;
    private User otherUser;
    private Hotel hotel;
    private Room room;

    @BeforeEach
    void setUp() {
        owner = new User();
        owner.setId(1L);
        otherUser = new User();
        otherUser.setId(2L);

        hotel = new Hotel();
        hotel.setId(10L);
        hotel.setOwner(owner);
        hotel.setActive(false);

        room = new Room();
        room.setId(20L);
        room.setHotel(hotel);
        room.setType("Deluxe");
        room.setBasePrice(new BigDecimal("2500.00"));
        room.setTotalCount(5);
        room.setCapacity(2);

        hotel.setRooms(List.of(room));

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(owner, null)
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createNewRoom_inactiveHotel_savesWithoutInitializingInventory() {
        RoomDto dto = new RoomDto();
        dto.setType("Suite");
        dto.setBasePrice(new BigDecimal("5000.00"));
        dto.setTotalCount(3);
        dto.setCapacity(4);

        when(hotelRepository.findById(10L)).thenReturn(Optional.of(hotel));
        when(roomRepository.save(any(Room.class))).thenAnswer(inv -> {
            Room saved = inv.getArgument(0);
            saved.setId(21L);
            return saved;
        });

        RoomDto created = roomService.createNewRoom(10L, dto);

        assertThat(created.getId()).isEqualTo(21L);
        verifyNoInteractions(inventoryService);
    }

    @Test
    void createNewRoom_activeHotel_initializesInventoryForYear() {
        hotel.setActive(true);
        RoomDto dto = new RoomDto();
        dto.setType("Suite");
        dto.setBasePrice(new BigDecimal("5000.00"));
        dto.setTotalCount(3);
        dto.setCapacity(4);

        when(hotelRepository.findById(10L)).thenReturn(Optional.of(hotel));
        when(roomRepository.save(any(Room.class))).thenAnswer(inv -> {
            Room saved = inv.getArgument(0);
            saved.setId(21L);
            return saved;
        });

        roomService.createNewRoom(10L, dto);

        verify(inventoryService).initializeRoomForAYear(any(Room.class));
    }

    @Test
    void createNewRoom_notOwner_throwsUnAuthorisedException() {
        hotel.setOwner(otherUser);
        when(hotelRepository.findById(10L)).thenReturn(Optional.of(hotel));

        assertThatThrownBy(() -> roomService.createNewRoom(10L, new RoomDto()))
                .isInstanceOf(UnAuthorisedException.class);
    }

    @Test
    void getAllRoomsInHotel_owner_returnsRooms() {
        when(hotelRepository.findById(10L)).thenReturn(Optional.of(hotel));

        List<RoomDto> rooms = roomService.getAllRoomsInHotel(10L);

        assertThat(rooms).hasSize(1);
        assertThat(rooms.get(0).getType()).isEqualTo("Deluxe");
    }

    @Test
    void getRoomById_notFound_throwsResourceNotFoundException() {
        when(roomRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> roomService.getRoomById(99L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deleteRoomById_owner_deletesInventoriesAndRoom() {
        when(roomRepository.findById(20L)).thenReturn(Optional.of(room));

        roomService.deleteRoomById(20L);

        verify(inventoryService).deleteAllInventories(room);
        verify(roomRepository).deleteById(20L);
    }

    @Test
    void updateRoomById_owner_updatesFieldsAndSaves() {
        RoomDto update = new RoomDto();
        update.setType("Executive");
        update.setBasePrice(new BigDecimal("3200.00"));
        update.setTotalCount(8);
        update.setCapacity(3);

        when(hotelRepository.findById(10L)).thenReturn(Optional.of(hotel));
        when(roomRepository.findById(20L)).thenReturn(Optional.of(room));
        when(roomRepository.save(any(Room.class))).thenAnswer(inv -> inv.getArgument(0));

        RoomDto result = roomService.updateRoomById(10L, 20L, update);

        assertThat(result.getId()).isEqualTo(20L);
        assertThat(result.getType()).isEqualTo("Executive");
        assertThat(result.getBasePrice()).isEqualByComparingTo("3200.00");
    }
}
