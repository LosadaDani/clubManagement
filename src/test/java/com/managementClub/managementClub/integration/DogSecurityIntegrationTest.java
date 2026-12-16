package com.managementClub.managementClub.integration;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.managementClub.managementClub.model.dto.DogRequestDTO;
import com.managementClub.managementClub.model.entity.AppUser;
import com.managementClub.managementClub.model.entity.Dog;
import com.managementClub.managementClub.model.entity.Person;
import com.managementClub.managementClub.model.enums.DogSex;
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

// #117: seguridad de Perros (DOMAIN_SEGURIDAD.md, «Autorización por rol» > «Perros»). USER y ENTRENADOR se
// parametrizan porque sus permisos son iguales. Un 403 solo cuenta si hay un control positivo de ADMIN en esta clase
// (grupos C y D). Los HEAD se comprueban solo por status (el servlet descarta el cuerpo). Quién rechaza un 403 se
// distingue por el message: filtro (genérico) o Service (propio de cada operación).
class DogSecurityIntegrationTest extends AbstractIntegrationTest {

    private static final String URL = "/api/dogs";

    private static final String FILTER_FORBIDDEN_MESSAGE = "No tienes permiso para realizar esta acción.";
    private static final String UNAUTHENTICATED_MESSAGE = "No autenticado. Se requiere un token válido.";
    private static final String CREATE_FORBIDDEN_MESSAGE = "No tienes permiso para crear perros para esta persona.";
    private static final String VIEW_FORBIDDEN_MESSAGE = "No tienes permiso para ver este perro.";
    private static final String PERSON_DOGS_FORBIDDEN_MESSAGE = "No tienes permiso para ver los perros de esta persona.";
    private static final String UPDATE_FORBIDDEN_MESSAGE = "No tienes permiso para modificar este perro.";
    private static final String PERSON_NOT_FOUND_MESSAGE = "Persona con identificador " + NON_EXISTENT_ID + " no encontrada.";
    private static final String DOG_NOT_FOUND_MESSAGE = "Perro con identificador " + NON_EXISTENT_ID + " no encontrado.";
    private static final String NAME_REQUIRED_MESSAGE = "El nombre es obligatorio.";
    private static final String MICROCHIP_FORMAT_MESSAGE = "El microchip debe tener exactamente 15 dígitos.";
    private static final String OWNER_REQUIRED_MESSAGE = "El propietario es obligatorio.";
    private static final String UNREADABLE_BODY_MESSAGE = "El cuerpo de la petición no es válido o está mal formado.";

    private static final LocalDate BIRTH_DATE = LocalDate.of(2020, 1, 1);
    private static final String OWN_MICROCHIP = "941000000000001";
    private static final String OTHER_MICROCHIP = "941000000000002";
    private static final String NEW_MICROCHIP = "941000000000003";
    private static final String UNKNOWN_MICROCHIP = "941000000000009";
    private static final String OWN_PEDIGREE = "PED-OWN";
    private static final String OTHER_PEDIGREE = "PED-OTHER";
    private static final String NEW_PEDIGREE = "PED-NEW";

    // ===================== Escenarios y fuentes de datos =====================

    private static final String GET_LIST = "GET list";
    private static final String HEAD_LIST = "HEAD list";
    private static final String GET_NAME = "GET by name (own dog)";
    private static final String HEAD_NAME = "HEAD by name (own dog)";
    private static final String GET_OWN_MICROCHIP = "GET by microchip (own dog)";
    private static final String HEAD_OWN_MICROCHIP = "HEAD by microchip (own dog)";
    private static final String GET_OTHER_MICROCHIP = "GET by microchip (dog of someone else)";
    private static final String GET_UNKNOWN_MICROCHIP = "GET by microchip (unknown)";

    private static final String EXISTING_OTHER = "existing, of someone else";
    private static final String NON_EXISTENT = "non-existent";

    private record Route(String label, HttpMethod method, String uri, String body) {
        @Override
        public String toString() {
            return label;
        }
    }

    static Stream<Route> allRoutes() {
        String valid = "{\"name\":\"Rex\",\"birthDate\":\"2020-01-01\",\"microchip\":\"" + NEW_MICROCHIP + "\",\"ownerId\":1}";
        return Stream.of(
                new Route("POST create", HttpMethod.POST, URL, valid),
                new Route("GET by id", HttpMethod.GET, URL + "/" + NON_EXISTENT_ID, null),
                new Route("GET by person", HttpMethod.GET, URL + "/person/" + NON_EXISTENT_ID, null),
                new Route("GET by microchip", HttpMethod.GET, URL + "/microchip/" + UNKNOWN_MICROCHIP, null),
                new Route("GET by name", HttpMethod.GET, URL + "/name/rex", null),
                new Route("GET list", HttpMethod.GET, URL, null),
                new Route("PUT update", HttpMethod.PUT, URL + "/" + NON_EXISTENT_ID, valid),
                new Route("HEAD list", HttpMethod.HEAD, URL, null),
                new Route("HEAD by name", HttpMethod.HEAD, URL + "/name/rex", null),
                new Route("HEAD by microchip", HttpMethod.HEAD, URL + "/microchip/" + UNKNOWN_MICROCHIP, null));
    }

    static Stream<Arguments> userAndTrainerWithFilterScenarios() {
        return Stream.of(Role.ROLE_USER, Role.ROLE_TRAINER).flatMap(role ->
                Stream.of(GET_LIST, HEAD_LIST, GET_NAME, HEAD_NAME, GET_OWN_MICROCHIP, HEAD_OWN_MICROCHIP,
                                GET_OTHER_MICROCHIP, GET_UNKNOWN_MICROCHIP)
                        .map(scenario -> Arguments.of(role, scenario)));
    }

    static Stream<Arguments> userAndTrainerWithTargets() {
        return Stream.of(Role.ROLE_USER, Role.ROLE_TRAINER).flatMap(role ->
                Stream.of(EXISTING_OTHER, NON_EXISTENT).map(target -> Arguments.of(role, target)));
    }

    static Stream<Arguments> userAndTrainerWithHeadRoutes() {
        return Stream.of(Role.ROLE_USER, Role.ROLE_TRAINER).flatMap(role ->
                Stream.of("by id", "by person").map(route -> Arguments.of(role, route)));
    }

    // ===================== A. Sin token: 401 en cada ruta =====================

    @ParameterizedTest
    @MethodSource("allRoutes")
    void route_withoutToken_returnsUnauthorized(Route route) throws Exception {
        ResultActions result = mockMvc.perform(build(route.method(), route.uri(), route.body()))
                .andExpect(status().isUnauthorized());

        if (route.method() != HttpMethod.HEAD) {
            expectError(result, 401, "Unauthorized", UNAUTHENTICATED_MESSAGE, route.uri());
        }
    }

    // ===================== B. Rechazo del filtro (USER y ENTRENADOR) =====================

    // La regla es por rol, no por propiedad: tampoco con un perro propio. Y el filtro actúa antes de buscar el perro.
    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("userAndTrainerWithFilterScenarios")
    void adminOnlyRoute_whenUserOrTrainer_returnsForbiddenFromFilter(Role role, String scenario) throws Exception {
        AppUser caller = createUser("member", role);
        saveDog(caller.getPerson(), OWN_MICROCHIP, OWN_PEDIGREE);
        saveDog(createOtherPerson(), OTHER_MICROCHIP, OTHER_PEDIGREE);

        HttpMethod method = scenario.startsWith("HEAD") ? HttpMethod.HEAD : HttpMethod.GET;
        String uri = switch (scenario) {
            case GET_LIST, HEAD_LIST -> URL;
            case GET_NAME, HEAD_NAME -> URL + "/name/Rex";
            case GET_OWN_MICROCHIP, HEAD_OWN_MICROCHIP -> URL + "/microchip/" + OWN_MICROCHIP;
            case GET_OTHER_MICROCHIP -> URL + "/microchip/" + OTHER_MICROCHIP;
            case GET_UNKNOWN_MICROCHIP -> URL + "/microchip/" + UNKNOWN_MICROCHIP;
            default -> throw new IllegalArgumentException(scenario);
        };

        ResultActions result = send(caller, method, uri, null).andExpect(status().isForbidden());

        if (method != HttpMethod.HEAD) {
            expectError(result, 403, "Forbidden", FILTER_FORBIDDEN_MESSAGE, uri);
        }
    }

    // ===================== C. ADMIN en las rutas de solo ADMIN =====================

    @Test
    void getAllDogs_whenAdmin_returnsOkWithEveryDog() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        saveDog(admin.getPerson(), OWN_MICROCHIP, OWN_PEDIGREE);
        saveDog(createOtherPerson(), OTHER_MICROCHIP, OTHER_PEDIGREE);

        send(admin, HttpMethod.GET, URL, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void getDogByName_whenAdmin_returnsOkWithDogsOfAnyOwner() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Dog dog = saveDog(createOtherPerson(), OTHER_MICROCHIP, OTHER_PEDIGREE);

        send(admin, HttpMethod.GET, URL + "/name/Rex", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(dog.getId()));
    }

    @Test
    void getDogByMicrochip_whenAdmin_returnsOkWithDogOfAnyOwner() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person other = createOtherPerson();
        Dog dog = saveDog(other, OTHER_MICROCHIP, OTHER_PEDIGREE);

        send(admin, HttpMethod.GET, URL + "/microchip/" + OTHER_MICROCHIP, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(dog.getId()))
                .andExpect(jsonPath("$.owner.id").value(other.getId()));
    }

    @ParameterizedTest
    @ValueSource(strings = {URL, URL + "/name/Rex", URL + "/microchip/" + OTHER_MICROCHIP})
    void headAdminOnlyRoute_whenAdmin_returnsOk(String uri) throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        saveDog(createOtherPerson(), OTHER_MICROCHIP, OTHER_PEDIGREE);

        send(admin, HttpMethod.HEAD, uri, null).andExpect(status().isOk());
    }

    // ===================== D. ADMIN sobre datos de otra persona =====================

    @Test
    void createDog_whenAdminForOtherPerson_returnsCreatedAndSaves() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person other = createOtherPerson();

        send(admin, HttpMethod.POST, URL, dogJson(NEW_MICROCHIP, NEW_PEDIGREE, other.getId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.owner.id").value(other.getId()));

        assertThat(dogRepository.findByMicrochip(NEW_MICROCHIP).orElseThrow().getOwner().getId()).isEqualTo(other.getId());
    }

    @Test
    void getDog_whenAdminReadsDogOfOtherPerson_returnsOk() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Dog dog = saveDog(createOtherPerson(), OTHER_MICROCHIP, OTHER_PEDIGREE);

        send(admin, HttpMethod.GET, URL + "/" + dog.getId(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(dog.getId()))
                .andExpect(jsonPath("$.microchip").value(OTHER_MICROCHIP));
    }

    @Test
    void getDogsByPersonId_whenAdminReadsOtherPerson_returnsOk() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person other = createOtherPerson();
        Dog dog = saveDog(other, OTHER_MICROCHIP, OTHER_PEDIGREE);

        send(admin, HttpMethod.GET, URL + "/person/" + other.getId(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(dog.getId()));
    }

    @Test
    void updateDog_whenAdminUpdatesDogOfOtherPerson_returnsOkAndSaves() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person other = createOtherPerson();
        Dog dog = saveDog(other, OTHER_MICROCHIP, OTHER_PEDIGREE);

        send(admin, HttpMethod.PUT, URL + "/" + dog.getId(), dogJson(OTHER_MICROCHIP, OTHER_PEDIGREE, other.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nuevo"));

        assertThat(dogRepository.findById(dog.getId()).orElseThrow().getName()).isEqualTo("Nuevo");
    }

    // ===================== E. Propios datos (USER y ENTRENADOR) =====================

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void createDog_whenOwnPerson_returnsCreatedAndSaves(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Long ownId = caller.getPerson().getId();

        send(caller, HttpMethod.POST, URL, dogJson(NEW_MICROCHIP, NEW_PEDIGREE, ownId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.owner.id").value(ownId));

        assertThat(dogRepository.findByMicrochip(NEW_MICROCHIP).orElseThrow().getOwner().getId()).isEqualTo(ownId);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void getDog_whenOwnDog_returnsOk(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Dog dog = saveDog(caller.getPerson(), OWN_MICROCHIP, OWN_PEDIGREE);

        send(caller, HttpMethod.GET, URL + "/" + dog.getId(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(dog.getId()))
                .andExpect(jsonPath("$.owner.id").value(caller.getPerson().getId()));
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void getDogsByPersonId_whenOwnPerson_returnsOwnDogsOnly(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Dog own = saveDog(caller.getPerson(), OWN_MICROCHIP, OWN_PEDIGREE);
        saveDog(createOtherPerson(), OTHER_MICROCHIP, OTHER_PEDIGREE);

        send(caller, HttpMethod.GET, URL + "/person/" + caller.getPerson().getId(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(own.getId()));
    }

    // Conserva su microchip y su pedigree: no debe chocar consigo mismo
    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void updateDog_whenOwnDog_returnsOkAndSaves(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Dog dog = saveDog(caller.getPerson(), OWN_MICROCHIP, OWN_PEDIGREE);

        send(caller, HttpMethod.PUT, URL + "/" + dog.getId(),
                dogJson(OWN_MICROCHIP, OWN_PEDIGREE, caller.getPerson().getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nuevo"));

        assertThat(dogRepository.findById(dog.getId()).orElseThrow().getName()).isEqualTo("Nuevo");
    }

    // ===================== F. Ajeno o inexistente: 403 del Service, antes que la existencia =====================

    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("userAndTrainerWithTargets")
    void createDog_whenOwnerIsNotOwnPerson_returnsForbiddenFromServiceAndSavesNothing(Role role, String target) throws Exception {
        AppUser caller = createUser("member", role);
        long ownerId = target.equals(EXISTING_OTHER) ? createOtherPerson().getId() : NON_EXISTENT_ID;

        ResultActions result = send(caller, HttpMethod.POST, URL, dogJson(NEW_MICROCHIP, NEW_PEDIGREE, ownerId))
                .andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", CREATE_FORBIDDEN_MESSAGE, URL);
        assertThat(dogRepository.count()).isZero();
    }

    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("userAndTrainerWithTargets")
    void getDog_whenNotOwnDog_returnsForbiddenFromService(Role role, String target) throws Exception {
        AppUser caller = createUser("member", role);
        Dog other = saveDog(createOtherPerson(), OTHER_MICROCHIP, OTHER_PEDIGREE);
        String uri = URL + "/" + (target.equals(EXISTING_OTHER) ? other.getId() : NON_EXISTENT_ID);

        ResultActions result = send(caller, HttpMethod.GET, uri, null).andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", VIEW_FORBIDDEN_MESSAGE, uri);
    }

    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("userAndTrainerWithTargets")
    void getDogsByPersonId_whenNotOwnPerson_returnsForbiddenFromService(Role role, String target) throws Exception {
        AppUser caller = createUser("member", role);
        long personId = target.equals(EXISTING_OTHER) ? createOtherPerson().getId() : NON_EXISTENT_ID;
        String uri = URL + "/person/" + personId;

        ResultActions result = send(caller, HttpMethod.GET, uri, null).andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", PERSON_DOGS_FORBIDDEN_MESSAGE, uri);
    }

    // El cuerpo lleva como ownerId la persona del llamante: el permiso se decide por el dueño actual, no por el cuerpo
    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("userAndTrainerWithTargets")
    void updateDog_whenNotOwnDog_returnsForbiddenFromServiceAndSavesNothing(Role role, String target) throws Exception {
        AppUser caller = createUser("member", role);
        Person owner = createOtherPerson();
        Dog other = saveDog(owner, OTHER_MICROCHIP, OTHER_PEDIGREE);
        String uri = URL + "/" + (target.equals(EXISTING_OTHER) ? other.getId() : NON_EXISTENT_ID);

        ResultActions result = send(caller, HttpMethod.PUT, uri,
                dogJson(NEW_MICROCHIP, NEW_PEDIGREE, caller.getPerson().getId()))
                .andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", UPDATE_FORBIDDEN_MESSAGE, uri);
        assertUnchanged(other, owner);
    }

    // Los HEAD de estas dos rutas no tienen matcher: llegan al Service
    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("userAndTrainerWithHeadRoutes")
    void headRoute_whenNotOwnData_returnsForbidden(Role role, String route) throws Exception {
        AppUser caller = createUser("member", role);
        Person owner = createOtherPerson();
        Dog other = saveDog(owner, OTHER_MICROCHIP, OTHER_PEDIGREE);
        String uri = route.equals("by id") ? URL + "/" + other.getId() : URL + "/person/" + owner.getId();

        send(caller, HttpMethod.HEAD, uri, null).andExpect(status().isForbidden());
    }

    // ===================== G. El 404 solo lo recibe ADMIN =====================

    @Test
    void createDog_whenAdminAndOwnerDoesNotExist_returnsNotFound() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        ResultActions result = send(admin, HttpMethod.POST, URL, dogJson(NEW_MICROCHIP, NEW_PEDIGREE, NON_EXISTENT_ID))
                .andExpect(status().isNotFound());

        expectError(result, 404, "Not Found", PERSON_NOT_FOUND_MESSAGE, URL);
        assertThat(dogRepository.count()).isZero();
    }

    @Test
    void getDog_whenAdminAndDogDoesNotExist_returnsNotFound() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        String uri = URL + "/" + NON_EXISTENT_ID;

        ResultActions result = send(admin, HttpMethod.GET, uri, null).andExpect(status().isNotFound());

        expectError(result, 404, "Not Found", DOG_NOT_FOUND_MESSAGE, uri);
    }

    @Test
    void getDogsByPersonId_whenAdminAndPersonDoesNotExist_returnsNotFound() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        String uri = URL + "/person/" + NON_EXISTENT_ID;

        ResultActions result = send(admin, HttpMethod.GET, uri, null).andExpect(status().isNotFound());

        expectError(result, 404, "Not Found", PERSON_NOT_FOUND_MESSAGE, uri);
    }

    @Test
    void getDogByMicrochip_whenAdminAndMicrochipUnknown_returnsNotFound() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        String uri = URL + "/microchip/" + UNKNOWN_MICROCHIP;

        ResultActions result = send(admin, HttpMethod.GET, uri, null).andExpect(status().isNotFound());

        expectError(result, 404, "Not Found", "Perro con microchip " + UNKNOWN_MICROCHIP + " no encontrado.", uri);
    }

    @Test
    void updateDog_whenAdminAndDogDoesNotExist_returnsNotFound() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        String uri = URL + "/" + NON_EXISTENT_ID;

        ResultActions result = send(admin, HttpMethod.PUT, uri,
                dogJson(NEW_MICROCHIP, NEW_PEDIGREE, admin.getPerson().getId()))
                .andExpect(status().isNotFound());

        expectError(result, 404, "Not Found", DOG_NOT_FOUND_MESSAGE, uri);
    }

    // ===================== H. @Valid y la lectura del cuerpo van antes que el Service =====================

    // Igual para un perro ajeno que para uno inexistente: no revela si existe
    @ParameterizedTest(name = "{0} - {1}")
    @MethodSource("userAndTrainerWithTargets")
    void updateDog_whenUserOrTrainerWithInvalidBody_returnsBadRequestForAnyTarget(Role role, String target) throws Exception {
        AppUser caller = createUser("member", role);
        Person owner = createOtherPerson();
        Dog other = saveDog(owner, OTHER_MICROCHIP, OTHER_PEDIGREE);
        String uri = URL + "/" + (target.equals(EXISTING_OTHER) ? other.getId() : NON_EXISTENT_ID);
        ObjectNode body = dogNode(NEW_MICROCHIP, NEW_PEDIGREE, caller.getPerson().getId());
        body.put("name", "");

        ResultActions result = send(caller, HttpMethod.PUT, uri, body.toString()).andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", NAME_REQUIRED_MESSAGE, uri);
        assertUnchanged(other, owner);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void createDog_whenInvalidBodyForOtherPerson_returnsBadRequestAndSavesNothing(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Person other = createOtherPerson();

        ResultActions result = send(caller, HttpMethod.POST, URL, dogJson("123", NEW_PEDIGREE, other.getId()))
                .andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", MICROCHIP_FORMAT_MESSAGE, URL);
        assertThat(dogRepository.count()).isZero();
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void createDog_whenOwnerIdMissing_returnsBadRequestAndSavesNothing(Role role) throws Exception {
        AppUser caller = createUser("member", role);

        ResultActions result = send(caller, HttpMethod.POST, URL, dogJson(NEW_MICROCHIP, NEW_PEDIGREE, null))
                .andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", OWNER_REQUIRED_MESSAGE, URL);
        assertThat(dogRepository.count()).isZero();
    }

    // CARACTERIZACIÓN: un cuerpo que no se puede leer (sexo desconocido) responde 400 también sobre un perro ajeno.
    // DOMAIN_SEGURIDAD.md documenta el 400 y la precedencia de @Valid, pero no la de la lectura del cuerpo en Perros.
    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void updateDog_whenUnreadableBodyOnOtherDog_returnsBadRequestAndSavesNothing(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Person owner = createOtherPerson();
        Dog other = saveDog(owner, OTHER_MICROCHIP, OTHER_PEDIGREE);
        String uri = URL + "/" + other.getId();
        ObjectNode body = dogNode(NEW_MICROCHIP, NEW_PEDIGREE, caller.getPerson().getId());
        body.put("sex", "FOO");

        ResultActions result = send(caller, HttpMethod.PUT, uri, body.toString()).andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", UNREADABLE_BODY_MESSAGE, uri);
        assertUnchanged(other, owner);
    }

    // ===================== I. La propiedad se decide por Person.id, no por AppUser.id =====================

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void createDog_whenOwnerHasIdOfCallerAppUser_returnsForbiddenFromService(Role role) throws Exception {
        CrossedUser ids = createCallerWithCrossedIds(role);

        ResultActions result = send(ids.caller(), HttpMethod.POST, URL,
                dogJson(NEW_MICROCHIP, NEW_PEDIGREE, ids.caller().getId()))
                .andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", CREATE_FORBIDDEN_MESSAGE, URL);
        assertThat(dogRepository.count()).isZero();
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void getDog_whenDogOwnerHasIdOfCallerAppUser_returnsForbiddenFromService(Role role) throws Exception {
        CrossedUser ids = createCallerWithCrossedIds(role);
        Dog other = saveDog(ids.other(), OTHER_MICROCHIP, OTHER_PEDIGREE);
        String uri = URL + "/" + other.getId();

        ResultActions result = send(ids.caller(), HttpMethod.GET, uri, null).andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", VIEW_FORBIDDEN_MESSAGE, uri);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void getDogsByPersonId_whenPersonHasIdOfCallerAppUser_returnsForbiddenFromService(Role role) throws Exception {
        CrossedUser ids = createCallerWithCrossedIds(role);
        String uri = URL + "/person/" + ids.caller().getId();

        ResultActions result = send(ids.caller(), HttpMethod.GET, uri, null).andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", PERSON_DOGS_FORBIDDEN_MESSAGE, uri);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void updateDog_whenDogOwnerHasIdOfCallerAppUser_returnsForbiddenFromServiceAndSavesNothing(Role role) throws Exception {
        CrossedUser ids = createCallerWithCrossedIds(role);
        Dog other = saveDog(ids.other(), OTHER_MICROCHIP, OTHER_PEDIGREE);
        String uri = URL + "/" + other.getId();

        ResultActions result = send(ids.caller(), HttpMethod.PUT, uri,
                dogJson(NEW_MICROCHIP, NEW_PEDIGREE, ids.caller().getPerson().getId()))
                .andExpect(status().isForbidden());

        expectError(result, 403, "Forbidden", UPDATE_FORBIDDEN_MESSAGE, uri);
        assertUnchanged(other, ids.other());
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void getDog_whenOwnPersonIdDiffersFromAppUserId_returnsOk(Role role) throws Exception {
        CrossedUser ids = createCallerWithCrossedIds(role);
        Dog own = saveDog(ids.caller().getPerson(), OWN_MICROCHIP, OWN_PEDIGREE);

        send(ids.caller(), HttpMethod.GET, URL + "/" + own.getId(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(own.getId()));
    }

    // ===================== Helpers =====================

    private Person createOtherPerson() {
        return createPerson("other@test.example", MembershipType.FULL_PARTNER);
    }

    // Perro «Rex» con todos los campos informados
    private Dog saveDog(Person owner, String microchip, String pedigreeNumber) {
        return dogRepository.save(new Dog("Rex", BIRTH_DATE, DogSex.MALE, "Border Collie", microchip, pedigreeNumber, owner));
    }

    private void assertUnchanged(Dog dog, Person owner) {
        Dog saved = dogRepository.findById(dog.getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo("Rex");
        assertThat(saved.getMicrochip()).isEqualTo(dog.getMicrochip());
        assertThat(saved.getPedigreeNumber()).isEqualTo(dog.getPedigreeNumber());
        assertThat(saved.getOwner().getId()).isEqualTo(owner.getId());
    }

    private ObjectNode dogNode(String microchip, String pedigreeNumber, Long ownerId) {
        DogRequestDTO dto = new DogRequestDTO();
        dto.setName("Nuevo");
        dto.setBirthDate(BIRTH_DATE);
        dto.setMicrochip(microchip);
        dto.setPedigreeNumber(pedigreeNumber);
        dto.setOwnerId(ownerId);
        return objectMapper.valueToTree(dto);
    }

    private String dogJson(String microchip, String pedigreeNumber, Long ownerId) {
        return dogNode(microchip, pedigreeNumber, ownerId).toString();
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
