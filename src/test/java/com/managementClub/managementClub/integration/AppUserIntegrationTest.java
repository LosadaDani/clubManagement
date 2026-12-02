package com.managementClub.managementClub.integration;

import com.managementClub.managementClub.model.dto.LoginRequestDTO;
import com.managementClub.managementClub.model.entity.AppUser;
import com.managementClub.managementClub.model.entity.Person;
import com.managementClub.managementClub.model.enums.MembershipType;
import com.managementClub.managementClub.model.enums.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// #120: POST /api/app-users solo ADMIN (SecurityConfig). La respuesta incluye la contraseña generada,
// por eso USER y ENTRENADOR no deben llegar ni siquiera a validar el cuerpo.
class AppUserIntegrationTest extends AbstractIntegrationTest {

    private static final String URL = "/api/app-users";
    private static final String FILTER_FORBIDDEN_MESSAGE = "No tienes permiso para realizar esta acción.";
    private static final String UNAUTHENTICATED_MESSAGE = "No autenticado. Se requiere un token válido.";
    private static final String PERSON_NOT_FOUND_MESSAGE = "Persona con identificador " + NON_EXISTENT_ID + " no encontrada.";
    private static final String USERNAME_IN_USE_MESSAGE = "Ya existe un usuario con el nombre de usuario indicado.";
    private static final String USERNAME_REQUIRED_MESSAGE = "El nombre de usuario es obligatorio.";
    private static final String PERSON_REQUIRED_MESSAGE = "La persona es obligatoria.";

    private static final String SCENARIO_VALID = "valid body";
    private static final String SCENARIO_INVALID = "invalid body";
    private static final String SCENARIO_NON_EXISTENT_PERSON = "non-existent person";
    private static final String SCENARIO_PERSON_WITH_USER = "person that already has a user";

    static Stream<Arguments> userAndTrainerWithEveryScenario() {
        return Stream.of(Role.ROLE_USER, Role.ROLE_TRAINER).flatMap(role ->
                Stream.of(SCENARIO_VALID, SCENARIO_INVALID, SCENARIO_NON_EXISTENT_PERSON, SCENARIO_PERSON_WITH_USER)
                        .map(scenario -> Arguments.of(role, scenario)));
    }

    // ===================== Rechazo por rol (filtro) =====================

    // El filtro rechaza antes de @Valid y antes del Service: 403 con cuerpo válido, inválido, persona inexistente
    // y persona que ya tiene usuario. Si no, cualquier usuario podría pedir la contraseña de otro socio.
    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("userAndTrainerWithEveryScenario")
    void registerUser_whenUserOrTrainer_returnsForbiddenInEveryScenario(Role role, String scenario) throws Exception {
        AppUser caller = createUser("member", role);
        Person freePerson = createPerson("free@test.example", MembershipType.FULL_PARTNER);
        long usersBefore = appUserRepository.count();

        String body = switch (scenario) {
            case SCENARIO_VALID -> body("newuser", freePerson.getId());
            case SCENARIO_INVALID -> "{}";
            case SCENARIO_NON_EXISTENT_PERSON -> body("newuser", NON_EXISTENT_ID);
            case SCENARIO_PERSON_WITH_USER -> body("newuser", caller.getPerson().getId());
            default -> throw new IllegalArgumentException(scenario);
        };

        post(caller, body)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value(FILTER_FORBIDDEN_MESSAGE));

        assertThat(appUserRepository.count()).isEqualTo(usersBefore);
    }

    @Test
    void registerUser_withoutToken_returnsUnauthorized() throws Exception {
        Person person = createPerson("free@test.example", MembershipType.FULL_PARTNER);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("newuser", person.getId())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value(UNAUTHENTICATED_MESSAGE));

        assertThat(appUserRepository.count()).isZero();
    }

    // ===================== ADMIN: control positivo y reglas del alta =====================

    @Test
    void registerUser_whenAdmin_returnsCreatedWithGeneratedPasswordStoredHashed() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person person = createPerson("free@test.example", MembershipType.FULL_PARTNER);

        String response = post(admin, body("newuser", person.getId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("newuser"))
                .andExpect(jsonPath("$.role").value("ROLE_USER"))
                .andExpect(jsonPath("$.person.id").value(person.getId()))
                .andExpect(jsonPath("$.password", matchesPattern(".{12}")))
                .andReturn().getResponse().getContentAsString();
        String plainPassword = objectMapper.readTree(response).get("password").asText();

        // En la BD solo hay el hash, no la contraseña en claro
        AppUser saved = appUserRepository.findByUsername("newuser").orElseThrow();
        assertThat(saved.getPassword()).isNotEqualTo(plainPassword);
        assertThat(passwordEncoder.matches(plainPassword, saved.getPassword())).isTrue();
    }

    // De extremo a extremo: la contraseña que devuelve el alta sirve para hacer login
    @Test
    void registerUser_thenLoginWithGeneratedPassword_returnsToken() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person person = createPerson("free@test.example", MembershipType.FULL_PARTNER);
        String response = post(admin, body("newuser", person.getId()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        LoginRequestDTO login = new LoginRequestDTO();
        login.setUsername("newuser");
        login.setPassword(objectMapper.readTree(response).get("password").asText());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(login)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("newuser"))
                .andExpect(jsonPath("$.role").value("ROLE_USER"))
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    // El alta siempre crea USER, aunque la petición mande otro rol (el DTO no lo recoge)
    @Test
    void registerUser_whenBodyContainsRoleAdmin_createsUserWithRoleUser() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person person = createPerson("free@test.example", MembershipType.FULL_PARTNER);

        post(admin, "{\"username\":\"newuser\",\"personId\":" + person.getId() + ",\"role\":\"ROLE_ADMIN\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("ROLE_USER"));

        assertThat(appUserRepository.findByUsername("newuser").orElseThrow().getRole()).isEqualTo(Role.ROLE_USER);
    }

    @Test
    void registerUser_whenPersonDoesNotExist_returnsNotFound() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        post(admin, body("newuser", NON_EXISTENT_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value(PERSON_NOT_FOUND_MESSAGE));
    }

    // Dos 409 distintos: se distinguen por el mensaje
    @Test
    void registerUser_whenPersonAlreadyHasUser_returnsConflict() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        AppUser existing = createUser("existing", Role.ROLE_USER);
        Long personId = existing.getPerson().getId();

        post(admin, body("newuser", personId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("La persona con identificador " + personId + " ya tiene un usuario asignado."));
    }

    @Test
    void registerUser_whenUsernameInUse_returnsConflict() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        createUser("taken", Role.ROLE_USER);
        Person person = createPerson("free@test.example", MembershipType.FULL_PARTNER);

        post(admin, body("taken", person.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value(USERNAME_IN_USE_MESSAGE));
    }

    @Test
    void registerUser_whenAdminWithInvalidBody_returnsBadRequest() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        post(admin, "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message", containsString(USERNAME_REQUIRED_MESSAGE)))
                .andExpect(jsonPath("$.message", containsString(PERSON_REQUIRED_MESSAGE)));
    }

    // ===================== Helpers =====================

    private String body(String username, Long personId) {
        return "{\"username\":\"" + username + "\",\"personId\":" + personId + "}";
    }

    private ResultActions post(AppUser caller, String body) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(URL)
                .header(HttpHeaders.AUTHORIZATION, bearer(caller))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
