package com.hotelBookingSystem.integration;

import com.hotelBookingSystem.dto.GuestDto;
import com.hotelBookingSystem.dto.ProfileUpdateRequestDto;
import com.hotelBookingSystem.enums.Gender;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;

import static com.hotelBookingSystem.integration.IntegrationTestHelper.signUpAndLoginAsGuest;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class UserAndGuestIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void profileAndGuestCrud_authenticatedUser_succeeds() throws Exception {
        String email = "profile_" + System.nanoTime() + "@example.com";
        String token = signUpAndLoginAsGuest(mockMvc, objectMapper, email, "password123", "Initial Name");

        // GET /users/profile
        mockMvc.perform(get("/users/profile")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value(email))
                .andExpect(jsonPath("$.data.name").value("Initial Name"));

        // PATCH /users/profile
        ProfileUpdateRequestDto profileUpdate = new ProfileUpdateRequestDto();
        profileUpdate.setName("Updated Name");
        profileUpdate.setGender(Gender.MALE);
        profileUpdate.setDateOfBirth(LocalDate.of(1999, 1, 15));

        mockMvc.perform(patch("/users/profile")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(profileUpdate)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/users/profile")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Updated Name"))
                .andExpect(jsonPath("$.data.gender").value("MALE"));

        // GET /users/myBookings
        mockMvc.perform(get("/users/myBookings")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());

        // POST /users/guests
        GuestDto guestDto = new GuestDto();
        guestDto.setName("Guest One");
        guestDto.setGender(Gender.FEMALE);
        guestDto.setDateOfBirth(LocalDate.of(2000, 6, 20));

        MvcResult createGuestRes = mockMvc.perform(post("/users/guests")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(guestDto)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("Guest One"))
                .andReturn();

        JsonNode createdGuest = objectMapper.readTree(createGuestRes.getResponse().getContentAsString());
        long guestId = createdGuest.get("data").get("id").asLong();

        // GET /users/guests
        mockMvc.perform(get("/users/guests")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(guestId));

        // PUT /users/guests/{guestId}
        guestDto.setName("Guest One Updated");
        mockMvc.perform(put("/users/guests/{guestId}", guestId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(guestDto)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/users/guests")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Guest One Updated"));

        // Other user cannot update/delete this guest
        String otherToken = signUpAndLoginAsGuest(mockMvc, objectMapper,
                "other_" + System.nanoTime() + "@example.com", "password123", "Other User");

        mockMvc.perform(put("/users/guests/{guestId}", guestId)
                        .header("Authorization", "Bearer " + otherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(guestDto)))
                .andExpect(status().isForbidden());

        // DELETE /users/guests/{guestId}
        mockMvc.perform(delete("/users/guests/{guestId}", guestId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/users/guests")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void usersEndpoints_unauthenticated_returns403() throws Exception {
        mockMvc.perform(get("/users/profile"))
                .andExpect(status().isForbidden());
    }

    @Test
    void usersEndpoints_invalidJwt_returns401() throws Exception {
        mockMvc.perform(get("/users/profile")
                        .header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized());
    }
}
