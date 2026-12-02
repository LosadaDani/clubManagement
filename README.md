# ManagementClub

![CI](https://github.com/LosadaDani/clubManagement/actions/workflows/ci.yml/badge.svg)
![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.5-6DB33F)
![JPA](https://img.shields.io/badge/JPA-Hibernate-blue)
![OpenAPI](https://img.shields.io/badge/OpenAPI-Swagger-85EA2D)
![Status](https://img.shields.io/badge/Status-In_Development-yellow)
![Sprint](https://img.shields.io/badge/Sprint-7-blue)


ManagementClub es una aplicación desarrollada con **Java** y **Spring Boot** para la gestión de un club deportivo canino.

Este proyecto nace con un doble objetivo:

- Desarrollar una aplicación real para gestionar el club.
- Aprender y aplicar buenas prácticas de desarrollo backend con Spring Boot.
---

## Estado del proyecto

🚧 En desarrollo

Actualmente se encuentran completados los Sprints 1, 2, 3, 4, 5 y 6.

El **Sprint 7 — Tests automáticos** está en curso: los tests unitarios están completos y la integración cubre ya Recibos, autenticación y alta de usuarios (más de 340 tests en verde).

### Funcionalidades implementadas

- Gestión completa de Personas.
- Cambio de estado de Personas mediante PATCH.
- Búsqueda de Personas por nombre y apellidos.
- Gestión completa de Perros.
- Relación entre Personas y Perros.
- Gestión de Organizaciones.
- Gestión de Licencias de competición.
- Control de solapamiento de periodos de vigencia de licencias.
- Histórico funcional de licencias.
- Recibos y líneas de recibo.
- Autenticación con JWT y control de acceso por roles (ADMIN, ENTRENADOR y USER).
- Web pública en catalán (inicio, el club, agility, escola y contacte), servida con Thymeleaf desde la propia aplicación.
- Validación de datos mediante Bean Validation.
- Manejo global de excepciones.
- Documentación OpenAPI / Swagger.
- Arquitectura por capas.
- DTOs Request / Response / Summary.
- Mappers manuales.
- Tests unitarios de los Services (Mockito) y tests de integración de la seguridad por roles (MockMvc).
### La web publicada

La web que se ve en https://agilitymaresme.com es un proyecto aparte
(`agilitymaresme-web`): HTML estático subido a un hosting compartido que no
ejecuta Java. La web pública de este proyecto sigue desarrollándose por separado.
Un cambio en las plantillas de aquí no llega a la web publicada de forma
automática.
 
---

## Tecnologías

- Java 21
- Spring Boot 3.5
- Spring Data JPA
- Spring Security con JWT
- Spring Validation
- Thymeleaf
- H2 Database
- MySQL o PostgreSQL (futuro entorno de producción, a decidir en el Sprint 8)
- Swagger / OpenAPI
- JUnit 5, Mockito, AssertJ y MockMvc (tests)
---

## Arquitectura

El proyecto sigue una arquitectura clásica basada en capas:

```
Controller
    ↓
Service
    ↓
Repository
    ↓
Database
```

Además utiliza:

- DTO
- Mapper
- Entity
- Excepciones personalizadas
  El objetivo es mantener una arquitectura sencilla, comprensible y adecuada al tamaño y necesidades del proyecto.

---

## Ejecución

Clonar el repositorio:

```bash
git clone ...
```

La aplicación necesita la variable de entorno `JWT_SECRET` (clave con la que se firman los tokens).

La aplicación arranca **sin datos**. Para cargar datos de ejemplo (personas, perros, licencias, recibos y tres usuarios de prueba, uno por rol) hay que activar el perfil `dev`, por ejemplo con `SPRING_PROFILES_ACTIVE=dev`. Los usuarios de ejemplo están en `DevDataInitializer` y son solo para desarrollo local.

Con el perfil `dev` también se activa la consola H2 (`http://localhost:8080/h2-console`, URL JDBC `jdbc:h2:mem:testdb`, usuario `sa`, sin contraseña) y se muestran las consultas SQL en el log. Con cualquier otro perfil, la consola no existe.

Ejecutar la aplicación desde IntelliJ o mediante:

```bash
mvn spring-boot:run
```

Swagger estará disponible en:

```
http://localhost:8080/swagger-ui/index.html
```

Para ejecutar los tests no hace falta ninguna variable de entorno: usan su propia clave de firma (`application-test.properties`).

```bash
mvn test
```
 
---

## Tests

Más de 340 tests automáticos, sobre H2 en memoria y sin librerías de test adicionales a las de `spring-boot-starter-test`:

- **Unitarios de los Services** (Mockito): las reglas de negocio y sus ramas, con los casos tomados de las reglas de dominio y no de lo que el código ya hace.
- **De integración** (`@SpringBootTest` y MockMvc): la matriz de seguridad por roles (ADMIN, ENTRENADOR, USER y sin token), con usuarios y tokens reales, y el comportamiento transaccional de los recibos.

Cada comprobación se ha validado rompiendo a propósito la línea de producción que la protege, para comprobar que el test cae. El método y las convenciones están en `DEVELOPMENT_GUIDE.md` (sección «Tests»).

Pendiente en este sprint: la integración de Personas, Perros, Organizaciones y Licencias, los tests de repositorio y la medición de cobertura.

---

## Documentación

La documentación del proyecto se encuentra en la carpeta **docs**.

- PROJECT_OVERVIEW.md -> Objetivos del proyecto, arquitectura, roadmap y alcance de cada Sprint.
-