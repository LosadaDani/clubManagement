package com.managementClub.managementClub.integration;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.managementClub.managementClub.model.dto.PersonRequestDTO;
import com.managementClub.managementClub.model.entity.AppUser;
import com.managementClub.managementClub.model.entity.Person;
import com.managementClub.managementClub.model.enums.MembershipStatus;
import com.managementClub.managementClub.model.enums.MembershipType;
import com.managementClub.managementClub.model.enums.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// #116, clase 2: recorridos reales de Personas contra la base H2 (Controller, filtros, Service, repositorio y BD).
// La seguridad por roles está en PersonSecurityIntegrationTest. Aquí actúa ADMIN salvo que se indique otra cosa.
// Lo que el código hace y ningún documento recoge va marcado con CARACTERIZACIÓN.
class PersonFlowIntegrationTest extends AbstractIntegrationTest {

    private static final String URL = "/api/persons";
    private static final LocalDate FIXED_DATE = LocalDate.of(2020, 1, 1);

    private static final String PERSON_NOT_FOUND_MESSAGE = "Persona con identificador " + NON_EXISTENT_ID + " no encontrada.";
    private static final String EMAIL_IN_USE_MESSAGE = "Ya existe una persona con el email indicado.";
    private static final String NAME_REQUIRED_MESSAGE = "El nombre es obligatorio.";
    private static final String LAST_NAME_REQUIRED_MESSAGE = "El apellido es obligatorio.";
    private static final String EMAIL_INVALID_MESSAGE = "El email no tiene un formato válido.";
    private static final String MEMBER_SINCE_FUTURE_MESSAGE = "La fecha de alta no puede ser posterior a hoy.";
    private static final String TYPE_REQUIRED_MESSAGE = "El tipo de socio es obligatorio.";
    private static final String STATUS_REQUIRED_MESSAGE = "El estado es obligatorio.";

    // ===================== G. @Valid (ADMIN) =====================

    private record InvalidCreation(String label, String field, Object value, String expectedMessage) {
        @Override
        public String toString() {
            return label;
        }
    }

    // Cada caso incumple una sola restricción, así que el message es exactamente su texto (sin nombre de campo)
    static Stream<InvalidCreation> invalidCreations() {
        return Stream.of(
                new InvalidCreation("blank name", "name", " ", NAME_REQUIRED_MESSAGE),
                new InvalidCreation("blank last name", "lastName", "", LAST_NAME_REQUIRED_MESSAGE),
                new InvalidCreation("invalid email", "email", "not-an-email", EMAIL_INVALID_MESSAGE),
                new InvalidCreation("future member since", "memberSince", "2999-01-01", MEMBER_SINCE_FUTURE_MESSAGE),
                new InvalidCreation("null type", "membershipType", null, TYPE_REQUIRED_MESSAGE));
    }

    @ParameterizedTest
    @MethodSource("invalidCreations")
    void createPerson_whenAdminWithInvalidBody_returnsBadRequestWithValidationMessageAndSavesNothing(InvalidCreation invalid) throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        long personsBefore = personRepository.count();
        ObjectNode body = personNode("Ana", "Demo", "new.person@test.example", MembershipType.FULL_PARTNER);
        if (invalid.value() == null) {
            body.putNull(invalid.field());
        } else {
            body.put(invalid.field(), invalid.value().toString());
        }

        ResultActions result = send(admin, MockMvcRequestBuilders.post(URL), objectMapper.writeValueAsString(body))
                .andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", invalid.expectedMessage(), URL);
        assertThat(personRepository.count()).isEqualTo(personsBefore);
    }

    @Test
    void updatePerson_whenAdminWithInvalidBody_returnsBadRequestAndSavesNothing() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);

        ResultActions result = send(admin, MockMvcRequestBuilders.put(URL + "/" + other.getId()),
                json(personNode("", "Apellido", "other@test.example", MembershipType.FULL_PARTNER)))
                .andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", NAME_REQUIRED_MESSAGE, URL + "/" + other.getId());
        assertThat(personRepository.findById(other.getId()).orElseThrow().getName()).isEqualTo("Test");
    }

    @Test
    void changeMembershipStatus_whenAdminWithEmptyBody_returnsBadRequestAndKeepsStatus() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);

        ResultActions result = send(admin, MockMvcRequestBuilders.patch(URL + "/" + other.getId() + "/status"), "{}")
                .andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", STATUS_REQUIRED_MESSAGE, URL + "/" + other.getId() + "/status");
        assertThat(personRepository.findById(other.getId()).orElseThrow().getMembershipStatus()).isEqualTo(MembershipStatus.ACTIVE);
    }

    @Test
    void changeMembershipStatus_whenAdminWithUnknownStatus_returnsBadRequestAndKeepsStatus() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);

        ResultActions result = send(admin, MockMvcRequestBuilders.patch(URL + "/" + other.getId() + "/status"),
                "{\"membershipStatus\":\"FOO\"}")
                .andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", null, URL + "/" + other.getId() + "/status");
        assertThat(personRepository.findById(other.getId()).orElseThrow().getMembershipStatus()).isEqualTo(MembershipStatus.ACTIVE);
    }

    // ===================== H. Recorridos reales =====================

    @Test
    void createPerson_thenGetPerson_returnsSamePersonActiveWithMemberSince() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        String response = send(admin, MockMvcRequestBuilders.post(URL),
                json(personNode("Ana", "Demo", "new.person@test.example", MembershipType.SUBSCRIBED_MEMBER)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(response).get("id").asLong();

        // memberSince no se envía: se asigna una fecha (no se compara con hoy: el Clock es el del sistema)
        send(admin, MockMvcRequestBuilders.get(URL + "/" + id), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.name").value("Ana"))
                .andExpect(jsonPath("$.lastName").value("Demo"))
                .andExpect(jsonPath("$.email").value("new.person@test.example"))
                .andExpect(jsonPath("$.membershipType").value("SUBSCRIBED_MEMBER"))
                .andExpect(jsonPath("$.membershipStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.memberSince").isNotEmpty());
        assertThat(personRepository.findById(id).orElseThrow().getMemberSince()).isNotNull();
    }

    // CARACTERIZACIÓN: el cuerpo del alta trae membershipStatus. DOMAIN_PERSONAS.md dice que toda persona se da de alta
    // ACTIVE y que no hay forma de crearla con otro estado, pero que un campo desconocido del JSON se ignore (en lugar
    // de dar error) lo respalda el comportamiento por defecto de Jackson en Spring Boot, no un documento.
    @Test
    void createPerson_whenBodyContainsMembershipStatus_savesActive() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        ObjectNode body = personNode("Ana", "Demo", "new.person@test.example", MembershipType.FULL_PARTNER);
        body.put("membershipStatus", "CANCELLED");

        send(admin, MockMvcRequestBuilders.post(URL), json(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.membershipStatus").value("ACTIVE"));

        assertThat(personRepository.findByEmail("new.person@test.example").orElseThrow().getMembershipStatus())
                .isEqualTo(MembershipStatus.ACTIVE);
    }

    // El 409 sale contra la base real (findByEmail del repositorio)
    @Test
    void createPerson_whenEmailAlreadyExists_returnsConflictAndSavesNothing() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        createPerson("dup@test.example", MembershipType.FULL_PARTNER);
        long personsBefore = personRepository.count();

        ResultActions result = send(admin, MockMvcRequestBuilders.post(URL),
                json(personNode("Ana", "Demo", "dup@test.example", MembershipType.FULL_PARTNER)))
                .andExpect(status().isConflict());

        expectError(result, 409, "Conflict", EMAIL_IN_USE_MESSAGE, URL);
        assertThat(personRepository.count()).isEqualTo(personsBefore);
    }

    @Test
    void updatePerson_whenEmailBelongsToAnotherPerson_returnsConflictAndKeepsEmail() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        createPerson("taken@test.example", MembershipType.FULL_PARTNER);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);

        ResultActions result = send(admin, MockMvcRequestBuilders.put(URL + "/" + other.getId()),
                json(personNode("Nuevo", "Apellido", "taken@test.example", MembershipType.FULL_PARTNER)))
                .andExpect(status().isConflict());

        expectError(result, 409, "Conflict", EMAIL_IN_USE_MESSAGE, URL + "/" + other.getId());
        Person saved = personRepository.findById(other.getId()).orElseThrow();
        assertThat(saved.getEmail()).isEqualTo("other@test.example");
        assertThat(saved.getName()).isEqualTo("Test");
    }

    // DOMAIN_PERSONAS.md, «Email único»: si el nuevo email solo difiere en mayúsculas del actual, es el de la propia persona
    @Test
    void updatePerson_whenEmailDiffersOnlyInCase_returnsOkAndSavesNewEmail() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);

        send(admin, MockMvcRequestBuilders.put(URL + "/" + other.getId()),
                json(personNode("Test", "Person", "OTHER@test.example", MembershipType.FULL_PARTNER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("OTHER@test.example"));

        assertThat(personRepository.findById(other.getId()).orElseThrow().getEmail()).isEqualTo("OTHER@test.example");
    }

    // DOMAIN_PERSONAS.md, «Fecha de alta»: en el PUT, si no se envía, se conserva la que ya tiene
    @Test
    void updatePerson_whenMemberSinceNotSent_keepsExistingMemberSince() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);

        send(admin, MockMvcRequestBuilders.put(URL + "/" + other.getId()),
                json(personNode("Nuevo", "Apellido", "other@test.example", MembershipType.FULL_PARTNER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberSince").value(FIXED_DATE.toString()));

        Person saved = personRepository.findById(other.getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo("Nuevo");
        assertThat(saved.getMemberSince()).isEqualTo(FIXED_DATE);
    }

    // El cambio de estado queda persistido y se ve al leer la persona
    @ParameterizedTest
    @EnumSource(value = MembershipStatus.class, names = {"INACTIVE", "CANCELLED"})
    void changeMembershipStatus_thenGetPerson_returnsNewStatus(MembershipStatus newStatus) throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);

        send(admin, MockMvcRequestBuilders.patch(URL + "/" + other.getId() + "/status"),
                "{\"membershipStatus\":\"" + newStatus + "\"}")
                .andExpect(status().isOk());

        send(admin, MockMvcRequestBuilders.get(URL + "/" + other.getId()), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.membershipStatus").value(newStatus.name()));
        assertThat(personRepository.findById(other.getId()).orElseThrow().getMembershipStatus()).isEqualTo(newStatus);
    }

    @Test
    void changeMembershipStatus_whenPersonDoesNotExist_returnsNotFound() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        ResultActions result = send(admin, MockMvcRequestBuilders.patch(URL + "/" + NON_EXISTENT_ID + "/status"),
                "{\"membershipStatus\":\"INACTIVE\"}")
                .andExpect(status().isNotFound());

        expectError(result, 404, "Not Found", PERSON_NOT_FOUND_MESSAGE, URL + "/" + NON_EXISTENT_ID + "/status");
    }

    @Test
    void changeMembershipStatus_whenSameStatus_returnsOkAndKeepsPerson() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);

        send(admin, MockMvcRequestBuilders.patch(URL + "/" + other.getId() + "/status"), "{\"membershipStatus\":\"ACTIVE\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(other.getId()))
                .andExpect(jsonPath("$.membershipStatus").value("ACTIVE"));

        assertThat(personRepository.findById(other.getId()).orElseThrow().getMembershipStatus()).isEqualTo(MembershipStatus.ACTIVE);
    }

    // ===================== I. Búsqueda por nombre y apellidos =====================

    private record Search(String text, List<String> expectedEmails) {
        @Override
        public String toString() {
            return "'" + text + "'";
        }
    }

    // Datos: «Ana García López», «Anabel Ruiz» y «Luis Gómez» (la persona del ADMIN es «Test Person» y no coincide)
    static Stream<Search> searches() {
        return Stream.of(
                new Search("ana garcía", List.of("ana@test.example")),
                new Search("  ANA    garcía  ", List.of("ana@test.example")),
                new Search("ana", List.of("ana@test.example", "anabel@test.example")),
                new Search("García López", List.of("ana@test.example")),
                new Search("Ana García López", List.of("ana@test.example")),
                new Search("zzz", List.of()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("searches")
    void searchPersons_whenAdmin_returnsPersonsMatchingFullName(Search search) throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        createSearchablePersons();

        assertThat(searchEmails(admin, search.text())).containsExactlyInAnyOrderElementsOf(search.expectedEmails());
    }

    // La búsqueda es por nombre y apellidos, no por email
    @Test
    void searchPersons_whenTextOnlyMatchesEmail_returnsEmptyList() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        createSearchablePersons();

        assertThat(searchEmails(admin, "ana@test")).isEmpty();
    }

    // El parámetro es obligatorio (DOMAIN_PERSONAS.md, «Búsqueda por nombre»; DOMAIN_SEGURIDAD.md, errores de entrada)
    @Test
    void searchPersons_whenSearchTextMissing_returnsBadRequest() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        ResultActions result = send(admin, MockMvcRequestBuilders.get(URL + "/search"), null)
                .andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", null, URL + "/search");
    }

    // ===================== J. Listado =====================

    // CARACTERIZACIÓN: DOMAIN_SEGURIDAD.md dice que ADMIN puede «listar cualquier persona», pero ningún documento dice
    // si el listado incluye las personas INACTIVE y CANCELLED. Hoy las incluye (findAll, sin filtrar por estado).
    @Test
    void getAllPersons_whenAdmin_returnsEveryPersonIncludingInactiveAndCancelled() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        savePerson("Ana", "Activa", "active@test.example", MembershipStatus.ACTIVE);
        savePerson("Iñaki", "Inactivo", "inactive@test.example", MembershipStatus.INACTIVE);
        savePerson("Carla", "Cancelada", "cancelled@test.example", MembershipStatus.CANCELLED);

        String response = send(admin, MockMvcRequestBuilders.get(URL), null)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        List<String> emails = emailsOf(objectMapper.readTree(response));
        assertThat(emails).containsExactlyInAnyOrder(
                "testadmin@test.example", "active@test.example", "inactive@test.example", "cancelled@test.example");
    }

    // ===================== K. Caracterizaciones =====================

    // CARACTERIZACIÓN: un texto en blanco se normaliza a "" y la consulta (like '%%') devuelve todas las personas.
    // Ningún documento lo recoge.
    @Test
    void searchPersons_whenSearchTextIsBlank_returnsEveryPerson() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        createSearchablePersons();

        assertThat(searchEmails(admin, "   ")).containsExactlyInAnyOrder(
                "testadmin@test.example", "ana@test.example", "anabel@test.example", "luis@test.example");
    }

    // CARACTERIZACIÓN: el texto no se escapa en la consulta, así que «%» actúa como comodín y devuelve todas las
    // personas. Ningún documento lo recoge.
    @Test
    void searchPersons_whenSearchTextIsPercentSign_returnsEveryPerson() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        createSearchablePersons();

        assertThat(searchEmails(admin, "%")).containsExactlyInAnyOrder(
                "testadmin@test.example", "ana@test.example", "anabel@test.example", "luis@test.example");
    }

    // CARACTERIZACIÓN: un id no numérico responde 400 antes de llegar al Service, también para USER. DOMAIN_SEGURIDAD.md
    // lo documenta para Recibos, pero no para Personas.
    @Test
    void getPerson_whenIdIsNotNumericAndUser_returnsBadRequest() throws Exception {
        AppUser user = createUser(USER_USERNAME, Role.ROLE_USER);

        ResultActions result = send(user, MockMvcRequestBuilders.get(URL + "/abc"), null)
                .andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", null, URL + "/abc");
    }

    // Documentado (DOMAIN_SEGURIDAD.md y BACKLOG.md): una ruta con barra final no existe y responde 404. Con el token de USER,
    // la barra final no da acceso al listado ni a la búsqueda, que son solo de ADMIN.
    @ParameterizedTest
    @ValueSource(strings = {URL + "/", URL + "/search/"})
    void getRoute_whenTrailingSlashAndUser_returnsNotFound(String uri) throws Exception {
        AppUser user = createUser(USER_USERNAME, Role.ROLE_USER);

        send(user, MockMvcRequestBuilders.get(uri), null)
                .andExpect(status().isNotFound());
    }

    // ===================== Helpers =====================

    private void createSearchablePersons() {
        savePerson("Ana", "García López", "ana@test.example", MembershipStatus.ACTIVE);
        savePerson("Anabel", "Ruiz", "anabel@test.example", MembershipStatus.ACTIVE);
        savePerson("Luis", "Gómez", "luis@test.example", MembershipStatus.ACTIVE);
    }

    private Person savePerson(String name, String lastName, String email, MembershipStatus membershipStatus) {
        return personRepository.save(new Person(name, lastName, "600000000", email, FIXED_DATE,
                membershipStatus, MembershipType.FULL_PARTNER));
    }

    private List<String> searchEmails(AppUser caller, String text) throws Exception {
        String response = mockMvc.perform(MockMvcRequestBuilders.get(URL + "/search")
                        .param("searchText", text)
                        .header(HttpHeaders.AUTHORIZATION, bearer(caller)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return emailsOf(objectMapper.readTree(response));
    }

    private List<String> emailsOf(JsonNode array) {
        return objectMapper.convertValue(array.findValuesAsText("email"), new TypeReference<List<String>>() {
        });
    }

    private ResultActions send(AppUser caller, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder,
                               String body) throws Exception {
        builder.header(HttpHeaders.AUTHORIZATION, bearer(caller));
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(builder);
    }

    // Formato ErrorResponseDTO. Si message es null, solo se comprueba que exista.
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

    private ObjectNode personNode(String name, String lastName, String email, MembershipType type) {
        PersonRequestDTO dto = new PersonRequestDTO();
        dto.setName(name);
        dto.setLastName(lastName);
        dto.setTelephone("600000000");
        dto.setEmail(email);
        dto.setMembershipType(type);
        return objectMapper.valueToTree(dto);
    }

    private String json(ObjectNode node) throws Exception {
        return objectMapper.writeValueAsString(node);
    }
}
