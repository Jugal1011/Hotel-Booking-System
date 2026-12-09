package com.hotelBookingSystem.service;

import com.hotelBookingSystem.dto.*;
import com.hotelBookingSystem.entity.Hotel;
import com.hotelBookingSystem.entity.Inventory;
import com.hotelBookingSystem.entity.Room;
import com.hotelBookingSystem.entity.User;
import com.hotelBookingSystem.exception.ResourceNotFoundException;
import com.hotelBookingSystem.repository.HotelMinPriceRepository;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InventoryServiceImplTest {

    @Mock
    private RoomRepository roomRepository;
    @Spy
    private ModelMapper modelMapper = new ModelMapper();
    @Mock
    private InventoryRepository inventoryRepository;
    @Mock
    private HotelMinPriceRepository hotelMinPriceRepository;

    @InjectMocks
    private InventoryServiceImpl inventoryService;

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
        hotel.setName("Sea View");
        hotel.setCity("Goa");
        hotel.setOwner(owner);

        room = new Room();
        room.setId(20L);
        room.setHotel(hotel);
        room.setBasePrice(new BigDecimal("2000.00"));
        room.setTotalCount(10);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(owner, null)
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void initializeRoomForAYear_savesInventoryForEveryDayInclusive() {
        LocalDate today = LocalDate.now();
        long expectedDays = ChronoUnit.DAYS.between(today, today.plusYears(1)) + 1;

        inventoryService.initializeRoomForAYear(room);

        verify(inventoryRepository, times((int) expectedDays)).save(any(Inventory.class));
    }

    @Test
    void deleteAllInventories_callsRepositoryDeleteByRoom() {
        inventoryService.deleteAllInventories(room);

        verify(inventoryRepository).deleteByRoom(room);
    }

    @Test
    void searchHotels_mapsHotelPriceDtosToResponsePage() {
        HotelSearchRequest req = new HotelSearchRequest();
        req.setCity("Goa");
        req.setStartDate(LocalDate.now());
        req.setEndDate(LocalDate.now().plusDays(2));
        req.setRoomsCount(1);
        req.setPage(0);
        req.setSize(10);

        Page<HotelPriceDto> page = new PageImpl<>(List.of(new HotelPriceDto(hotel, 2500.0)));
        when(hotelMinPriceRepository.findHotelsWithAvailableInventory(
                eq("Goa"), eq(req.getStartDate()), eq(req.getEndDate()), eq(1), eq(3L), eq(PageRequest.of(0, 10))
        )).thenReturn(page);

        Page<HotelPriceResponseDto> result = inventoryService.searchHotels(req);

        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.getContent().get(0).getName()).isEqualTo("Sea View");
        assertThat(result.getContent().get(0).getPrice()).isEqualTo(2500.0);
    }

    @Test
    void getAllInventoryByRoom_owner_returnsSortedList() {
        Inventory inv = Inventory.builder().id(1L).date(LocalDate.now()).price(BigDecimal.TEN).build();
        when(roomRepository.findById(20L)).thenReturn(Optional.of(room));
        when(inventoryRepository.findByRoomOrderByDate(room)).thenReturn(List.of(inv));

        List<InventoryDto> result = inventoryService.getAllInventoryByRoom(20L);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getId()).isEqualTo(1L);
    }

    @Test
    void getAllInventoryByRoom_notOwner_throwsAccessDeniedException() {
        hotel.setOwner(otherUser);
        when(roomRepository.findById(20L)).thenReturn(Optional.of(room));

        assertThatThrownBy(() -> inventoryService.getAllInventoryByRoom(20L))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void updateInventory_owner_locksAndUpdatesInventory() {
        UpdateInventoryRequestDto dto = new UpdateInventoryRequestDto();
        dto.setStartDate(LocalDate.now());
        dto.setEndDate(LocalDate.now().plusDays(3));
        dto.setClosed(true);
        dto.setSurgeFactor(new BigDecimal("1.80"));

        when(roomRepository.findById(20L)).thenReturn(Optional.of(room));

        inventoryService.updateInventory(20L, dto);

        verify(inventoryRepository).getInventoryAndLockBeforeUpdate(20L, dto.getStartDate(), dto.getEndDate());
        verify(inventoryRepository).updateInventory(20L, dto.getStartDate(), dto.getEndDate(), true, new BigDecimal("1.80"));
    }

    @Test
    void updateInventory_roomNotFound_throwsResourceNotFoundException() {
        when(roomRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> inventoryService.updateInventory(99L, new UpdateInventoryRequestDto()))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
