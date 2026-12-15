package com.managementClub.managementClub.integration;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.managementClub.managementClub.model.dto.PersonRequestDTO;
import com.managementClub.managementClub.model.entity.AppUser;
import com.managementClub.managementClub.model.entity.Person;
import com.managementClub.managementClub.model.entity.ReceiptLine;
import com.managementClub.managementClub.model.enums.MembershipStatus;
import com.managementClub.managementClub.model.enums.MembershipType;
import com.managementClub.managementClub.model.enums.ReceiptLineStatus;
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

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// #116: seguridad de Personas (DOMAIN_SEGURIDAD.md, «Autorización por rol» > «Personas»).
// USER y ENTRENADOR se parametrizan donde sus permisos son iguales. Un 403 solo cuenta si hay un control positivo
// de ADMIN en esta clase (grupo C). Los HEAD se comprueban solo por status (el servlet descarta el cuerpo).
// Quién rechaza un 403 se distingue por el message: filtro (genérico) o Service (propio de cada comprobación).
class PersonSecurityIntegrationTest extends AbstractIntegrationTest {

    private static final String URL = "/api/persons";

    private static final String FILTER_FORBIDDEN_MESSAGE = "No tienes permiso para realizar esta acción.";
    private static final String UNAUTHENTICATED_MESSAGE = "No autenticado. Se requiere un token válido.";
    private static final String OWNERSHIP_FORBIDDEN_MESSAGE = "No tienes permiso para acceder a esta persona.";
    private static final String TYPE_CHANGE_FORBIDDEN_MESSAGE = "No tienes permiso para modificar tu tipo de membresía.";
    private static final String TRAINER_TYPE_FORBIDDEN_MESSAGE = "Un entrenador solo puede dar de alta personas en formación.";
    private static final String PERSON_NOT_FOUND_MESSAGE = "Persona con identificador " + NON_EXISTENT_ID + " no encontrada.";
    private static final String NAME_REQUIRED_MESSAGE = "El nombre es obligatorio.";
    private static final String LAST_NAME_REQUIRED_MESSAGE = "El apellido es obligatorio.";
    private static final String EMAIL_REQUIRED_MESSAGE = "El email es obligatorio.";
    private static final String TYPE_REQUIRED_MESSAGE = "El tipo de socio es obligatorio.";

    private static final String NEW_PERSON_EMAIL = "new.person@test.example";
    private static final int MAX_FILLER_USERS = 5_000;

    // ===================== Escenarios y fuentes de datos =====================

    private static final String GET_LIST = "GET list";
    private static final String HEAD_LIST = "HEAD list";
    private static final String GET_SEARCH = "GET search";
    private static final String HEAD_SEARCH = "HEAD search";
    private static final String PATCH_OTHER = "PATCH status of another person";
    private static final String PATCH_OWN = "PATCH status of own person";
    private static final String PATCH_INVALID_NON_EXISTENT = "PATCH invalid body on non-existent person";

    private static final String EXISTING_OTHER = "existing person of someone else";
    private static final String NON_EXISTENT = "non-existent person";

    private static final String POST_VALID = "valid body";
    private static final String POST_INVALID = "invalid body";

    static Stream<Arguments> userAndTrainerWithFilterScenarios() {
        return Stream.of(Role.ROLE_USER, Role.ROLE_TRAINER).flatMap(role ->
                Stream.of(GET_LIST, HEAD_LIST, GET_SEARCH, HEAD_SEARCH, PATCH_OTHER, PATCH_OWN, PATCH_INVALID_NON_EXISTENT)
                        .map(scenario -> Arguments.of(role, scenario)));
    }

    static Stream<Arguments> userAndTrainerWithTargets() {
        return Stream.of(Role.ROLE_USER, Role.ROLE_TRAINER).flatMap(role ->
                Stream.of(EXISTING_OTHER, NON_EXISTENT).map(target -> Arguments.of(role, target)));
    }

    static Stream<Arguments> userAndTrainerWithOtherTypes() {
        return Stream.of(Role.ROLE_USER, Role.ROLE_TRAINER).flatMap(role ->
                Stream.of(MembershipType.values())
                        .filter(type -> type != MembershipType.FULL_PARTNER) // el tipo de las personas de createUser
                        .map(type -> Arguments.of(role, type)));
    }

    // ===================== A. Sin token: 401 en cada ruta =====================

    private record Route(String label, HttpMethod method, String uri, String body) {
        @Override
        public String toString() {
            return label;
        }
    }

    static Stream<Route> allRoutes() {
        String valid = "{\"name\":\"Ana\",\"lastName\":\"Demo\",\"email\":\"a@test.example\",\"membershipType\":\"FULL_PARTNER\"}";
        return Stream.of(
                new Route("POST create", HttpMethod.POST, URL, valid),
                new Route("GET by id", HttpMethod.GET, URL + "/" + NON_EXISTENT_ID, null),
                new Route("GET search", HttpMethod.GET, URL + "/search?searchText=ana", null),
                new Route("GET list", HttpMethod.GET, URL, null),
                new Route("PUT update", HttpMethod.PUT, URL + "/" + NON_EXISTENT_ID, valid),
                new Route("PATCH status", HttpMethod.PATCH, URL + "/" + NON_EXISTENT_ID + "/status", "{\"membershipStatus\":\"INACTIVE\"}"),
                new Route("HEAD list", HttpMethod.HEAD, URL, null),
                new Route("HEAD search", HttpMethod.HEAD, URL + "/search?searchText=ana", null));
    }

    @ParameterizedTest
    @MethodSource("allRoutes")
    void route_withoutToken_returnsUnauthorized(Route route) throws Exception {
        ResultActions result = mockMvc.perform(build(route.method(), route.uri(), route.body()))
                .andExpect(status().isUnauthorized());

        if (route.method() != HttpMethod.HEAD) {
            expectError(result, 401, "Unauthorized", UNAUTHENTICATED_MESSAGE, route.uri().split("\\?")[0]);
        }
    }

    // ===================== B. Rechazo del filtro =====================

    // El estado en BD no cambia: ninguna de las operaciones llega al Service (ni siquiera con datos propios).
    // El PATCH sobre la propia persona: nadie salvo ADMIN cambia el estado, ni siquiera el suyo.
    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("userAndTrainerWithFilterScenarios")
    void adminOnlyRoute_whenUserOrTrainer_returnsForbiddenFromFilter(Role role, String scenario) throws Exception {
        AppUser caller = createUser("member", role);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);
        String patchBody = "{\"membershipStatus\":\"INACTIVE\"}";

        MockHttpServletRequestBuilder request = switch (scenario) {
            case GET_LIST -> build(HttpMethod.GET, URL, null);
            case HEAD_LIST -> build(HttpMethod.HEAD, URL, null);
            case GET_SEARCH -> build(HttpMethod.GET, URL + "/search?searchText=test", null);
            case HEAD_SEARCH -> build(HttpMethod.HEAD, URL + "/search?searchText=test", null);
            case PATCH_OTHER -> build(HttpMethod.PATCH, URL + "/" + other.getId() + "/status", patchBody);
            case PATCH_OWN -> build(HttpMethod.PATCH, URL + "/" + caller.getPerson().getId() + "/status", patchBody);
            case PATCH_INVALID_NON_EXISTENT -> build(HttpMethod.PATCH, URL + "/" + NON_EXISTENT_ID + "/status", "{}");
            default -> throw new IllegalArgumentException(scenario);
        };

        ResultActions result = mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(caller)))
                .andExpect(status().isForbidden());

        if (!scenario.startsWith("HEAD")) {
            expectError(result, 403, "Forbidden", FILTER_FORBIDDEN_MESSAGE, requestPath(scenario, caller, other));
        }
        assertThat(personRepository.findAll()).allMatch(person -> person.getMembershipStatus() == MembershipStatus.ACTIVE);
    }

    // El filtro actúa antes de @Valid y del Service: 403 con cuerpo válido y con cuerpo inválido
    @ParameterizedTest
    @ValueSource(strings = {POST_VALID, POST_INVALID})
    void createPerson_whenUser_returnsForbiddenFromFilter(String scenario) throws Exception {
        AppUser user = createUser(USER_USERNAME, Role.ROLE_USER);
        long personsBefore = personRepository.count();
        String body = scenario.equals(POST_VALID)
                ? personJson("Ana", "Demo", NEW_PERSON_EMAIL, MembershipType.INITIATION_TRAINING)
                : "{}";

        ResultActions result = mockMvc.perform(build(HttpMethod.POST, URL, body).header(HttpHeaders.AUTHORIZATION, bearer(user)))
                .andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", FILTER_FORBIDDEN_MESSAGE, URL);
        assertThat(personRepository.count()).isEqualTo(personsBefore);
        assertThat(personRepository.findByEmail(NEW_PERSON_EMAIL)).isEmpty();
    }

    // ===================== C. Controles positivos de ADMIN =====================

    @ParameterizedTest
    @EnumSource(MembershipType.class)
    void createPerson_whenAdmin_returnsCreatedAndSavesActivePerson(MembershipType type) throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        mockMvc.perform(build(HttpMethod.POST, URL, personJson("Ana", "Demo", NEW_PERSON_EMAIL, type))
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value(NEW_PERSON_EMAIL))
                .andExpect(jsonPath("$.membershipType").value(type.name()))
                .andExpect(jsonPath("$.membershipStatus").value("ACTIVE"));

        Person saved = personRepository.findByEmail(NEW_PERSON_EMAIL).orElseThrow();
        assertThat(saved.getMembershipType()).isEqualTo(type);
        assertThat(saved.getMembershipStatus()).isEqualTo(MembershipStatus.ACTIVE);
    }

    @Test
    void getPerson_whenAdminReadsOtherPerson_returnsOk() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person other = createPerson("other@test.example", MembershipType.SUBSCRIBED_MEMBER);

        get(admin, URL + "/" + other.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(other.getId()))
                .andExpect(jsonPath("$.email").value("other@test.example"));
    }

    @Test
    void getAllPersons_whenAdmin_returnsOkWithEveryPerson() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        createPerson("other@test.example", MembershipType.FULL_PARTNER);

        get(admin, URL)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void headAllPersons_whenAdmin_returnsOk() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        mockMvc.perform(build(HttpMethod.HEAD, URL, null).header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk());
    }

    @Test
    void searchPersons_whenAdmin_returnsOkWithMatches() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        createPerson("other@test.example", MembershipType.FULL_PARTNER);

        get(admin, URL + "/search?searchText=test person")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void headSearchPersons_whenAdmin_returnsOk() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        mockMvc.perform(build(HttpMethod.HEAD, URL + "/search?searchText=test", null)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk());
    }

    // ADMIN sí puede cambiar el tipo de membresía y queda guardado
    @Test
    void updatePerson_whenAdminChangesOtherPersonTypeAndData_returnsOkAndSaves() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person other = createPerson("other@test.example", MembershipType.INITIATION_TRAINING);

        put(admin, other.getId(), personJson("Nuevo", "Apellido", "other@test.example", MembershipType.SUBSCRIBED_MEMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nuevo"))
                .andExpect(jsonPath("$.membershipType").value("SUBSCRIBED_MEMBER"));

        Person saved = personRepository.findById(other.getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo("Nuevo");
        assertThat(saved.getLastName()).isEqualTo("Apellido");
        assertThat(saved.getMembershipType()).isEqualTo(MembershipType.SUBSCRIBED_MEMBER);
    }

    @ParameterizedTest
    @EnumSource(value = MembershipStatus.class, names = {"INACTIVE", "CANCELLED"})
    void changeMembershipStatus_whenAdmin_returnsOkAndSaves(MembershipStatus newStatus) throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);

        mockMvc.perform(build(HttpMethod.PATCH, URL + "/" + other.getId() + "/status",
                                "{\"membershipStatus\":\"" + newStatus + "\"}")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.membershipStatus").value(newStatus.name()));

        assertThat(personRepository.findById(other.getId()).orElseThrow().getMembershipStatus()).isEqualTo(newStatus);
    }

    // ===================== D. Alta de ENTRENADOR =====================

    @ParameterizedTest
    @EnumSource(value = MembershipType.class, names = {"INITIATION_TRAINING", "PERMANENT_TRAINING"})
    void createPerson_whenTrainerAndTrainingType_returnsCreatedAndSavesActivePerson(MembershipType type) throws Exception {
        AppUser trainer = createUser(TRAINER_USERNAME, Role.ROLE_TRAINER);

        mockMvc.perform(build(HttpMethod.POST, URL, personJson("Ana", "Demo", NEW_PERSON_EMAIL, type))
                        .header(HttpHeaders.AUTHORIZATION, bearer(trainer)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.membershipType").value(type.name()))
                .andExpect(jsonPath("$.membershipStatus").value("ACTIVE"));

        Person saved = personRepository.findByEmail(NEW_PERSON_EMAIL).orElseThrow();
        assertThat(saved.getMembershipType()).isEqualTo(type);
        assertThat(saved.getMembershipStatus()).isEqualTo(MembershipStatus.ACTIVE);
    }

    // DOMAIN_PERSONAS.md, «Alta de personas — curso de iniciación» (líneas 79-80): 1ª cuota 150,00 € con fecha del alta
    // y 2ª cuota 100,00 € un mes después. La fecha del alta no se compara con hoy (el Clock es el del sistema):
    // se comprueba la relación entre las dos.
    @Test
    void createPerson_whenTrainerCreatesInitiationTraining_savesTwoPendingLines() throws Exception {
        AppUser trainer = createUser(TRAINER_USERNAME, Role.ROLE_TRAINER);

        mockMvc.perform(build(HttpMethod.POST, URL,
                                personJson("Ana", "Demo", NEW_PERSON_EMAIL, MembershipType.INITIATION_TRAINING))
                        .header(HttpHeaders.AUTHORIZATION, bearer(trainer)))
                .andExpect(status().isCreated());

        Person saved = personRepository.findByEmail(NEW_PERSON_EMAIL).orElseThrow();
        List<ReceiptLine> lines = receiptLineRepository.findAll().stream()
                .filter(line -> line.getPerson().getId().equals(saved.getId()))
                .sorted(Comparator.comparing(ReceiptLine::getAmount).reversed())
                .toList();

        assertThat(lines).hasSize(2);
        assertThat(lines).allMatch(line -> line.getStatus() == ReceiptLineStatus.PENDING);
        assertThat(lines.get(0).getConcept()).isEqualTo("1ª cuota Iniciación");
        assertThat(lines.get(0).getAmount()).isEqualByComparingTo(new BigDecimal("150.00"));
        assertThat(lines.get(1).getConcept()).isEqualTo("2ª cuota Iniciación");
        assertThat(lines.get(1).getAmount()).isEqualByComparingTo(new BigDecimal("100.00"));
        assertThat(lines.get(1).getDate()).isEqualTo(lines.get(0).getDate().plusMonths(1));
    }

    @ParameterizedTest
    @EnumSource(value = MembershipType.class, names = {"FULL_PARTNER", "SUBSCRIBED_MEMBER"})
    void createPerson_whenTrainerAndNonTrainingType_returnsForbiddenFromService(MembershipType type) throws Exception {
        AppUser trainer = createUser(TRAINER_USERNAME, Role.ROLE_TRAINER);
        long personsBefore = personRepository.count();

        ResultActions result = mockMvc.perform(build(HttpMethod.POST, URL, personJson("Ana", "Demo", NEW_PERSON_EMAIL, type))
                        .header(HttpHeaders.AUTHORIZATION, bearer(trainer)))
                .andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", TRAINER_TYPE_FORBIDDEN_MESSAGE, URL);
        assertThat(personRepository.count()).isEqualTo(personsBefore);
        assertThat(personRepository.findByEmail(NEW_PERSON_EMAIL)).isEmpty();
    }

    // @Valid se ejecuta antes que el Service: 400, no 403
    @Test
    void createPerson_whenTrainerWithInvalidBody_returnsBadRequest() throws Exception {
        AppUser trainer = createUser(TRAINER_USERNAME, Role.ROLE_TRAINER);
        long personsBefore = personRepository.count();

        ResultActions result = mockMvc.perform(build(HttpMethod.POST, URL, "{}")
                        .header(HttpHeaders.AUTHORIZATION, bearer(trainer)))
                .andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", null, URL);
        result.andExpect(jsonPath("$.message", containsString(NAME_REQUIRED_MESSAGE)))
                .andExpect(jsonPath("$.message", containsString(LAST_NAME_REQUIRED_MESSAGE)))
                .andExpect(jsonPath("$.message", containsString(EMAIL_REQUIRED_MESSAGE)))
                .andExpect(jsonPath("$.message", containsString(TYPE_REQUIRED_MESSAGE)));
        assertThat(personRepository.count()).isEqualTo(personsBefore);
    }

    // ===================== E. Propiedad (USER y ENTRENADOR) =====================

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void getPerson_whenOwnPerson_returnsOk(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Long ownId = caller.getPerson().getId();

        get(caller, URL + "/" + ownId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ownId))
                .andExpect(jsonPath("$.email").value("member@test.example"));
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void getPerson_whenOtherExistingPerson_returnsForbiddenFromService(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);

        ResultActions result = get(caller, URL + "/" + other.getId()).andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", OWNERSHIP_FORBIDDEN_MESSAGE, URL + "/" + other.getId());
    }

    // 403 antes que 404: el mismo 403 y el mismo mensaje que con una persona ajena existente
    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void getPerson_whenNonExistentAndUserOrTrainer_returnsForbiddenFromService(Role role) throws Exception {
        AppUser caller = createUser("member", role);

        ResultActions result = get(caller, URL + "/" + NON_EXISTENT_ID).andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", OWNERSHIP_FORBIDDEN_MESSAGE, URL + "/" + NON_EXISTENT_ID);
    }

    @Test
    void getPerson_whenNonExistentAndAdmin_returnsNotFound() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        ResultActions result = get(admin, URL + "/" + NON_EXISTENT_ID).andExpect(status().isNotFound());

        expectError(result, 404, "Not Found", PERSON_NOT_FOUND_MESSAGE, URL + "/" + NON_EXISTENT_ID);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void updatePerson_whenOwnPersonKeepingType_returnsOkAndSaves(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Long ownId = caller.getPerson().getId();

        put(caller, ownId, personJson("Nuevo", "Apellido", "member@test.example", MembershipType.FULL_PARTNER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nuevo"));

        Person saved = personRepository.findById(ownId).orElseThrow();
        assertThat(saved.getName()).isEqualTo("Nuevo");
        assertThat(saved.getLastName()).isEqualTo("Apellido");
        assertThat(saved.getMembershipType()).isEqualTo(MembershipType.FULL_PARTNER);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void updatePerson_whenOtherExistingPerson_returnsForbiddenFromServiceAndSavesNothing(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);

        ResultActions result = put(caller, other.getId(),
                personJson("Nuevo", "Apellido", "other@test.example", MembershipType.FULL_PARTNER))
                .andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", OWNERSHIP_FORBIDDEN_MESSAGE, URL + "/" + other.getId());
        assertThat(personRepository.findById(other.getId()).orElseThrow().getName()).isEqualTo("Test");
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void updatePerson_whenNonExistentAndUserOrTrainer_returnsForbiddenFromService(Role role) throws Exception {
        AppUser caller = createUser("member", role);

        ResultActions result = put(caller, NON_EXISTENT_ID,
                personJson("Nuevo", "Apellido", "x@test.example", MembershipType.FULL_PARTNER))
                .andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", OWNERSHIP_FORBIDDEN_MESSAGE, URL + "/" + NON_EXISTENT_ID);
    }

    @Test
    void updatePerson_whenNonExistentAndAdmin_returnsNotFound() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        ResultActions result = put(admin, NON_EXISTENT_ID,
                personJson("Nuevo", "Apellido", "x@test.example", MembershipType.FULL_PARTNER))
                .andExpect(status().isNotFound());

        expectError(result, 404, "Not Found", PERSON_NOT_FOUND_MESSAGE, URL + "/" + NON_EXISTENT_ID);
    }

    // USER y ENTRENADOR no pueden cambiar su propio tipo de membresía, sea cual sea el nuevo tipo
    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("userAndTrainerWithOtherTypes")
    void updatePerson_whenOwnPersonChangesType_returnsForbiddenFromServiceAndKeepsType(Role role, MembershipType newType) throws Exception {
        AppUser caller = createUser("member", role);
        Long ownId = caller.getPerson().getId();

        ResultActions result = put(caller, ownId, personJson("Nuevo", "Apellido", "member@test.example", newType))
                .andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", TYPE_CHANGE_FORBIDDEN_MESSAGE, URL + "/" + ownId);
        Person saved = personRepository.findById(ownId).orElseThrow();
        assertThat(saved.getMembershipType()).isEqualTo(MembershipType.FULL_PARTNER);
        assertThat(saved.getName()).isEqualTo("Test");
    }

    // CARACTERIZACIÓN: asignación masiva. El cuerpo trae membershipStatus, pero el PUT no lo recoge
    // (DOMAIN_PERSONAS.md, «Modificación»: «la petición no lo incluye»). Que un campo desconocido del JSON se
    // ignore en lugar de dar error lo respalda el comportamiento por defecto de Jackson en Spring Boot, no un documento.
    // USER sobre su propia persona y ADMIN sobre una ajena: el estado guardado no cambia.
    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_ADMIN"})
    void updatePerson_whenBodyContainsMembershipStatus_keepsStoredStatus(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Person target = role == Role.ROLE_USER
                ? caller.getPerson()
                : createPerson("other@test.example", MembershipType.FULL_PARTNER);
        ObjectNode body = objectMapper.valueToTree(personDto("Nuevo", "Apellido", target.getEmail(), MembershipType.FULL_PARTNER));
        body.put("membershipStatus", "CANCELLED");

        put(caller, target.getId(), objectMapper.writeValueAsString(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nuevo"))
                .andExpect(jsonPath("$.membershipStatus").value("ACTIVE"));

        Person saved = personRepository.findById(target.getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo("Nuevo");
        assertThat(saved.getMembershipStatus()).isEqualTo(MembershipStatus.ACTIVE);
    }

    // ===================== F. La propiedad se decide por Person.id, no por AppUser.id =====================

    // Fixture: el id del AppUser del llamante coincide con el id de la persona de OTRO. Si el código comparase
    // AppUser.id con el id pedido, el llamante vería (o modificaría) esa persona ajena y a la vez se le negaría la suya.
    private record CrossedIds(AppUser caller, Person other) {
    }

    private CrossedIds callerWhoseAppUserIdIsTheIdOfAnotherPerson(Role role) {
        // Las secuencias IDENTITY no se reinician con cleanDatabase y siempre hay al menos tantas personas como usuarios.
        // Con la persona ajena creada la primera, el id del AppUser alcanza su id al ir creando usuarios de relleno.
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);
        for (int i = 0; i < MAX_FILLER_USERS; i++) {
            AppUser candidate = createUser("member" + i, role);
            if (candidate.getId().equals(other.getId())) {
                assertThat(candidate.getPerson().getId())
                        .as("precondición: el id de la propia persona no debe coincidir con el id del AppUser")
                        .isNotEqualTo(candidate.getId());
                return new CrossedIds(candidate, other);
            }
            if (candidate.getId() > other.getId()) {
                break;
            }
        }
        throw new AssertionError("No se ha podido preparar un AppUser con el mismo id que la persona ajena " + other.getId());
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void getPerson_whenOtherPersonHasIdOfCallerAppUser_returnsForbiddenFromService(Role role) throws Exception {
        CrossedIds ids = callerWhoseAppUserIdIsTheIdOfAnotherPerson(role);

        ResultActions result = get(ids.caller(), URL + "/" + ids.caller().getId()).andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", OWNERSHIP_FORBIDDEN_MESSAGE, URL + "/" + ids.other().getId());
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void updatePerson_whenOtherPersonHasIdOfCallerAppUser_returnsForbiddenFromServiceAndSavesNothing(Role role) throws Exception {
        CrossedIds ids = callerWhoseAppUserIdIsTheIdOfAnotherPerson(role);

        ResultActions result = put(ids.caller(), ids.caller().getId(),
                personJson("Nuevo", "Apellido", "other@test.example", MembershipType.FULL_PARTNER))
                .andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", OWNERSHIP_FORBIDDEN_MESSAGE, URL + "/" + ids.other().getId());
        assertThat(personRepository.findById(ids.other().getId()).orElseThrow().getName()).isEqualTo("Test");
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void getPerson_whenOwnPersonIdDiffersFromAppUserId_returnsOk(Role role) throws Exception {
        CrossedIds ids = callerWhoseAppUserIdIsTheIdOfAnotherPerson(role);
        Long ownPersonId = ids.caller().getPerson().getId();

        get(ids.caller(), URL + "/" + ownPersonId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ownPersonId));
    }

    // ===================== G. @Valid antes que el Service =====================

    // Un PUT con cuerpo inválido sobre una persona ajena o inexistente responde 400 igual para cualquier id:
    // no revela si la persona existe (DOMAIN_SEGURIDAD.md, mismo criterio que Perros)
    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("userAndTrainerWithTargets")
    void updatePerson_whenUserOrTrainerWithInvalidBody_returnsBadRequestForAnyTarget(Role role, String target) throws Exception {
        AppUser caller = createUser("member", role);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);
        long id = target.equals(EXISTING_OTHER) ? other.getId() : NON_EXISTENT_ID;

        ResultActions result = put(caller, id, personJson("", "Apellido", "other@test.example", MembershipType.FULL_PARTNER))
                .andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", NAME_REQUIRED_MESSAGE, URL + "/" + id);
        assertThat(personRepository.findById(other.getId()).orElseThrow().getName()).isEqualTo("Test");
    }

    // ===================== Helpers =====================

    private ResultActions get(AppUser caller, String uri) throws Exception {
        return mockMvc.perform(build(HttpMethod.GET, uri, null).header(HttpHeaders.AUTHORIZATION, bearer(caller)));
    }

    private ResultActions put(AppUser caller, Long id, String body) throws Exception {
        return mockMvc.perform(build(HttpMethod.PUT, URL + "/" + id, body).header(HttpHeaders.AUTHORIZATION, bearer(caller)));
    }

    private MockHttpServletRequestBuilder build(HttpMethod method, String uri, String body) {
        MockHttpServletRequestBuilder builder = request(method, uri);
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return builder;
    }

    private String requestPath(String scenario, AppUser caller, Person other) {
        return switch (scenario) {
            case GET_LIST, HEAD_LIST -> URL;
            case GET_SEARCH, HEAD_SEARCH -> URL + "/search";
            case PATCH_OTHER -> URL + "/" + other.getId() + "/status";
            case PATCH_OWN -> URL + "/" + caller.getPerson().getId() + "/status";
            case PATCH_INVALID_NON_EXISTENT -> URL + "/" + NON_EXISTENT_ID + "/status";
            default -> throw new IllegalArgumentException(scenario);
        };
    }

    // Formato ErrorResponseDTO. Si message es null, solo se comprueba que exista (se comprueba aparte).
    private void expectError(ResultActions result, int status, String reason, String message, String path) throws Exception {
        result.andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.error").value(reason))
                .andExpect(jsonPath("$.path").value(path))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
        if (message != null) {
            result.andExpect(jsonPath("$.message").value(message));
        } else {
            result.andExpect(jsonPath("$.message").isNotEmpty());
        }
    }

    private PersonRequestDTO personDto(String name, String lastName, String email, MembershipType type) {
        PersonRequestDTO dto = new PersonRequestDTO();
        dto.setName(name);
        dto.setLastName(lastName);
        dto.setTelephone("600000000");
        dto.setEmail(email);
        dto.setMembershipType(type);
        return dto;
    }

    private String personJson(String name, String lastName, String email, MembershipType type) throws Exception {
        return objectMapper.writeValueAsString(personDto(name, lastName, email, type));
    }
}
