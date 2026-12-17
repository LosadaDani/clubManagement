# ManagementClub - Project Guide

## 1. Objetivo del proyecto

ManagementClub es una aplicación desarrollada con Java y Spring Boot para la gestión de un club deportivo canino.

El proyecto tiene un doble propósito:

* Resolver una necesidad real de gestión del club.
* Servir como proyecto de aprendizaje para aplicar buenas prácticas de desarrollo backend.

Durante el desarrollo se prioriza la comprensión del código, la mantenibilidad y la simplicidad frente al uso de herramientas que automaticen la implementación.

---

# 2. Objetivos técnicos

El proyecto persigue los siguientes objetivos:

* Desarrollar una API REST siguiendo buenas prácticas.
* Mantener una arquitectura limpia y sencilla.
* Aplicar correctamente Spring Boot y Spring Data JPA.
* Diseñar un modelo de dominio escalable.
* Comprender el funcionamiento interno del framework antes de incorporar herramientas de automatización.

---

# 3. Arquitectura

La aplicación sigue una arquitectura clásica por capas.

```text
Controller
    ↓
Service
    ↓
Repository
    ↓
Database
```

De forma transversal:

```text
DTO
↕
Mapper
↕
Entity
```

Cada capa tiene una única responsabilidad.

---

# 4. Tecnologías utilizadas

* Java 21
* Spring Boot
* Spring Data JPA
* Spring Validation
* Spring Security con JWT (autenticación stateless y autorización por rol; ver ADR-016 y `DOMAIN_SEGURIDAD.md`)
* H2 Database
* MySQL o PostgreSQL (futuro entorno de producción; se decide al abordar la issue #134)
* Swagger / OpenAPI
* Thymeleaf (web pública; ver ADR-017)
* Tests: JUnit 5, Mockito, AssertJ y MockMvc (`spring-boot-starter-test` y `spring-security-test`), sobre H2 en memoria; sin librerías de test adicionales (ver `DEVELOPMENT_GUIDE.md`, sección «Tests»)
* Despliegue de la demo: Docker (`Dockerfile` de dos etapas), GitHub Actions (CI con los tests), Coolify en un servidor propio y Cloudflare Tunnel (sin puertos abiertos hacia Internet)

---

# 5. Filosofía del proyecto

Antes de incorporar una nueva tecnología o patrón de diseño se valoran los siguientes aspectos:

* ¿Resuelve un problema real?
* ¿Reduce la complejidad?
* ¿Hace el código más mantenible?
* ¿Está justificado para el tamaño del proyecto?

Se evita introducir complejidad innecesaria.

---

# 6. Roadmap

## Sprint 1 — Personas

* Gestión de Personas
* Entidad `Person`
* CRUD de personas
* DTOs
* Mapper
* Validaciones
* Excepciones personalizadas
* Swagger

**Estado: Completado**

## Sprint 2 — Perros

* Gestión de Perros
* Relación `Person → Dog`
* CRUD de perros
* Validaciones de relación propietario/perro
* DTOs
* Mapper
* Excepciones personalizadas
* Swagger

**Estado: Completado**

## Sprint 3 — Organizaciones y competiciones

* Gestión de Organizaciones
* Gestión de licencias de competición
* Relaciones entre:

  * Organización
  * Persona
  * Perro
* CRUD de licencias de competición
* Validaciones de negocio
* Control de solapamiento de periodos de vigencia
* Modificación de licencias
* Consulta de todas las licencias de un perro
* Consulta de licencias vigentes de un perro
* Histórico funcional de licencias de un perro mediante las propias licencias almacenadas
* DTOs
* Mapper
* Excepciones personalizadas
* Swagger

**Estado: Completado**

> El histórico funcional de licencias no requiere una entidad independiente de histórico. Las propias licencias, junto con sus periodos de vigencia y las consultas correspondientes, permiten conservar y consultar el historial de licencias de cada perro.

## Sprint 4 — Recibos y líneas de recibo

* Gestión de recibos.
* Gestión de líneas de recibo.
* Relación entre personas del club (`Person`) y recibos.
* Relación entre recibos y líneas de recibo.
* Registro de conceptos e importes asociados a una persona.
* Gestión del estado de las líneas de recibo.
* Generación de una propuesta de recibo a partir de las líneas pendientes.
* Inclusión de la cuota correspondiente como línea de recibo al generar el recibo.
* Selección y deselección de líneas durante la preparación del recibo.
* Las líneas no seleccionadas al generar un recibo permanecen pendientes para un recibo posterior. El aplazamiento de cuotas como funcionalidad propia no está implementado (ver `BACKLOG.md`).
* Gestión de recibos devueltos.
* Generación de la penalización correspondiente a un recibo devuelto.
* Registro de líneas pendientes para su inclusión en recibos posteriores.
* Cálculo del importe total del recibo.
* Operaciones transaccionales con `@Transactional`.
* Validaciones de negocio.
* DTOs.
* Mapper.
* Excepciones personalizadas.
* Swagger / OpenAPI.

**Estado: Completado**

> El sistema no implementará inicialmente una gestión contable de pagos ni una entidad independiente de Pago. El estado de pago se reflejará mediante los estados de Recibo y LíneaRecibo. El medio utilizado para realizar el pago no forma parte del modelo actual.

> La preparación de recibos se realizará a partir de las líneas pendientes. La consulta de preparación no generará ni modificará datos; la cuota se incorporará como LíneaRecibo únicamente cuando el recibo sea generado definitivamente.

## Sprint 5 — Seguridad

* Gestión de usuarios
* Relación entre usuarios y personas, según el modelo definitivo
* Gestión de roles
* Autenticación
* JWT
* Autorización
* Protección de endpoints
* Configuración de Spring Security
* Gestión de errores de autenticación y autorización

**Estado: Completado**

## Sprint 6 — Web pública

* Inicio, El club, Qué es el Agility, Formación y Contacto
* Solo en catalán; castellano en una fase posterior
* Diseño responsive y SEO técnico básico
* Página 404 personalizada
* Publicación en agilitymaresme.com

**Estado: Completado**

> Decisiones y pendientes en `docs/FRONTEND.md`. La primera versión usa plantillas Thymeleaf servidas desde la API (ADR-017).
>
> La web publicada en agilitymaresme.com es un sitio estático en un repositorio aparte (`agilitymaresme-web`), porque el hosting contratado no ejecuta Java. La web pública de este proyecto continúa por separado. Si el proyecto acaba sirviendo solo el backoffice, habrá que revisar la ADR-017.
>
> El backoffice, que formaba parte de este sprint, pasa a ser el Sprint 9.

## Sprint 7 — Tests automáticos

* Preparación: dependencias de test (`spring-boot-starter-test` y `spring-security-test`), `DevDataInitializer` con `@Profile("dev")` y perfil `test` con su propia clave de firma del JWT — **hecho**
* Tests unitarios de Services con Mockito (reglas de negocio) — **hecho** (Recibos, Líneas de recibo, Personas, Perros, Licencias, Organizaciones, Usuarios, Autenticación, JWT, `CurrentUserProvider` y lote de recibos)
* Tests de integración con `@SpringBootTest` y MockMvc, con la matriz de seguridad por roles (ADMIN, ENTRENADOR, USER y sin token):
  * **hecho:** Recibos y líneas de recibo, autenticación (login y tokens inválidos, caducados, con firma ajena y manipulados), alta de usuarios, Organizaciones, Personas, Perros y Licencias
* Tests de integración de la web pública y del 404 — **hecho** (con servidor real para la página 404)
* Tests de repositorio de las consultas propias (solapamiento y vigencia de licencias) — movidos a la migración de base de datos (#134): las rupturas de esas consultas ya hacen caer casos de integración
* Cobertura de toda la aplicación — **hecho** con JaCoCo, solo para consulta en local y sin publicar (#123)
* Convenciones de tests en `DEVELOPMENT_GUIDE.md` — **hecho** (#124)

**Estado: Completado** (811 tests en verde)

> Decisión del 2/12/2026: la primera demo pública (ver Sprint 8) se publicó **antes de cerrar** este sprint, en cuanto estuvieron cubiertos Recibos y autenticación, que son lo que más importa en una demo abierta. El resto de la integración se completó el 16 y 17/12/2026.

## Sprint 8 — Base de datos de producción, perfiles y demo pública

**Primera demo pública — HECHA el 11/12/2026** (issues #126 a #133 y #138), en https://club.dlosada.dev:

* CI con los tests en GitHub Actions y insignia en el README (#126)
* Perfil `demo`: consola H2 y `show-sql` cerrados fuera de `dev`, con su propia cadena de seguridad solo en `dev` (#127)
* Datos ficticios sembrados al arrancar y tres cuentas públicas a propósito (#128)
* Clave del JWT propia de la demo, como variable del panel de despliegue (#129)
* `Dockerfile` de dos etapas, usuario no root, sin perfil ni secretos dentro (#130)
* Comprobaciones de la demo: botón Authorize, servidor OpenAPI relativo para el proxy HTTPS, regla de limitación del login en Cloudflare y `Authorization: Bearer ` vacío con `401` (#132)
* README con la sección de la demo y enlace en el portfolio (#133)
* Túnel de Cloudflare con una sola ruta publicada, sin puertos abiertos (#138)
* Monitorización externa con UptimeRobot (#139, 14/12/2026)

Pendiente del Sprint 8:

* Despliegue automático desde GitHub (#131): cerrada como «not planned» el 15/12/2026. El despliegue de la demo sigue siendo manual (botón Deploy de Coolify); el diseño previsto, por si se retoma, está en `BACKLOG.md`
* Elección de la base de datos de producción (MySQL o PostgreSQL) y migración, con decisión sobre Flyway y `ddl-auto` (#134)
* Zona horaria y `CURRENT_DATE` (#135)
* Perfil `prod` completo: sin datos semilla, Swagger cerrado, base propia, `show-sql` apagado (#136)
* Copias de seguridad de la base de producción (#137)
* Actuator y healthcheck (#141), sin empezar
* Operación de la demo: vigilar el consumo de `coolify-redis` y el desgaste del SSD, y repetir de vez en cuando la comprobación del router (el reinicio semanal ya está comprobado; ver `BACKLOG.md`)

**Estado: En curso**

> La demo usa una base H2 en memoria que se reinicia con cada despliegue y con un reinicio periódico del contenedor, y con un límite de memoria de 1 GiB. La migración a MySQL o PostgreSQL queda para la versión 2.
>
> **Producción real del club:** no se despliega hasta que exista el backoffice (Sprint 9). Será una instancia aparte de la demo, con su propia base de datos, su propio túnel y su propia clave del JWT, sin datos semilla ni cuentas públicas, y con copias de seguridad.

## Sprint 9 — Backoffice

* Autenticación
* Dashboard
* Gestión de personas
* Gestión de perros
* Gestión de organizaciones
* Gestión de licencias
* Gestión de recibos
* Gestión de líneas de recibo
* Gestión de usuarios
* Consultas, filtros y navegación

**Estado: Pendiente**

> Interfaz de gestión privada para usuarios autorizados del sistema. Su tecnología y dónde se guarda el token se deciden al empezar el sprint. Hay que tener en cuenta que el Sprint 12 valora rehacer el frontend con React o Angular. Si el backoffice se sirve desde un origen distinto al de la API, habrá que configurar CORS (origen concreto, nunca `*`, y dejar pasar el preflight).

## Sprint 10 — Dockerización y despliegue

* `Dockerfile` de la aplicación — **hecho** (#130)
* Docker Compose con la aplicación y la base de datos
* Volúmenes y variables de entorno
* Maven wrapper reparado
* Ajustes de despliegue detrás de un proxy y de los estáticos — en parte hecho (servidor OpenAPI relativo)
* Valoración de dónde desplegar: se eligió un servidor propio (Coolify y Cloudflare Tunnel); sigue abierta la alternativa de un servicio gestionado para la producción real

**Estado: En parte adelantado** (el `Dockerfile` y el despliegue de la demo ya están hechos)

## Sprint 11 — Auditoría

* Auditoría transversal de las entidades
* Registro de creación de entidades
* Registro de modificaciones
* Registro de eliminaciones
* Identificación del usuario que realiza la operación
* Fecha y hora de la operación
* Identificación de la entidad afectada
* Identificación del registro afectado
* Registro de valores anteriores y nuevos cuando corresponda
* Consulta del historial de auditoría
* Evaluación y elección de la estrategia técnica de auditoría:

  * Hibernate Envers
  * Sistema de auditoría propio
  * Otra alternativa adecuada

**Estado: Pendiente**

> La auditoría es independiente del histórico funcional de las entidades. Su objetivo es proporcionar trazabilidad sobre las operaciones realizadas por los usuarios y facilitar la investigación de errores o incidencias.

## Sprint 12 — Mejora del frontend

* Valoración de rehacer el frontend con React o Angular
* Aplicable a la web pública y al backoffice

**Estado: Por valorar**

> La API REST no cambia con esta decisión (ver ADR-017).


## Fase posterior — Mejoras y nuevas funcionalidades

Una vez completados los sprints principales se realizará una revisión global del proyecto para identificar nuevas necesidades y priorizar futuras funcionalidades.

Posibles líneas de trabajo:

* Automatización de procesos
* Generación automática de recibos
* Emails y notificaciones automáticas
* Avisos de vencimientos
* Estadísticas
* Informes
* Exportación de datos
* Mejoras del dashboard
* Automatizaciones administrativas
* Nuevas funcionalidades derivadas del uso real de la aplicación

**Estado: Por definir**

> Las funcionalidades de esta fase no forman parte de los sprints actuales. Se definirán y priorizarán después de completar el roadmap principal.

---

# 7. Estado actual

El proyecto se encuentra en desarrollo activo.

Cada Sprint finaliza con:

* Revisión del código.
* Refactorización cuando aporte valor.
* Pruebas funcionales.
* Actualización de Swagger.
* Actualización de la documentación.

Actualmente se encuentran completados los Sprints 1, 2, 3, 4, 5, 6 y 7.

El Sprint 7 (tests automáticos) está completado: los tests unitarios y los de integración cubren todas las entidades, la web pública y la página 404 (811 tests en verde). El Sprint 8 está en curso: la **primera demo pública está desplegada** (https://club.dlosada.dev); quedan la base de datos de producción, el perfil `prod` y el healthcheck (Actuator). Después vienen el backoffice (Sprint 9) y el resto de la dockerización (Sprint 10).

---

# 8. Sprint Review

## Sprint 1

### Funcionalidades implementadas

* CRUD completo de Personas.
* Cambio de estado mediante PATCH.
* Búsqueda por nombre y apellidos.
* Validaciones con Bean Validation.
* Swagger / OpenAPI.
* GlobalExceptionHandler.

## Sprint 2

### Funcionalidades implementadas

* CRUD completo de Perros.
* Relación entre Persona y Perro mediante JPA.
* Consulta de perros asociados a una persona.
* Validaciones de existencia del propietario.
* Validaciones mediante Bean Validation.
* DTOs de Request y Response.
* Mapper para conversión entre DTO y Entity.
* Excepciones personalizadas.
* GlobalExceptionHandler.
* Documentación de endpoints mediante Swagger / OpenAPI.

### Reglas de negocio

* Un perro debe estar asociado a una persona existente.
* Una persona puede tener varios perros.
* La relación propietario-perro se valida desde la capa de Service.

## Sprint 3

### Funcionalidades implementadas

* CRUD de Organizaciones.
* CRUD de Licencias de competición.
* Relación entre Organización, Persona y Perro.
* Validación de existencia de las entidades relacionadas.
* Validación de que el perro pertenece a la persona indicada.
* Validación de periodos de vigencia.
* Control de solapamiento de licencias.
* Corrección de licencias mediante PUT (solo ADMIN).
* Exclusión de la licencia actual en la comprobación de solapamientos durante una actualización.
* Consulta de todas las licencias de un perro.
* Consulta de licencias vigentes de un perro.
* Histórico funcional de licencias mediante el conjunto de licencias asociadas al perro.
* DTOs de Request y Response.
* Mapper para conversión entre DTO y Entity.
* Excepciones personalizadas.
* GlobalExceptionHandler.
* Documentación de endpoints mediante Swagger / OpenAPI.

### Reglas de negocio

* Una licencia debe estar asociada a una organización, una persona y un perro existentes.
* El perro debe pertenecer a la persona indicada en la licencia.
* La fecha de inicio no puede ser posterior a la fecha de fin (pueden coincidir).
* No pueden existir licencias incompatibles por solapamiento de periodos según las reglas definidas para el dominio.
* Al actualizar una licencia, la comprobación de solapamiento excluye la propia licencia modificada.
* Las licencias existentes se conservan para poder consultar el histórico de licencias de un perro.

### Decisiones de diseño

El histórico funcional de las licencias no requiere una entidad independiente. Cada licencia representa un periodo de vigencia y permanece almacenada una vez finalizado dicho periodo, permitiendo consultar tanto todas las licencias de un perro como sus licencias vigentes.

La auditoría de modificaciones de las entidades se ha separado del histórico funcional y se implementará posteriormente como un sistema transversal dentro del Sprint 11.

## Sprint 4

### Objetivo

Implementar la gestión de recibos del club, permitiendo acumular durante el mes líneas pendientes de cobro y preparar posteriormente los recibos que serán emitidos.

### Alcance

* Gestión de LíneaRecibo.
* Gestión de Recibo.
* Asociación de líneas a personas.
* Asociación de recibos a personas.
* Preparación de recibos mediante consulta de líneas pendientes.
* Selección de líneas que se incluirán en cada recibo.
* Incorporación de la cuota correspondiente.
* Generación definitiva del recibo y cálculo de su importe total.
* Gestión de estados de recibos y líneas de recibo.
* Gestión de recibos devueltos mediante la generación de una nueva línea pendiente.
* Operaciones transaccionales para las operaciones que impliquen múltiples modificaciones.

### Reglas de negocio

Las reglas funcionales de Recibos y LíneaRecibo se encuentran definidas en `docs/DOMAIN_RECIBOS.md`.

### Decisiones de diseño

La relación entre Recibo y LíneaRecibo se implementará mediante una referencia desde LíneaRecibo hacia Recibo, sin utilizar una entidad intermedia.

La preparación del recibo no modificará datos. Las líneas seleccionadas se asociarán al recibo únicamente durante su generación definitiva.

Las operaciones que impliquen múltiples modificaciones dependientes se ejecutarán dentro de una transacción mediante `@Transactional`.

### Estado

Completado.

## Sprint 5

### Objetivo

Proteger la API: identificar a los usuarios del club, autenticarlos y limitar lo que cada rol puede hacer sobre cada entidad.

### Funcionalidades implementadas

* Alta de usuarios (`AppUser`) asociados a una persona, con contraseña generada por el sistema.
* Roles `ADMIN`, `USER` y `ENTRENADOR` (`ROLE_ADMIN`, `ROLE_USER`, `ROLE_TRAINER` en código).
* Login (`POST /api/auth/login`) y generación de JWT.
* Filtro propio de validación del JWT en cada petición.
* Protección de endpoints en `SecurityConfig`: por defecto `anyRequest().authenticated()`, con matchers de rol en las operaciones restringidas a ADMIN.
* Respuestas `401` (`CustomAuthenticationEntryPoint`) y `403` (`CustomAccessDeniedHandler`) con el formato `ErrorResponseDTO` de la API.
* Autorización por rol y por propiedad de los datos en Organizaciones, Personas, Perros, Licencias y Recibos y líneas de recibo (`AccessDeniedException` lanzada desde los Services y resuelta en `GlobalExceptionHandler`).
* Suites de Postman por dominio, con casos para ADMIN, USER, ENTRENADOR y peticiones sin autenticar.

### Reglas de negocio

Las reglas de roles y permisos por entidad se encuentran definidas en `docs/DOMAIN_SEGURIDAD.md`.

### Decisiones de diseño

La autenticación es stateless mediante JWT (ADR-016).

La propiedad de un recurso se determina por la persona (`Person`) asociada, nunca por el usuario (`AppUser`) ni por el rol: se compara `Person.id`.

La comprobación de propiedad va antes que la de existencia: USER y ENTRENADOR reciben `403` tanto si el recurso ajeno existe como si no, y el `404` solo lo recibe ADMIN.

USER y ENTRENADOR tienen los mismos permisos, salvo que ENTRENADOR puede dar de alta personas de formación.

En Recibos, las operaciones de escritura y la propuesta son exclusivas de ADMIN; USER y ENTRENADOR solo leen sus propios recibos y líneas.

### Pendientes técnicos

Los pendientes derivados del sprint (tratamiento de errores sin handler, cambio de contraseña) están en `BACKLOG.md`.

### Estado

Completado.

## Sprint 7

### Objetivo

Que las reglas de negocio y la seguridad queden comprobadas por tests automáticos, que sirvan de red de seguridad para la migración de base de datos y el backoffice.

### Qué se ha hecho

* **Preparación:** `spring-security-test`, `@Profile("dev")` en `DevDataInitializer` (los tests arrancan con la base vacía) y `application-test.properties` con una clave del JWT propia, de modo que `contextLoads` y los tests de integración no dependen de variables de entorno.
* **Tests unitarios** de los Services con Mockito (sin Spring): las reglas de negocio y sus ramas, con los casos tomados de las reglas de dominio y no de lo que el código ya hacía. Cada comprobación se ha validado con una **ruptura** deliberada del código de producción para comprobar que el test cae.
* **Tests de integración** con `@SpringBootTest` y MockMvc, con usuarios reales de cada rol en la base de datos y su JWT (no se usa `@WithMockUser`, porque `CurrentUserProvider` busca al usuario en la base). Cubren la matriz de roles de todas las entidades (Recibos y líneas, con el rollback de `generateReceipt` y el lote; login y tokens inválidos; alta de usuarios; Organizaciones; Personas; Perros; Licencias), la web pública y la página 404. Esta última usa un servidor real (`RANDOM_PORT`), porque MockMvc no hace el reenvío a `/error`.
* **Reloj inyectable (ADR-018):** `ReceiptServiceImpl`, `ReceiptLineServiceImpl` y `PersonServiceImpl` reciben un `Clock`, lo que permite probar la cuota anual de enero.
* **Reglas por escrito:** lo que los tests fijaron y no estaba documentado se ha pasado a los `DOMAIN_*.md` (abreviatura única de organización, unicidad de microchip y pedigree, búsqueda por nombre, generación en lote, estado inicial de una persona, entre otras).
* **Cobertura:** JaCoCo en el `pom.xml`, solo para consulta en local y sin publicar; sin umbral en la CI y sin tests escritos solo para subir el número (#123).
* **Convenciones:** `DEVELOPMENT_GUIDE.md`, sección «Tests», recoge el método de las rupturas y las convenciones (#124).

### Decisiones de diseño

* Los tests de integración no usan `@Transactional` (ocultaría errores de `LAZY` y de transacción) y limpian la base de datos antes de cada test, de hijos a padres.
* Cada test crea sus datos; ninguno depende de `DevDataInitializer`, del idioma, de la zona horaria ni de variables de entorno de la máquina.
* Un rechazo `403` se comprueba siempre con su `message`, porque hay dos caminos que lo producen (el filtro de seguridad y los Services).
* Lo que el código hace y ningún documento recoge se prueba como **caracterización**, marcado con un comentario, para que un cambio posterior sea una decisión consciente.
* Un `assert` que nunca se ha visto fallar no cuenta: cada comprobación se valida rompiendo a propósito la línea de `src/main` (o de la plantilla) que la protege.
* No se publica la cobertura ni se escriben tests para subir el porcentaje.
* Los tests de repositorio (#122) se movieron a la migración de base de datos (#134): un `@DataJpaTest` sobre H2 no detectaría diferencias con MySQL o PostgreSQL.

### Hallazgos que quedan en el backlog

* El rol del JWT no se contrasta con la base de datos; un token de un usuario borrado sigue valiendo hasta que caduca.
* La regla «`PERMANENT_TRAINING` no puede estar `INACTIVE`», decidida y pendiente de implementar por dos caminos.
* Una persona dada de baja (`CANCELLED`) puede seguir autenticándose.
* El `@Valid` está duplicado en las interfaces `*ControllerDocs`.
* `GET /error` con un token válido responde `500` (sin token, `404`); sin decidir si se trata.

### Estado

Completado.

## Sprint 8 (en curso)

### Objetivo

Publicar una primera versión de la aplicación que pueda probar cualquiera (una demo con Swagger y datos ficticios, pensada para el portfolio), sin exponer el servidor ni los datos reales, y preparar los perfiles y la base de datos de producción.

### Qué se ha hecho

* **Perfiles y datos:** el fichero base de propiedades nace cerrado (consola H2 y `show-sql` apagados); `dev` los abre, y `demo` siembra datos ficticios (`DemoDataInitializer`) con tres cuentas públicas a propósito. La consola H2 tiene su propia cadena de seguridad, solo en `dev` (con el matcher que trae Spring Boot: un matcher de texto no la recogía).
* **Imagen y despliegue:** `Dockerfile` de dos etapas, probado en local y en Coolify. El perfil y la clave del JWT se pasan al arrancar y no están dentro de la imagen (comprobado). Límite de memoria de 1 GiB y `JAVA_TOOL_OPTIONS` con `MaxRAMPercentage=50`.
* **Acceso:** túnel de Cloudflare gestionado desde su panel, con el conector (`cloudflared`) como un recurso más de Coolify y **una sola ruta**, hacia el proxy. El HTTPS lo pone Cloudflare. No hay puertos abiertos.
* **Swagger detrás del proxy:** el documento OpenAPI declara el servidor como relativo (`/`), porque dentro de la red llegaba en HTTP y el navegador bloqueaba las llamadas por contenido mixto.
* **Protección:** una regla de limitación de peticiones en el login (plan gratuito de Cloudflare) y un reinicio periódico de la demo con `cron`.
* **CI:** GitHub Actions ejecuta los tests en cada `push` a `main` y en cada pull request.
* **Monitorización:** UptimeRobot (plan gratuito) comprueba la demo cada 5 minutos y avisa por correo (#139).

### Decisiones de diseño

* **Contraseñas públicas a propósito en la demo**, con datos ficticios, reinicio periódico y límite de peticiones. Lo que nunca es público es la clave de firma de los tokens y el token del túnel.
* **Un solo túnel por entorno**: la demo y, más adelante, la producción real tendrán túneles y claves distintos, para que comprometer uno no afecte al otro.
* **No se expone el panel de despliegue.** Por eso el despliegue automático desde GitHub (#131) necesita una vía que no lo publique.
* **El dominio de la aplicación en el panel de despliegue se escribe con `http://`**: el HTTPS lo aporta Cloudflare y, dentro de la red, la petición llega en HTTP.

### Pendientes

Base de datos de producción, perfil `prod`, copias de seguridad, Actuator y healthcheck (#141) y varias comprobaciones de operación (ver `BACKLOG.md`). El despliegue automático (#131) se cerró sin hacer: la demo se despliega a mano.

### Estado

En curso.