package com.managementClub.managementClub.integration;

import com.managementClub.managementClub.model.dto.LoginRequestDTO;
import com.managementClub.managementClub.model.entity.AppUser;
import com.managementClub.managementClub.model.enums.Role;
import com.managementClub.managementClub.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthIntegrationTest extends AbstractIntegrationTest {

    @Test
    void login_whenCredentialsValid_returnsToken() throws Exception {
        //Given: un usuario real en la BD, con la contraseña cifrada
        createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        LoginRequestDTO request = new LoginRequestDTO();
        request.setUsername(ADMIN_USERNAME);
        request.setPassword(DEFAULT_PASSWORD);

        //When + Then
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(ADMIN_USERNAME))
                .andExpect(jsonPath("$.role").value("ROLE_ADMIN"))
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void login_whenPasswordWrong_returnsUnauthorized() throws Exception {
        //Given: un usuario real en la BD, con la contraseña cifrada
        createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        LoginRequestDTO request = new LoginRequestDTO();
        request.setUsername(ADMIN_USERNAME);
        request.setPassword("passErronea");

        //When + Then
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Credenciales erróneas"));
        //"Credenciales erroneas" lo genera SpringSecurity (con el locale fijo es_ES)
    }

    @Test
    void protectedRoute_withoutToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/persons"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    // ===================== Ampliación #120 =====================
    // Ruta de prueba: GET /api/persons, solo ADMIN. Con un token válido de ADMIN responde 200 (control positivo),
    // así que un 401 solo puede deberse al token.
    //
    // No hay test de «Authorization: Bearer » con el espacio final: un cliente real no puede provocarlo.
    // Tomcat recorta el espacio final y el filtro recibe «Bearer», que responde 401 (comprobado con el servidor real,
    // con un socket y con la aplicación arrancada). Solo MockMvc, que entrega la cabecera tal cual, provocaría una
    // IllegalArgumentException; un test así fijaría algo que no ocurre fuera de MockMvc.

    private static final String ADMIN_ONLY_ROUTE = "/api/persons";
    private static final String UNAUTHENTICATED_MESSAGE = "No autenticado. Se requiere un token válido.";
    private static final String BAD_CREDENTIALS_MESSAGE = "Credenciales erróneas";
    // Secreto distinto del del contexto, para firmar «con una clave ajena»
    private static final String FOREIGN_SECRET = "Y2xhdmUtZGUtdGVzdC1kb3MtOTg3NjU0MzIxMC14eXo=";

    @Test
    void adminRoute_withValidAdminToken_returnsOk() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        mockMvc.perform(get(ADMIN_ONLY_ROUTE).header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk());
    }

    // Un token válido con rol insuficiente es 403, no 401: el token se ha aceptado
    @Test
    void adminRoute_withValidUserToken_returnsForbidden() throws Exception {
        AppUser user = createUser(USER_USERNAME, Role.ROLE_USER);

        mockMvc.perform(get(ADMIN_ONLY_ROUTE).header(HttpHeaders.AUTHORIZATION, bearer(user)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("No tienes permiso para realizar esta acción."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"x", "not-a-jwt", "a.b.c"})
    void adminRoute_withInvalidToken_returnsUnauthorized(String token) throws Exception {
        mockMvc.perform(get(ADMIN_ONLY_ROUTE).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value(UNAUTHENTICATED_MESSAGE));
    }

    // Token bien formado y bien firmado pero caducado (expiración negativa, sin reloj ni sleep)
    @Test
    void adminRoute_withExpiredToken_returnsUnauthorized() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        String expired = new JwtService(jwtSecret, -1_000L).generateToken(admin);

        mockMvc.perform(get(ADMIN_ONLY_ROUTE).header(HttpHeaders.AUTHORIZATION, "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value(UNAUTHENTICATED_MESSAGE));
    }

    @Test
    void adminRoute_withTokenSignedWithForeignKey_returnsUnauthorized() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        String foreign = new JwtService(FOREIGN_SECRET, 3_600_000L).generateToken(admin);

        mockMvc.perform(get(ADMIN_ONLY_ROUTE).header(HttpHeaders.AUTHORIZATION, "Bearer " + foreign))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value(UNAUTHENTICATED_MESSAGE));
    }

    // Un USER cambia el rol de su payload a ADMIN sin volver a firmar: debe ser 401 (ni 200 ni 403)
    @Test
    void adminRoute_withTamperedPayload_returnsUnauthorized() throws Exception {
        AppUser user = createUser(USER_USERNAME, Role.ROLE_USER);
        String[] parts = tokenFor(user).split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
                .replace("ROLE_USER", "ROLE_ADMIN");
        assertThat(payload).contains("ROLE_ADMIN");
        String tampered = parts[0] + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8))
                + "." + parts[2];

        mockMvc.perform(get(ADMIN_ONLY_ROUTE).header(HttpHeaders.AUTHORIZATION, "Bearer " + tampered))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value(UNAUTHENTICATED_MESSAGE));
    }

    // Cabeceras que no son «Bearer <token>»: el filtro las ignora y la petición queda anónima
    @ParameterizedTest
    @ValueSource(strings = {"Bearer", "Basic dXNlcjpwYXNz", "bearer abc"})
    void adminRoute_withAuthorizationHeaderThatIsNotBearer_returnsUnauthorized(String header) throws Exception {
        mockMvc.perform(get(ADMIN_ONLY_ROUTE).header(HttpHeaders.AUTHORIZATION, header))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value(UNAUTHENTICATED_MESSAGE));
    }

    @Test
    void adminRoute_withValidTokenButWithoutBearerPrefix_returnsUnauthorized() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        mockMvc.perform(get(ADMIN_ONLY_ROUTE).header(HttpHeaders.AUTHORIZATION, tokenFor(admin)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value(UNAUTHENTICATED_MESSAGE));
    }

    // Mismo 401 y mismo mensaje que con la contraseña errónea: no se revela qué usuarios existen
    @Test
    void login_whenUserDoesNotExist_returnsUnauthorizedWithSameMessageAsWrongPassword() throws Exception {
        LoginRequestDTO request = new LoginRequestDTO();
        request.setUsername("nobody");
        request.setPassword(DEFAULT_PASSWORD);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value(BAD_CREDENTIALS_MESSAGE));
    }

    @Test
    void login_whenUsernameBlank_returnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"" + DEFAULT_PASSWORD + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("El nombre de usuario es obligatorio."));
    }

    // De extremo a extremo: el token que devuelve el login abre una ruta protegida
    @Test
    void login_thenUseReturnedToken_opensProtectedRoute() throws Exception {
        createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        LoginRequestDTO request = new LoginRequestDTO();
        request.setUsername(ADMIN_USERNAME);
        request.setPassword(DEFAULT_PASSWORD);

        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(body).get("token").asText();

        mockMvc.perform(get(ADMIN_ONLY_ROUTE).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());
    }

}