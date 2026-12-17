package com.managementClub.managementClub.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.managementClub.managementClub.model.entity.AppUser;
import com.managementClub.managementClub.model.enums.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

// #121: lo que la web pública responde tras el reenvío a /error (DOMAIN_SEGURIDAD.md, «Web pública»;
// FRONTEND.md, «Página 404»): la página 404 para navegadores y el JSON de Spring para el resto.
// Va con servidor real (RANDOM_PORT) porque MockMvc no hace ese reenvío y no ve ningún cuerpo.
// Cliente java.net.http: no añade ningún Accept por su cuenta (TestRestTemplate sí), así que existe el caso
// «sin Accept».
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PublicWebErrorPageIntegrationTest extends AbstractIntegrationTest {

    private static final String BROWSER_ACCEPT = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8";
    private static final String UNAUTHENTICATED_MESSAGE = "No autenticado. Se requiere un token válido.";

    private final HttpClient client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();

    @LocalServerPort private int port;

    // Control positivo de todos los 404 de esta clase: el servidor sirve lo que existe
    @ParameterizedTest
    @ValueSource(strings = {"/el-club", "/css/main.css"})
    void getPublicRoute_withoutToken_returnsOk(String route) throws Exception {
        HttpResponse<String> response = get(route, null, null);

        assertThat(response.statusCode()).isEqualTo(200);
    }

    // ===================== Anónimo =====================

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "/no-existe | text/html",
            "/a/b/c     | text/html",
            "/no-existe | " + BROWSER_ACCEPT,
            "/a/b/c     | " + BROWSER_ACCEPT
    })
    void getUnknownRoute_withAcceptHtml_showsNotFoundPage(String route, String accept) throws Exception {
        HttpResponse<String> response = get(route, accept, null);

        assertNotFoundPage(response);
    }

    // Sin Accept (null) o con */*, que es lo que envía curl
    @ParameterizedTest
    @CsvSource({
            "/no-existe,",
            "/a/b/c,",
            "/no-existe, */*",
            "/a/b/c,     */*"
    })
    void getUnknownRoute_withoutAccept_returnsSpringJson(String route, String accept) throws Exception {
        HttpResponse<String> response = get(route, accept, null);

        assertSpringNotFoundJson(response, route);
    }

    // GET /error directo, sin error previo
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {MediaType.TEXT_HTML_VALUE})
    void getError_withoutToken_returnsNotFound(String accept) throws Exception {
        HttpResponse<String> response = get("/error", accept, null);

        if (accept == null) {
            assertSpringNotFoundJson(response, "/error");
        } else {
            assertNotFoundPage(response);
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {MediaType.ALL_VALUE})
    void getMissingStaticResource_withoutAccept_returnsSpringJson(String accept) throws Exception {
        HttpResponse<String> response = get("/css/no-existe.css", accept, null);

        assertSpringNotFoundJson(response, "/css/no-existe.css");
    }

    // Lo recoge FRONTEND.md (#98); DOMAIN_SEGURIDAD.md habla del JSON sin distinguir el Accept
    @Test
    void getMissingStaticResource_withAcceptHtml_showsNotFoundPage() throws Exception {
        HttpResponse<String> response = get("/css/no-existe.css", MediaType.TEXT_HTML_VALUE, null);

        assertNotFoundPage(response);
    }

    // ===================== Con token =====================

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {MediaType.TEXT_HTML_VALUE})
    void getUnknownRoute_withValidToken_showsNotFoundPageOrJson(String accept) throws Exception {
        AppUser user = createUser(USER_USERNAME, Role.ROLE_USER);

        HttpResponse<String> response = get("/no-existe", accept, bearer(user));

        if (accept == null) {
            assertSpringNotFoundJson(response, "/no-existe");
        } else {
            assertNotFoundPage(response);
        }
    }

    @Test
    void getUnknownRoute_withInvalidToken_showsNotFoundPage() throws Exception {
        HttpResponse<String> response = get("/no-existe", MediaType.TEXT_HTML_VALUE, "Bearer abc");

        assertNotFoundPage(response);
    }

    // ===================== /api/** no cambia =====================

    @ParameterizedTest
    @ValueSource(strings = {"/api/persons", "/api/no-existe"})
    void getApiRoute_withoutToken_withAcceptHtml_returnsUnauthorizedJson(String route) throws Exception {
        HttpResponse<String> response = get(route, MediaType.TEXT_HTML_VALUE, null);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(contentType(response)).startsWith(MediaType.APPLICATION_JSON_VALUE);
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.path("status").asInt()).isEqualTo(401);
        assertThat(body.path("message").asText()).isEqualTo(UNAUTHENTICATED_MESSAGE);
        assertThat(body.path("path").asText()).isEqualTo(route);
    }

    // También es el control positivo del anterior: con token, la petición pasa la seguridad (404 y no 401)
    @Test
    void getUnknownApiRoute_withValidToken_returnsSpringJson() throws Exception {
        AppUser user = createUser(USER_USERNAME, Role.ROLE_USER);

        HttpResponse<String> response = get("/api/no-existe", null, bearer(user));

        assertSpringNotFoundJson(response, "/api/no-existe");
    }

    // ===================== Helpers =====================

    // accept o authorization null: la cabecera no se envía
    private HttpResponse<String> get(String path, String accept, String authorization)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (accept != null) {
            request.header(HttpHeaders.ACCEPT, accept);
        }
        if (authorization != null) {
            request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    // Cadena vacía si no hay cabecera: así un cuerpo vacío falla por assert y no al interpretarlo
    private static String contentType(HttpResponse<String> response) {
        return response.headers().firstValue(HttpHeaders.CONTENT_TYPE).orElse("");
    }

    // templates/error/404.html: solo lo documentado en FRONTEND.md (#98)
    private void assertNotFoundPage(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(contentType(response)).startsWith(MediaType.TEXT_HTML_VALUE);
        assertThat(response.body())
                .contains("<title>Pàgina no trobada")
                .contains("content=\"noindex\"")
                .doesNotContain("rel=\"canonical\"")
                .doesNotContain("aria-current")
                // Rutas desde la raíz: la página se sirve en la URL que escribió el visitante
                .contains("href=\"/css/main.css\"")
                .containsPattern("<a\\s[^>]*\\shref=\"/\"[^>]*>\\s*Torna\\s+a\\s+l(?:'|&#39;|&#x27;|&apos;)inici\\s*</a>")
                // Plantilla resuelta. Se exige un espacio delante: «(min-width: ...)» también contiene «th:»
                .doesNotContainPattern("\\sth:")
                .doesNotContain("xmlns:th");
    }

    // JSON por defecto de Spring Boot. «message» no se comprueba: depende de server.error.include-message
    private void assertSpringNotFoundJson(HttpResponse<String> response, String path) throws IOException {
        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(contentType(response)).startsWith(MediaType.APPLICATION_JSON_VALUE);
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.path("status").asInt()).isEqualTo(404);
        assertThat(body.path("error").asText()).isEqualTo("Not Found");
        assertThat(body.path("path").asText()).isEqualTo(path);
    }
}
