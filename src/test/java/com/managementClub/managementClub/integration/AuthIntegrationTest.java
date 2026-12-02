package com.managementClub.managementClub.integration;

import com.managementClub.managementClub.model.dto.LoginRequestDTO;
import com.managementClub.managementClub.model.enums.Role;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthIntegrationTest extends AbstractIntegrationTest {

    @Test
    void login_whenCredentialsValid_returnsToken() throws Exception {
        //Given: un usuario real en la BD, con la contraseña cifrada
        createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        LoginRequestDTO request = new LoginRequestDTO();
        request.setUsername(ADMIN_USERNAME);
        request.setPassword(DEFAULT_PASSWORD);

        //When + Then
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(ADMIN_USERNAME))
                .andExpect(jsonPath("$.role").value("ROLE_ADMIN"))
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void login_whenPasswordWrong_returnsUnauthorized() throws Exception {
        //Given: un usuario real en la BD, con la contraseña cifrada
        createUser(ADMIN_USERNAME, Role.ROLE_ADMIN);

        LoginRequestDTO request = new LoginRequestDTO();
        request.setUsername(ADMIN_USERNAME);
        request.setPassword("passErronea");

        //When + Then
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Credenciales erróneas"));
        //"Credenciales erroneas" lo genera SpringSecurity (con el locale fijo es_ES)
    }

    @Test
    void protectedRoute_withoutToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/persons"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

}