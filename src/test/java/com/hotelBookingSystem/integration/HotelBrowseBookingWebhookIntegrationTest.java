package com.hotelBookingSystem.integration;

import com.hotelBookingSystem.dto.*;
import com.hotelBookingSystem.entity.HotelContactInfo;
import com.hotelBookingSystem.enums.Gender;
import com.hotelBookingSystem.service.PricingUpdateService;
import com.stripe.Stripe;
import com.stripe.model.Customer;
import com.stripe.model.Refund;
import com.stripe.model.checkout.Session;
import com.stripe.param.CustomerCreateParams;
import com.stripe.param.RefundCreateParams;
import com.stripe.param.checkout.SessionCreateParams;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static com.hotelBookingSystem.integration.IntegrationTestHelper.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class HotelBrowseBookingWebhookIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PricingUpdateService pricingUpdateService;

    @Value("${stripe.webhook.secret}")
    private String webhookSecret;

    @Test
    void fullBookingBrowsePaymentWebhookAndCancelFlow_succeeds() throws Exception {
        String adminToken = login(mockMvc, objectMapper, "admin@test.com", "admin@123");
        String guestToken = signUpAndLoginAsGuest(mockMvc, objectMapper,
                "booker_" + System.nanoTime() + "@example.com", "password123", "Booker");

        // 1. Admin creates and activates hotel + room
        HotelContactInfo contact = new HotelContactInfo();
        contact.setAddress("45 Beach Road");
        contact.setEmail("stay@goaresort.com");
        contact.setPhoneNumber("9999999999");
        contact.setLocation("Goa");

        HotelDto hotelDto = new HotelDto();
        hotelDto.setName("Goa Sunset Resort");
        hotelDto.setCity("Panaji");
        hotelDto.setContactInfo(contact);

        long hotelId = objectMapper.readTree(
                mockMvc.perform(post("/admin/hotels")
                                .header("Authorization", "Bearer " + adminToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(hotelDto)))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        ).get("data").get("id").asLong();

        RoomDto roomDto = new RoomDto();
        roomDto.setType("Ocean View");
        roomDto.setBasePrice(new BigDecimal("2000.00"));
        roomDto.setTotalCount(4);
        roomDto.setCapacity(2);

        long roomId = objectMapper.readTree(
                mockMvc.perform(post("/admin/hotels/{hotelId}/rooms", hotelId)
                                .header("Authorization", "Bearer " + adminToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(roomDto)))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        ).get("data").get("id").asLong();

        mockMvc.perform(patch("/admin/hotels/{hotelId}/activate", hotelId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        // Populate HotelMinPrice table for search endpoint
        pricingUpdateService.updatePrices();

        LocalDate checkIn = LocalDate.now().plusDays(10);
        LocalDate checkOut = LocalDate.now().plusDays(11);

        // 2. Public browse endpoints: POST /hotels/search & POST /hotels/{hotelId}/info
        HotelSearchRequest searchReq = new HotelSearchRequest();
        searchReq.setCity("Panaji");
        searchReq.setStartDate(checkIn);
        searchReq.setEndDate(checkOut);
        searchReq.setRoomsCount(1);

        mockMvc.perform(post("/hotels/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(searchReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].name").value("Goa Sunset Resort"));

        HotelInfoRequestDto infoReq = new HotelInfoRequestDto();
        infoReq.setStartDate(checkIn);
        infoReq.setEndDate(checkOut);
        infoReq.setRoomsCount(1L);

        mockMvc.perform(post("/hotels/{hotelId}/info", hotelId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(infoReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hotel.id").value(hotelId))
                .andExpect(jsonPath("$.data.rooms[0].id").value(roomId));

        // 3. Guest creates a guest profile entry
        GuestDto guestDto = new GuestDto();
        guestDto.setName("Traveler One");
        guestDto.setGender(Gender.MALE);
        guestDto.setDateOfBirth(LocalDate.of(1995, 4, 10));

        long guestId = objectMapper.readTree(
                mockMvc.perform(post("/users/guests")
                                .header("Authorization", "Bearer " + guestToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(guestDto)))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString()
        ).get("data").get("id").asLong();

        // 4. POST /bookings/init
        BookingRequest bookingReq = new BookingRequest();
        bookingReq.setHotelId(hotelId);
        bookingReq.setRoomId(roomId);
        bookingReq.setCheckInDate(checkIn);
        bookingReq.setCheckOutDate(checkOut);
        bookingReq.setRoomsCount(1);

        MvcResult initRes = mockMvc.perform(post("/bookings/init")
                        .header("Authorization", "Bearer " + guestToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(bookingReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.bookingStatus").value("RESERVED"))
                .andReturn();

        long bookingId = objectMapper.readTree(initRes.getResponse().getContentAsString())
                .get("data").get("id").asLong();

        // 5. POST /bookings/{bookingId}/addGuests
        mockMvc.perform(post("/bookings/{bookingId}/addGuests", bookingId)
                        .header("Authorization", "Bearer " + guestToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(List.of(guestId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.bookingStatus").value("GUESTS_ADDED"))
                .andExpect(jsonPath("$.data.guests[0].id").value(guestId));

        // 6. POST /bookings/{bookingId}/payments (mock Stripe HTTP SDK calls)
        String sessionId = "cs_test_integration_" + bookingId;
        Customer mockCustomer = mock(Customer.class);
        when(mockCustomer.getId()).thenReturn("cus_test_1");
        Session mockSession = mock(Session.class);
        when(mockSession.getId()).thenReturn(sessionId);
        when(mockSession.getUrl()).thenReturn("https://checkout.stripe.com/pay/" + sessionId);
        when(mockSession.getPaymentIntent()).thenReturn("pi_test_1");

        try (MockedStatic<Customer> customerStatic = mockStatic(Customer.class);
             MockedStatic<Session> sessionStatic = mockStatic(Session.class);
             MockedStatic<Refund> refundStatic = mockStatic(Refund.class)) {

            customerStatic.when(() -> Customer.create(any(CustomerCreateParams.class))).thenReturn(mockCustomer);
            sessionStatic.when(() -> Session.create(any(SessionCreateParams.class))).thenReturn(mockSession);
            sessionStatic.when(() -> Session.retrieve(sessionId)).thenReturn(mockSession);
            refundStatic.when(() -> Refund.create(any(RefundCreateParams.class))).thenReturn(mock(Refund.class));

            mockMvc.perform(post("/bookings/{bookingId}/payments", bookingId)
                            .header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.sessionUrl").value("https://checkout.stripe.com/pay/" + sessionId));

            // 7. GET /bookings/{bookingId}/status -> PAYMENTS_PENDING
            mockMvc.perform(get("/bookings/{bookingId}/status", bookingId)
                            .header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.bookingStatus").value("PAYMENTS_PENDING"));

            // 8. POST /webhook/payment with valid Stripe signature
            String webhookPayload = """
                    {
                      "id": "evt_test_1",
                      "object": "event",
                      "api_version": "%s",
                      "type": "checkout.session.completed",
                      "data": {
                        "object": {
                          "id": "%s",
                          "object": "checkout.session",
                          "payment_status": "paid"
                        }
                      }
                    }
                    """.formatted(Stripe.API_VERSION, sessionId);

            String sigHeader = createStripeSignatureHeader(webhookPayload, webhookSecret);

            mockMvc.perform(post("/webhook/payment")
                            .header("Stripe-Signature", sigHeader)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(webhookPayload))
                    .andExpect(status().isNoContent());

            // Verify booking status is now CONFIRMED
            mockMvc.perform(get("/bookings/{bookingId}/status", bookingId)
                            .header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.bookingStatus").value("CONFIRMED"));

            // Admin reports & bookings reflect the confirmed booking
            mockMvc.perform(get("/admin/hotels/{hotelId}/bookings", hotelId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].id").value(bookingId));

            mockMvc.perform(get("/admin/hotels/{hotelId}/reports", hotelId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.bookingCount").value(1));

            // 9. POST /bookings/{bookingId}/cancel
            mockMvc.perform(post("/bookings/{bookingId}/cancel", bookingId)
                            .header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isNoContent());

            mockMvc.perform(get("/bookings/{bookingId}/status", bookingId)
                            .header("Authorization", "Bearer " + guestToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.bookingStatus").value("CANCELLED"));
        }
    }

    @Test
    void searchHotels_invalidDateRange_returns400() throws Exception {
        HotelSearchRequest badReq = new HotelSearchRequest();
        badReq.setCity("Panaji");
        badReq.setStartDate(LocalDate.now().plusDays(5));
        badReq.setEndDate(LocalDate.now().plusDays(2));
        badReq.setRoomsCount(1);

        mockMvc.perform(post("/hotels/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value("Request validation failed"));
    }

    @Test
    void webhookPayment_invalidSignature_returns500() throws Exception {
        mockMvc.perform(post("/webhook/payment")
                        .header("Stripe-Signature", "t=12345,v1=invalid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"evt_bad\"}"))
                .andExpect(status().isInternalServerError());
    }
}
