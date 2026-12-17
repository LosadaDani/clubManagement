# ManagementClub

[![CI](https://github.com/LosadaDani/clubManagement/actions/workflows/ci.yml/badge.svg)](https://github.com/LosadaDani/clubManagement/actions/workflows/ci.yml)
![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.5-6DB33F)
![JPA](https://img.shields.io/badge/JPA-Hibernate-blue)
![OpenAPI](https://img.shields.io/badge/OpenAPI-Swagger-85EA2D)
![Status](https://img.shields.io/badge/Status-In_Development-yellow)
![Sprint](https://img.shields.io/badge/Sprint-8-blue)


ManagementClub es una aplicación desarrollada con **Java** y **Spring Boot** para la gestión de un club deportivo canino.

Este proyecto nace con un doble objetivo:

- Desarrollar una aplicación real para gestionar el club.
- Aprender y aplicar buenas prácticas de desarrollo backend con Spring Boot.
---

## Demo pública

**Swagger de la demo:** https://club.dlosada.dev/swagger-ui/index.html

| Usuario | Rol | Qué puede hacer |
|---|---|---|
| `demo-admin` | Administrador | Todo: personas, perros, licencias, recibos y usuarios |
| `demo-entrenador` | Entrenador | Sus datos y los de sus perros; da de alta personas de formación |
| `demo-usuario` | Socio | Sus datos y los de sus perros; ve sus licencias y sus recibos (solo lectura) |

Contraseña de los tres usuarios: `demoClub`

Para probarla: `POST /api/auth/login` con uno de los usuarios, copia el `token` de la respuesta y pulsa **Authorize**.

- Los datos son ficticios y todos los visitantes comparten los mismos.
- La demo se restablece cada semana: lo que crees o borres no es permanente.
- Cualquiera puede entrar con estas cuentas: no uses aquí datos reales ni contraseñas tuyas.
- El login tiene un límite de peticiones.

### Cómo está desplegada

La demo corre en un servidor propio, en un contenedor Docker construido con el `Dockerfile` del repositorio y gestionado con Coolify. No hay puertos abiertos hacia Internet: el acceso entra por un túnel de Cloudflare, que aporta el HTTPS. Los secretos (la clave de firma de los tokens y la del túnel) viven en el panel del servidor, no en el repositorio.

---

## Estado del proyecto

🚧 En desarrollo

Actualmente se encuentran completados los Sprints 1, 2, 3, 4, 5, 6 y 7.

El **Sprint 7 — Tests automáticos** está completado: los tests unitarios de los Services y los de integración cubren todas las entidades, la web pública y la página 404 (más de 810 tests en verde).

El **Sprint 8 — Base de datos de producción y perfiles** está en marcha: la primera demo pública ya está desplegada. La migración a una base de datos de producción llegará más adelante.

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
- Tests unitarios de los Services (Mockito) y tests de integración de la seguridad por roles de todas las entidades, de la web pública y de la página 404.
- Integración continua con GitHub Actions y demo pública desplegada con Docker.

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
- Docker, GitHub Actions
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
git clone https://github.com/LosadaDani/clubManagement.git
```

La aplicación necesita la variable de entorno `JWT_SECRET` (clave con la que se firman los tokens).

La aplicación arranca **sin datos**. Para cargar datos de ejemplo (personas, perros, licencias, recibos y tres usuarios de prueba, uno por rol) hay que activar el perfil `dev`, por ejemplo con `SPRING_PROFILES_ACTIVE=dev`. Los usuarios de ejemplo están en `DevDataInitializer` y son solo para desarrollo local.

Con el perfil `dev` también se activa la consola H2 (`http://localhost:8080/h2-console`, URL JDBC `jdbc:h2:mem:testdb`, usuario `sa`, sin contraseña) y se muestran las consultas SQL en el log. Con cualquier otro perfil, la consola no existe.

El perfil `demo` siembra los datos ficticios de la demo pública (`DemoDataInitializer`) y no activa la consola H2 ni muestra las consultas SQL.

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

### Variables de entorno

| Variable | Obligatoria | Descripción |
|---|---|---|
| `JWT_SECRET` | Sí, salvo en los tests | Clave de firma de los tokens: Base64 de al menos 32 bytes (por ejemplo, `openssl rand -base64 48`). Debe ser propia de cada entorno |
| `SPRING_PROFILES_ACTIVE` | No | `dev` carga datos de desarrollo y activa la consola H2; `demo`, los datos ficticios de la demo. Sin perfil, la aplicación arranca vacía |

### Docker

El repositorio incluye un `Dockerfile` de dos etapas (compila con Maven y ejecuta con un JRE 21, sin privilegios de administrador). Ni la clave ni el perfil van dentro de la imagen: se pasan al arrancar.

```bash
docker build -t clubmanagement-demo .
docker run --rm -p 8080:8080 \
  -e SPRING_PROFILES_ACTIVE=demo \
  -e JWT_SECRET="$(openssl rand -base64 48)" \
  clubmanagement-demo
```

---

## Tests

Más de 810 tests automáticos, sobre H2 en memoria y sin librerías de test adicionales a las de `spring-boot-starter-test`:

- **Unitarios de los Services** (Mockito): las reglas de negocio y sus ramas, con los casos tomados de las reglas de dominio y no de lo que el código ya hace.
- **De integración** (`@SpringBootTest` y MockMvc): la matriz de seguridad por roles (ADMIN, ENTRENADOR, USER y sin token) de todas las entidades, con usuarios y tokens reales, el comportamiento transaccional de los recibos y la web pública. La página 404 se prueba con un servidor real, porque MockMvc no hace el reenvío a `/error`.

Cada comprobación se ha validado rompiendo a propósito la línea de producción que la protege, para comprobar que el test cae. El método y las convenciones están en `DEVELOPMENT_GUIDE.md` (sección «Tests»).

`mvn clean test` genera además un informe de cobertura con JaCoCo (`target/site/jacoco/index.html`), solo para consulta en local: no se publica ni hay un umbral mínimo. Los tests de repositorio de las consultas propias se valorarán con la migración de la base de datos.

---

## Documentación

La documentación del proyecto se encuentra en la carpeta **docs**.

- PROJECT_OVERVIEW.md -> Objetivos del proyecto, arquitectura, roadmap y alcance de cada Sprint.
- DEVELOPMENT_GUIDE.md -> Arquitectura por capas, convenciones del proyecto, flujo de desarrollo y convenciones de tests.
- ARCHITECTURE_DECISIONS.md -> Decisiones de arquitectura (ADR) y su motivo.
- DOMAIN_PERSONAS.md, DOMAIN_PERROS.md, DOMAIN_ORGANIZACIONES.md y DOMAIN_RECIBOS.md -> Reglas de negocio por entidad.
- DOMAIN_SEGURIDAD.md -> Autenticación, roles y rutas públicas.
- FRONTEND.md -> Decisiones, alcance y diseño de la web pública (Sprint 6).
---

## Roadmap

- ✅ Sprint 1 - Gestión de Personas
- ✅ Sprint 2 - Gestión de Perros
- ✅ Sprint 3 - Organizaciones y competiciones
- ✅ Sprint 4 - Recibos
- ✅ Sprint 5 - Seguridad, usuarios, roles (JWT)
- ✅ Sprint 6 - Web pública
- ✅ Sprint 7 - Tests automáticos
- 🔄 Sprint 8 - Base de datos de producción y perfiles (en curso: demo pública desplegada)
- ⏳ Sprint 9 - Backoffice
- ⏳ Sprint 10 - Dockerización y despliegue
- ⏳ Sprint 11 - Auditoría global
- ⏳ Sprint 12 - Mejora del frontend (React o Angular, por valorar)
- ⏳ Siguientes - Automatizaciones y nuevas mejoras
---

## Objetivo futuro

Una vez completado el backend y la primera versión del frontend, el proyecto podrá evolucionar incorporando nuevas funcionalidades según las necesidades reales del club.

Entre ellas:

- Automatización de procesos administrativos.
- Emails y notificaciones.
- Avisos de vencimientos.
- Estadísticas e informes.
- Exportación de datos.
- Mejoras del dashboard.
  La primera versión del frontend priorizará la simplicidad y la posibilidad de publicar la web rápidamente. Posteriormente se evaluará su evolución o migración a un framework frontend como React o Angular.

---

## Autor

Proyecto desarrollado por Dani Losada como parte de su formación en Java y Spring Boot.