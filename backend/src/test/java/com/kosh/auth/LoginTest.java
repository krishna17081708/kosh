package com.kosh.auth;

import com.kosh.TestcontainersConfig;
import org.springframework.context.annotation.Import;
import com.jayway.jsonpath.JsonPath;
import com.kosh.user.User;
import com.kosh.TestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfig.class) // throwaway MySQL in Docker
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LoginTest {

    private final String email = TestData.uniqueEmail("asha"); // new instance per test method → new email
    @Autowired private MockMvc mockMvc;
    @Autowired private AuthService authService;
    @Autowired private JwtService jwtService;

    private static String body(String email, String password) {
        return """
                {"email":"%s","password":"%s"}""".formatted(email, password);
    }

    @Test
    void loginReturnsVerifiableTokenForThatUser() throws Exception {
        User user = authService.register(new RegisterRequest("Asha Rao", email, "correct-horse-42"));

        String json = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(body(email.toUpperCase(), "correct-horse-42")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andReturn().getResponse().getContentAsString();

        Jwt jwt = jwtService.verify(JsonPath.read(json, "$.accessToken"));
        assertEquals(String.valueOf(user.getId()), jwt.getSubject());
        assertEquals("USER", jwt.getClaimAsString("role"));
    }

    @Test
    void wrongPasswordAndUnknownEmailGiveTheSame401() throws Exception {
        authService.register(new RegisterRequest("Asha Rao", email, "correct-horse-42"));

        for (String[] attempt : new String[][] {
                {email, "wrong-password"},     // email exists
                {TestData.uniqueEmail("nobody"), "correct-horse-42"}  // email doesn't
        }) {
            mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(body(attempt[0], attempt[1])))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                    .andExpect(jsonPath("$.message").value("Invalid email or password"));
        }
    }
}
