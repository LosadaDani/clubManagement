package com.managementClub.managementClub.integration;

import com.managementClub.managementClub.model.entity.AppUser;
import com.managementClub.managementClub.model.enums.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

// CARACTERIZACIÓN (no es comportamiento deseado): qué hace hoy un token válido cuyo usuario ya no existe en la BD.
// Va con servidor real (RANDOM_PORT) porque con MockMvc una excepción sin handler no es un código HTTP:
// MockMvc la lanza desde perform(), y el código que ve un cliente (500) solo se observa con el servidor.
// Ver BACKLOG («CurrentUserProvider ... NoSuchElementException → 500») y el informe auth-integration-tests.md.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DeletedUserTokenIntegrationTest extends AbstractIntegrationTest {

    @Autowired private TestRestTemplate restTemplate;

    // El rol sale del token y no se contrasta con la BD: sigue entrando en una ruta que solo comprueba el rol
    @Test
    void adminRoute_withTokenOfDeletedAdmin_stillReturnsOk() {
        String token = tokenOfAdminDeletedAfterwards();

        ResponseEntity<String> response = get("/api/persons", token);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    // En cuanto el Service consulta al usuario actual (CurrentUserProvider.orElseThrow), explota: 500, sin handler
    @Test
    void routeThatLoadsCurrentUser_withTokenOfDeletedAdmin_returnsInternalServerError() {
        String token = tokenOfAdminDeletedAfterwards();

        ResponseEntity<String> response = get("/api/persons/" + NON_EXISTENT_ID, token);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    private String tokenOfAdminDeletedAfterwards() {
        AppUser admin = createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);
        String token = tokenFor(admin);
        appUserRepository.deleteAllInBatch();
        return token;
    }

    private ResponseEntity<String> get(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }
}
