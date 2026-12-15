package com.managementClub.managementClub.integration;

import com.managementClub.managementClub.model.dto.OrganizationRequestDTO;
import com.managementClub.managementClub.model.entity.AppUser;
import com.managementClub.managementClub.model.entity.Organization;
import com.managementClub.managementClub.model.enums.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// #115: seguridad y endpoints de Organizaciones (DOMAIN_SEGURIDAD.md, «Autorización por rol» > «Organizaciones»;
// DOMAIN_ORGANIZACIONES.md, «Abreviatura única»). Solo ADMIN crea (POST) y modifica (PUT); no hay «propios datos»,
// así que el único 403 posible es el del filtro. USER y ENTRENADOR se parametrizan porque sus permisos son iguales.
// Un 403 solo cuenta si hay un control positivo de ADMIN en esta clase (grupo C).
// El controller no tiene lecturas: lo que responden los GET es CARACTERIZACIÓN (grupo D).
class OrganizationIntegrationTest extends AbstractIntegrationTest {

    private static final String URL = "/api/organizations";

    private static final String FILTER_FORBIDDEN_MESSAGE = "No tienes permiso para realizar esta acción.";
    private static final String UNAUTHENTICATED_MESSAGE = "No autenticado. Se requiere un token válido.";
    private static final String SHORT_NAME_IN_USE_MESSAGE = "Ya existe una organización con la abreviatura indicada.";
    private static final String ORGANIZATION_NOT_FOUND_MESSAGE = "Organización con identificador " + NON_EXISTENT_ID + " no encontrada.";
    private static final String NAME_REQUIRED_MESSAGE = "El nombre de la organización es obligatorio.";
    private static final String SHORT_NAME_REQUIRED_MESSAGE = "El nombre abreviado de la organización es obligatorio.";
    private static final String NAME_TOO_LONG_MESSAGE = "El nombre de la organización debe tener un máximo de 100 caracteres.";
    private static final String SHORT_NAME_TOO_LONG_MESSAGE = "El nombre abreviado de la organización debe tener un máximo de 20 caracteres.";

    // La organización que ya existe en los tests que la necesitan (el helper la llama «Organización RSCE»)
    private static final String EXISTING_SHORT_NAME = "RSCE";
    private static final String EXISTING_NAME = "Organización RSCE";

    // ===================== Fuentes de datos =====================

    private static final String POST_VALID = "POST valid body";
    private static final String POST_INVALID = "POST invalid body";
    private static final String POST_DUPLICATE_SHORT_NAME = "POST duplicate short name";
    private static final String PUT_EXISTING_VALID = "PUT valid body on existing organization";
    private static final String PUT_EXISTING_INVALID = "PUT invalid body on existing organization";
    private static final String PUT_NON_EXISTENT_VALID = "PUT valid body on non-existent organization";

    static Stream<Arguments> userAndTrainerWithScenarios() {
        return Stream.of(Role.ROLE_USER, Role.ROLE_TRAINER).flatMap(role ->
                Stream.of(POST_VALID, POST_INVALID, POST_DUPLICATE_SHORT_NAME,
                                PUT_EXISTING_VALID, PUT_EXISTING_INVALID, PUT_NON_EXISTENT_VALID)
                        .map(scenario -> Arguments.of(role, scenario)));
    }

    private record Request(HttpMethod method, String uri, String body) {
    }

    private record InvalidBody(String label, String name, String shortName, String expectedMessage) {
        @Override
        public String toString() {
            return label;
        }
    }

    // Cada caso incumple una sola restricción, así que el message es exactamente su texto (sin nombre de campo)
    private static List<InvalidBody> invalidBodies() {
        return List.of(
                new InvalidBody("blank name", " ", "FCAG", NAME_REQUIRED_MESSAGE),
                new InvalidBody("blank short name", "Federación", "", SHORT_NAME_REQUIRED_MESSAGE),
                new InvalidBody("name of 101 characters", "n".repeat(101), "FCAG", NAME_TOO_LONG_MESSAGE),
                new InvalidBody("short name of 21 characters", "Federación", "s".repeat(21), SHORT_NAME_TOO_LONG_MESSAGE));
    }

    static Stream<Arguments> verbsWithInvalidBodies() {
        return Stream.of(HttpMethod.POST, HttpMethod.PUT).flatMap(verb ->
                invalidBodies().stream().map(invalid -> Arguments.of(verb, invalid)));
    }

    // ===================== A. Sin token: 401 en cada ruta =====================

    private record Route(String label, HttpMethod method, String uri, String body) {
        @Override
        public String toString() {
            return label;
        }
    }

    static Stream<Route> allRoutes() {
        String valid = "{\"name\":\"Federación\",\"shortName\":\"FCAG\"}";
        return Stream.of(
                new Route("POST create", HttpMethod.POST, URL, valid),
                new Route("PUT update", HttpMethod.PUT, URL + "/" + NON_EXISTENT_ID, valid),
                new Route("GET collection", HttpMethod.GET, URL, null),
                new Route("GET by id", HttpMethod.GET, URL + "/" + NON_EXISTENT_ID, null));
    }

    @ParameterizedTest
    @MethodSource("allRoutes")
    void route_withoutToken_returnsUnauthorized(Route route) throws Exception {
        ResultActions result = mockMvc.perform(build(route.method(), route.uri(), route.body()))
                .andExpect(status().isUnauthorized());

        expectError(result, 401, "Unauthorized", UNAUTHENTICATED_MESSAGE, route.uri());
    }

    // ===================== B. Rechazo del filtro (USER y ENTRENADOR) =====================

    // El filtro actúa antes de @Valid y del Service: 403 con cuerpo válido, inválido, con abreviatura duplicada
    // (no llega al 409) y con un id inexistente (no llega al 404). No se guarda ni se modifica nada.
    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("userAndTrainerWithScenarios")
    void adminOnlyRoute_whenUserOrTrainer_returnsForbiddenFromFilter(Role role, String scenario) throws Exception {
        AppUser caller = createUser("member", role);
        Organization existing = createOrganization(EXISTING_SHORT_NAME);
        String valid = organizationJson("Nombre nuevo", "NEWORG");

        Request request = switch (scenario) {
            case POST_VALID -> new Request(HttpMethod.POST, URL, valid);
            case POST_INVALID -> new Request(HttpMethod.POST, URL, "{}");
            case POST_DUPLICATE_SHORT_NAME -> new Request(HttpMethod.POST, URL, organizationJson("Otra", EXISTING_SHORT_NAME));
            case PUT_EXISTING_VALID -> new Request(HttpMethod.PUT, URL + "/" + existing.getId(), valid);
            case PUT_EXISTING_INVALID -> new Request(HttpMethod.PUT, URL + "/" + existing.getId(), "{}");
            case PUT_NON_EXISTENT_VALID -> new Request(HttpMethod.PUT, URL + "/" + NON_EXISTENT_ID, valid);
            default -> throw new IllegalArgumentException(scenario);
        };

        ResultActions result = mockMvc.perform(build(request.method(), request.uri(), request.body())
                        .header(HttpHeaders.AUTHORIZATION, bearer(caller)))
                .andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", FILTER_FORBIDDEN_MESSAGE, request.uri());
        assertOnlyExistingOrganizationUnchanged(existing);
    }

    // ===================== C. ADMIN: controles positivos y reglas contra la base real =====================

    @Test
    void createOrganization_whenAdmin_returnsCreatedAndSaves() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        send(admin, HttpMethod.POST, URL, organizationJson("Federación Catalana", "FCAG"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value("Federación Catalana"))
                .andExpect(jsonPath("$.shortName").value("FCAG"));

        Organization saved = organizationRepository.findByShortName("FCAG").orElseThrow();
        assertThat(saved.getName()).isEqualTo("Federación Catalana");
        assertThat(organizationRepository.count()).isEqualTo(1);
    }

    // La modificación se comprueba en la base de datos, no solo en la respuesta
    @Test
    void updateOrganization_whenAdmin_returnsOkAndSavesNewData() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Organization existing = createOrganization(EXISTING_SHORT_NAME);

        send(admin, HttpMethod.PUT, URL + "/" + existing.getId(), organizationJson("Real Sociedad Canina de España", "RSCE2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(existing.getId()))
                .andExpect(jsonPath("$.name").value("Real Sociedad Canina de España"))
                .andExpect(jsonPath("$.shortName").value("RSCE2"));

        Organization saved = organizationRepository.findById(existing.getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo("Real Sociedad Canina de España");
        assertThat(saved.getShortName()).isEqualTo("RSCE2");
        assertThat(organizationRepository.count()).isEqualTo(1);
    }

    // DOMAIN_ORGANIZACIONES.md, «Abreviatura única»: si se mantiene la abreviatura, la organización no choca consigo misma
    @Test
    void updateOrganization_whenAdminKeepsShortName_returnsOkAndSavesNewName() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Organization existing = createOrganization(EXISTING_SHORT_NAME);

        send(admin, HttpMethod.PUT, URL + "/" + existing.getId(), organizationJson("Nombre corregido", EXISTING_SHORT_NAME))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nombre corregido"))
                .andExpect(jsonPath("$.shortName").value(EXISTING_SHORT_NAME));

        Organization saved = organizationRepository.findById(existing.getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo("Nombre corregido");
        assertThat(saved.getShortName()).isEqualTo(EXISTING_SHORT_NAME);
    }

    @Test
    void updateOrganization_whenOrganizationDoesNotExist_returnsNotFound() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        ResultActions result = send(admin, HttpMethod.PUT, URL + "/" + NON_EXISTENT_ID, organizationJson("Nombre", "FCAG"))
                .andExpect(status().isNotFound());

        expectError(result, 404, "Not Found", ORGANIZATION_NOT_FOUND_MESSAGE, URL + "/" + NON_EXISTENT_ID);
        assertThat(organizationRepository.count()).isZero();
    }

    // El 409 sale contra la base real (findByShortName del repositorio)
    @Test
    void createOrganization_whenShortNameAlreadyExists_returnsConflictAndSavesNothing() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Organization existing = createOrganization(EXISTING_SHORT_NAME);

        ResultActions result = send(admin, HttpMethod.POST, URL, organizationJson("Otro nombre", EXISTING_SHORT_NAME))
                .andExpect(status().isConflict());

        expectError(result, 409, "Conflict", SHORT_NAME_IN_USE_MESSAGE, URL);
        assertOnlyExistingOrganizationUnchanged(existing);
    }

    @Test
    void updateOrganization_whenNewShortNameBelongsToAnotherOrganization_returnsConflictAndKeepsOrganization() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        createOrganization("FCAG");
        Organization target = createOrganization(EXISTING_SHORT_NAME);

        ResultActions result = send(admin, HttpMethod.PUT, URL + "/" + target.getId(), organizationJson("Nombre nuevo", "FCAG"))
                .andExpect(status().isConflict());

        expectError(result, 409, "Conflict", SHORT_NAME_IN_USE_MESSAGE, URL + "/" + target.getId());
        Organization saved = organizationRepository.findById(target.getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo(EXISTING_NAME);
        assertThat(saved.getShortName()).isEqualTo(EXISTING_SHORT_NAME);
    }

    // Los máximos exactos (100 y 20 caracteres) son válidos
    @Test
    void createOrganization_whenAdminWithMaximumLengths_returnsCreated() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        String name = "n".repeat(100);
        String shortName = "s".repeat(20);

        send(admin, HttpMethod.POST, URL, organizationJson(name, shortName))
                .andExpect(status().isCreated());

        Organization saved = organizationRepository.findByShortName(shortName).orElseThrow();
        assertThat(saved.getName()).isEqualTo(name);
    }

    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("verbsWithInvalidBodies")
    void saveOrganization_whenAdminWithInvalidBody_returnsBadRequestWithValidationMessageAndSavesNothing(
            HttpMethod verb, InvalidBody invalid) throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Organization existing = createOrganization(EXISTING_SHORT_NAME);
        String uri = verb == HttpMethod.POST ? URL : URL + "/" + existing.getId();

        ResultActions result = send(admin, verb, uri, organizationJson(invalid.name(), invalid.shortName()))
                .andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", invalid.expectedMessage(), uri);
        assertOnlyExistingOrganizationUnchanged(existing);
    }

    // @Valid se ejecuta antes que el Service: 400, no 404
    @Test
    void updateOrganization_whenAdminWithInvalidBodyAndNonExistentId_returnsBadRequest() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        ResultActions result = send(admin, HttpMethod.PUT, URL + "/" + NON_EXISTENT_ID, organizationJson(" ", "FCAG"))
                .andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", NAME_REQUIRED_MESSAGE, URL + "/" + NON_EXISTENT_ID);
    }

    // Recorrido real: el id que devuelve el alta sirve para modificar esa misma organización
    @Test
    void createOrganization_thenUpdateIt_savesBothChanges() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        String response = send(admin, HttpMethod.POST, URL, organizationJson("Federación", "FCAG"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(response).get("id").asLong();

        send(admin, HttpMethod.PUT, URL + "/" + id, organizationJson("Federación Catalana", "FCAG"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.name").value("Federación Catalana"));

        Organization saved = organizationRepository.findById(id).orElseThrow();
        assertThat(saved.getName()).isEqualTo("Federación Catalana");
        assertThat(saved.getShortName()).isEqualTo("FCAG");
        assertThat(organizationRepository.count()).isEqualTo(1);
    }

    // ===================== D. Lecturas: CARACTERIZACIÓN =====================

    // CARACTERIZACIÓN: el controller no tiene ningún GET y DOMAIN_SEGURIDAD.md no dice quién puede leer organizaciones.
    // Hoy responde 405 a cualquier usuario autenticado (no hay matcher de rol para GET). Si algún día se añade un GET,
    // quedaría abierto a cualquier usuario autenticado salvo que se le ponga un matcher: estos tests lo delatarían.
    // Solo se comprueba el status: el 405 lleva el JSON por defecto de Spring Boot, no ErrorResponseDTO (BACKLOG.md).
    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("rolesWithReadRoutes")
    void getOrganizations_whenAuthenticated_returnsMethodNotAllowed(Role role, String route) throws Exception {
        AppUser caller = createUser("member", role);
        Organization existing = createOrganization(EXISTING_SHORT_NAME);
        String uri = route.equals("collection") ? URL : URL + "/" + existing.getId();

        send(caller, HttpMethod.GET, uri, null)
                .andExpect(status().isMethodNotAllowed());
    }

    static Stream<Arguments> rolesWithReadRoutes() {
        return Stream.of(Role.ROLE_ADMIN, Role.ROLE_USER).flatMap(role ->
                Stream.of("collection", "by id").map(route -> Arguments.of(role, route)));
    }

    // ===================== E. Barra final =====================

    // Documentado (DOMAIN_SEGURIDAD.md, BACKLOG.md): una ruta con barra final no existe y responde 404.
    // El matcher del POST es la ruta exacta, así que la barra final no llega al filtro de rol.
    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_ADMIN", "ROLE_USER"})
    void postOrganization_whenTrailingSlash_returnsNotFound(Role role) throws Exception {
        AppUser caller = createUser("member", role);

        send(caller, HttpMethod.POST, URL + "/", organizationJson("Federación", "FCAG"))
                .andExpect(status().isNotFound());

        assertThat(organizationRepository.count()).isZero();
    }

    // CARACTERIZACIÓN: en el PUT, el matcher «/api/organizations/**» sí cubre la ruta con barra final, así que el filtro
    // rechaza a USER con 403 antes de que Spring MVC compruebe que la ruta no existe; ADMIN recibe el 404 de MVC.
    // Ningún documento lo recoge.
    @ParameterizedTest
    @MethodSource("rolesWithTrailingSlashStatus")
    void putOrganization_whenTrailingSlash_returnsFilterForbiddenForUserAndNotFoundForAdmin(Role role, int expectedStatus) throws Exception {
        AppUser caller = createUser("member", role);
        Organization existing = createOrganization(EXISTING_SHORT_NAME);

        send(caller, HttpMethod.PUT, URL + "/" + existing.getId() + "/", organizationJson("Nombre nuevo", "NEWORG"))
                .andExpect(status().is(expectedStatus));

        assertOnlyExistingOrganizationUnchanged(existing);
    }

    static Stream<Arguments> rolesWithTrailingSlashStatus() {
        return Stream.of(Arguments.of(Role.ROLE_USER, 403), Arguments.of(Role.ROLE_ADMIN, 404));
    }

    // ===================== Helpers =====================

    // No se ha creado nada nuevo y la organización que ya existía sigue igual
    private void assertOnlyExistingOrganizationUnchanged(Organization existing) {
        List<Organization> all = organizationRepository.findAll();
        assertThat(all).hasSize(1);
        assertThat(all.get(0).getId()).isEqualTo(existing.getId());
        assertThat(all.get(0).getName()).isEqualTo(EXISTING_NAME);
        assertThat(all.get(0).getShortName()).isEqualTo(EXISTING_SHORT_NAME);
    }

    private ResultActions send(AppUser caller, HttpMethod method, String uri, String body) throws Exception {
        return mockMvc.perform(build(method, uri, body).header(HttpHeaders.AUTHORIZATION, bearer(caller)));
    }

    private MockHttpServletRequestBuilder build(HttpMethod method, String uri, String body) {
        MockHttpServletRequestBuilder builder = request(method, uri);
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return builder;
    }

    // Formato ErrorResponseDTO
    private void expectError(ResultActions result, int status, String reason, String message, String path) throws Exception {
        result.andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.error").value(reason))
                .andExpect(jsonPath("$.message").value(message))
                .andExpect(jsonPath("$.path").value(path))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    private String organizationJson(String name, String shortName) throws Exception {
        return objectMapper.writeValueAsString(new OrganizationRequestDTO(name, shortName));
    }
}
