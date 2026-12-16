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
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// #118, clase 2: recorridos y reglas de Licencias contra la base H2 (DOMAIN_ORGANIZACIONES.md, «Licencias de
// competición»). La seguridad por roles está en CompetitionLicenseSecurityIntegrationTest. Aquí actúa ADMIN salvo que
// se indique otra cosa. Lo que el código hace y ningún documento recoge va marcado con CARACTERIZACIÓN.
// Las fechas son relativas a hoy y ninguna licencia empieza ni termina hoy.
class CompetitionLicenseFlowIntegrationTest extends AbstractIntegrationTest {

    private static final String URL = "/api/competition-licenses";

    private static final String OVERLAP_MESSAGE =
            "Ya existe una licencia para la misma organización, persona y perro con periodo de vigencia solapado.";
    private static final String OWNER_MISMATCH_MESSAGE = "El propietario del perro no coincide con el indicado en la licencia.";
    private static final String DATES_MESSAGE = "La fecha de inicio no puede ser posterior a la fecha de fin.";
    private static final String ORGANIZATION_REQUIRED_MESSAGE = "La organización de la licencia es obligatoria.";
    private static final String PERSON_REQUIRED_MESSAGE = "La persona de la licencia es obligatoria.";
    private static final String DOG_REQUIRED_MESSAGE = "El perro de la licencia es obligatorio.";
    private static final String NUMBER_REQUIRED_MESSAGE = "El número de licencia es obligatorio.";
    private static final String NUMBER_TOO_LONG_MESSAGE = "El número de licencia debe tener un máximo de 50 caracteres.";
    private static final String START_REQUIRED_MESSAGE = "La fecha de inicio de la licencia es obligatoria.";
    private static final String END_REQUIRED_MESSAGE = "La fecha de fin de la licencia es obligatoria.";

    private static final LocalDate TODAY = LocalDate.now();
    // Periodo de referencia, en el futuro para que los límites del solapamiento queden lejos de hoy
    private static final LocalDate START = TODAY.plusDays(200);
    private static final LocalDate END = TODAY.plusDays(300);
    // Otro periodo, sin relación con el anterior
    private static final LocalDate LATER_START = TODAY.plusDays(500);
    private static final LocalDate LATER_END = TODAY.plusDays(600);

    private static final String MICROCHIP = "941000000000001";
    private static final String OTHER_MICROCHIP = "941000000000002";
    private static final String OLD_NUMBER = "LIC-001"; // el que pone createLicense
    private static final String NEW_NUMBER = "LIC-NEW";

    // ===================== A. @Valid (ADMIN) =====================

    // value null = el campo se envía como null
    private record InvalidBody(String label, String field, String value, String expectedMessage) {
        @Override
        public String toString() {
            return label;
        }
    }

    // Cada caso incumple una sola restricción, así que el message es exactamente su texto (sin nombre de campo)
    static Stream<InvalidBody> invalidCreateBodies() {
        return Stream.concat(Stream.of(
                        new InvalidBody("null organizationId", "organizationId", null, ORGANIZATION_REQUIRED_MESSAGE),
                        new InvalidBody("null personId", "personId", null, PERSON_REQUIRED_MESSAGE),
                        new InvalidBody("null dogId", "dogId", null, DOG_REQUIRED_MESSAGE)),
                invalidUpdateBodies());
    }

    static Stream<InvalidBody> invalidUpdateBodies() {
        return Stream.of(
                new InvalidBody("blank number", "licenseNumber", " ", NUMBER_REQUIRED_MESSAGE),
                new InvalidBody("number of 51 characters", "licenseNumber", "n".repeat(51), NUMBER_TOO_LONG_MESSAGE),
                new InvalidBody("null start date", "startDate", null, START_REQUIRED_MESSAGE),
                new InvalidBody("null end date", "endDate", null, END_REQUIRED_MESSAGE));
    }

    @ParameterizedTest
    @MethodSource("invalidCreateBodies")
    void createLicense_whenAdminWithInvalidBody_returnsBadRequestWithValidationMessageAndSavesNothing(InvalidBody invalid)
            throws Exception {
        Fixture f = fixture();
        ObjectNode body = licenseNode(f.organization(), f.dog(), START, END);
        body.put(invalid.field(), invalid.value());

        ResultActions result = send(f.admin(), HttpMethod.POST, URL, body.toString()).andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", invalid.expectedMessage(), URL);
        assertThat(competitionLicenseRepository.count()).isZero();
    }

    @ParameterizedTest
    @MethodSource("invalidUpdateBodies")
    void updateLicense_whenAdminWithInvalidBody_returnsBadRequestAndSavesNothing(InvalidBody invalid) throws Exception {
        Fixture f = fixture();
        CompetitionLicense license = createLicense(f.organization(), f.dog(), START, END);
        ObjectNode body = updateNode(NEW_NUMBER, LATER_START, LATER_END);
        body.put(invalid.field(), invalid.value());
        String uri = URL + "/" + license.getId();

        ResultActions result = send(f.admin(), HttpMethod.PUT, uri, body.toString()).andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", invalid.expectedMessage(), uri);
        assertUnchanged(license);
    }

    // ===================== B. Alta y reglas =====================

    @Test
    void createLicense_thenGetLicenses_returnsAndSavesEveryField() throws Exception {
        Fixture f = fixture();

        send(f.admin(), HttpMethod.POST, URL, licenseNode(f.organization(), f.dog(), START, END).toString())
                .andExpect(status().isCreated());

        CompetitionLicense saved = competitionLicenseRepository.findAll().get(0);
        assertThat(saved.getOrganization().getId()).isEqualTo(f.organization().getId());
        assertThat(saved.getPerson().getId()).isEqualTo(f.owner().getId());
        assertThat(saved.getDog().getId()).isEqualTo(f.dog().getId());
        assertThat(saved.getLicenseNumber()).isEqualTo(NEW_NUMBER);
        assertThat(saved.getStartDate()).isEqualTo(START);
        assertThat(saved.getEndDate()).isEqualTo(END);

        send(f.admin(), HttpMethod.GET, dogUri(f.dog()), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(saved.getId()))
                .andExpect(jsonPath("$[0].organization.id").value(f.organization().getId()))
                .andExpect(jsonPath("$[0].organization.shortName").value("FCAG"))
                .andExpect(jsonPath("$[0].person.id").value(f.owner().getId()))
                .andExpect(jsonPath("$[0].dog.id").value(f.dog().getId()))
                .andExpect(jsonPath("$[0].dog.microchip").value(MICROCHIP))
                .andExpect(jsonPath("$[0].licenseNumber").value(NEW_NUMBER))
                .andExpect(jsonPath("$[0].startDate").value(START.toString()))
                .andExpect(jsonPath("$[0].endDate").value(END.toString()));
    }

    @Test
    void createLicense_whenStartEqualsEnd_returnsCreated() throws Exception {
        Fixture f = fixture();

        send(f.admin(), HttpMethod.POST, URL, licenseNode(f.organization(), f.dog(), START, START).toString())
                .andExpect(status().isCreated());

        assertThat(competitionLicenseRepository.count()).isEqualTo(1);
    }

    @Test
    void createLicense_whenStartAfterEnd_returnsBadRequestAndSavesNothing() throws Exception {
        Fixture f = fixture();

        ResultActions result = send(f.admin(), HttpMethod.POST, URL,
                licenseNode(f.organization(), f.dog(), START, START.minusDays(1)).toString())
                .andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", DATES_MESSAGE, URL);
        assertThat(competitionLicenseRepository.count()).isZero();
    }

    // Solo ADMIN llega a esta regla (USER y ENTRENADOR reciben antes el 403)
    @Test
    void createLicense_whenPersonIsNotDogOwner_returnsBadRequestAndSavesNothing() throws Exception {
        Fixture f = fixture();
        ObjectNode body = licenseNode(f.organization(), f.dog(), START, END);
        body.put("personId", f.admin().getPerson().getId());

        ResultActions result = send(f.admin(), HttpMethod.POST, URL, body.toString()).andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", OWNER_MISMATCH_MESSAGE, URL);
        assertThat(competitionLicenseRepository.count()).isZero();
    }

    // CARACTERIZACIÓN: dos perros de la misma persona con el mismo número en la misma organización. El documento dice que
    // el número «no constituye un identificador único del sistema», pero solo pone como ejemplos organizaciones
    // distintas y renovaciones.
    @Test
    void createLicense_whenSameNumberForTwoDogsOfSamePerson_savesBoth() throws Exception {
        Fixture f = fixture();
        Dog second = createDog(f.owner(), OTHER_MICROCHIP);

        send(f.admin(), HttpMethod.POST, URL, licenseNode(f.organization(), f.dog(), START, END).toString())
                .andExpect(status().isCreated());
        send(f.admin(), HttpMethod.POST, URL, licenseNode(f.organization(), second, START, END).toString())
                .andExpect(status().isCreated());

        assertThat(competitionLicenseRepository.findAll())
                .extracting(CompetitionLicense::getLicenseNumber)
                .containsExactly(NEW_NUMBER, NEW_NUMBER);
    }

    // ===================== C. Solapamiento en el alta, contra la consulta real =====================

    private record Period(String label, LocalDate start, LocalDate end) {
        @Override
        public String toString() {
            return label;
        }
    }

    // Límites inclusivos: compartir un solo día ya es solaparse
    static Stream<Period> overlappingPeriods() {
        return Stream.of(
                new Period("shares only the last day", END, END.plusDays(50)),
                new Period("shares only the first day", START.minusDays(50), START),
                new Period("inside", START.plusDays(10), END.minusDays(10)),
                new Period("around", START.minusDays(10), END.plusDays(10)),
                new Period("identical", START, END));
    }

    @ParameterizedTest
    @MethodSource("overlappingPeriods")
    void createLicense_whenPeriodOverlaps_returnsConflictAndSavesNothing(Period period) throws Exception {
        Fixture f = fixture();
        createLicense(f.organization(), f.dog(), START, END);

        ResultActions result = send(f.admin(), HttpMethod.POST, URL,
                licenseNode(f.organization(), f.dog(), period.start(), period.end()).toString())
                .andExpect(status().isConflict());

        expectError(result, 409, "Conflict", OVERLAP_MESSAGE, URL);
        assertThat(competitionLicenseRepository.count()).isEqualTo(1);
    }

    private static final String BEFORE = "consecutive, before";
    private static final String AFTER = "consecutive, after";
    private static final String OTHER_ORGANIZATION = "same period, other organization";
    private static final String OTHER_DOG = "same period, other dog of the same person";

    @ParameterizedTest
    @ValueSource(strings = {BEFORE, AFTER, OTHER_ORGANIZATION, OTHER_DOG})
    void createLicense_whenNoOverlap_returnsCreated(String scenario) throws Exception {
        Fixture f = fixture();
        createLicense(f.organization(), f.dog(), START, END);

        ObjectNode body = switch (scenario) {
            case BEFORE -> licenseNode(f.organization(), f.dog(), START.minusDays(50), START.minusDays(1));
            case AFTER -> licenseNode(f.organization(), f.dog(), END.plusDays(1), END.plusDays(50));
            case OTHER_ORGANIZATION -> licenseNode(createOrganization("RSCE"), f.dog(), START, END);
            case OTHER_DOG -> licenseNode(f.organization(), createDog(f.owner(), OTHER_MICROCHIP), START, END);
            default -> throw new IllegalArgumentException(scenario);
        };

        send(f.admin(), HttpMethod.POST, URL, body.toString()).andExpect(status().isCreated());

        assertThat(competitionLicenseRepository.count()).isEqualTo(2);
    }

    // ===================== D. Consultas =====================

    @Test
    void getCurrentLicenses_whenExpiredRunningAndFuture_returnsOnlyRunningAndAllReturnsThree() throws Exception {
        Fixture f = fixture();
        CompetitionLicense expired = createLicense(f.organization(), f.dog(), TODAY.minusDays(400), TODAY.minusDays(35));
        CompetitionLicense running = createLicense(f.organization(), f.dog(), TODAY.minusDays(30), TODAY.plusDays(30));
        CompetitionLicense future = createLicense(f.organization(), f.dog(), TODAY.plusDays(35), TODAY.plusDays(400));
        createLicense(f.organization(), createDog(f.owner(), OTHER_MICROCHIP), TODAY.minusDays(30), TODAY.plusDays(30));

        send(f.admin(), HttpMethod.GET, dogUri(f.dog()) + "/current", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(running.getId()));
        send(f.admin(), HttpMethod.GET, dogUri(f.dog()), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", containsInAnyOrder(
                        expired.getId().intValue(), running.getId().intValue(), future.getId().intValue())));
    }

    @Test
    void getCurrentLicenses_whenNoneRunning_returnsEmptyList() throws Exception {
        Fixture f = fixture();
        createLicense(f.organization(), f.dog(), TODAY.minusDays(400), TODAY.minusDays(35));
        createLicense(f.organization(), f.dog(), TODAY.plusDays(35), TODAY.plusDays(400));

        send(f.admin(), HttpMethod.GET, dogUri(f.dog()) + "/current", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ===================== E. Corrección =====================

    @Test
    void updateLicense_whenEveryFieldChanges_returnsOkAndSaves() throws Exception {
        Fixture f = fixture();
        CompetitionLicense license = createLicense(f.organization(), f.dog(), START, END);

        send(f.admin(), HttpMethod.PUT, URL + "/" + license.getId(),
                updateJson(NEW_NUMBER, LATER_START, LATER_END))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.licenseNumber").value(NEW_NUMBER))
                .andExpect(jsonPath("$.startDate").value(LATER_START.toString()))
                .andExpect(jsonPath("$.endDate").value(LATER_END.toString()));

        assertSaved(license, NEW_NUMBER, LATER_START, LATER_END);
    }

    // DOMAIN_SEGURIDAD.md, «Licencias»: organización, persona y perro no se modifican; si se envían, se ignoran
    @Test
    void updateLicense_whenBodyHasOtherRelations_returnsOkAndKeepsThem() throws Exception {
        Fixture f = fixture();
        CompetitionLicense license = createLicense(f.organization(), f.dog(), START, END);
        ObjectNode body = updateNode(NEW_NUMBER, START, END);
        body.put("organizationId", createOrganization("RSCE").getId());
        body.put("personId", f.admin().getPerson().getId());
        body.put("dogId", createDog(f.admin().getPerson(), OTHER_MICROCHIP).getId());

        send(f.admin(), HttpMethod.PUT, URL + "/" + license.getId(), body.toString()).andExpect(status().isOk());

        CompetitionLicense saved = competitionLicenseRepository.findById(license.getId()).orElseThrow();
        assertThat(saved.getOrganization().getId()).isEqualTo(f.organization().getId());
        assertThat(saved.getPerson().getId()).isEqualTo(f.owner().getId());
        assertThat(saved.getDog().getId()).isEqualTo(f.dog().getId());
    }

    // No choca consigo misma
    @Test
    void updateLicense_whenKeepingDates_returnsOk() throws Exception {
        Fixture f = fixture();
        CompetitionLicense license = createLicense(f.organization(), f.dog(), START, END);

        send(f.admin(), HttpMethod.PUT, URL + "/" + license.getId(), updateJson(NEW_NUMBER, START, END))
                .andExpect(status().isOk());

        assertSaved(license, NEW_NUMBER, START, END);
    }

    @Test
    void updateLicense_whenShorteningPeriod_returnsOk() throws Exception {
        Fixture f = fixture();
        CompetitionLicense license = createLicense(f.organization(), f.dog(), START, END);

        send(f.admin(), HttpMethod.PUT, URL + "/" + license.getId(),
                updateJson(OLD_NUMBER, START.plusDays(10), END.minusDays(10)))
                .andExpect(status().isOk());

        assertSaved(license, OLD_NUMBER, START.plusDays(10), END.minusDays(10));
    }

    static Stream<Period> periodsSharingOneDay() {
        return overlappingPeriods().limit(2);
    }

    @ParameterizedTest
    @MethodSource("periodsSharingOneDay")
    void updateLicense_whenOverlappingAnotherLicense_returnsConflictAndSavesNothing(Period period) throws Exception {
        Fixture f = fixture();
        createLicense(f.organization(), f.dog(), START, END);
        CompetitionLicense target = createLicense(f.organization(), f.dog(), LATER_START, LATER_END);
        String uri = URL + "/" + target.getId();

        ResultActions result = send(f.admin(), HttpMethod.PUT, uri, updateJson(NEW_NUMBER, period.start(), period.end()))
                .andExpect(status().isConflict());

        expectError(result, 409, "Conflict", OVERLAP_MESSAGE, uri);
        assertUnchanged(target);
    }

    @ParameterizedTest
    @ValueSource(strings = {OTHER_ORGANIZATION, OTHER_DOG, AFTER})
    void updateLicense_whenNoOverlap_returnsOk(String scenario) throws Exception {
        Fixture f = fixture();
        Organization organization = scenario.equals(OTHER_ORGANIZATION) ? createOrganization("RSCE") : f.organization();
        Dog dog = scenario.equals(OTHER_DOG) ? createDog(f.owner(), OTHER_MICROCHIP) : f.dog();
        createLicense(organization, dog, START, END);
        CompetitionLicense target = createLicense(f.organization(), f.dog(), LATER_START, LATER_END);
        LocalDate start = scenario.equals(AFTER) ? END.plusDays(1) : START;
        LocalDate end = scenario.equals(AFTER) ? END.plusDays(50) : END;

        send(f.admin(), HttpMethod.PUT, URL + "/" + target.getId(), updateJson(NEW_NUMBER, start, end))
                .andExpect(status().isOk());

        assertSaved(target, NEW_NUMBER, start, end);
    }

    @Test
    void updateLicense_whenStartAfterEnd_returnsBadRequestAndSavesNothing() throws Exception {
        Fixture f = fixture();
        CompetitionLicense license = createLicense(f.organization(), f.dog(), START, END);
        String uri = URL + "/" + license.getId();

        ResultActions result = send(f.admin(), HttpMethod.PUT, uri, updateJson(NEW_NUMBER, START, START.minusDays(1)))
                .andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", DATES_MESSAGE, uri);
        assertUnchanged(license);
    }

    // ===================== F. Parámetros de la URL =====================

    // CARACTERIZACIÓN: un id no numérico responde 400 antes de llegar al Service, también para USER.
    // DOMAIN_SEGURIDAD.md lo documenta para Recibos, pero no para Licencias.
    @ParameterizedTest
    @ValueSource(strings = {URL + "/dog/abc", URL + "/dog/abc/current"})
    void getLicenses_whenDogIdIsNotNumericAndUser_returnsBadRequest(String uri) throws Exception {
        AppUser user = createUser(USER_USERNAME, Role.ROLE_USER);

        ResultActions result = send(user, HttpMethod.GET, uri, null).andExpect(status().isBadRequest());

        expectError(result, 400, "Bad Request", "dogId: el valor 'abc' no es válido para el tipo Long.", uri);
    }

    // ===================== G. Barra final =====================

    // Documentado (BACKLOG.md): una ruta con barra final no existe y responde 404
    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("trailingSlashRoutes")
    void route_whenTrailingSlashAndUser_returnsNotFound(HttpMethod method, String suffix) throws Exception {
        AppUser user = createUser(USER_USERNAME, Role.ROLE_USER);
        Dog dog = createDog(user.getPerson(), MICROCHIP);
        String uri = URL + suffix.replace("{dogId}", dog.getId().toString());
        String body = method == HttpMethod.GET ? null
                : licenseNode(createOrganization("FCAG"), dog, START, END).toString();

        send(user, method, uri, body).andExpect(status().isNotFound());

        assertThat(competitionLicenseRepository.count()).isZero();
    }

    static Stream<Arguments> trailingSlashRoutes() {
        return Stream.of(
                Arguments.of(HttpMethod.GET, "/dog/{dogId}/"),
                Arguments.of(HttpMethod.GET, "/dog/{dogId}/current/"),
                Arguments.of(HttpMethod.POST, "/"));
    }

    @Test
    void updateLicense_whenTrailingSlashAndAdmin_returnsNotFound() throws Exception {
        Fixture f = fixture();
        CompetitionLicense license = createLicense(f.organization(), f.dog(), START, END);

        send(f.admin(), HttpMethod.PUT, URL + "/" + license.getId() + "/", updateJson(NEW_NUMBER, START, END))
                .andExpect(status().isNotFound());

        assertUnchanged(license);
    }

    // CARACTERIZACIÓN: el matcher «/api/competition-licenses/**» cubre la ruta con barra final, así que el filtro
    // rechaza a USER con 403 antes de que Spring MVC compruebe que la ruta no existe. Ningún documento lo recoge.
    @Test
    void updateLicense_whenTrailingSlashAndUser_returnsForbiddenFromFilter() throws Exception {
        AppUser user = createUser(USER_USERNAME, Role.ROLE_USER);
        CompetitionLicense license = createLicense(createOrganization("FCAG"),
                createDog(user.getPerson(), MICROCHIP), START, END);

        send(user, HttpMethod.PUT, URL + "/" + license.getId() + "/", updateJson(NEW_NUMBER, START, END))
                .andExpect(status().isForbidden());

        assertUnchanged(license);
    }

    // ===================== Helpers =====================

    // ADMIN que actúa, y una organización y un perro de otra persona
    private record Fixture(AppUser admin, Organization organization, Person owner, Dog dog) {
    }

    private Fixture fixture() {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person owner = createPerson("other@test.example", MembershipType.FULL_PARTNER);
        return new Fixture(admin, createOrganization("FCAG"), owner, createDog(owner, MICROCHIP));
    }

    private void assertSaved(CompetitionLicense license, String number, LocalDate start, LocalDate end) {
        CompetitionLicense saved = competitionLicenseRepository.findById(license.getId()).orElseThrow();
        assertThat(saved.getLicenseNumber()).isEqualTo(number);
        assertThat(saved.getStartDate()).isEqualTo(start);
        assertThat(saved.getEndDate()).isEqualTo(end);
    }

    private void assertUnchanged(CompetitionLicense license) {
        assertSaved(license, OLD_NUMBER, license.getStartDate(), license.getEndDate());
    }

    private static String dogUri(Dog dog) {
        return URL + "/dog/" + dog.getId();
    }

    // Alta para el propietario del perro
    private ObjectNode licenseNode(Organization organization, Dog dog, LocalDate startDate, LocalDate endDate) {
        CompetitionLicenseRequestDTO dto = new CompetitionLicenseRequestDTO();
        dto.setOrganizationId(organization.getId());
        dto.setPersonId(dog.getOwner().getId());
        dto.setDogId(dog.getId());
        dto.setLicenseNumber(NEW_NUMBER);
        dto.setStartDate(startDate);
        dto.setEndDate(endDate);
        return objectMapper.valueToTree(dto);
    }

    private ObjectNode updateNode(String licenseNumber, LocalDate startDate, LocalDate endDate) {
        CompetitionLicenseUpdateRequestDTO dto = new CompetitionLicenseUpdateRequestDTO();
        dto.setLicenseNumber(licenseNumber);
        dto.setStartDate(startDate);
        dto.setEndDate(endDate);
        return objectMapper.valueToTree(dto);
    }

    private String updateJson(String licenseNumber, LocalDate startDate, LocalDate endDate) {
        return updateNode(licenseNumber, startDate, endDate).toString();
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
