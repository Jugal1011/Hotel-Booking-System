package com.hotelBookingSystem.service;

import com.hotelBookingSystem.entity.Hotel;
import com.hotelBookingSystem.entity.HotelMinPrice;
import com.hotelBookingSystem.entity.Inventory;
import com.hotelBookingSystem.repository.HotelMinPriceRepository;
import com.hotelBookingSystem.repository.HotelRepository;
import com.hotelBookingSystem.repository.InventoryRepository;
import com.hotelBookingSystem.strategy.PricingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PricingUpdateServiceTest {

    @Mock
    private HotelRepository hotelRepository;
    @Mock
    private InventoryRepository inventoryRepository;
    @Mock
    private HotelMinPriceRepository hotelMinPriceRepository;
    @Mock
    private PricingService pricingService;

    @InjectMocks
    private PricingUpdateService pricingUpdateService;

    @Test
    void updatePrices_updatesInventoriesAndHotelMinPrices() {
        Hotel hotel = new Hotel();
        hotel.setId(1L);

        LocalDate date = LocalDate.now();
        Inventory inv1 = Inventory.builder().hotel(hotel).date(date).price(new BigDecimal("1000")).build();
        Inventory inv2 = Inventory.builder().hotel(hotel).date(date).price(new BigDecimal("1500")).build();

        when(hotelRepository.findAll(PageRequest.of(0, 100))).thenReturn(new PageImpl<>(List.of(hotel)));
        when(hotelRepository.findAll(PageRequest.of(1, 100))).thenReturn(Page.empty());
        when(inventoryRepository.findByHotelAndDateBetween(eq(hotel), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(inv1, inv2));
        when(pricingService.calculateDynamicPricing(inv1)).thenReturn(new BigDecimal("1200"));
        when(pricingService.calculateDynamicPricing(inv2)).thenReturn(new BigDecimal("1800"));
        when(hotelMinPriceRepository.findByHotelAndDate(hotel, date)).thenReturn(Optional.empty());

        pricingUpdateService.updatePrices();

        assertThat(inv1.getPrice()).isEqualByComparingTo("1200");
        assertThat(inv2.getPrice()).isEqualByComparingTo("1800");
        verify(inventoryRepository).saveAll(List.of(inv1, inv2));
        verify(hotelMinPriceRepository).saveAll(argThat(list -> {
            List<HotelMinPrice> saved = (List<HotelMinPrice>) list;
            return saved.size() == 1 && saved.get(0).getPrice().compareTo(new BigDecimal("1200")) == 0;
        }));
    }
}
