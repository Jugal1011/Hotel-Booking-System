package com.hotelBookingSystem.service;

import com.hotelBookingSystem.entity.Booking;
import com.hotelBookingSystem.entity.Hotel;
import com.hotelBookingSystem.entity.Room;
import com.hotelBookingSystem.entity.User;
import com.hotelBookingSystem.repository.BookingRepository;
import com.stripe.exception.ApiException;
import com.stripe.model.Customer;
import com.stripe.model.checkout.Session;
import com.stripe.param.CustomerCreateParams;
import com.stripe.param.checkout.SessionCreateParams;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CheckoutServiceImplTest {

    @Mock
    private BookingRepository bookingRepository;

    @InjectMocks
    private CheckoutServiceImpl checkoutService;

    private Booking booking;

    @BeforeEach
    void setUp() {
        User user = new User();
        user.setId(1L);
        user.setName("Alice");
        user.setEmail("alice@example.com");

        Hotel hotel = new Hotel();
        hotel.setName("Grand Hotel");
        Room room = new Room();
        room.setType("Suite");

        booking = Booking.builder()
                .id(42L)
                .hotel(hotel)
                .room(room)
                .amount(new BigDecimal("2500.00"))
                .build();

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null)
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getCheckoutSession_success_savesSessionIdAndReturnsUrl() {
        Customer customer = mock(Customer.class);
        when(customer.getId()).thenReturn("cus_123");

        Session session = mock(Session.class);
        when(session.getId()).thenReturn("cs_123");
        when(session.getUrl()).thenReturn("https://checkout.stripe.com/pay/cs_123");

        try (MockedStatic<Customer> customerStatic = mockStatic(Customer.class);
             MockedStatic<Session> sessionStatic = mockStatic(Session.class)) {
            customerStatic.when(() -> Customer.create(any(CustomerCreateParams.class))).thenReturn(customer);
            sessionStatic.when(() -> Session.create(any(SessionCreateParams.class))).thenReturn(session);

            String url = checkoutService.getCheckoutSession(booking, "http://ok", "http://fail");

            assertThat(url).isEqualTo("https://checkout.stripe.com/pay/cs_123");
            assertThat(booking.getPaymentSessionId()).isEqualTo("cs_123");
            verify(bookingRepository).save(booking);
        }
    }

    @Test
    void getCheckoutSession_stripeError_throwsRuntimeException() {
        try (MockedStatic<Customer> customerStatic = mockStatic(Customer.class)) {
            customerStatic.when(() -> Customer.create(any(CustomerCreateParams.class)))
                    .thenThrow(new ApiException("Stripe down", "req_1", "err", 500, null));

            assertThatThrownBy(() -> checkoutService.getCheckoutSession(booking, "http://ok", "http://fail"))
                    .isInstanceOf(RuntimeException.class);
        }
    }
}
