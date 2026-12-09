package com.hotelBookingSystem.integration;

import com.hotelBookingSystem.dto.LoginRequestDto;
import com.hotelBookingSystem.dto.SignUpRequestDto;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AuthControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void signupLoginAndRefresh_fullAuthFlow_succeeds() throws Exception {
        String email = "auth_flow_" + System.nanoTime() + "@example.com";

        SignUpRequestDto signUp = new SignUpRequestDto();
        signUp.setEmail(email);
        signUp.setPassword("password123");
        signUp.setName("Auth Flow User");

        mockMvc.perform(post("/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(signUp)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.email").value(email))
                .andExpect(jsonPath("$.data.name").value("Auth Flow User"))
                .andExpect(jsonPath("$.error").doesNotExist());

        LoginRequestDto login = new LoginRequestDto();
        login.setEmail(email);
        login.setPassword("password123");

        MvcResult loginResult = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(login)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(cookie().exists("refreshToken"))
                .andExpect(cookie().httpOnly("refreshToken", true))
                .andReturn();

        Cookie refreshCookie = loginResult.getResponse().getCookie("refreshToken");
        assertThat(refreshCookie).isNotNull();

        MvcResult refreshResult = mockMvc.perform(post("/auth/refresh")
                        .cookie(refreshCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andReturn();

        JsonNode refreshJson = objectMapper.readTree(refreshResult.getResponse().getContentAsString());
        assertThat(refreshJson.get("data").get("accessToken").asText()).isNotBlank();
    }

    @Test
    void signup_duplicateEmail_returnsError() throws Exception {
        String email = "dup_" + System.nanoTime() + "@example.com";
        SignUpRequestDto signUp = new SignUpRequestDto();
        signUp.setEmail(email);
        signUp.setPassword("password123");
        signUp.setName("First User");

        mockMvc.perform(post("/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(signUp)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(signUp)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.message").value("User is already present with same email id"));
    }

    @Test
    void signup_invalidPayload_returns400ValidationError() throws Exception {
        SignUpRequestDto invalid = new SignUpRequestDto();
        invalid.setEmail("not-an-email");
        invalid.setPassword("123");
        invalid.setName("");

        mockMvc.perform(post("/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value("Request validation failed"))
                .andExpect(jsonPath("$.error.subErrors").isArray());
    }

    @Test
    void login_wrongPassword_returns401() throws Exception {
        LoginRequestDto login = new LoginRequestDto();
        login.setEmail("admin@test.com");
        login.setPassword("wrong-password");

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(login)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refresh_missingRefreshTokenCookie_returns401() throws Exception {
        mockMvc.perform(post("/auth/refresh")
                        .cookie(new Cookie("otherCookie", "value")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.message").value("Refresh token not found inside the Cookies"));
    }

    @Test
    void refresh_noCookiesAtAll_returns401() throws Exception {
        mockMvc.perform(post("/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.message").value("Refresh token not found inside the Cookies"));
    }

    @Test
    void openApiDocs_returns200Json() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").exists());
    }
}
