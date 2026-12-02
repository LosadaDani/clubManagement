package com.managementClub.managementClub.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.managementClub.managementClub.model.entity.AppUser;
import com.managementClub.managementClub.model.entity.CompetitionLicense;
import com.managementClub.managementClub.model.entity.Dog;
import com.managementClub.managementClub.model.entity.Organization;
import com.managementClub.managementClub.model.entity.Person;
import com.managementClub.managementClub.model.entity.Receipt;
import com.managementClub.managementClub.model.entity.ReceiptLine;
import com.managementClub.managementClub.model.enums.MembershipStatus;
import com.managementClub.managementClub.model.enums.MembershipType;
import com.managementClub.managementClub.model.enums.ReceiptLineStatus;
import com.managementClub.managementClub.model.enums.ReceiptStatus;
import com.managementClub.managementClub.model.enums.Role;
import com.managementClub.managementClub.repository.AppUserRepository;
import com.managementClub.managementClub.repository.CompetitionLicenseRepository;
import com.managementClub.managementClub.repository.DogRepository;
import com.managementClub.managementClub.repository.OrganizationRepository;
import com.managementClub.managementClub.repository.PersonRepository;
import com.managementClub.managementClub.repository.ReceiptLineRepository;
import com.managementClub.managementClub.repository.ReceiptRepository;
import com.managementClub.managementClub.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;

// Sin @Transactional: cada petición de MockMvc confirma sus propios cambios, como en producción.
// El aislamiento lo da cleanDatabase(); cada test crea los datos que necesita.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class AbstractIntegrationTest {

    protected static final String ADMIN_USERNAME = "testadmin";
    protected static final String USER_USERNAME = "testuser";
    protected static final String TRAINER_USERNAME = "testtrainer";
    protected static final String DEFAULT_PASSWORD = "secret123";
    // Los ids IDENTITY no se reinician al borrar; este valor no se alcanzará en una ejecución.
    protected static final long NON_EXISTENT_ID = 999_999L;

    private static final LocalDate FIXED_PAST_DATE = LocalDate.of(2020, 1, 1);

    // BCrypt es lento a propósito: se cifra una sola vez por JVM (static), no por instancia ni por test
    private static String encodedDefaultPassword;

    @Autowired protected MockMvc mockMvc;
    @Autowired protected ObjectMapper objectMapper;
    @Autowired protected PasswordEncoder passwordEncoder;
    @Autowired protected JwtService jwtService;
    @Autowired protected PersonRepository personRepository;
    @Autowired protected AppUserRepository appUserRepository;
    @Autowired protected DogRepository dogRepository;
    @Autowired protected OrganizationRepository organizationRepository;
    @Autowired protected CompetitionLicenseRepository competitionLicenseRepository;
    @Autowired protected ReceiptRepository receiptRepository;
    @Autowired protected ReceiptLineRepository receiptLineRepository;

    // Mismo secreto que usa el contexto (el entorno puede sobrescribir el de application-test.properties)
    @Value("${jwt.secret}") protected String jwtSecret;

    // De hijos a padres, según las claves foráneas:
    // receipt_line -> receipt, person | competition_license -> organization, person, dog
    // receipt -> person | dog -> person | app_user -> person | organization | person
    @BeforeEach
    void cleanDatabase() {
        receiptLineRepository.deleteAllInBatch();
        competitionLicenseRepository.deleteAllInBatch();
        receiptRepository.deleteAllInBatch();
        dogRepository.deleteAllInBatch();
        appUserRepository.deleteAllInBatch();
        organizationRepository.deleteAllInBatch();
        personRepository.deleteAllInBatch();
    }

    protected Person createPerson(String email, MembershipType type) {
        return personRepository.save(new Person(
                "Test", "Person", "600000000", email,
                FIXED_PAST_DATE, MembershipStatus.ACTIVE, type));
    }

    // El email de la persona se deriva del username para que varios usuarios no choquen (Person.email y AppUser.person son únicos)
    protected AppUser createUser(String username, Role role) {
        Person person = createPerson(username + "@test.example", MembershipType.FULL_PARTNER);
        return appUserRepository.save(new AppUser(username, encodedDefaultPassword(), role, person));
    }

    protected String tokenFor(AppUser appUser) {
        return jwtService.generateToken(appUser);
    }

    protected String bearer(AppUser appUser) {
        return "Bearer " + tokenFor(appUser);
    }

    protected Dog createDog(Person owner, String microchip) {
        return dogRepository.save(new Dog(
                "Rex", FIXED_PAST_DATE, null, null, microchip, null, owner));
    }

    protected Organization createOrganization(String shortName) {
        return organizationRepository.save(new Organization("Organización " + shortName, shortName));
    }

    // La persona de la licencia es el propietario del perro
    protected CompetitionLicense createLicense(Organization organization, Dog dog, LocalDate startDate, LocalDate endDate) {
        return competitionLicenseRepository.save(new CompetitionLicense(
                organization, dog.getOwner(), dog, "LIC-001", startDate, endDate));
    }

    protected Receipt createReceipt(Person person, ReceiptStatus status, BigDecimal total) {
        return receiptRepository.save(new Receipt(person, LocalDate.of(2026, 1, 15), total, status));
    }

    // receipt puede ser null (línea PENDING)
    protected ReceiptLine createReceiptLine(Person person, ReceiptLineStatus status, Receipt receipt) {
        return receiptLineRepository.save(new ReceiptLine(
                person, LocalDate.of(2026, 1, 15), "Concepto de prueba", new BigDecimal("10.00"), status, receipt));
    }

    private synchronized String encodedDefaultPassword() {
        if (encodedDefaultPassword == null) {
            encodedDefaultPassword = passwordEncoder.encode(DEFAULT_PASSWORD);
        }
        return encodedDefaultPassword;
    }
}
