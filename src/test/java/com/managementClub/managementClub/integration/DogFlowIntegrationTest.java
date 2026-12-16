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
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// #117, clase 2: recorridos y reglas de Perros contra la base H2 (DOMAIN_PERROS.md y DOMAIN_SEGURIDAD.md, «Perros»).
// La seguridad por roles está en DogSecurityIntegrationTest. Aquí actúa ADMIN salvo que se indique otra cosa.
// Lo que el código hace y ningún documento recoge va marcado con CARACTERIZACIÓN.
class DogFlowIntegrationTest extends AbstractIntegrationTest {

    private static final String URL = "/api/dogs";

    private static final String MICROCHIP_IN_USE_MESSAGE = "Ya existe un perro con el microchip indicado.";
    private static final String PEDIGREE_IN_USE_MESSAGE = "Ya existe un perro con el número de pedigree indicado.";
    private static final String NAME_REQUIRED_MESSAGE = "El nombre es obligatorio.";
    private static final String NAME_TOO_LONG_MESSAGE = "El nombre debe tener un máximo de 50 caracteres.";
    private static final String BIRTH_DATE_REQUIRED_MESSAGE = "La fecha de nacimiento es obligatoria.";
    private static final String BIRTH_DATE_PAST_MESSAGE = "La fecha de nacimiento debe ser anterior a hoy.";
    private static final String BREED_TOO_LONG_MESSAGE = "La raza debe tener un máximo de 50 caracteres.";
    private static final String MICROCHIP_REQUIRED_MESSAGE = "El microchip es obligatorio.";
    private static final String MICROCHIP_FORMAT_MESSAGE = "El microchip debe tener exactamente 15 dígitos.";
    private static final String PEDIGREE_TOO_LONG_MESSAGE = "El número de pedigree debe tener un máximo de 50 caracteres.";
    private static final String OWNER_REQUIRED_MESSAGE = "El propietario es obligatorio.";

    private static final LocalDate BIRTH_DATE = LocalDate.of(2020, 1, 1);
    private static final LocalDate NEW_BIRTH_DATE = LocalDate.of(2021, 6, 15);
    private static final String MICROCHIP = "941000000000001";
    private static final String OTHER_MICROCHIP = "941000000000002";
    private static final String NEW_MICROCHIP = "941000000000003";
    private static final String PEDIGREE = "PED-OWN";
    private static final String OTHER_PEDIGREE = "PED-OTHER";
    private static final String NEW_PEDIGREE = "PED-NEW";

    // ===================== A. @Valid (ADMIN) =====================

    // value null = el campo se envía como null
    private record InvalidBody(String label, String field, String value, String expectedMessage) {
        @Override
        public String toString() {
            return label;
        }
    }

    // Cada caso incumple una sola restricción, así que el message es exactamente su texto (sin nombre de campo).
    // CARACTERIZACIÓN: los máximos de 50 caracteres (nombre, raza y pedigree) no están en DOMAIN_PERROS.md.
    static Stream<InvalidBody> invalidBodies() {
        return Stream.of(
                new InvalidBody("blank name", "name", " ", NAME_REQUIRED_MESSAGE),
                new InvalidBody("name of 51 characters", "name", "n".repeat(51), NAME_TOO_LONG_MESSAGE),
                new InvalidBody("null birth date", "birthDate", null, BIRTH_DATE_REQUIRED_MESSAGE),
                new InvalidBody("future birth date", "birthDate", "2999-01-01", BIRTH_DATE_PAST_MESSAGE),
                new InvalidBody("breed of 51 characters", "breed", "b".repeat(51), BREED_TOO_LONG_MESSAGE),
                new InvalidBody("null microchip", "microchip", null, MICROCHIP_REQUIRED_MESSAGE),
                new InvalidBody("microchip of 14 digits", "microchip", "9".repeat(14), MICROCHIP_FORMAT_MESSAGE),
                new InvalidBody("microchip of 16 digits", "microchip", "9".repeat(16), MICROCHIP_FORMAT_MESSAGE),
                new InvalidBody("microchip with letters", "microchip", "94100000000000A", MICROCHIP_FORMAT_MESSAGE),
                new InvalidBody("pedigree of 51 characters", "pedigreeNumber", "p".repeat(51), PEDIGREE_TOO_LONG_MESSAGE),
                new InvalidBody("null ownerId", "ownerId", null, OWNER_REQUIRED_MESSAGE));
    }

    @ParameterizedTest
    @MethodSource("invalidBodies")
    void createDog_whenAdminWithInvalidBody_returnsBadRequestWithValidationMessageAndSavesNothing(InvalidBody invalid)
            throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        ObjectNode body = dogNode(NEW_MICROCHIP, NEW_PEDIGREE, admin.getPerson().getId());
        body.put(invalid.field(), invalid.value());

        ResultActions result = send(admin, HttpMethod.POST, URL, body.toString()).andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", invalid.expectedMessage(), URL);
        assertThat(dogRepository.count()).isZero();
    }

    @Test
    void updateDog_whenAdminWithInvalidMicrochip_returnsBadRequestAndSavesNothing() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Dog dog = saveDog(createOtherPerson(), MICROCHIP, PEDIGREE);
        String uri = URL + "/" + dog.getId();

        ResultActions result = send(admin, HttpMethod.PUT, uri, dogJson("123", NEW_PEDIGREE, admin.getPerson().getId()))
                .andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", MICROCHIP_FORMAT_MESSAGE, uri);
        assertUnchanged(dog);
    }

    // ownerId se ignora en el PUT pero sigue siendo obligatorio
    @ParameterizedTest
    @EnumSource(Role.class)
    void updateDog_whenOwnerIdMissing_returnsBadRequestAndSavesNothing(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Dog dog = saveDog(caller.getPerson(), MICROCHIP, PEDIGREE);
        String uri = URL + "/" + dog.getId();

        ResultActions result = send(caller, HttpMethod.PUT, uri, dogJson(NEW_MICROCHIP, NEW_PEDIGREE, null))
                .andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", OWNER_REQUIRED_MESSAGE, uri);
        assertUnchanged(dog);
    }

    // ===================== B. Recorridos reales =====================

    @Test
    void createDog_thenGetDog_returnsEveryFieldAndOwnerSummary() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person owner = createOtherPerson();

        String response = send(admin, HttpMethod.POST, URL, fullDogNode(owner.getId()).toString())
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(response).get("id").asLong();

        send(admin, HttpMethod.GET, URL + "/" + id, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.name").value("Nuevo"))
                .andExpect(jsonPath("$.birthDate").value(NEW_BIRTH_DATE.toString()))
                .andExpect(jsonPath("$.sex").value("FEMALE"))
                .andExpect(jsonPath("$.breed").value("Pastor"))
                .andExpect(jsonPath("$.microchip").value(NEW_MICROCHIP))
                .andExpect(jsonPath("$.pedigreeNumber").value(NEW_PEDIGREE))
                .andExpect(jsonPath("$.owner.id").value(owner.getId()))
                .andExpect(jsonPath("$.owner.name").value("Test"))
                .andExpect(jsonPath("$.owner.lastName").value("Person"));
        assertHasFullData(id, owner.getId());
    }

    // La unicidad solo se aplica a los pedigree informados: en la base real conviven varios perros sin él
    @Test
    void createDog_whenTwoDogsWithBlankPedigree_savesBothWithoutPedigree() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Long ownerId = admin.getPerson().getId();

        send(admin, HttpMethod.POST, URL, dogJson(MICROCHIP, "", ownerId)).andExpect(status().isCreated());
        send(admin, HttpMethod.POST, URL, dogJson(OTHER_MICROCHIP, "", ownerId)).andExpect(status().isCreated());

        assertThat(dogRepository.findAll()).hasSize(2).allMatch(dog -> dog.getPedigreeNumber() == null);
    }

    // ===================== C. Unicidad contra la base real =====================

    @Test
    void createDog_whenMicrochipAlreadyExists_returnsConflictAndSavesNothing() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Dog existing = saveDog(createOtherPerson(), MICROCHIP, PEDIGREE);

        ResultActions result = send(admin, HttpMethod.POST, URL,
                dogJson(MICROCHIP, NEW_PEDIGREE, admin.getPerson().getId()))
                .andExpect(status().isConflict());

        expectError(result, 409, "Conflict", MICROCHIP_IN_USE_MESSAGE, URL);
        assertThat(dogRepository.count()).isEqualTo(1);
        assertUnchanged(existing);
    }

    @Test
    void createDog_whenPedigreeAlreadyExists_returnsConflictAndSavesNothing() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Dog existing = saveDog(createOtherPerson(), MICROCHIP, PEDIGREE);

        ResultActions result = send(admin, HttpMethod.POST, URL,
                dogJson(NEW_MICROCHIP, PEDIGREE, admin.getPerson().getId()))
                .andExpect(status().isConflict());

        expectError(result, 409, "Conflict", PEDIGREE_IN_USE_MESSAGE, URL);
        assertThat(dogRepository.count()).isEqualTo(1);
        assertUnchanged(existing);
    }

    @Test
    void updateDog_whenMicrochipBelongsToAnotherDog_returnsConflictAndKeepsDog() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person owner = createOtherPerson();
        saveDog(owner, OTHER_MICROCHIP, OTHER_PEDIGREE);
        Dog target = saveDog(owner, MICROCHIP, PEDIGREE);
        String uri = URL + "/" + target.getId();

        ResultActions result = send(admin, HttpMethod.PUT, uri, dogJson(OTHER_MICROCHIP, PEDIGREE, owner.getId()))
                .andExpect(status().isConflict());

        expectError(result, 409, "Conflict", MICROCHIP_IN_USE_MESSAGE, uri);
        assertUnchanged(target);
    }

    @Test
    void updateDog_whenPedigreeBelongsToAnotherDog_returnsConflictAndKeepsDog() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person owner = createOtherPerson();
        saveDog(owner, OTHER_MICROCHIP, OTHER_PEDIGREE);
        Dog target = saveDog(owner, MICROCHIP, PEDIGREE);
        String uri = URL + "/" + target.getId();

        ResultActions result = send(admin, HttpMethod.PUT, uri, dogJson(MICROCHIP, OTHER_PEDIGREE, owner.getId()))
                .andExpect(status().isConflict());

        expectError(result, 409, "Conflict", PEDIGREE_IN_USE_MESSAGE, uri);
        assertUnchanged(target);
    }

    // ===================== D. Modificación =====================

    // La unicidad solo se comprueba si el valor cambia: el perro no choca consigo mismo
    @Test
    void updateDog_whenKeepingMicrochipAndPedigree_returnsOk() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Dog dog = saveDog(createOtherPerson(), MICROCHIP, PEDIGREE);

        send(admin, HttpMethod.PUT, URL + "/" + dog.getId(), dogJson(MICROCHIP, PEDIGREE, admin.getPerson().getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.microchip").value(MICROCHIP))
                .andExpect(jsonPath("$.pedigreeNumber").value(PEDIGREE));
    }

    @Test
    void updateDog_whenEveryFieldChanges_returnsOkAndSavesEveryField() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person owner = createOtherPerson();
        Dog dog = saveDog(owner, MICROCHIP, PEDIGREE);

        send(admin, HttpMethod.PUT, URL + "/" + dog.getId(), fullDogNode(owner.getId()).toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nuevo"))
                .andExpect(jsonPath("$.microchip").value(NEW_MICROCHIP));

        assertHasFullData(dog.getId(), owner.getId());
    }

    // El PUT sustituye el recurso completo: los opcionales que no se envían quedan sin valor
    @Test
    void updateDog_whenOptionalFieldsNotSent_clearsThem() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person owner = createOtherPerson();
        Dog dog = saveDog(owner, MICROCHIP, PEDIGREE);
        ObjectNode body = dogNode(MICROCHIP, null, owner.getId());
        body.remove(List.of("sex", "breed", "pedigreeNumber"));

        send(admin, HttpMethod.PUT, URL + "/" + dog.getId(), body.toString()).andExpect(status().isOk());

        Dog saved = dogRepository.findById(dog.getId()).orElseThrow();
        assertThat(saved.getSex()).isNull();
        assertThat(saved.getBreed()).isNull();
        assertThat(saved.getPedigreeNumber()).isNull();
    }

    // ADMIN modifica el perro de otro; USER y ENTRENADOR, el suyo. En los tres casos se envía el ownerId de otra persona.
    @ParameterizedTest
    @EnumSource(Role.class)
    void updateDog_whenBodyHasOtherOwnerId_returnsOkAndKeepsOwner(Role role) throws Exception {
        AppUser caller = createUser("member", role);
        Person other = createOtherPerson();
        Person owner = role == Role.ROLE_ADMIN ? other : caller.getPerson();
        Long sentOwnerId = role == Role.ROLE_ADMIN ? caller.getPerson().getId() : other.getId();
        Dog dog = saveDog(owner, MICROCHIP, PEDIGREE);

        send(caller, HttpMethod.PUT, URL + "/" + dog.getId(), dogJson(MICROCHIP, PEDIGREE, sentOwnerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owner.id").value(owner.getId()));

        assertThat(dogRepository.findById(dog.getId()).orElseThrow().getOwner().getId()).isEqualTo(owner.getId());
    }

    // ===================== E. Riesgo asumido (USER y ENTRENADOR) =====================

    private static final String POST = "POST";
    private static final String PUT = "PUT";
    private static final String MICROCHIP_FIELD = "microchip";
    private static final String PEDIGREE_FIELD = "pedigree";

    static Stream<Arguments> userAndTrainerWithDuplicates() {
        return Stream.of(Role.ROLE_USER, Role.ROLE_TRAINER).flatMap(role ->
                Stream.of(POST, PUT).flatMap(verb ->
                        Stream.of(MICROCHIP_FIELD, PEDIGREE_FIELD).map(field -> Arguments.of(role, verb, field))));
    }

    // Documentado (DOMAIN_SEGURIDAD.md, «Perros», riesgo asumido): el 409 revela que el valor existe, pero no a qué
    // perro ni a qué propietario pertenece (el message es el genérico).
    @ParameterizedTest(name = "{0} - {1} duplicate {2}")
    @MethodSource("userAndTrainerWithDuplicates")
    void saveOwnDog_whenValueBelongsToSomeoneElse_returnsConflict(Role role, String verb, String field) throws Exception {
        AppUser caller = createUser("member", role);
        saveDog(createOtherPerson(), OTHER_MICROCHIP, OTHER_PEDIGREE);
        Dog own = saveDog(caller.getPerson(), MICROCHIP, PEDIGREE);

        boolean microchip = field.equals(MICROCHIP_FIELD);
        String sentMicrochip = microchip ? OTHER_MICROCHIP : verb.equals(POST) ? NEW_MICROCHIP : MICROCHIP;
        String sentPedigree = !microchip ? OTHER_PEDIGREE : verb.equals(POST) ? NEW_PEDIGREE : PEDIGREE;
        String uri = verb.equals(POST) ? URL : URL + "/" + own.getId();

        ResultActions result = send(caller, HttpMethod.valueOf(verb), uri,
                dogJson(sentMicrochip, sentPedigree, caller.getPerson().getId()))
                .andExpect(status().isConflict());

        expectError(result, 409, "Conflict", microchip ? MICROCHIP_IN_USE_MESSAGE : PEDIGREE_IN_USE_MESSAGE, uri);
        assertThat(dogRepository.count()).isEqualTo(2);
        assertUnchanged(own);
    }

    // ===================== F. Búsqueda por nombre (ADMIN) =====================

    private record Search(String text, List<String> expectedNames) {
        @Override
        public String toString() {
            return "'" + text + "'";
        }
    }

    // Contiene el texto, sin distinguir mayúsculas. El texto se usa tal cual: «_» no actúa como comodín.
    static Stream<Search> searches() {
        return Stream.of(
                new Search("ex", List.of("Rex", "Trex")),
                new Search("REX", List.of("Rex", "Trex")),
                new Search("zzz", List.of()),
                new Search("_", List.of()));
    }

    @ParameterizedTest
    @MethodSource("searches")
    void getDogByName_whenAdmin_returnsDogsContainingText(Search search) throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person owner = createOtherPerson();
        saveNamedDog(owner, "Rex", MICROCHIP);
        saveNamedDog(owner, "Trex", OTHER_MICROCHIP);
        saveNamedDog(owner, "Luna", NEW_MICROCHIP);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get(URL + "/name/{name}", search.text())
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(search.expectedNames().size()))
                .andExpect(jsonPath("$[*].name", containsInAnyOrder(search.expectedNames().toArray())));
    }

    // CARACTERIZACIÓN: un «%» en el nombre no llega a la búsqueda. StrictHttpFirewall de Spring Security rechaza
    // cualquier URL que contenga «%25» con un 400 sin cuerpo. Ningún documento lo recoge.
    @Test
    void getDogByName_whenTextContainsPercentSign_returnsBadRequestFromFirewall() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        saveNamedDog(createOtherPerson(), "Rex", MICROCHIP);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get(URL + "/name/{name}", "%")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(""));
    }

    // ===================== G. Perros de una persona =====================

    @Test
    void getDogsByPersonId_whenSeveralOwners_returnsOnlyDogsOfThatPerson() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person owner = createOtherPerson();
        saveNamedDog(owner, "Rex", MICROCHIP);
        saveNamedDog(owner, "Trex", OTHER_MICROCHIP);
        saveNamedDog(admin.getPerson(), "Luna", NEW_MICROCHIP);

        send(admin, HttpMethod.GET, URL + "/person/" + owner.getId(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[*].name", containsInAnyOrder("Rex", "Trex")));
    }

    @Test
    void getDogsByPersonId_whenPersonHasNoDogs_returnsEmptyList() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        saveNamedDog(admin.getPerson(), "Luna", MICROCHIP);
        Person other = createOtherPerson();

        send(admin, HttpMethod.GET, URL + "/person/" + other.getId(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ===================== H. Parámetros de la URL =====================

    // CARACTERIZACIÓN: un id no numérico responde 400 antes de llegar al Service, también para USER.
    // DOMAIN_SEGURIDAD.md lo documenta para Recibos, pero no para Perros.
    @ParameterizedTest
    @MethodSource("nonNumericIds")
    void getRoute_whenIdIsNotNumericAndUser_returnsBadRequest(String uri, String parameter) throws Exception {
        AppUser user = createUser(USER_USERNAME, Role.ROLE_USER);

        ResultActions result = send(user, HttpMethod.GET, uri, null).andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", parameter + ": el valor 'abc' no es válido para el tipo Long.", uri);
    }

    static Stream<Arguments> nonNumericIds() {
        return Stream.of(Arguments.of(URL + "/abc", "id"), Arguments.of(URL + "/person/abc", "personId"));
    }

    // Restricción en un parámetro de la URL: 400 (DOMAIN_SEGURIDAD.md, errores de entrada)
    @Test
    void getDogByName_whenAdminWithBlankName_returnsBadRequest() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get(URL + "/name/{name}", " ")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("El nombre del perro es obligatorio."));
    }

    // ===================== I. Barra final =====================

    // Documentado (BACKLOG.md, «Errores sin @ExceptionHandler propio»): una ruta con barra final no existe y responde
    // 404, con el JSON por defecto. Con USER, la barra final no da acceso a las rutas que solo son de ADMIN.
    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("trailingSlashRoutes")
    void route_whenTrailingSlashAndUser_returnsNotFound(HttpMethod method, String suffix) throws Exception {
        AppUser user = createUser(USER_USERNAME, Role.ROLE_USER);
        Dog dog = saveDog(user.getPerson(), MICROCHIP, PEDIGREE);
        String uri = URL + suffix
                .replace("{id}", dog.getId().toString())
                .replace("{personId}", user.getPerson().getId().toString());
        String body = method == HttpMethod.GET ? null : dogJson(NEW_MICROCHIP, NEW_PEDIGREE, user.getPerson().getId());

        send(user, method, uri, body).andExpect(status().isNotFound());

        assertThat(dogRepository.count()).isEqualTo(1);
        assertUnchanged(dog);
    }

    static Stream<Arguments> trailingSlashRoutes() {
        return Stream.of(
                Arguments.of(HttpMethod.GET, "/"),
                Arguments.of(HttpMethod.GET, "/{id}/"),
                Arguments.of(HttpMethod.GET, "/name/Rex/"),
                Arguments.of(HttpMethod.GET, "/microchip/" + MICROCHIP + "/"),
                Arguments.of(HttpMethod.GET, "/person/{personId}/"),
                Arguments.of(HttpMethod.POST, "/"),
                Arguments.of(HttpMethod.PUT, "/{id}/"));
    }

    // ===================== Helpers =====================

    private Person createOtherPerson() {
        return createPerson("other@test.example", MembershipType.FULL_PARTNER);
    }

    // Perro «Rex» con todos los campos informados
    private Dog saveDog(Person owner, String microchip, String pedigreeNumber) {
        return dogRepository.save(new Dog("Rex", BIRTH_DATE, DogSex.MALE, "Border Collie", microchip, pedigreeNumber, owner));
    }

    private void saveNamedDog(Person owner, String name, String microchip) {
        dogRepository.save(new Dog(name, BIRTH_DATE, null, null, microchip, null, owner));
    }

    private void assertUnchanged(Dog dog) {
        Dog saved = dogRepository.findById(dog.getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo(dog.getName());
        assertThat(saved.getBirthDate()).isEqualTo(dog.getBirthDate());
        assertThat(saved.getMicrochip()).isEqualTo(dog.getMicrochip());
        assertThat(saved.getPedigreeNumber()).isEqualTo(dog.getPedigreeNumber());
    }

    // Los datos de fullDogNode, leídos de la base
    private void assertHasFullData(Long dogId, Long ownerId) {
        Dog saved = dogRepository.findById(dogId).orElseThrow();
        assertThat(saved.getName()).isEqualTo("Nuevo");
        assertThat(saved.getBirthDate()).isEqualTo(NEW_BIRTH_DATE);
        assertThat(saved.getSex()).isEqualTo(DogSex.FEMALE);
        assertThat(saved.getBreed()).isEqualTo("Pastor");
        assertThat(saved.getMicrochip()).isEqualTo(NEW_MICROCHIP);
        assertThat(saved.getPedigreeNumber()).isEqualTo(NEW_PEDIGREE);
        assertThat(saved.getOwner().getId()).isEqualTo(ownerId);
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

    // Todos los campos con valores distintos a los de saveDog
    private ObjectNode fullDogNode(Long ownerId) {
        ObjectNode node = dogNode(NEW_MICROCHIP, NEW_PEDIGREE, ownerId);
        node.put("birthDate", NEW_BIRTH_DATE.toString());
        node.put("sex", "FEMALE");
        node.put("breed", "Pastor");
        return node;
    }

    private String dogJson(String microchip, String pedigreeNumber, Long ownerId) {
        return dogNode(microchip, pedigreeNumber, ownerId).toString();
    }

    private ResultActions send(AppUser caller, HttpMethod method, String uri, String body) throws Exception {
        MockHttpServletRequestBuilder builder = request(method, uri)
                .header(HttpHeaders.AUTHORIZATION, bearer(caller));
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(builder);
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
