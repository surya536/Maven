package com.example.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.demo.auth.AppUserRepository;
import com.example.demo.auth.EmailVerificationTokenRepository;
import com.example.demo.auth.PasswordResetTokenRepository;
import com.example.demo.auth.RefreshTokenRepository;
import com.example.demo.auth.RateLimitService;
import com.example.demo.audit.StudentAuditRepository;
import com.example.demo.repository.StudentRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StudentApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StudentRepository repository;

    @Autowired
    private AppUserRepository userRepository;

    @Autowired
    private EmailVerificationTokenRepository verificationTokenRepository;

    @Autowired
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private StudentAuditRepository auditRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private JavaMailSender mailSender;

    // Integration tests isolate application behavior from an external Redis service.
    @MockBean
    private RateLimitService rateLimitService;

    @BeforeEach
    void cleanDatabase() {
        repository.deleteAll();
        auditRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        passwordResetTokenRepository.deleteAll();
        verificationTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @WithMockUser(username = "admin@example.com", roles = "ADMIN")
    void studentCrudEndpointsWorkAgainstTestDatabase() throws Exception {
        String createRequest = """
                {
                  "name": "Integration Student",
                  "rollno": 501,
                  "qualification": "BSc",
                  "course": "Computer Science",
                  "year": 3,
                  "halTickatno": 9001
                }
                """;

        mockMvc.perform(post("/api/students")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createRequest))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.name").value("Integration Student"));

        mockMvc.perform(get("/api/students"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Integration Student"));

        Integer id = repository.findAll().get(0).getId();

        mockMvc.perform(get("/api/students/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));

        String updateRequest = """
                {
                  "name": "Updated Integration Student",
                  "rollno": 502,
                  "qualification": "MSc",
                  "course": "Information Technology",
                  "year": 2,
                  "halTickatno": 9002
                }
                """;

        mockMvc.perform(put("/api/students/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateRequest))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated Integration Student"))
                .andExpect(jsonPath("$.rollno").value(502));

        mockMvc.perform(delete("/api/students/{id}", id))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/students/{id}", id))
                .andExpect(status().isNotFound());

        assertEquals(3, auditRepository.count());
        assertTrue(auditRepository.findAll().stream()
                .allMatch(event -> "admin@example.com".equals(event.getActorEmail())));
        assertTrue(auditRepository.findAll().stream()
                .anyMatch(event -> "CREATE".equals(event.getAction())));
        assertTrue(auditRepository.findAll().stream()
                .anyMatch(event -> "UPDATE".equals(event.getAction())));
        assertTrue(auditRepository.findAll().stream()
                .anyMatch(event -> "DELETE".equals(event.getAction())));
    }

    @Test
    @WithMockUser(username = "standard-user@example.com", roles = "USER")
    void standardUserCanReadButCannotCreateUpdateOrDeleteStudents() throws Exception {
        mockMvc.perform(get("/api/students"))
                .andExpect(status().isOk());

        String studentRequest = """
                {
                  "name": "Forbidden Student",
                  "rollno": 700,
                  "qualification": "BSc",
                  "course": "Computer Science",
                  "year": 3,
                  "halTickatno": 7001
                }
                """;

        mockMvc.perform(post("/api/students")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(studentRequest))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/students/{id}", 999)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(studentRequest))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/students/{id}", 999))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@example.com", roles = "ADMIN")
    void createEndpointRejectsInvalidStudentPayload() throws Exception {
        String invalidRequest = """
                {
                  "name": " ",
                  "rollno": 0,
                  "qualification": "",
                  "course": "Computer Science",
                  "year": -1,
                  "halTickatno": 0
                }
                """;

        mockMvc.perform(post("/api/students")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidRequest))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Request validation failed"))
                .andExpect(jsonPath("$.validationErrors.name").exists())
                .andExpect(jsonPath("$.validationErrors.rollno").exists());
    }

    @Test
    @WithMockUser(username = "tester@example.com", roles = "USER")
    void getMissingStudentReturnsNotFound() throws Exception {
        mockMvc.perform(get("/api/students/{id}", 99999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void actuatorHealthIsPublicButMetricsRequireAdminRole() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/actuator/metrics")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user("reader").roles("USER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/actuator/metrics")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user("admin").roles("ADMIN")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/actuator/prometheus")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user("reader").roles("USER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/actuator/prometheus")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user("admin").roles("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void studentEndpointsRejectRequestsWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/api/students"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registrationRequiresSingleUseEmailVerificationBeforeLogin() throws Exception {
        String registration = """
                {
                  "email": "student@example.com",
                  "password": "Strong-Test-Password-123"
                }
                """;

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration))
                .andExpect(status().isCreated());

        com.example.demo.auth.AppUser user = userRepository.findByEmail("student@example.com")
                .orElseThrow();
        String storedHash = user.getPassword();
        assertNotEquals("Strong-Test-Password-123", storedHash);
        assertTrue(storedHash.startsWith("$2"));
        assertTrue(!user.isEmailVerified());
        assertEquals(1, verificationTokenRepository.count());

        String login = """
                {
                  "email": "student@example.com",
                  "password": "Strong-Test-Password-123"
                }
                """;

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(login))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));

        ArgumentCaptor<SimpleMailMessage> mailCaptor =
                ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(mailCaptor.capture());
        String emailBody = mailCaptor.getValue().getText();
        String token = emailBody.replaceAll("(?s).*token=([A-Za-z0-9_-]+).*", "$1");
        assertTrue(token.length() >= 40);
        assertNotEquals(token, verificationTokenRepository.findAll().get(0).getTokenHash());

        String verifyRequest = objectMapper.writeValueAsString(
                java.util.Collections.singletonMap("token", token));
        mockMvc.perform(post("/api/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(verifyRequest))
                .andExpect(status().isOk());

        assertTrue(userRepository.findByEmail("student@example.com")
                .orElseThrow().isEmailVerified());
        assertEquals(0, verificationTokenRepository.count());

        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(login))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andReturn();

        JsonNode response = objectMapper.readTree(
                loginResult.getResponse().getContentAsString());
        String accessToken = response.get("accessToken").asText();
        assertTrue(accessToken.length() > 20);

        mockMvc.perform(get("/api/students")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(verifyRequest))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidLoginReturnsUnauthorizedWithoutLeakingDetails() throws Exception {
        String login = """
                {
                  "email": "unknown@example.com",
                  "password": "Wrong-Password-123"
                }
                """;

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(login))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void duplicateRegistrationReturnsConflict() throws Exception {
        String registration = """
                {
                  "email": "duplicate@example.com",
                  "password": "Strong-Test-Password-123"
                }
                """;

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration))
                .andExpect(status().isConflict());
    }

    @Test
    void resendVerificationEndpointDoesNotRevealWhetherAnEmailExists() throws Exception {
        String request = """
                {"email":"not-registered@example.com"}
                """;

        mockMvc.perform(post("/api/auth/resend-verification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isAccepted());
    }

    @Test
    void forgotPasswordResponseDoesNotRevealAccountExistence() throws Exception {
        String unknownEmail = """
                {"email":"unknown-reset@example.com"}
                """;

        mockMvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(unknownEmail))
                .andExpect(status().isAccepted());

        userRepository.save(new com.example.demo.auth.AppUser(
                "unverified-reset@example.com", "$2a$10$abcdefghijklmnopqrstuuuuuuuuuuuuuuuuuuuuuuuuuuuuuuu"));
        String unverifiedEmail = """
                {"email":"unverified-reset@example.com"}
                """;
        mockMvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(unverifiedEmail))
                .andExpect(status().isAccepted());

        assertEquals(0, passwordResetTokenRepository.count());
    }

    @Test
    void verifiedUserCanResetPasswordWithSingleUseToken() throws Exception {
        String registration = """
                {"email":"reset-user@example.com","password":"Original-Password-123"}
                """;
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration))
                .andExpect(status().isCreated());

        ArgumentCaptor<SimpleMailMessage> verificationMailCaptor =
                ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(verificationMailCaptor.capture());
        String verificationToken = verificationMailCaptor.getValue().getText()
                .replaceAll("(?s).*token=([A-Za-z0-9_-]+).*", "$1");
        String verifyRequest = objectMapper.writeValueAsString(
                java.util.Collections.singletonMap("token", verificationToken));

        mockMvc.perform(post("/api/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(verifyRequest))
                .andExpect(status().isOk());

        String initialLogin = """
                {"email":"reset-user@example.com","password":"Original-Password-123"}
                """;
        MvcResult initialLoginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(initialLogin))
                .andExpect(status().isOk())
                .andReturn();
        String sessionRefreshToken = objectMapper.readTree(
                initialLoginResult.getResponse().getContentAsString()).get("refreshToken").asText();

        String forgotRequest = """
                {"email":"reset-user@example.com"}
                """;
        mockMvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(forgotRequest))
                .andExpect(status().isAccepted());

        assertEquals(1, passwordResetTokenRepository.count());
        ArgumentCaptor<SimpleMailMessage> resetMailCaptor =
                ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, org.mockito.Mockito.times(2)).send(resetMailCaptor.capture());
        String resetToken = resetMailCaptor.getAllValues().get(1).getText()
                .replaceAll("(?s).*token=([A-Za-z0-9_-]+).*", "$1");
        assertTrue(resetToken.length() >= 40);
        assertNotEquals(resetToken, passwordResetTokenRepository.findAll().get(0).getTokenHash());

        String resetRequest = objectMapper.writeValueAsString(java.util.Map.of(
                "token", resetToken,
                "newPassword", "Brand-New-Password-456"));
        mockMvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resetRequest))
                .andExpect(status().isOk());

        assertEquals(0, passwordResetTokenRepository.count());

        String oldSessionRefreshRequest = objectMapper.writeValueAsString(
                java.util.Collections.singletonMap("refreshToken", sessionRefreshToken));
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(oldSessionRefreshRequest))
                .andExpect(status().isUnauthorized());

        String oldLogin = """
                {"email":"reset-user@example.com","password":"Original-Password-123"}
                """;
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(oldLogin))
                .andExpect(status().isUnauthorized());

        String newLogin = """
                {"email":"reset-user@example.com","password":"Brand-New-Password-456"}
                """;
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(newLogin))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resetRequest))
                .andExpect(status().isBadRequest());
    }


    @Test
    void refreshTokenRotatesAndReplayRevokesTheEntireFamily() throws Exception {
        String registration = """
                {"email":"rotation-user@example.com","password":"Original-Password-123"}
                """;
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration))
                .andExpect(status().isCreated());

        ArgumentCaptor<SimpleMailMessage> verificationMail =
                ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(verificationMail.capture());
        String verificationToken = verificationMail.getValue().getText()
                .replaceAll("(?s).*token=([A-Za-z0-9_-]+).*", "$1");
        mockMvc.perform(post("/api/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                java.util.Collections.singletonMap("token", verificationToken))))
                .andExpect(status().isOk());

        String login = """
                {"email":"rotation-user@example.com","password":"Original-Password-123"}
                """;
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(login))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshExpiresIn").isNumber())
                .andReturn();
        String originalRefreshToken = objectMapper.readTree(
                loginResult.getResponse().getContentAsString()).get("refreshToken").asText();
        assertEquals(1, refreshTokenRepository.count());

        String refreshRequest = objectMapper.writeValueAsString(
                java.util.Collections.singletonMap("refreshToken", originalRefreshToken));
        MvcResult refreshResult = mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshRequest))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        String rotatedRefreshToken = objectMapper.readTree(
                refreshResult.getResponse().getContentAsString()).get("refreshToken").asText();
        assertNotEquals(originalRefreshToken, rotatedRefreshToken);
        assertEquals(2, refreshTokenRepository.count());
        assertEquals(1, refreshTokenRepository.findAll().stream()
                .map(com.example.demo.auth.RefreshToken::getExpiresAt)
                .distinct()
                .count());

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshRequest))
                .andExpect(status().isUnauthorized());

        String rotatedRequest = objectMapper.writeValueAsString(
                java.util.Collections.singletonMap("refreshToken", rotatedRefreshToken));
        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rotatedRequest))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevokesRefreshTokenFamily() throws Exception {
        String registration = """
                {"email":"logout-user@example.com","password":"Original-Password-123"}
                """;
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration))
                .andExpect(status().isCreated());

        ArgumentCaptor<SimpleMailMessage> verificationMail =
                ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(verificationMail.capture());
        String verificationToken = verificationMail.getValue().getText()
                .replaceAll("(?s).*token=([A-Za-z0-9_-]+).*", "$1");
        mockMvc.perform(post("/api/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                java.util.Collections.singletonMap("token", verificationToken))))
                .andExpect(status().isOk());

        String login = """
                {"email":"logout-user@example.com","password":"Original-Password-123"}
                """;
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(login))
                .andExpect(status().isOk())
                .andReturn();
        String refreshToken = objectMapper.readTree(
                loginResult.getResponse().getContentAsString()).get("refreshToken").asText();
        String request = objectMapper.writeValueAsString(
                java.util.Collections.singletonMap("refreshToken", refreshToken));

        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isUnauthorized());
    }


}
