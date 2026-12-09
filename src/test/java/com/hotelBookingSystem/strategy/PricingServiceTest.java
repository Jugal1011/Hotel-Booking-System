package com.hotelBookingSystem.strategy;

import com.hotelBookingSystem.entity.Inventory;
import com.hotelBookingSystem.entity.Room;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PricingServiceTest {

    private final PricingService pricingService = new PricingService();

    private Inventory buildInventory(BigDecimal basePrice, BigDecimal surgeFactor, int totalCount, int bookedCount, LocalDate date) {
        Room room = new Room();
        room.setBasePrice(basePrice);
        return Inventory.builder()
                .room(room)
                .price(basePrice)
                .surgeFactor(surgeFactor)
                .totalCount(totalCount)
                .bookedCount(bookedCount)
                .reservedCount(0)
                .date(date)
                .closed(false)
                .city("Mumbai")
                .build();
    }

    @Test
    void basePricingStrategy_returnsRoomBasePrice() {
        Inventory inventory = buildInventory(new BigDecimal("1000.00"), BigDecimal.ONE, 10, 2, LocalDate.now().plusDays(15));
        PricingStrategy strategy = new BasePricingStrategy();

        assertThat(strategy.calculatePrice(inventory)).isEqualByComparingTo("1000.00");
    }

    @Test
    void surgePricingStrategy_multipliesBySurgeFactor() {
        Inventory inventory = buildInventory(new BigDecimal("1000.00"), new BigDecimal("1.50"), 10, 2, LocalDate.now().plusDays(15));
        PricingStrategy strategy = new SurgePricingStrategy(new BasePricingStrategy());

        assertThat(strategy.calculatePrice(inventory)).isEqualByComparingTo("1500.00");
    }

    @Test
    void occupancyPricingStrategy_applies20PercentOnlyWhenAbove80Percent() {
        PricingStrategy strategy = new OccupancyPricingStrategy(new BasePricingStrategy());
        Inventory belowThreshold = buildInventory(new BigDecimal("1000.00"), BigDecimal.ONE, 10, 8, LocalDate.now().plusDays(15));
        Inventory aboveThreshold = buildInventory(new BigDecimal("1000.00"), BigDecimal.ONE, 10, 9, LocalDate.now().plusDays(15));

        assertThat(strategy.calculatePrice(belowThreshold)).isEqualByComparingTo("1000.00");
        assertThat(strategy.calculatePrice(aboveThreshold)).isEqualByComparingTo("1200.00");
    }

    @Test
    void urgencyPricingStrategy_applies15PercentWithinNext7Days() {
        PricingStrategy strategy = new UrgencyPricingStrategy(new BasePricingStrategy());
        Inventory urgent = buildInventory(new BigDecimal("1000.00"), BigDecimal.ONE, 10, 0, LocalDate.now().plusDays(3));
        Inventory later = buildInventory(new BigDecimal("1000.00"), BigDecimal.ONE, 10, 0, LocalDate.now().plusDays(7));

        assertThat(strategy.calculatePrice(urgent)).isEqualByComparingTo("1150.00");
        assertThat(strategy.calculatePrice(later)).isEqualByComparingTo("1000.00");
    }

    @Test
    void holidayPricingStrategy_applies25PercentMultiplier() {
        PricingStrategy strategy = new HolidayPricingStrategy(new BasePricingStrategy());
        Inventory inventory = buildInventory(new BigDecimal("1000.00"), BigDecimal.ONE, 10, 0, LocalDate.now().plusDays(15));

        assertThat(strategy.calculatePrice(inventory)).isEqualByComparingTo("1250.00");
    }

    @Test
    void calculateDynamicPricing_chainsAllStrategiesCorrectly() {
        // 1000 * 1.5 (surge) * 1.2 (occupancy > 0.8) * 1.15 (within 7 days) * 1.25 (holiday) = 2587.50
        Inventory inventory = buildInventory(new BigDecimal("1000.00"), new BigDecimal("1.5"), 10, 9, LocalDate.now().plusDays(2));

        BigDecimal result = pricingService.calculateDynamicPricing(inventory);

        assertThat(result).isEqualByComparingTo("2587.50");
    }

    @Test
    void calculateTotalPrice_sumsDynamicPricesAcrossInventoryList() {
        // Day 1 (>7 days, <=80%): 1000 * 1.0 * 1.25 = 1250
        // Day 2 (<7 days, <=80%): 1000 * 1.0 * 1.15 * 1.25 = 1437.50
        Inventory day1 = buildInventory(new BigDecimal("1000.00"), BigDecimal.ONE, 10, 5, LocalDate.now().plusDays(10));
        Inventory day2 = buildInventory(new BigDecimal("1000.00"), BigDecimal.ONE, 10, 5, LocalDate.now().plusDays(1));

        BigDecimal total = pricingService.calculateTotalPrice(List.of(day1, day2));

        assertThat(total).isEqualByComparingTo("2687.50");
    }
}
