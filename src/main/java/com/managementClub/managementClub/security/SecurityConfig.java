package com.managementClub.managementClub.security;

import jakarta.servlet.DispatcherType;
import org.springframework.boot.autoconfigure.security.servlet.PathRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    @Profile("dev")
    @Order(1)
    public SecurityFilterChain h2ConsoleFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher(PathRequest.toH2Console())
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .csrf(csrf -> csrf.disable())
                .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()));
        return http.build();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   JwtAuthenticationFilter jwtAuthenticationFilter,
                                                   CustomAuthenticationEntryPoint customAuthenticationEntryPoint,
                                                   CustomAccessDeniedHandler customAccessDeniedHandler) throws Exception {

        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/api/auth/login",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/v3/api-docs/**"
                        ).permitAll()
                        .requestMatchers( "/css/**",
                                "/img/**",
                                "/fonts/**",
                                "/favicon.ico",
                                "/robots.txt",
                                "/sitemap.xml").permitAll()
                        .requestMatchers("/",
                                "/el-club",
                                "/el-club/",
                                "/agility",
                                "/agility/",
                                "/escola",
                                "/escola/",
                                "/contacte",
                                "/contacte/").permitAll()
                        .requestMatchers( "/api/receipt/proposal").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET,
                                "/api/persons",
                                "/api/persons/search",
                                "/api/dogs/microchip/*",
                                "/api/dogs/name/*",
                                "/api/dogs").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.HEAD,
                                "/api/persons",
                                "/api/persons/search",
                                "/api/dogs/microchip/*",
                                "/api/dogs/name/*",
                                "/api/dogs").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST,
                                "/api/organizations",
                                "/api/receipt/**",
                                "/api/receipt-lines/**",
                                "/api/app-users").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST,
                                "/api/persons").hasAnyRole("ADMIN","TRAINER")
                        .requestMatchers(HttpMethod.PUT,
                                "/api/organizations/**",
                                "/api/competition-licenses/**",
                                "/api/receipt-lines/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH,
                                "/api/persons/*/status",
                                "/api/receipt/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE,
                                "/api/receipt-lines/**").hasRole("ADMIN")
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .anyRequest().authenticated()
                )
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(customAuthenticationEntryPoint)
                        .accessDeniedHandler(customAccessDeniedHandler)
                )
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                        .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}
