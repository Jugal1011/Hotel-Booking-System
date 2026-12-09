package com.hotelBookingSystem.integration;

import com.hotelBookingSystem.dto.LoginRequestDto;
import com.hotelBookingSystem.dto.SignUpRequestDto;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

final class IntegrationTestHelper {

    private IntegrationTestHelper() {
    }

    static String signUpAndLoginAsGuest(MockMvc mockMvc, ObjectMapper objectMapper, String email, String password, String name) throws Exception {
        SignUpRequestDto signUp = new SignUpRequestDto();
        signUp.setEmail(email);
        signUp.setPassword(password);
        signUp.setName(name);

        mockMvc.perform(post("/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(signUp)))
                .andExpect(status().isCreated());

        return login(mockMvc, objectMapper, email, password);
    }

    static String login(MockMvc mockMvc, ObjectMapper objectMapper, String email, String password) throws Exception {
        LoginRequestDto login = new LoginRequestDto();
        login.setEmail(email);
        login.setPassword(password);

        MvcResult result = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(login)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("data").get("accessToken").asText();
    }

    static String createStripeSignatureHeader(String payload, String secret) throws Exception {
        long timestamp = Instant.now().getEpochSecond();
        String signedPayload = timestamp + "." + payload;
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal(signedPayload.getBytes(StandardCharsets.UTF_8));
        String signature = HexFormat.of().formatHex(digest);
        return "t=" + timestamp + ",v1=" + signature;
    }
}
