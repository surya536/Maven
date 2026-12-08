package com.example.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.demo.auth.AppUserRepository;
import com.example.demo.audit.StudentAuditEvent;
import com.example.demo.audit.StudentAuditRepository;
import com.example.demo.repository.StudentRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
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
    private StudentAuditRepository auditRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void cleanDatabase() {
        repository.deleteAll();
        auditRepository.deleteAll();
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
    }

    @Test
    void studentEndpointsRejectRequestsWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/api/students"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registrationHashesPasswordAndLoginReturnsUsableJwt() throws Exception {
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

        String storedHash = userRepository.findByEmail("student@example.com")
                .orElseThrow()
                .getPassword();
        assertNotEquals("Strong-Test-Password-123", storedHash);
        assertTrue(storedHash.startsWith("$2"));

        String login = """
                {
                  "email": "student@example.com",
                  "password": "Strong-Test-Password-123"
                }
                """;

        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(login))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andReturn();

        JsonNode response = objectMapper.readTree(
                loginResult.getResponse().getContentAsString());
        String token = response.get("accessToken").asText();
        assertTrue(token.length() > 20);

        mockMvc.perform(get("/api/students")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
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
}
