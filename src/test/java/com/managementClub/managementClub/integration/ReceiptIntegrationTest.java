package com.managementClub.managementClub.integration;

import com.managementClub.managementClub.model.dto.GenerateReceiptRequestDTO;
import com.managementClub.managementClub.model.dto.ReceiptLineRequestDTO;
import com.managementClub.managementClub.model.entity.AppUser;
import com.managementClub.managementClub.model.entity.Person;
import com.managementClub.managementClub.model.entity.Receipt;
import com.managementClub.managementClub.model.entity.ReceiptLine;
import com.managementClub.managementClub.model.enums.MembershipType;
import com.managementClub.managementClub.model.enums.ReceiptLineStatus;
import com.managementClub.managementClub.model.enums.ReceiptStatus;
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// #119: recibos y líneas de recibo. USER y ENTRENADOR tienen los mismos permisos (DOMAIN_SEGURIDAD.md),
// por eso los tests de rol se parametrizan con los dos.
// Un 403 solo se da por bueno si hay un caso de ADMIN en esta clase que demuestre que la ruta funciona (controles positivos).
// Los HEAD se comprueban solo por status: el servlet descarta el cuerpo de la respuesta a HEAD.
class ReceiptIntegrationTest extends AbstractIntegrationTest {

    // Quién rechaza: el filtro (SecurityConfig) o el Service
    private static final String FILTER_FORBIDDEN_MESSAGE = "No tienes permiso para realizar esta acción.";
    private static final String UNAUTHENTICATED_MESSAGE = "No autenticado. Se requiere un token válido.";
    private static final String RECEIPT_FORBIDDEN_MESSAGE = "No tienes permiso para ver este recibo.";
    private static final String RECEIPTS_OF_PERSON_FORBIDDEN_MESSAGE = "No tienes permiso para ver los recibos de esta persona.";
    private static final String LINES_OF_PERSON_FORBIDDEN_MESSAGE = "No tienes permiso para ver las líneas de recibo de esta persona.";
    private static final String RECEIPT_NOT_FOUND_MESSAGE = "Recibo con identificador " + NON_EXISTENT_ID + " no encontrado.";
    private static final String PERSON_NOT_FOUND_MESSAGE = "Persona con identificador " + NON_EXISTENT_ID + " no encontrada.";
    private static final String LINE_NOT_FOUND_MESSAGE = "Línea de recibo con identificador " + NON_EXISTENT_ID + " no encontrada.";
    private static final String EMPTY_RECEIPT_MESSAGE = "No se puede generar un recibo sin líneas seleccionadas ni cuota incluida.";
    private static final String INVALID_STATUS_MESSAGE = "status: el valor 'INVALID' no es válido para el tipo ReceiptLineStatus.";
    private static final String PERSON_REQUIRED_MESSAGE = "La persona es obligatoria.";
    private static final String INCLUDE_QUOTA_REQUIRED_MESSAGE = "Debe especificarse si se incluye la cuota propuesta.";

    private static final String RECEIPT_URL = "/api/receipt";
    private static final String LINES_URL = "/api/receipt-lines";

    private record Route(String label, HttpMethod method, String uri, String body) {
        @Override
        public String toString() {
            return label;
        }
    }

    // Rutas que solo puede invocar ADMIN (por rol, en el filtro). Los ids de recurso no existen a propósito:
    // el filtro rechaza antes de que nadie mire si existen.
    private static List<Route> adminOnlyRoutes() {
        return List.of(
                new Route("GET proposal", HttpMethod.GET, RECEIPT_URL + "/proposal", null),
                new Route("POST generate", HttpMethod.POST, RECEIPT_URL + "/generate", "{}"),
                new Route("POST generate-batch", HttpMethod.POST, RECEIPT_URL + "/generate-batch", "[]"),
                new Route("PATCH pay", HttpMethod.PATCH, RECEIPT_URL + "/" + NON_EXISTENT_ID + "/pay", null),
                new Route("PATCH return", HttpMethod.PATCH, RECEIPT_URL + "/" + NON_EXISTENT_ID + "/return", null),
                new Route("POST line", HttpMethod.POST, LINES_URL, "{}"),
                new Route("PUT line", HttpMethod.PUT, LINES_URL + "/" + NON_EXISTENT_ID, "{}"),
                new Route("DELETE line", HttpMethod.DELETE, LINES_URL + "/" + NON_EXISTENT_ID, null));
    }

    // Todas las rutas del controller, incluidos los HEAD
    private static List<Route> allRoutes() {
        return Stream.concat(adminOnlyRoutes().stream(), Stream.of(
                new Route("HEAD proposal", HttpMethod.HEAD, RECEIPT_URL + "/proposal", null),
                new Route("GET receipts by person", HttpMethod.GET, RECEIPT_URL + "/by-person/" + NON_EXISTENT_ID, null),
                new Route("HEAD receipts by person", HttpMethod.HEAD, RECEIPT_URL + "/by-person/" + NON_EXISTENT_ID, null),
                new Route("GET receipt detail", HttpMethod.GET, RECEIPT_URL + "/" + NON_EXISTENT_ID, null),
                new Route("GET lines by person", HttpMethod.GET, LINES_URL + "/by-person/" + NON_EXISTENT_ID, null),
                new Route("HEAD lines by person", HttpMethod.HEAD, LINES_URL + "/by-person/" + NON_EXISTENT_ID, null)))
                .toList();
    }

    static Stream<Route> allRoutesSource() {
        return allRoutes().stream();
    }

    static Stream<Arguments> userAndTrainerWithAdminOnlyRoutes() {
        return userAndTrainerWith(adminOnlyRoutes().toArray());
    }

    static Stream<Arguments> userAndTrainerWithOwnWrites() {
        return userAndTrainerWith("PATCH pay", "PATCH return", "PUT line", "DELETE line");
    }

    private static Stream<Arguments> userAndTrainerWith(Object... values) {
        return Stream.of(Role.ROLE_USER, Role.ROLE_TRAINER)
                .flatMap(role -> Arrays.stream(values).map(value -> Arguments.of(role, value)));
    }

    // ===================== Sin token: 401 en cada ruta =====================

    @ParameterizedTest
    @MethodSource("allRoutesSource")
    void route_withoutToken_returnsUnauthorized(Route route) throws Exception {
        ResultActions result = mockMvc.perform(build(route)).andExpect(status().isUnauthorized());

        if (route.method() != HttpMethod.HEAD) {
            result.andExpect(jsonPath("$.status").value(401))
                    .andExpect(jsonPath("$.message").value(UNAUTHENTICATED_MESSAGE));
        }
    }

    // ===================== Rechazo por rol en el filtro (USER y ENTRENADOR) =====================

    // También con cuerpo inválido y con recurso inexistente: el filtro actúa antes de @Valid y antes de buscar el recurso
    @ParameterizedTest
    @MethodSource("userAndTrainerWithAdminOnlyRoutes")
    void adminOnlyRoute_whenUserOrTrainer_returnsForbidden(Role role, Route route) throws Exception {
        AppUser appUser = createUser("member", role);

        mockMvc.perform(build(route).header(HttpHeaders.AUTHORIZATION, bearer(appUser)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value(FILTER_FORBIDDEN_MESSAGE));
    }

    // Con recurso propio: un socio no paga, no devuelve ni toca líneas ni siquiera de lo suyo
    @ParameterizedTest
    @MethodSource("userAndTrainerWithOwnWrites")
    void adminOnlyWrite_whenUserOrTrainerOnOwnResource_returnsForbidden(Role role, String write) throws Exception {
        AppUser appUser = createUser("member", role);
        Person ownPerson = appUser.getPerson();
        Receipt ownReceipt = createReceipt(ownPerson, ReceiptStatus.ISSUED, new BigDecimal("10.00"));
        ReceiptLine ownPendingLine = createReceiptLine(ownPerson, ReceiptLineStatus.PENDING, null);

        MockHttpServletRequestBuilder request = switch (write) {
            case "PATCH pay" -> patch(RECEIPT_URL + "/{id}/pay", ownReceipt.getId());
            case "PATCH return" -> patch(RECEIPT_URL + "/{id}/return", ownReceipt.getId());
            case "PUT line" -> put(LINES_URL + "/{id}", ownPendingLine.getId())
                    .contentType(MediaType.APPLICATION_JSON).content(lineBody(ownPerson, "Nuevo concepto", "25.50"));
            case "DELETE line" -> delete(LINES_URL + "/{id}", ownPendingLine.getId());
            default -> throw new IllegalArgumentException(write);
        };

        mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(appUser)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value(FILTER_FORBIDDEN_MESSAGE));

        // Y no ha pasado nada
        assertThat(receiptRepository.findById(ownReceipt.getId()).orElseThrow().getStatus()).isEqualTo(ReceiptStatus.ISSUED);
        assertThat(receiptLineRepository.findById(ownPendingLine.getId())).isPresent();
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void headReceiptProposal_whenUserOrTrainer_returnsForbidden(Role role) throws Exception {
        AppUser appUser = createUser("member", role);

        mockMvc.perform(head(RECEIPT_URL + "/proposal").header(HttpHeaders.AUTHORIZATION, bearer(appUser)))
                .andExpect(status().isForbidden());
    }

    // ===================== Controles positivos de ADMIN (la ruta funciona) =====================

    @Test
    void getReceiptProposal_whenAdmin_returnsOkWithPersonWithPendingLine() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person trainee = createPerson("trainee@test.example", MembershipType.INITIATION_TRAINING);
        createReceiptLine(trainee, ReceiptLineStatus.PENDING, null);

        mockMvc.perform(get(RECEIPT_URL + "/proposal").header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.person.id == " + trainee.getId() + ")]").exists());
    }

    @Test
    void headReceiptProposal_whenAdmin_returnsOk() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        mockMvc.perform(head(RECEIPT_URL + "/proposal").header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk());
    }

    @Test
    void generateReceipt_whenAdmin_returnsCreatedAndIssuesLine() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person person = createPerson("member@test.example", MembershipType.FULL_PARTNER);
        ReceiptLine line = createReceiptLine(person, ReceiptLineStatus.PENDING, null);

        postGenerate(admin, person, List.of(line.getId()), false)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.person.id").value(person.getId()))
                .andExpect(jsonPath("$.status").value("ISSUED"))
                .andExpect(jsonPath("$.amount").value(10.0));

        assertThat(receiptRepository.count()).isEqualTo(1);
        ReceiptLine reloaded = receiptLineRepository.findById(line.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(ReceiptLineStatus.ISSUED);
        assertThat(reloaded.getReceipt()).isNotNull();
    }

    @Test
    void generateReceiptBatch_whenAdmin_returnsOkWithSummary() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person person = createPerson("member@test.example", MembershipType.FULL_PARTNER);
        ReceiptLine line = createReceiptLine(person, ReceiptLineStatus.PENDING, null);

        postBatch(admin, List.of(generateRequest(person, List.of(line.getId()), false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.successCount").value(1))
                .andExpect(jsonPath("$.failureCount").value(0))
                .andExpect(jsonPath("$.results[0].success").value(true));
    }

    @Test
    void markAsPaid_whenAdmin_returnsPaidReceiptAndPaidLines() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person person = createPerson("member@test.example", MembershipType.FULL_PARTNER);
        Receipt receipt = createReceipt(person, ReceiptStatus.ISSUED, new BigDecimal("10.00"));
        ReceiptLine line = createReceiptLine(person, ReceiptLineStatus.ISSUED, receipt);

        mockMvc.perform(patch(RECEIPT_URL + "/{id}/pay", receipt.getId()).header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.lines[0].status").value("PAID"));

        assertThat(receiptLineRepository.findById(line.getId()).orElseThrow().getStatus()).isEqualTo(ReceiptLineStatus.PAID);
    }

    @Test
    void markAsReturned_whenAdmin_returnsReturnedReceiptAndCreatesPendingLine() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person person = createPerson("member@test.example", MembershipType.FULL_PARTNER);
        Receipt receipt = createReceipt(person, ReceiptStatus.ISSUED, new BigDecimal("10.00"));
        createReceiptLine(person, ReceiptLineStatus.ISSUED, receipt);

        mockMvc.perform(patch(RECEIPT_URL + "/{id}/return", receipt.getId()).header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RETURNED"));

        // Línea de devolución: total del recibo (10,00) más la penalización (2,48)
        List<ReceiptLine> pending = receiptLineRepository.findByPersonAndStatusOrderByDateDesc(person, ReceiptLineStatus.PENDING);
        assertThat(pending).hasSize(1);
        assertThat(pending.get(0).getAmount()).isEqualByComparingTo("12.48");
    }

    @Test
    void createReceiptLine_whenAdmin_returnsCreatedPendingLine() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person person = createPerson("member@test.example", MembershipType.FULL_PARTNER);

        mockMvc.perform(post(LINES_URL)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(lineBody(person, "Material", "25.50")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.person.id").value(person.getId()))
                .andExpect(jsonPath("$.concept").value("Material"))
                .andExpect(jsonPath("$.status").value("PENDING"));

        assertThat(receiptLineRepository.count()).isEqualTo(1);
    }

    @Test
    void updateReceiptLine_whenAdmin_returnsOkWithNewData() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person person = createPerson("member@test.example", MembershipType.FULL_PARTNER);
        ReceiptLine line = createReceiptLine(person, ReceiptLineStatus.PENDING, null);

        mockMvc.perform(put(LINES_URL + "/{id}", line.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(lineBody(person, "Concepto nuevo", "25.50")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.concept").value("Concepto nuevo"))
                .andExpect(jsonPath("$.amount").value(25.5));

        assertThat(receiptLineRepository.findById(line.getId()).orElseThrow().getConcept()).isEqualTo("Concepto nuevo");
    }

    @Test
    void deleteReceiptLine_whenAdmin_returnsNoContentAndDeletesLine() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person person = createPerson("member@test.example", MembershipType.FULL_PARTNER);
        ReceiptLine line = createReceiptLine(person, ReceiptLineStatus.PENDING, null);

        mockMvc.perform(delete(LINES_URL + "/{id}", line.getId()).header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isNoContent());

        assertThat(receiptLineRepository.count()).isZero();
    }

    // Controles positivos de las lecturas: ADMIN ve lo de cualquier persona
    @Test
    void getReceiptDetail_whenAdminReadsOtherPersonReceipt_returnsOk() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Receipt receipt = createReceipt(createPerson("other@test.example", MembershipType.FULL_PARTNER),
                ReceiptStatus.ISSUED, new BigDecimal("10.00"));

        mockMvc.perform(get(RECEIPT_URL + "/{id}", receipt.getId()).header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(receipt.getId()));
    }

    @Test
    void getReceiptsByPersonId_whenAdminReadsOtherPerson_returnsOk() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);
        createReceipt(other, ReceiptStatus.ISSUED, new BigDecimal("10.00"));

        mockMvc.perform(get(RECEIPT_URL + "/by-person/{id}", other.getId()).header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void findLinesByPerson_whenAdminReadsOtherPerson_returnsOk() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);
        createReceiptLine(other, ReceiptLineStatus.PENDING, null);

        mockMvc.perform(get(LINES_URL + "/by-person/{id}", other.getId()).header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    // ===================== Propios datos (Service): detalle de un recibo =====================

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void getReceiptDetail_whenOwnReceipt_returnsReceiptWithLines(Role role) throws Exception {
        AppUser appUser = createUser("member", role);
        Receipt receipt = createReceipt(appUser.getPerson(), ReceiptStatus.ISSUED, new BigDecimal("10.00"));
        createReceiptLine(appUser.getPerson(), ReceiptLineStatus.ISSUED, receipt);

        mockMvc.perform(get(RECEIPT_URL + "/{id}", receipt.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(appUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(receipt.getId()))
                .andExpect(jsonPath("$.person.id").value(appUser.getPerson().getId()))
                .andExpect(jsonPath("$.status").value("ISSUED"))
                .andExpect(jsonPath("$.lines.length()").value(1));
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void getReceiptDetail_whenOtherPersonReceipt_returnsForbidden(Role role) throws Exception {
        AppUser appUser = createUser("member", role);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);
        Receipt otherReceipt = createReceipt(other, ReceiptStatus.ISSUED, new BigDecimal("10.00"));

        // El mensaje distingue este 403 (Service) del del filtro
        expectError(mockMvc.perform(get(RECEIPT_URL + "/{id}", otherReceipt.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(appUser))),
                403, RECEIPT_FORBIDDEN_MESSAGE);
    }

    // ===================== Propiedad antes que existencia =====================

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void getReceiptDetail_whenNonExistentAndUserOrTrainer_returnsForbidden(Role role) throws Exception {
        AppUser appUser = createUser("member", role);

        expectError(mockMvc.perform(get(RECEIPT_URL + "/{id}", NON_EXISTENT_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(appUser))),
                403, RECEIPT_FORBIDDEN_MESSAGE);
    }

    @Test
    void getReceiptDetail_whenNonExistentAndAdmin_returnsNotFound() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        expectError(mockMvc.perform(get(RECEIPT_URL + "/{id}", NON_EXISTENT_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))),
                404, RECEIPT_NOT_FOUND_MESSAGE);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void getReceiptsByPersonId_whenNonExistentPersonAndUserOrTrainer_returnsForbidden(Role role) throws Exception {
        AppUser appUser = createUser("member", role);

        expectError(mockMvc.perform(get(RECEIPT_URL + "/by-person/{id}", NON_EXISTENT_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(appUser))),
                403, RECEIPTS_OF_PERSON_FORBIDDEN_MESSAGE);
    }

    @Test
    void getReceiptsByPersonId_whenNonExistentPersonAndAdmin_returnsNotFound() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        expectError(mockMvc.perform(get(RECEIPT_URL + "/by-person/{id}", NON_EXISTENT_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))),
                404, PERSON_NOT_FOUND_MESSAGE);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void findLinesByPerson_whenNonExistentPersonAndUserOrTrainer_returnsForbidden(Role role) throws Exception {
        AppUser appUser = createUser("member", role);

        expectError(mockMvc.perform(get(LINES_URL + "/by-person/{id}", NON_EXISTENT_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(appUser))),
                403, LINES_OF_PERSON_FORBIDDEN_MESSAGE);
    }

    @Test
    void findLinesByPerson_whenNonExistentPersonAndAdmin_returnsNotFound() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        expectError(mockMvc.perform(get(LINES_URL + "/by-person/{id}", NON_EXISTENT_ID)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))),
                404, PERSON_NOT_FOUND_MESSAGE);
    }

    // ===================== Lecturas por persona: propias 200, ajenas 403 =====================

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void getReceiptsByPersonId_whenOwnPerson_returnsOwnReceiptsOnly(Role role) throws Exception {
        AppUser appUser = createUser("member", role);
        Receipt own = createReceipt(appUser.getPerson(), ReceiptStatus.ISSUED, new BigDecimal("10.00"));
        createReceipt(createPerson("other@test.example", MembershipType.FULL_PARTNER), ReceiptStatus.ISSUED, new BigDecimal("10.00"));

        mockMvc.perform(get(RECEIPT_URL + "/by-person/{id}", appUser.getPerson().getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(appUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(own.getId()));
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void getReceiptsByPersonId_whenOtherPerson_returnsForbidden(Role role) throws Exception {
        AppUser appUser = createUser("member", role);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);

        expectError(mockMvc.perform(get(RECEIPT_URL + "/by-person/{id}", other.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(appUser))),
                403, RECEIPTS_OF_PERSON_FORBIDDEN_MESSAGE);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void findLinesByPerson_whenOwnPerson_returnsOwnLinesInEveryStatus(Role role) throws Exception {
        AppUser appUser = createUser("member", role);
        createReceiptLine(appUser.getPerson(), ReceiptLineStatus.PENDING, null);
        Receipt receipt = createReceipt(appUser.getPerson(), ReceiptStatus.ISSUED, new BigDecimal("10.00"));
        createReceiptLine(appUser.getPerson(), ReceiptLineStatus.ISSUED, receipt);
        createReceiptLine(createPerson("other@test.example", MembershipType.FULL_PARTNER), ReceiptLineStatus.PENDING, null);

        mockMvc.perform(get(LINES_URL + "/by-person/{id}", appUser.getPerson().getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(appUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(get(LINES_URL + "/by-person/{id}", appUser.getPerson().getId())
                        .param("status", "PENDING")
                        .header(HttpHeaders.AUTHORIZATION, bearer(appUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("PENDING"));
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void findLinesByPerson_whenOtherPerson_returnsForbidden(Role role) throws Exception {
        AppUser appUser = createUser("member", role);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);
        createReceiptLine(other, ReceiptLineStatus.PENDING, null);

        expectError(mockMvc.perform(get(LINES_URL + "/by-person/{id}", other.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(appUser))),
                403, LINES_OF_PERSON_FORBIDDEN_MESSAGE);
    }

    // La conversión del parámetro ocurre antes del Service: 400 aunque la persona sea ajena
    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void findLinesByPerson_whenInvalidStatusAndOtherPerson_returnsBadRequest(Role role) throws Exception {
        AppUser appUser = createUser("member", role);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);

        expectError(mockMvc.perform(get(LINES_URL + "/by-person/{id}", other.getId())
                        .param("status", "INVALID")
                        .header(HttpHeaders.AUTHORIZATION, bearer(appUser))),
                400, INVALID_STATUS_MESSAGE);
    }

    // Un HEAD por familia (sin matcher de HEAD propio: llega al Service, que aplica la propiedad)
    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void headReceiptsByPersonId_whenOtherPerson_returnsForbidden(Role role) throws Exception {
        AppUser appUser = createUser("member", role);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);

        mockMvc.perform(head(RECEIPT_URL + "/by-person/{id}", other.getId()).header(HttpHeaders.AUTHORIZATION, bearer(appUser)))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void headReceiptsByPersonId_whenOwnPerson_returnsOk(Role role) throws Exception {
        AppUser appUser = createUser("member", role);

        mockMvc.perform(head(RECEIPT_URL + "/by-person/{id}", appUser.getPerson().getId()).header(HttpHeaders.AUTHORIZATION, bearer(appUser)))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void headLinesByPerson_whenOtherPerson_returnsForbidden(Role role) throws Exception {
        AppUser appUser = createUser("member", role);
        Person other = createPerson("other@test.example", MembershipType.FULL_PARTNER);

        mockMvc.perform(head(LINES_URL + "/by-person/{id}", other.getId()).header(HttpHeaders.AUTHORIZATION, bearer(appUser)))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ROLE_USER", "ROLE_TRAINER"})
    void headLinesByPerson_whenOwnPerson_returnsOk(Role role) throws Exception {
        AppUser appUser = createUser("member", role);

        mockMvc.perform(head(LINES_URL + "/by-person/{id}", appUser.getPerson().getId()).header(HttpHeaders.AUTHORIZATION, bearer(appUser)))
                .andExpect(status().isOk());
    }

    // ===================== @Valid =====================

    @Test
    void generateReceipt_whenAdminWithInvalidBody_returnsBadRequest() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        mockMvc.perform(post(RECEIPT_URL + "/generate")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message", containsString(PERSON_REQUIRED_MESSAGE)))
                .andExpect(jsonPath("$.message", containsString(INCLUDE_QUOTA_REQUIRED_MESSAGE)));
    }

    static Stream<Arguments> invalidLineBodies() {
        return Stream.of(
                Arguments.of("blank concept", "   ", "10.00", "El concepto es obligatorio."),
                Arguments.of("too many decimals", "Material", "10.123",
                        "El importe debe tener un máximo de 10 dígitos enteros y 2 decimales."));
    }

    // Sin validación, el concepto en blanco o el importe con 3 decimales se guardarían (201)
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidLineBodies")
    void createReceiptLine_whenAdminWithInvalidBody_returnsBadRequestAndSavesNothing(
            String caseName, String concept, String amount, String message) throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person person = createPerson("member@test.example", MembershipType.FULL_PARTNER);

        expectError(mockMvc.perform(post(LINES_URL)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(lineBody(person, concept, amount))),
                400, message);

        assertThat(receiptLineRepository.count()).isZero();
    }

    // ===================== Transacción (ADR-013): solo la integración puede verla =====================

    @Test
    void generateReceipt_whenSecondLineDoesNotExist_rollsBackReceiptAndFirstLine() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person person = createPerson("member@test.example", MembershipType.FULL_PARTNER);
        ReceiptLine firstLine = createReceiptLine(person, ReceiptLineStatus.PENDING, null);

        expectError(postGenerate(admin, person, List.of(firstLine.getId(), NON_EXISTENT_ID), false),
                404, LINE_NOT_FOUND_MESSAGE);

        assertNothingPersisted(firstLine);
    }

    @Test
    void generateReceipt_whenSecondLineNotPending_rollsBackReceiptAndFirstLine() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person person = createPerson("member@test.example", MembershipType.FULL_PARTNER);
        ReceiptLine firstLine = createReceiptLine(person, ReceiptLineStatus.PENDING, null);
        Receipt oldReceipt = createReceipt(person, ReceiptStatus.PAID, new BigDecimal("10.00"));
        ReceiptLine paidLine = createReceiptLine(person, ReceiptLineStatus.PAID, oldReceipt);

        expectError(postGenerate(admin, person, List.of(firstLine.getId(), paidLine.getId()), false),
                400, "La línea de recibo con identificador " + paidLine.getId()
                        + " no puede incluirse en un recibo porque no está en estado pendiente.");

        // Solo queda el recibo anterior: el nuevo se deshizo
        assertThat(receiptRepository.count()).isEqualTo(1);
        assertThat(receiptLineRepository.findById(firstLine.getId()).orElseThrow().getStatus()).isEqualTo(ReceiptLineStatus.PENDING);
    }

    // El recibo se guarda y luego falla (la cuota se ignora en silencio para iniciación y no quedan líneas)
    @Test
    void generateReceipt_whenQuotaIgnoredAndNoLines_returnsBadRequestAndLeavesNoReceipt() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person trainee = createPerson("trainee@test.example", MembershipType.INITIATION_TRAINING);

        expectError(postGenerate(admin, trainee, List.of(), true), 400, EMPTY_RECEIPT_MESSAGE);

        assertThat(receiptRepository.count()).isZero();
    }

    // ===================== Lote: cada recibo en su propia transacción =====================

    @Test
    void generateReceiptBatch_whenSecondPersonDoesNotExist_confirmsFirstReceipt() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person person = createPerson("member@test.example", MembershipType.FULL_PARTNER);
        ReceiptLine line = createReceiptLine(person, ReceiptLineStatus.PENDING, null);
        Person ghost = new Person();
        ghost.setId(NON_EXISTENT_ID);

        postBatch(admin, List.of(
                generateRequest(person, List.of(line.getId()), false),
                generateRequest(ghost, List.of(), true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.successCount").value(1))
                .andExpect(jsonPath("$.failureCount").value(1))
                .andExpect(jsonPath("$.results[0].success").value(true))
                .andExpect(jsonPath("$.results[1].success").value(false))
                .andExpect(jsonPath("$.results[1].errorMessage").value(PERSON_NOT_FOUND_MESSAGE));

        // El primer recibo está confirmado en la BD
        assertThat(receiptRepository.count()).isEqualTo(1);
        assertThat(receiptLineRepository.findById(line.getId()).orElseThrow().getStatus()).isEqualTo(ReceiptLineStatus.ISSUED);
    }

    // @Valid rechaza el lote entero antes de procesar nada
    @Test
    void generateReceiptBatch_whenAnElementIsInvalid_returnsBadRequestAndCreatesNothing() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        Person person = createPerson("member@test.example", MembershipType.FULL_PARTNER);
        ReceiptLine line = createReceiptLine(person, ReceiptLineStatus.PENDING, null);

        mockMvc.perform(post(RECEIPT_URL + "/generate-batch")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"personId\":" + person.getId() + ",\"selectedReceiptLineIds\":[" + line.getId() + "]}]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        assertThat(receiptRepository.count()).isZero();
        assertThat(receiptLineRepository.findById(line.getId()).orElseThrow().getStatus()).isEqualTo(ReceiptLineStatus.PENDING);
    }

    // ===================== Helpers de la clase =====================

    private MockHttpServletRequestBuilder build(Route route) {
        MockHttpServletRequestBuilder builder = MockMvcRequestBuilders.request(route.method(), route.uri());
        if (route.body() != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(route.body());
        }
        return builder;
    }

    // status + message: así se distingue quién rechaza cuando dos caminos dan el mismo código
    private void expectError(ResultActions result, int status, String message) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.message").value(message));
    }

    private GenerateReceiptRequestDTO generateRequest(Person person, List<Long> lineIds, boolean includeQuota) {
        GenerateReceiptRequestDTO request = new GenerateReceiptRequestDTO();
        request.setPersonId(person.getId());
        request.setSelectedReceiptLineIds(lineIds);
        request.setIncludeQuota(includeQuota);
        return request;
    }

    private ResultActions postGenerate(AppUser admin, Person person, List<Long> lineIds, boolean includeQuota) throws Exception {
        return mockMvc.perform(post(RECEIPT_URL + "/generate")
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(generateRequest(person, lineIds, includeQuota))));
    }

    private ResultActions postBatch(AppUser admin, List<GenerateReceiptRequestDTO> requests) throws Exception {
        return mockMvc.perform(post(RECEIPT_URL + "/generate-batch")
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requests)));
    }

    private String lineBody(Person person, String concept, String amount) throws Exception {
        ReceiptLineRequestDTO dto = new ReceiptLineRequestDTO();
        dto.setPersonId(person.getId());
        dto.setDate(LocalDate.of(2026, 1, 15));
        dto.setConcept(concept);
        dto.setAmount(new BigDecimal(amount));
        return objectMapper.writeValueAsString(dto);
    }

    // Ningún recibo nuevo y la línea intacta: PENDING y sin recibo
    private void assertNothingPersisted(ReceiptLine line) {
        assertThat(receiptRepository.count()).isZero();
        ReceiptLine reloaded = receiptLineRepository.findById(line.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(ReceiptLineStatus.PENDING);
        assertThat(reloaded.getReceipt()).isNull();
    }
}
