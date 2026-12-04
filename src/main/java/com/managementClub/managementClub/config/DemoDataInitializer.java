package com.managementClub.managementClub.config;

import com.managementClub.managementClub.model.entity.*;
import com.managementClub.managementClub.model.enums.*;
import com.managementClub.managementClub.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.Locale;

/**
 * Datos ficticios para la demo pública (perfil "demo"). Todo es inventado: nombres
 * "Demo", correos en example.com y microchips con un patrón evidente. Las fechas son
 * relativas a hoy, para que la demo sea coherente el día que se arranque.
 */
@Profile("demo")
@Component
public class DemoDataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);
    private static final Locale SPANISH = Locale.forLanguageTag("es");

    private final PersonRepository personRepository;
    private final DogRepository dogRepository;
    private final OrganizationRepository organizationRepository;
    private final CompetitionLicenseRepository competitionLicenseRepository;
    private final ReceiptLineRepository receiptLineRepository;
    private final ReceiptRepository receiptRepository;
    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;

    private final String demoPassword;

    private final LocalDate today = LocalDate.now();

    public DemoDataInitializer(PersonRepository personRepository,
                               DogRepository dogRepository,
                               OrganizationRepository organizationRepository,
                               CompetitionLicenseRepository competitionLicenseRepository,
                               ReceiptLineRepository receiptLineRepository,
                               ReceiptRepository receiptRepository,
                               AppUserRepository appUserRepository,
                               PasswordEncoder passwordEncoder,
                               @Value("${demo.password}") String demoPassword) {
        this.personRepository = personRepository;
        this.dogRepository = dogRepository;
        this.organizationRepository = organizationRepository;
        this.competitionLicenseRepository = competitionLicenseRepository;
        this.receiptLineRepository = receiptLineRepository;
        this.receiptRepository = receiptRepository;
        this.appUserRepository = appUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.demoPassword = demoPassword;
    }

    // Agrupan lo que devuelve cada paso para pasarlo al siguiente, sin volver a consultar la base.
    private record Orgs(Organization fdemo, Organization scdemo) {}

    private record People(Person marta, Person pere, Person clara, Person jaume,
                          Person nuria, Person oriol, Person laia) {}

    private record Dogs(Dog tango, Dog nube, Dog rocky, Dog mora, Dog bruma) {}

    @Override
    public void run(String... args) {
        if (personRepository.count() > 0) {
            log.info("Demo data already exists. Skipping initialization.");
            return;
        }

        log.info("Initializing demo data...");
        Orgs orgs = initializeOrganizations();
        People people = initializePersons();
        initializeUsers(people);
        Dogs dogs = initializeDogs(people);
        initializeLicenses(orgs, people, dogs);
        initializeReceipts(people);
        log.info("Demo data initialized successfully.");
    }

    private Orgs initializeOrganizations() {
        Organization fdemo = organizationRepository.save(
                new Organization("Federació Demo d'Agility", "FDEMO"));
        Organization scdemo = organizationRepository.save(
                new Organization("Societat Canina Demo", "SCDEMO"));

        log.info("Organizations initialized: 2");
        return new Orgs(fdemo, scdemo);
    }

    private People initializePersons() {
        LocalDate memberSince = today.minusYears(2);

        Person marta = person("Marta", "Demo", "600000001", "marta.demo@example.com",
                memberSince, MembershipStatus.ACTIVE, MembershipType.FULL_PARTNER);
        Person pere = person("Pere", "Demo", "600000002", "pere.demo@example.com",
                memberSince, MembershipStatus.ACTIVE, MembershipType.SUBSCRIBED_MEMBER);
        Person clara = person("Clara", "Demo", "600000003", "clara.demo@example.com",
                memberSince, MembershipStatus.ACTIVE, MembershipType.PERMANENT_TRAINING);
        Person jaume = person("Jaume", "Demo", "600000004", "jaume.demo@example.com",
                today.minusMonths(2), MembershipStatus.ACTIVE, MembershipType.INITIATION_TRAINING);
        Person nuria = person("Núria", "Demo", "600000005", "nuria.demo@example.com",
                memberSince, MembershipStatus.INACTIVE, MembershipType.FULL_PARTNER);
        Person oriol = person("Oriol", "Demo", "600000006", "oriol.demo@example.com",
                memberSince, MembershipStatus.CANCELLED, MembershipType.FULL_PARTNER);
        Person laia = person("Laia", "Demo", "600000007", "laia.demo@example.com",
                memberSince, MembershipStatus.ACTIVE, MembershipType.FULL_PARTNER);

        log.info("Persons initialized: 7");
        return new People(marta, pere, clara, jaume, nuria, oriol, laia);
    }

    private void initializeUsers(People people) {
        // La contraseña es la misma para las tres cuentas: se cifra una sola vez.
        String hash = passwordEncoder.encode(demoPassword);

        appUserRepository.save(new AppUser("demo-admin", hash, Role.ROLE_ADMIN, people.marta()));
        appUserRepository.save(new AppUser("demo-entrenador", hash, Role.ROLE_TRAINER, people.pere()));
        appUserRepository.save(new AppUser("demo-usuario", hash, Role.ROLE_USER, people.clara()));

        log.info("Users initialized: demo-admin, demo-entrenador, demo-usuario");
    }

    private Dogs initializeDogs(People people) {
        Dog tango = dogRepository.save(new Dog("Tango", today.minusYears(4), DogSex.MALE,
                "Border Collie", "999000000000001", "DEMO-001", people.marta()));
        Dog nube = dogRepository.save(new Dog("Nube", today.minusYears(6), DogSex.FEMALE,
                "Caniche", "999000000000002", "DEMO-002", people.marta()));
        Dog rocky = dogRepository.save(new Dog("Rocky", today.minusYears(2), DogSex.MALE,
                "Pastor Shetland", "999000000000003", "DEMO-003", people.pere()));
        Dog mora = dogRepository.save(new Dog("Mora", today.minusYears(3), DogSex.FEMALE,
                "Golden Retriever", "999000000000004", "DEMO-004", people.clara()));
        // Sin número de pedigree: es opcional.
        Dog bruma = dogRepository.save(new Dog("Bruma", today.minusYears(1), DogSex.FEMALE,
                "Mestizo", "999000000000005", null, people.laia()));

        log.info("Dogs initialized: 5");
        return new Dogs(tango, nube, rocky, mora, bruma);
    }

    private void initializeLicenses(Orgs orgs, People people, Dogs dogs) {
        // Tango: vigente en dos organizaciones, y la anterior de FDEMO (sin solaparse).
        license(orgs.fdemo(), people.marta(), dogs.tango(), "FDEMO-2026-001",
                today.minusMonths(3), today.plusMonths(9));
        license(orgs.fdemo(), people.marta(), dogs.tango(), "FDEMO-2025-001",
                today.minusMonths(15), today.minusMonths(3).minusDays(1));
        license(orgs.scdemo(), people.marta(), dogs.tango(), "SCDEMO-2026-001",
                today.minusMonths(3), today.plusMonths(9));

        // Nube: caducada.
        license(orgs.fdemo(), people.marta(), dogs.nube(), "FDEMO-2024-002",
                today.minusYears(2), today.minusYears(1).minusDays(1));

        // Rocky: futura.
        license(orgs.fdemo(), people.pere(), dogs.rocky(), "FDEMO-2027-003",
                today.plusMonths(1), today.plusMonths(13));

        // Mora: vigente.
        license(orgs.scdemo(), people.clara(), dogs.mora(), "SCDEMO-2026-002",
                today.minusMonths(1), today.plusMonths(11));

        log.info("Competition licenses initialized: 6");
    }

    private void initializeReceipts(People people) {
        LocalDate twoMonthsAgo = today.minusMonths(2);
        LocalDate oneMonthAgo = today.minusMonths(1);

        // Clara (USER): un recibo pagado, uno devuelto con su línea de devolución y un abono pendiente.
        Receipt claraPaid = receipt(people.clara(), twoMonthsAgo, "15.00", ReceiptStatus.PAID);
        line(people.clara(), twoMonthsAgo, monthlyFee(twoMonthsAgo), "15.00", ReceiptLineStatus.PAID, claraPaid);

        Receipt claraReturned = receipt(people.clara(), oneMonthAgo, "15.00", ReceiptStatus.RETURNED);
        line(people.clara(), oneMonthAgo, monthlyFee(oneMonthAgo), "15.00", ReceiptLineStatus.ISSUED, claraReturned);
        // Importe del recibo + penalización de devolución (2,48).
        line(people.clara(), oneMonthAgo.plusDays(10), "Devolución recibo " + claraReturned.getId(),
                "17.48", ReceiptLineStatus.PENDING, null);

        line(people.clara(), today.minusDays(5), "Abono descuento seminario", "-5.00",
                ReceiptLineStatus.PENDING, null);

        // Pere (ENTRENADOR): un recibo pagado y uno emitido con una cuota y un abono (15,00 - 8,00 = 7,00).
        Receipt perePaid = receipt(people.pere(), twoMonthsAgo, "15.00", ReceiptStatus.PAID);
        line(people.pere(), twoMonthsAgo, monthlyFee(twoMonthsAgo), "15.00", ReceiptLineStatus.PAID, perePaid);

        LocalDate tenDaysAgo = today.minusDays(10);
        Receipt pereIssued = receipt(people.pere(), tenDaysAgo, "7.00", ReceiptStatus.ISSUED);
        line(people.pere(), tenDaysAgo, monthlyFee(tenDaysAgo), "15.00", ReceiptLineStatus.ISSUED, pereIssued);
        line(people.pere(), tenDaysAgo, "Abono chándal (AP)", "-8.00", ReceiptLineStatus.ISSUED, pereIssued);

        // Marta (ADMIN): un recibo emitido y una cuota pendiente.
        LocalDate fiveDaysAgo = today.minusDays(5);
        Receipt martaIssued = receipt(people.marta(), fiveDaysAgo, "25.00", ReceiptStatus.ISSUED);
        line(people.marta(), fiveDaysAgo, monthlyFee(fiveDaysAgo), "25.00", ReceiptLineStatus.ISSUED, martaIssued);
        line(people.marta(), today, monthlyFee(today), "25.00", ReceiptLineStatus.PENDING, null);

        // Jaume (iniciación): aparece en la propuesta solo por esta línea pendiente.
        line(people.jaume(), today.minusDays(7), "Cuota inicial iniciación 1", "20.00",
                ReceiptLineStatus.PENDING, null);

        // Núria (inactiva): aparece en la propuesta solo con esta línea, sin cuota.
        line(people.nuria(), today.minusDays(10), monthlyFee(today.minusDays(10)), "15.00",
                ReceiptLineStatus.PENDING, null);

        log.info("Receipts and receipt lines initialized");
    }

    // ---- Ayudas: cada una crea, guarda y devuelve la entidad ----

    private Person person(String firstName, String lastName, String phone, String email,
                          LocalDate memberSince, MembershipStatus status, MembershipType type) {
        return personRepository.save(new Person(firstName, lastName, phone, email, memberSince, status, type));
    }

    private CompetitionLicense license(Organization organization, Person person, Dog dog,
                                       String number, LocalDate start, LocalDate end) {
        CompetitionLicense license = new CompetitionLicense();
        license.setOrganization(organization);
        license.setPerson(person);
        license.setDog(dog);
        license.setLicenseNumber(number);
        license.setStartDate(start);
        license.setEndDate(end);
        return competitionLicenseRepository.save(license);
    }

    private Receipt receipt(Person person, LocalDate issueDate, String total, ReceiptStatus status) {
        return receiptRepository.save(new Receipt(person, issueDate, new BigDecimal(total), status));
    }

    private ReceiptLine line(Person person, LocalDate date, String concept, String amount,
                             ReceiptLineStatus status, Receipt receipt) {
        return receiptLineRepository.save(
                new ReceiptLine(person, date, concept, new BigDecimal(amount), status, receipt));
    }

    private String monthlyFee(LocalDate date) {
        return "Cuota Mensual " + date.getMonth().getDisplayName(TextStyle.FULL, SPANISH);
    }
}