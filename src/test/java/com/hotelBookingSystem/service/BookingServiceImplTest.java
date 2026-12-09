package com.hotelBookingSystem.service;

import com.hotelBookingSystem.dto.BookingDto;
import com.hotelBookingSystem.dto.BookingRequest;
import com.hotelBookingSystem.dto.HotelReportDto;
import com.hotelBookingSystem.entity.*;
import com.hotelBookingSystem.enums.BookingStatus;
import com.hotelBookingSystem.exception.ResourceNotFoundException;
import com.hotelBookingSystem.exception.UnAuthorisedException;
import com.hotelBookingSystem.repository.*;
import com.hotelBookingSystem.strategy.PricingService;
import com.stripe.model.Event;
import com.stripe.model.EventDataObjectDeserializer;
import com.stripe.model.Refund;
import com.stripe.model.checkout.Session;
import com.stripe.param.RefundCreateParams;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BookingServiceImplTest {

    @Mock
    private GuestRepository guestRepository;
    @Spy
    private ModelMapper modelMapper = new ModelMapper();
    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private HotelRepository hotelRepository;
    @Mock
    private RoomRepository roomRepository;
    @Mock
    private InventoryRepository inventoryRepository;
    @Mock
    private CheckoutService checkoutService;
    @Mock
    private PricingService pricingService;

    @InjectMocks
    private BookingServiceImpl bookingService;

    private User guestUser;
    private User otherUser;
    private Hotel hotel;
    private Room room;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(bookingService, "frontendUrl", "http://localhost:3000");

        guestUser = new User();
        guestUser.setId(1L);
        otherUser = new User();
        otherUser.setId(2L);

        hotel = new Hotel();
        hotel.setId(10L);
        hotel.setOwner(guestUser);

        room = new Room();
        room.setId(20L);
        room.setHotel(hotel);
        room.setBasePrice(new BigDecimal("1000.00"));

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(guestUser, null)
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void initialiseBooking_availableInventory_reservesAndSavesBooking() {
        LocalDate checkIn = LocalDate.now().plusDays(1);
        LocalDate checkOut = LocalDate.now().plusDays(2);

        BookingRequest request = new BookingRequest();
        request.setHotelId(10L);
        request.setRoomId(20L);
        request.setCheckInDate(checkIn);
        request.setCheckOutDate(checkOut);
        request.setRoomsCount(2);

        List<Inventory> inventories = List.of(
                Inventory.builder().date(checkIn).room(room).build(),
                Inventory.builder().date(checkOut).room(room).build()
        );

        when(hotelRepository.findById(10L)).thenReturn(Optional.of(hotel));
        when(roomRepository.findById(20L)).thenReturn(Optional.of(room));
        when(inventoryRepository.findAndLockAvailableInventory(20L, checkIn, checkOut, 2)).thenReturn(inventories);
        when(pricingService.calculateTotalPrice(inventories)).thenReturn(new BigDecimal("2500.00"));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            b.setId(100L);
            return b;
        });

        BookingDto result = bookingService.initialiseBooking(request);

        assertThat(result.getId()).isEqualTo(100L);
        assertThat(result.getBookingStatus()).isEqualTo(BookingStatus.RESERVED);
        assertThat(result.getAmount()).isEqualByComparingTo("5000.00");
        verify(inventoryRepository).initBooking(20L, checkIn, checkOut, 2);
    }

    @Test
    void initialiseBooking_insufficientInventory_throwsIllegalStateException() {
        LocalDate checkIn = LocalDate.now().plusDays(1);
        LocalDate checkOut = LocalDate.now().plusDays(2);

        BookingRequest request = new BookingRequest();
        request.setHotelId(10L);
        request.setRoomId(20L);
        request.setCheckInDate(checkIn);
        request.setCheckOutDate(checkOut);
        request.setRoomsCount(2);

        when(hotelRepository.findById(10L)).thenReturn(Optional.of(hotel));
        when(roomRepository.findById(20L)).thenReturn(Optional.of(room));
        when(inventoryRepository.findAndLockAvailableInventory(20L, checkIn, checkOut, 2))
                .thenReturn(List.of(Inventory.builder().date(checkIn).build()));

        assertThatThrownBy(() -> bookingService.initialiseBooking(request))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not available");
    }

    @Test
    void addGuests_validReservedBooking_addsGuestsAndUpdatesStatus() {
        Booking booking = Booking.builder()
                .id(100L)
                .user(guestUser)
                .bookingStatus(BookingStatus.RESERVED)
                .createdAt(LocalDateTime.now())
                .guests(new HashSet<>())
                .build();

        Guest guest = new Guest();
        guest.setId(5L);
        guest.setName("Alice");

        when(bookingRepository.findById(100L)).thenReturn(Optional.of(booking));
        when(guestRepository.findById(5L)).thenReturn(Optional.of(guest));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));

        BookingDto result = bookingService.addGuests(100L, List.of(5L));

        assertThat(result.getBookingStatus()).isEqualTo(BookingStatus.GUESTS_ADDED);
        assertThat(result.getGuests()).hasSize(1);
    }

    @Test
    void addGuests_expiredBooking_throwsIllegalStateException() {
        Booking booking = Booking.builder()
                .id(100L)
                .user(guestUser)
                .bookingStatus(BookingStatus.RESERVED)
                .createdAt(LocalDateTime.now().minusMinutes(15))
                .guests(new HashSet<>())
                .build();

        when(bookingRepository.findById(100L)).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> bookingService.addGuests(100L, List.of(5L)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void addGuests_differentUser_throwsUnAuthorisedException() {
        Booking booking = Booking.builder()
                .id(100L)
                .user(otherUser)
                .bookingStatus(BookingStatus.RESERVED)
                .createdAt(LocalDateTime.now())
                .build();

        when(bookingRepository.findById(100L)).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> bookingService.addGuests(100L, List.of(5L)))
                .isInstanceOf(UnAuthorisedException.class);
    }

    @Test
    void initiatePayments_validBooking_returnsCheckoutUrlAndSetsPending() {
        Booking booking = Booking.builder()
                .id(100L)
                .user(guestUser)
                .bookingStatus(BookingStatus.GUESTS_ADDED)
                .createdAt(LocalDateTime.now())
                .build();

        when(bookingRepository.findById(100L)).thenReturn(Optional.of(booking));
        when(checkoutService.getCheckoutSession(booking,
                "http://localhost:3000/payments/100/status",
                "http://localhost:3000/payments/100/status"))
                .thenReturn("https://checkout.stripe.com/session123");

        String url = bookingService.initiatePayments(100L);

        assertThat(url).isEqualTo("https://checkout.stripe.com/session123");
        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.PAYMENTS_PENDING);
        verify(bookingRepository).save(booking);
    }

    @Test
    void capturePayment_checkoutCompleted_confirmsBookingAndInventory() {
        Booking booking = Booking.builder()
                .id(100L)
                .room(room)
                .checkInDate(LocalDate.now().plusDays(1))
                .checkOutDate(LocalDate.now().plusDays(2))
                .roomsCount(1)
                .bookingStatus(BookingStatus.PAYMENTS_PENDING)
                .build();

        Session session = mock(Session.class);
        when(session.getId()).thenReturn("cs_test_123");

        EventDataObjectDeserializer deserializer = mock(EventDataObjectDeserializer.class);
        when(deserializer.getObject()).thenReturn(Optional.of(session));

        Event event = mock(Event.class);
        when(event.getType()).thenReturn("checkout.session.completed");
        when(event.getDataObjectDeserializer()).thenReturn(deserializer);

        when(bookingRepository.findByPaymentSessionId("cs_test_123")).thenReturn(Optional.of(booking));

        bookingService.capturePayment(event);

        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
        verify(bookingRepository).save(booking);
        verify(inventoryRepository).findAndLockReservedInventory(20L, booking.getCheckInDate(), booking.getCheckOutDate(), 1);
        verify(inventoryRepository).confirmBooking(20L, booking.getCheckInDate(), booking.getCheckOutDate(), 1);
    }

    @Test
    void capturePayment_unhandledEvent_doesNothing() {
        Event event = mock(Event.class);
        when(event.getType()).thenReturn("payment_intent.created");

        bookingService.capturePayment(event);

        verifyNoInteractions(bookingRepository, inventoryRepository);
    }

    @Test
    void cancelBooking_notConfirmed_throwsIllegalStateException() {
        Booking booking = Booking.builder()
                .id(100L)
                .user(guestUser)
                .bookingStatus(BookingStatus.RESERVED)
                .build();

        when(bookingRepository.findById(100L)).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> bookingService.cancelBooking(100L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Only confirmed bookings");
    }

    @Test
    void cancelBooking_confirmed_cancelsAndInitiatesStripeRefund() throws Exception {
        Booking booking = Booking.builder()
                .id(100L)
                .user(guestUser)
                .room(room)
                .checkInDate(LocalDate.now().plusDays(1))
                .checkOutDate(LocalDate.now().plusDays(2))
                .roomsCount(1)
                .paymentSessionId("cs_test_123")
                .bookingStatus(BookingStatus.CONFIRMED)
                .build();

        when(bookingRepository.findById(100L)).thenReturn(Optional.of(booking));

        Session session = mock(Session.class);
        when(session.getPaymentIntent()).thenReturn("pi_123");

        try (MockedStatic<Session> sessionStatic = mockStatic(Session.class);
             MockedStatic<Refund> refundStatic = mockStatic(Refund.class)) {
            sessionStatic.when(() -> Session.retrieve("cs_test_123")).thenReturn(session);
            refundStatic.when(() -> Refund.create(any(RefundCreateParams.class))).thenReturn(mock(Refund.class));

            bookingService.cancelBooking(100L);

            assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
            verify(inventoryRepository).cancelBooking(20L, booking.getCheckInDate(), booking.getCheckOutDate(), 1);
            refundStatic.verify(() -> Refund.create(any(RefundCreateParams.class)));
        }
    }

    @Test
    void getBookingStatus_owner_returnsStatus() {
        Booking booking = Booking.builder().id(100L).user(guestUser).bookingStatus(BookingStatus.CONFIRMED).build();
        when(bookingRepository.findById(100L)).thenReturn(Optional.of(booking));

        assertThat(bookingService.getBookingStatus(100L)).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void getAllBookingsByHotelId_notOwner_throwsAccessDeniedException() {
        hotel.setOwner(otherUser);
        when(hotelRepository.findById(10L)).thenReturn(Optional.of(hotel));

        assertThatThrownBy(() -> bookingService.getAllBookingsByHotelId(10L))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void getHotelReport_computesConfirmedBookingMetrics() {
        Booking b1 = Booking.builder().bookingStatus(BookingStatus.CONFIRMED).amount(new BigDecimal("1000.00")).build();
        Booking b2 = Booking.builder().bookingStatus(BookingStatus.CONFIRMED).amount(new BigDecimal("2000.00")).build();
        Booking b3 = Booking.builder().bookingStatus(BookingStatus.CANCELLED).amount(new BigDecimal("5000.00")).build();

        when(hotelRepository.findById(10L)).thenReturn(Optional.of(hotel));
        when(bookingRepository.findByHotelAndCreatedAtBetween(eq(hotel), any(), any()))
                .thenReturn(List.of(b1, b2, b3));

        HotelReportDto report = bookingService.getHotelReport(10L, LocalDate.now().minusDays(7), LocalDate.now());

        assertThat(report.getBookingCount()).isEqualTo(2L);
        assertThat(report.getTotalRevenue()).isEqualByComparingTo("3000.00");
        assertThat(report.getAvgRevenue()).isEqualByComparingTo("1500.00");
    }

    @Test
    void getMyBookings_returnsCurrentUsersBookings() {
        Booking booking = Booking.builder().id(100L).bookingStatus(BookingStatus.RESERVED).build();
        when(bookingRepository.findByUser(guestUser)).thenReturn(List.of(booking));

        List<BookingDto> result = bookingService.getMyBookings();

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getId()).isEqualTo(100L);
    }
}
