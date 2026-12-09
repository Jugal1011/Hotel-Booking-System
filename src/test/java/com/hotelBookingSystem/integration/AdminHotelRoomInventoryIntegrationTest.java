package com.hotelBookingSystem.integration;

import com.hotelBookingSystem.dto.HotelDto;
import com.hotelBookingSystem.dto.RoomDto;
import com.hotelBookingSystem.dto.UpdateInventoryRequestDto;
import com.hotelBookingSystem.entity.HotelContactInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;

import static com.hotelBookingSystem.integration.IntegrationTestHelper.login;
import static com.hotelBookingSystem.integration.IntegrationTestHelper.signUpAndLoginAsGuest;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AdminHotelRoomInventoryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void adminHotelRoomAndInventoryLifecycle_asHotelManager_succeeds() throws Exception {
        String adminToken = login(mockMvc, objectMapper, "admin@test.com", "admin@123");

        HotelContactInfo contact = new HotelContactInfo();
        contact.setAddress("123 Marine Drive");
        contact.setPhoneNumber("+91-9876543210");
        contact.setEmail("hotel@taj.com");
        contact.setLocation("18.9220,72.8347");

        HotelDto hotelDto = new HotelDto();
        hotelDto.setName("Admin Test Hotel");
        hotelDto.setCity("Mumbai");
        hotelDto.setPhotos(new String[]{"https://example.com/p1.jpg"});
        hotelDto.setAmenities(new String[]{"WiFi", "Pool"});
        hotelDto.setContactInfo(contact);

        // POST /admin/hotels
        MvcResult createHotelRes = mockMvc.perform(post("/admin/hotels")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(hotelDto)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("Admin Test Hotel"))
                .andExpect(jsonPath("$.data.active").value(false))
                .andReturn();

        long hotelId = objectMapper.readTree(createHotelRes.getResponse().getContentAsString())
                .get("data").get("id").asLong();

        // GET /admin/hotels/{hotelId}
        mockMvc.perform(get("/admin/hotels/{hotelId}", hotelId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.city").value("Mumbai"));

        // GET /admin/hotels
        mockMvc.perform(get("/admin/hotels")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());

        // PUT /admin/hotels/{hotelId}
        hotelDto.setName("Admin Test Hotel Updated");
        mockMvc.perform(put("/admin/hotels/{hotelId}", hotelId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(hotelDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Admin Test Hotel Updated"));

        // POST /admin/hotels/{hotelId}/rooms
        RoomDto roomDto = new RoomDto();
        roomDto.setType("Deluxe Suite");
        roomDto.setBasePrice(new BigDecimal("3500.00"));
        roomDto.setTotalCount(5);
        roomDto.setCapacity(2);
        roomDto.setPhotos(new String[]{"https://example.com/r1.jpg"});
        roomDto.setAmenities(new String[]{"AC", "TV"});

        MvcResult createRoomRes = mockMvc.perform(post("/admin/hotels/{hotelId}/rooms", hotelId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(roomDto)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.type").value("Deluxe Suite"))
                .andReturn();

        long roomId = objectMapper.readTree(createRoomRes.getResponse().getContentAsString())
                .get("data").get("id").asLong();

        // GET /admin/hotels/{hotelId}/rooms
        mockMvc.perform(get("/admin/hotels/{hotelId}/rooms", hotelId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(roomId));

        // GET /admin/hotels/{hotelId}/rooms/{roomId}
        mockMvc.perform(get("/admin/hotels/{hotelId}/rooms/{roomId}", hotelId, roomId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value("Deluxe Suite"));

        // PUT /admin/hotels/{hotelId}/rooms/{roomId}
        roomDto.setType("Presidential Suite");
        mockMvc.perform(put("/admin/hotels/{hotelId}/rooms/{roomId}", hotelId, roomId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(roomDto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value("Presidential Suite"));

        // PATCH /admin/hotels/{hotelId}/activate (creates 1-year inventory)
        mockMvc.perform(patch("/admin/hotels/{hotelId}/activate", hotelId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        // GET /admin/inventory/rooms/{roomId}
        mockMvc.perform(get("/admin/inventory/rooms/{roomId}", roomId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].totalCount").value(5));

        // PATCH /admin/inventory/rooms/{roomId}
        UpdateInventoryRequestDto invUpdate = new UpdateInventoryRequestDto();
        invUpdate.setStartDate(LocalDate.now());
        invUpdate.setEndDate(LocalDate.now().plusDays(1));
        invUpdate.setClosed(true);
        invUpdate.setSurgeFactor(new BigDecimal("1.75"));

        mockMvc.perform(patch("/admin/inventory/rooms/{roomId}", roomId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invUpdate)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/admin/inventory/rooms/{roomId}", roomId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].closed").value(true))
                .andExpect(jsonPath("$.data[0].surgeFactor").value(1.75));

        // GET /admin/hotels/{hotelId}/bookings & /reports
        mockMvc.perform(get("/admin/hotels/{hotelId}/bookings", hotelId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());

        mockMvc.perform(get("/admin/hotels/{hotelId}/reports", hotelId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.bookingCount").value(0));

        // DELETE /admin/hotels/{hotelId}/rooms/{roomId}
        mockMvc.perform(delete("/admin/hotels/{hotelId}/rooms/{roomId}", hotelId, roomId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        // DELETE /admin/hotels/{hotelId}
        mockMvc.perform(delete("/admin/hotels/{hotelId}", hotelId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/admin/hotels/{hotelId}", hotelId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void adminEndpoints_asGuestRole_returns403Forbidden() throws Exception {
        String guestToken = signUpAndLoginAsGuest(mockMvc, objectMapper,
                "guest_admin_check_" + System.nanoTime() + "@example.com", "password123", "Guest");

        mockMvc.perform(get("/admin/hotels")
                        .header("Authorization", "Bearer " + guestToken))
                .andExpect(status().isForbidden());
    }
}
