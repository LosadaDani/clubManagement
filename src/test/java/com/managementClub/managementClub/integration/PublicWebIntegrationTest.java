package com.managementClub.managementClub.integration;

import com.managementClub.managementClub.model.entity.AppUser;
import com.managementClub.managementClub.model.enums.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// #121: quién puede llamar a cada ruta de la web pública (DOMAIN_SEGURIDAD.md, «Web pública»; ADR-017).
// MockMvc no reenvía a /error: aquí se comprueba el código, no la página 404 ni el JSON de Spring.
// Como un 404 de la seguridad y uno de un recurso abierto tienen el mismo código, se distinguen por el handler:
// sin handler, la petición se ha rechazado antes de llegar a Spring MVC.
class PublicWebIntegrationTest extends AbstractIntegrationTest {

    private static final String UNAUTHENTICATED_MESSAGE = "No autenticado. Se requiere un token válido.";
    private static final Pattern CANONICAL = Pattern.compile("<link rel=\"canonical\" href=\"([^\"]*)\"");

    // ===================== Páginas públicas =====================

    // La canónica es la ruta sin barra final, también al visitar la variante con barra (FRONTEND.md). El host no se fija.
    @ParameterizedTest
    @CsvSource({
            "/,          /",
            "/el-club,   /el-club",
            "/el-club/,  /el-club",
            "/agility,   /agility",
            "/agility/,  /agility",
            "/escola,    /escola",
            "/escola/,   /escola",
            "/contacte,  /contacte",
            "/contacte/, /contacte"
    })
    void getPage_withoutToken_returnsOkWithItsCanonical(String route, String canonicalPath) throws Exception {
        String html = mockMvc.perform(get(route))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        // Plantilla resuelta. Se exige un espacio delante: «(min-width: ...)» también contiene «th:»
        assertThat(html).doesNotContainPattern("\\sth:").doesNotContain("xmlns:th");
        Matcher canonical = CANONICAL.matcher(html);
        assertThat(canonical.find()).as("la página declara rel=\"canonical\"").isTrue();
        assertThat(canonical.group(1)).endsWith(canonicalPath);
        // En la portada, terminar en «/» no dice nada (vale «/el-club/»): su ruta completa tiene que ser «/»
        if (canonicalPath.equals("/")) {
            assertThat(URI.create(canonical.group(1)).getPath()).isEqualTo("/");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "/el-club", "/el-club/", "/agility", "/agility/", "/escola", "/escola/",
            "/contacte", "/contacte/"})
    void headPage_withoutToken_returnsOk(String route) throws Exception {
        mockMvc.perform(head(route))
                .andExpect(status().isOk());
    }

    // Un token inválido deja la petición como anónima: la página pública responde igual
    @Test
    void getPage_withInvalidToken_returnsOk() throws Exception {
        mockMvc.perform(get("/").header(HttpHeaders.AUTHORIZATION, "Bearer abc"))
                .andExpect(status().isOk());
    }

    // ===================== Recursos estáticos =====================

    // El Content-Type de woff2 no está documentado: de la fuente solo se comprueba el status
    @ParameterizedTest
    @CsvSource({
            "/css/main.css,                text/css",
            "/img/logo-maresme-300.webp,   image/webp",
            "/fonts/inter-400.woff2,",
            "/favicon.ico,                 image/x-icon",
            "/robots.txt,                  text/plain",
            "/sitemap.xml,                 application/xml"
    })
    void getStaticResource_withoutToken_returnsOk(String resource, String contentType) throws Exception {
        var result = mockMvc.perform(get(resource))
                .andExpect(status().isOk());

        if (contentType != null) {
            result.andExpect(content().contentTypeCompatibleWith(contentType));
        }
    }

    // En /css, /img y /fonts, HEAD es CARACTERIZACIÓN: ningún documento lo dice (robots.txt y sitemap.xml sí)
    @ParameterizedTest
    @ValueSource(strings = {"/css/main.css", "/img/logo-maresme-300.webp", "/fonts/inter-400.woff2", "/favicon.ico",
            "/robots.txt", "/sitemap.xml"})
    void headStaticResource_withoutToken_returnsOk(String resource) throws Exception {
        mockMvc.perform(head(resource))
                .andExpect(status().isOk());
    }

    // El prefijo está abierto: la petición llega al servidor de recursos, que es quien responde 404
    @ParameterizedTest
    @ValueSource(strings = {"/css/no-existe.css", "/img/no-existe.webp", "/fonts/no-existe.woff2"})
    void getMissingStaticResource_withoutToken_returnsNotFound(String resource) throws Exception {
        MvcResult result = mockMvc.perform(get(resource))
                .andExpect(status().isNotFound())
                .andReturn();

        assertThat(result.getResolvedException()).isInstanceOf(NoResourceFoundException.class);
    }

    // ===================== Anónimo fuera de /api/: 404, no 401 =====================

    // No hay /js/** ni patrones amplios: /js/app.js y /el-club/x se rechazan antes de llegar a Spring MVC
    @ParameterizedTest
    @ValueSource(strings = {"/no-existe", "/a/b/c", "/js/app.js", "/el-club/x", "/index.html"})
    void getUnknownRoute_withoutToken_returnsNotFoundBeforeMvc(String route) throws Exception {
        MvcResult result = mockMvc.perform(get(route))
                .andExpect(status().isNotFound())
                .andReturn();

        assertThat(result.getHandler()).isNull();
    }

    // CARACTERIZACIÓN: borde literal de «empieza por /api/». «/api», sin barra, se trata como una ruta de la web
    @Test
    void getApiPrefixWithoutTrailingSlash_withoutToken_returnsNotFound() throws Exception {
        MvcResult result = mockMvc.perform(get("/api"))
                .andExpect(status().isNotFound())
                .andReturn();

        assertThat(result.getHandler()).isNull();
    }

    @Test
    void getError_withoutToken_returnsNotFound() throws Exception {
        mockMvc.perform(get("/error"))
                .andExpect(status().isNotFound());
    }

    // ===================== /api/** sigue protegido =====================

    @ParameterizedTest
    @ValueSource(strings = {"/api/persons", "/api/no-existe"})
    void getApiRoute_withoutToken_returnsUnauthorized(String route) throws Exception {
        mockMvc.perform(get(route))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value(UNAUTHENTICATED_MESSAGE))
                .andExpect(jsonPath("$.path").value(route));
    }

    // Control positivo de la anterior
    @Test
    void getApiRoute_withValidAdminToken_returnsOk() throws Exception {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        mockMvc.perform(get("/api/persons").header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk());
    }

    // ===================== Con token, una ruta inexistente llega a MVC =====================

    @ParameterizedTest
    @ValueSource(strings = {"/no-existe", "/a/b/c", "/api/no-existe"})
    void getUnknownRoute_withValidToken_returnsNotFound(String route) throws Exception {
        AppUser user = createUser(USER_USERNAME, Role.ROLE_USER);

        MvcResult result = mockMvc.perform(get(route).header(HttpHeaders.AUTHORIZATION, bearer(user)))
                .andExpect(status().isNotFound())
                .andReturn();

        assertThat(result.getResolvedException()).isInstanceOf(NoResourceFoundException.class);
    }
}
