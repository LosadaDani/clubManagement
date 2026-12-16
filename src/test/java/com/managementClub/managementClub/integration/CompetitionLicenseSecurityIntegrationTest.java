package com.managementClub.managementClub.integration;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.managementClub.managementClub.model.dto.CompetitionLicenseRequestDTO;
import com.managementClub.managementClub.model.dto.CompetitionLicenseUpdateRequestDTO;
import com.managementClub.managementClub.model.entity.AppUser;
import com.managementClub.managementClub.model.entity.CompetitionLicense;
import com.managementClub.managementClub.model.entity.Dog;
import com.managementClub.managementClub.model.entity.Organization;
import com.managementClub.managementClub.model.entity.Person;
import com.managementClub.managementClub.model.enums.MembershipType;
import com.managementClub.managementClub.model.enums.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// #118: seguridad de Licencias (DOMAIN_SEGURIDAD.md, «Autorización por rol» > «Licencias»). USER y ENTRENADOR se
// parametrizan porque sus permisos son iguales. Un 403 solo cuenta si hay un control positivo de ADMIN en esta clase
// (grupo C). Los HEAD se comprueban solo por status (el servlet descarta el cuerpo). Quién rechaza un 403 se distingue
// por el message: filtro (genérico) o Service (propio de cada operación).
// Las fechas son relativas a hoy (/current depende de la fecha real) y ninguna licencia empieza ni termina hoy.
class CompetitionLicenseSecurityIntegrationTest extends AbstractIntegrationTest {

    private static final String URL = "/api/competition-licenses";

    private static final String FILTER_FORBIDDEN_MESSAGE = "No tienes permiso para realizar esta acción.";
    private static final String UNAUTHENTICATED_MESSAGE = "No autenticado. Se requiere un token válido.";
    private static final String CREATE_FORBIDDEN_MESSAGE = "No tienes permiso para crear esta licencia.";
    private static final String VIEW_FORBIDDEN_MESSAGE = "No tienes permiso para acceder a las licencias de este perro.";
    private static final String OVERLAP_MESSAGE =
            "Ya existe una licencia para la misma organización, persona y perro con periodo de vigencia solapado.";
    private static final String ORGANIZATION_NOT_FOUND_MESSAGE = "Organización con identificador " + NON_EXISTENT_ID + " no encontrada.";
    private static final String PERSON_NOT_FOUND_MESSAGE = "Persona con identificador " + NON_EXISTENT_ID + " no encontrada.";
    private static final String DOG_NOT_FOUND_MESSAGE = "Perro con identificador " + NON_EXISTENT_ID + " no encontrado.";
    private static final String LICENSE_NOT_FOUND_MESSAGE = "Licencia con identificador " + NON_EXISTENT_ID + " no encontrada.";
    private static final String NUMBER_REQUIRED_MESSAGE = "El número de licencia es obligatorio.";

    private static final LocalDate TODAY = LocalDate.now();
    // Licencia ya guardada: vigente hoy
    private static final LocalDate START = TODAY.minusDays(100);
    private static final LocalDate END = TODAY.plusDays(100);
    // Periodo que no se solapa con la guardada
    private static final LocalDate NEW_START = TODAY.plusDays(200);
    private static final LocalDate NEW_END = TODAY.plusDays(300);

    private static final String OWN_MICROCHIP = "941000000000001";
    private static final String OTHER_MICROCHIP = "941000000000002";
    private static final String OLD_NUMBER = "LIC-001"; // el que pone createLicense
    private static final String NEW_NUMBER = "LIC-NEW";

    // ===================== Escenarios y fuentes de datos =====================

    private static final String OWN_LICENSE = "own license";
    private static final String OTHER_LICENSE = "license of someone else";
    private static final String MISSING_LICENSE = "non-existent license";
    private static final String INVALID_BODY = "invalid body on own license";

    private static final String PERSON_OTHER = "person of someone else";
    private static final String DOG_OTHER = "dog of someone else";
    private static final String BOTH_OTHER = "person and dog of someone else";
    private static final String PERSON_MISSING = "non-existent person";
    private static final String DOG_MISSING = "non-existent dog";
    private static final String BOTH_MISSING = "non-existent person and dog";

    private static final String EXISTING_OTHER = "existing, of someone else";
    private static final String NON_EXISTENT = "non-existent";

    private static final String ALL = "";
    private static final String CURRENT = "/current";

    private record Route(String label, HttpMethod method, String uri, String body) {
        @Override
        public String toString() {
            return label;
        }
    }

    static Stream<Route> allRoutes() {
        String create = "{\"organizationId\":1,\"personId\":1,\"dogId\":1,\"licenseNumber\":\"L\","
                + "\"startDate\":\"" + NEW_START + "\",\"endDate\":\"" + NEW_END + "\"}";
        String update = "{\"licenseNumber\":\"L\",\"startDate\":\"" + NEW_START + "\",\"endDate\":\"" + NEW_END + "\"}";
        return Stream.of(
                new Route("POST create", HttpMethod.POST, URL, create),
                new Route("GET by dog", HttpMethod.GET, URL + "/dog/" + NON_EXISTENT_ID, null),
                new Route("GET current by dog", HttpMethod.GET, URL + "/dog/" + NON_EXISTENT_ID + CURRENT, null),
                new Route("PUT update", HttpMethod.PUT, URL + "/" + NON_EXISTENT_ID, update));
    }

    private static Stream<Arguments> userAndTrainerWith(String... scenarios) {
        return Stream.of(Role.ROLE_USER, Role.ROLE_TRAINER).flatMap(role ->
                Stream.of(scenarios).map(scenario -> Arguments.of(role, scenario)));
    }

    static Stream<Arguments> userAndTrainerWithPutScenarios() {
        return userAndTrainerWith(OWN_LICENSE, OTHER_LICENSE, MISSING_LICENSE, INVALID_BODY);
    }

    static Stream<Arguments> userAndTrainerWithCreateTargets() {
        return userAndTrainerWith(PERSON_OTHER, DOG_OTHER, BOTH_OTHER, PERSON_MISSING, DOG_MISSING, BOTH_MISSING);
    }

    static Stream<Arguments> userAndTrainerWithQueryTargets() {
        return Stream.of(Role.ROLE_USER, Role.ROLE_TRAINER).flatMap(role ->
                Stream.of(ALL, CURRENT).flatMap(route ->
                        Stream.of(EXISTING_OTHER, NON_EXISTENT).map(target -> Arguments.of(role, route, target))));
    }

    // ===================== A. Sin token: 401 en cada ruta =====================

    @ParameterizedTest
    @MethodSource("allRoutes")
    void route_withoutToken_returnsUnauthorized(Route route) throws Exception {
        ResultActions result = mockMvc.perform(build(route.method(), route.uri(), route.body()))
                .andExpect(status().isUnauthorized());

        expectError(result, 401, "Unauthorized", UNAUTHENTICATED_MESSAGE, route.uri());
    }

    // ===================== B. Corregir: rechazo del filtro (USER y ENTRENADOR) =====================

    // Ni siquiera la licencia propia. El filtro actúa antes de @Valid y de buscar la licencia.
    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("userAndTrainerWithPutScenarios")
    void updateLicense_whenUserOrTrainer_returnsForbiddenFromFilterAndSavesNothing(Role role, String scenario)
            throws Exception {
        AppUser caller = createUser("member", role);
        Organization organization = createOrganization("FCAG");
        CompetitionLicense own = createLicense(organization, createDog(caller.getPerson(), OWN_MICROCHIP), START, END);
        CompetitionLicense other = createLicense(organization, createDog(createOtherPerson(), OTHER_MICROCHIP), START, END);

        long id = switch (scenario) {
            case OWN_LICENSE, INVALID_BODY -> own.getId();
            case OTHER_LICENSE -> other.getId();
            case MISSING_LICENSE -> NON_EXISTENT_ID;
            default -> throw new IllegalArgumentException(scenario);
        };
        String number = scenario.equals(INVALID_BODY) ? "" : NEW_NUMBER;
        String uri = URL + "/" + id;

        ResultActions result = send(caller, HttpMethod.PUT, uri, updateJson(number, NEW_START, NEW_END))
                .andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", FILTER_FORBIDDEN_MESSAGE, uri);
        assertUnchanged(own);
        assertUnchanged(other);
    }

    // ===================== C. ADMIN sobre datos de otra persona =====================

    @Test
    void createLicense_whenAdminForOtherPerson_returnsCreatedAndSaves() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Organization organization = createOrganization("FCAG");
        Person other = createOtherPerson();
        Dog dog = createDog(other, OTHER_MICROCHIP);

        send(admin, HttpMethod.POST, URL, licenseJson(organization.getId(), other.getId(), dog.getId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.person.id").value(other.getId()))
                .andExpect(jsonPath("$.dog.id").value(dog.getId()));

        assertThat(competitionLicenseRepository.count()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {ALL, CURRENT})
    void getLicenses_whenAdminReadsDogOfOtherPerson_returnsOk(String route) throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Dog dog = createDog(createOtherPerson(), OTHER_MICROCHIP);
        CompetitionLicense license = createLicense(createOrganization("FCAG"), dog, START, END);

        send(admin, HttpMethod.GET, dogUri(dog.getId(), route), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(license.getId()));
    }

    @Test
    void updateLicense_whenAdmin_returnsOkAndSaves() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Dog dog = createDog(createOtherPerson(), OTHER_MICROCHIP);
        CompetitionLicense license = createLicense(createOrganization("FCAG"), dog, START, END);

        send(admin, HttpMethod.PUT, URL + "/" + license.getId(), updateJson(NEW_NUMBER, NEW_START, NEW_END))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.licenseNumber").value(NEW_NUMBER));

        assertThat(competitionLicenseRepository.findById(license.getId()).orElseThrow().getLicenseNumber())
                .isEqualTo(NEW_NUMBER);
    }

    // ===================== D. Propios datos (USER y ENTRENADOR) =====================

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void createLicense_whenOwnPersonAndDog_returnsCreatedAndSaves(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Organization organization = createOrganization("FCAG");
        Long ownId = caller.getPerson().getId();
        Dog dog = createDog(caller.getPerson(), OWN_MICROCHIP);

        send(caller, HttpMethod.POST, URL, licenseJson(organization.getId(), ownId, dog.getId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.person.id").value(ownId))
                .andExpect(jsonPath("$.dog.id").value(dog.getId()));

        assertThat(competitionLicenseRepository.count()).isEqualTo(1);
    }

    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("userAndTrainerWithQueryRoutes")
    void getLicenses_whenOwnDog_returnsOwnLicensesOnly(Role role, String route) throws Exception {
        AppUser caller = createUser("member", role);
        Organization organization = createOrganization("FCAG");
        Dog dog = createDog(caller.getPerson(), OWN_MICROCHIP);
        CompetitionLicense own = createLicense(organization, dog, START, END);
        createLicense(organization, createDog(createOtherPerson(), OTHER_MICROCHIP), START, END);

        send(caller, HttpMethod.GET, dogUri(dog.getId(), route), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(own.getId()));
    }

    static Stream<Arguments> userAndTrainerWithQueryRoutes() {
        return userAndTrainerWith(ALL, CURRENT);
    }

    // Con datos propios se pasa la seguridad y se llega a las reglas de negocio: solapamiento contra la base real
    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void createLicense_whenOwnDataAndOverlappingPeriod_returnsConflictAndSavesNothing(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Organization organization = createOrganization("FCAG");
        Dog dog = createDog(caller.getPerson(), OWN_MICROCHIP);
        createLicense(organization, dog, START, END);
        ObjectNode body = licenseNode(organization.getId(), caller.getPerson().getId(), dog.getId());
        body.put("startDate", TODAY.plusDays(50).toString());
        body.put("endDate", TODAY.plusDays(150).toString());

        ResultActions result = send(caller, HttpMethod.POST, URL, body.toString()).andExpect(status().isConflict());

        expectError(result, 409, "Conflict", OVERLAP_MESSAGE, URL);
        assertThat(competitionLicenseRepository.count()).isEqualTo(1);
    }

    // ===================== E. Ajeno o inexistente: 403 del Service, antes que la existencia =====================

    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("userAndTrainerWithCreateTargets")
    void createLicense_whenPersonOrDogNotOwn_returnsForbiddenFromServiceAndSavesNothing(Role role, String target)
            throws Exception {
        AppUser caller = createUser("member", role);
        Organization organization = createOrganization("FCAG");
        Long ownPersonId = caller.getPerson().getId();
        Long ownDogId = createDog(caller.getPerson(), OWN_MICROCHIP).getId();
        Person other = createOtherPerson();
        Long otherPersonId = other.getId();
        Long otherDogId = createDog(other, OTHER_MICROCHIP).getId();

        long personId = switch (target) {
            case PERSON_OTHER, BOTH_OTHER -> otherPersonId;
            case PERSON_MISSING, BOTH_MISSING -> NON_EXISTENT_ID;
            default -> ownPersonId;
        };
        long dogId = switch (target) {
            case DOG_OTHER, BOTH_OTHER -> otherDogId;
            case DOG_MISSING, BOTH_MISSING -> NON_EXISTENT_ID;
            default -> ownDogId;
        };

        ResultActions result = send(caller, HttpMethod.POST, URL, licenseJson(organization.getId(), personId, dogId))
                .andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", CREATE_FORBIDDEN_MESSAGE, URL);
        assertThat(competitionLicenseRepository.count()).isZero();
    }

    @ParameterizedTest(name = "{0} - dog{1} - {2}")
    @MethodSource("userAndTrainerWithQueryTargets")
    void getLicenses_whenNotOwnDog_returnsForbiddenFromService(Role role, String route, String target) throws Exception {
        AppUser caller = createUser("member", role);
        Dog other = createDog(createOtherPerson(), OTHER_MICROCHIP);
        createLicense(createOrganization("FCAG"), other, START, END);
        String uri = dogUri(target.equals(EXISTING_OTHER) ? other.getId() : NON_EXISTENT_ID, route);

        ResultActions result = send(caller, HttpMethod.GET, uri, null).andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", VIEW_FORBIDDEN_MESSAGE, uri);
    }

    // El permiso se comprueba antes que la organización: no se revela si existe
    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void createLicense_whenDogNotOwnAndOrganizationMissing_returnsForbiddenFromService(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Dog other = createDog(createOtherPerson(), OTHER_MICROCHIP);

        ResultActions result = send(caller, HttpMethod.POST, URL,
                licenseJson(NON_EXISTENT_ID, caller.getPerson().getId(), other.getId()))
                .andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", CREATE_FORBIDDEN_MESSAGE, URL);
    }

    // Los HEAD de las consultas no tienen matcher: llegan al Service
    @ParameterizedTest
    @ValueSource(strings = {ALL, CURRENT})
    void headLicenses_whenNotOwnDog_returnsForbidden(String route) throws Exception {
        AppUser user = createUser(USER_USERNAME, Role.ROLE_USER);
        Dog other = createDog(createOtherPerson(), OTHER_MICROCHIP);

        send(user, HttpMethod.HEAD, dogUri(other.getId(), route), null).andExpect(status().isForbidden());
    }

    // ===================== F. 404 =====================

    private static final String MISSING_ORGANIZATION = "organization";
    private static final String MISSING_PERSON = "person";
    private static final String MISSING_DOG = "dog";

    // Persona y perro inexistentes solo dan 404 a ADMIN
    @ParameterizedTest
    @ValueSource(strings = {MISSING_ORGANIZATION, MISSING_PERSON, MISSING_DOG})
    void createLicense_whenAdminAndResourceDoesNotExist_returnsNotFound(String missing) throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Organization organization = createOrganization("FCAG");
        Person other = createOtherPerson();
        Dog dog = createDog(other, OTHER_MICROCHIP);

        String body = licenseJson(
                missing.equals(MISSING_ORGANIZATION) ? NON_EXISTENT_ID : organization.getId(),
                missing.equals(MISSING_PERSON) ? NON_EXISTENT_ID : other.getId(),
                missing.equals(MISSING_DOG) ? NON_EXISTENT_ID : dog.getId());
        String message = switch (missing) {
            case MISSING_ORGANIZATION -> ORGANIZATION_NOT_FOUND_MESSAGE;
            case MISSING_PERSON -> PERSON_NOT_FOUND_MESSAGE;
            default -> DOG_NOT_FOUND_MESSAGE;
        };

        ResultActions result = send(admin, HttpMethod.POST, URL, body).andExpect(status().isNotFound());

        expectError(result, 404, "Not Found", message, URL);
        assertThat(competitionLicenseRepository.count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {ALL, CURRENT})
    void getLicenses_whenAdminAndDogDoesNotExist_returnsNotFound(String route) throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        String uri = dogUri(NON_EXISTENT_ID, route);

        ResultActions result = send(admin, HttpMethod.GET, uri, null).andExpect(status().isNotFound());

        expectError(result, 404, "Not Found", DOG_NOT_FOUND_MESSAGE, uri);
    }

    @Test
    void updateLicense_whenAdminAndLicenseDoesNotExist_returnsNotFound() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        String uri = URL + "/" + NON_EXISTENT_ID;

        ResultActions result = send(admin, HttpMethod.PUT, uri, updateJson(NEW_NUMBER, NEW_START, NEW_END))
                .andExpect(status().isNotFound());

        expectError(result, 404, "Not Found", LICENSE_NOT_FOUND_MESSAGE, uri);
    }

    // La organización no es un dato propio: su 404 lo reciben todos
    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void createLicense_whenOwnDataAndOrganizationMissing_returnsNotFound(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Dog dog = createDog(caller.getPerson(), OWN_MICROCHIP);

        ResultActions result = send(caller, HttpMethod.POST, URL,
                licenseJson(NON_EXISTENT_ID, caller.getPerson().getId(), dog.getId()))
                .andExpect(status().isNotFound());

        expectError(result, 404, "Not Found", ORGANIZATION_NOT_FOUND_MESSAGE, URL);
        assertThat(competitionLicenseRepository.count()).isZero();
    }

    // ===================== G. @Valid va antes que el Service =====================

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void createLicense_whenInvalidBodyForOtherPersonAndDog_returnsBadRequestAndSavesNothing(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Organization organization = createOrganization("FCAG");
        Person other = createOtherPerson();
        Dog dog = createDog(other, OTHER_MICROCHIP);
        ObjectNode body = licenseNode(organization.getId(), other.getId(), dog.getId());
        body.put("licenseNumber", "");

        ResultActions result = send(caller, HttpMethod.POST, URL, body.toString()).andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", NUMBER_REQUIRED_MESSAGE, URL);
        assertThat(competitionLicenseRepository.count()).isZero();
    }

    // ===================== H. La propiedad se decide por Person.id, no por AppUser.id =====================

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void createLicense_whenPersonHasIdOfCallerAppUser_returnsForbiddenFromService(Role role) throws Exception {
        CrossedUser ids = createCallerWithCrossedIds(role);
        Organization organization = createOrganization("FCAG");
        Dog other = createDog(ids.other(), OTHER_MICROCHIP);

        ResultActions result = send(ids.caller(), HttpMethod.POST, URL,
                licenseJson(organization.getId(), ids.other().getId(), other.getId()))
                .andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", CREATE_FORBIDDEN_MESSAGE, URL);
        assertThat(competitionLicenseRepository.count()).isZero();
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void createLicense_whenOwnPersonIdDiffersFromAppUserId_returnsCreated(Role role) throws Exception {
        CrossedUser ids = createCallerWithCrossedIds(role);
        Organization organization = createOrganization("FCAG");
        Dog own = createDog(ids.caller().getPerson(), OWN_MICROCHIP);

        send(ids.caller(), HttpMethod.POST, URL,
                licenseJson(organization.getId(), ids.caller().getPerson().getId(), own.getId()))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest(name = "{0} - dog{1}")
    @MethodSource("userAndTrainerWithQueryRoutes")
    void getLicenses_whenDogOwnerHasIdOfCallerAppUser_returnsForbiddenFromService(Role role, String route) throws Exception {
        CrossedUser ids = createCallerWithCrossedIds(role);
        Dog other = createDog(ids.other(), OTHER_MICROCHIP);
        String uri = dogUri(other.getId(), route);

        ResultActions result = send(ids.caller(), HttpMethod.GET, uri, null).andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", VIEW_FORBIDDEN_MESSAGE, uri);
    }

    @ParameterizedTest(name = "{0} - dog{1}")
    @MethodSource("userAndTrainerWithQueryRoutes")
    void getLicenses_whenOwnPersonIdDiffersFromAppUserId_returnsOk(Role role, String route) throws Exception {
        CrossedUser ids = createCallerWithCrossedIds(role);
        Dog own = createDog(ids.caller().getPerson(), OWN_MICROCHIP);
        CompetitionLicense license = createLicense(createOrganization("FCAG"), own, START, END);

        send(ids.caller(), HttpMethod.GET, dogUri(own.getId(), route), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(license.getId()));
    }

    // ===================== Helpers =====================

    private Person createOtherPerson() {
        return createPerson("other@test.example", MembershipType.FULL_PARTNER);
    }

    private void assertUnchanged(CompetitionLicense license) {
        CompetitionLicense saved = competitionLicenseRepository.findById(license.getId()).orElseThrow();
        assertThat(saved.getLicenseNumber()).isEqualTo(OLD_NUMBER);
        assertThat(saved.getStartDate()).isEqualTo(license.getStartDate());
        assertThat(saved.getEndDate()).isEqualTo(license.getEndDate());
    }

    private static String dogUri(long dogId, String route) {
        return URL + "/dog/" + dogId + route;
    }

    // Alta de una licencia con el periodo NEW_START - NEW_END
    private ObjectNode licenseNode(long organizationId, long personId, long dogId) {
        CompetitionLicenseRequestDTO dto = new CompetitionLicenseRequestDTO();
        dto.setOrganizationId(organizationId);
        dto.setPersonId(personId);
        dto.setDogId(dogId);
        dto.setLicenseNumber(NEW_NUMBER);
        dto.setStartDate(NEW_START);
        dto.setEndDate(NEW_END);
        return objectMapper.valueToTree(dto);
    }

    private String licenseJson(long organizationId, long personId, long dogId) {
        return licenseNode(organizationId, personId, dogId).toString();
    }

    private String updateJson(String licenseNumber, LocalDate startDate, LocalDate endDate) {
        CompetitionLicenseUpdateRequestDTO dto = new CompetitionLicenseUpdateRequestDTO();
        dto.setLicenseNumber(licenseNumber);
        dto.setStartDate(startDate);
        dto.setEndDate(endDate);
        return objectMapper.valueToTree(dto).toString();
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
}
