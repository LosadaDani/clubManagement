# Domain Rules — Seguridad y roles

> Este archivo forma parte de las reglas de dominio del proyecto. Ver también el índice en `DOMAIN_RULES.md`.
>
> Ver `ARCHITECTURE_DECISIONS.md` (ADR-016) para la decisión técnica de *cómo* se
> autentica — este documento recoge *qué puede hacer cada rol*, que es regla de
> negocio del club, no una decisión de arquitectura.

## Roles

Implementado (Issue #83 del Sprint 5 — enum `Role`).

Existirán tres roles:

ADMIN: socios completos que pertenecen a la junta del club. Acceso completo a todas las funcionalidades del sistema.

USER: socios permanentes, abonados, y personas en formación de iniciación o formación permanente. Pueden ver y modificar sus propios datos personales y los de sus perros (incluido darlos de alta). Pueden ver sus licencias de competición y darlas de alta para sus propios perros, pero no modificarlas ni borrarlas (la corrección es exclusiva de ADMIN). Pueden visualizar (sin modificar) sus propios recibos y líneas de recibo.

ENTRENADOR: socios permanentes que ejercen de formadores. Mismos permisos que USER, más la capacidad de dar de alta personas de formación iniciación y formación permanente.

### Mapeo con el código

El enum `Role` (paquete `model.enums`) usa nombres en inglés con el prefijo `ROLE_`,
requerido por la convención de Spring Security para `hasRole(...)`:

| Rol de negocio | Valor en código  |
|-----------------|-------------------|
| ADMIN           | `ROLE_ADMIN`      |
| USER            | `ROLE_USER`        |
| ENTRENADOR      | `ROLE_TRAINER`     |

El prefijo `ROLE_` se filtra tal cual al contrato de la API (campo `role` en las
respuestas JSON, por ejemplo `"ROLE_USER"`) — es un efecto colateral conocido y
aceptado de esta convención, no un error.

### Asignación de roles

- Toda alta de usuario se crea siempre con rol USER por defecto, independientemente de lo que se envíe en la petición de alta (comprobado en un test de integración: un `role: ROLE_ADMIN` en el cuerpo se ignora).
- El cambio a otro rol (ADMIN o ENTRENADOR) es una operación distinta, restringida a usuarios con rol ADMIN.
- El rol ADMIN solo podrá asignarse a personas cuyo MembershipType sea FULL_PARTNER

*(Pendiente definir (backlog) — qué ocurre con el rol `ADMIN` de una persona si su `MembershipType` deja de ser `FULL_PARTNER` (por ejemplo, si deja la junta o cambia de tipo de membresía) — no
se contempla ninguna transición automática de rol por este motivo, queda fuera del alcance actual. El resto del mapeo entre roles y `MembershipType` (`USER`/`ENTRENADOR`) tampoco se deriva
automáticamente; el rol se asigna de forma explícita al dar de alta o modificar las credenciales de la persona.*

### Alta de usuario (credenciales)

Implementado (Issue #82 del Sprint 5).

Toda persona debe existir previamente en el sistema antes de poder tener un `AppUser` — la relación es obligatoria en el sentido `AppUser → Person`, nunca al revés. No existe el caso de un usuario sin persona asociada.

La contraseña no se recibe en la petición de alta: la genera el sistema de forma aleatoria en el momento de crear el `AppUser`, y se devuelve una única vez, en texto plano, en la respuesta de esa misma operación — para que quien da de alta al usuario (un `ADMIN`) pueda proporcionársela a la persona. En la base de datos solo se guarda su hash (comprobado en un test de integración, que además hace login con la contraseña devuelta).

Validaciones de la operación de alta, en este orden: la persona indicada debe existir (404 si no), la persona no debe tener ya un usuario asignado (409), y el `username` solicitado no debe estar ya en uso (409). Los dos `409` se distinguen por su mensaje.

Autorización: solo `ADMIN` puede dar de alta usuarios (`POST /api/app-users`), mediante un matcher `hasRole("ADMIN")` en `SecurityConfig`. USER y ENTRENADOR reciben `403` del filtro antes de llegar al Controller, incluso con cuerpo inválido, con una persona inexistente o con una persona que ya tiene usuario (comprobado en tests de integración). El motivo es que la respuesta devuelve la contraseña generada: si cualquier usuario autenticado pudiera llamar al endpoint con la persona de otro socio, obtendría sus credenciales y podría actuar como él.

*(Pendiente definir (backlog, prioridad alta): que cada usuario pueda cambiar su contraseña y un ADMIN la de cualquier usuario, y forzar el cambio de contraseña en el primer login. Sin esto implementado, la contraseña generada por el sistema es la única que existe para ese usuario, porque hoy no hay ninguna operación para modificarla. La forma de generación actual (recorte de UUID: 11 caracteres hexadecimales y un guion, unos 44 bits de entropía) se revisará como parte de esa misma tarea.)*

## Autenticación

Implementado (Issues #56-#59 del Sprint 5 — login, generación de JWT, validación de JWT, protección de endpoints).

Login: `POST /api/auth/login`, público, recibe `username`/`password` y devuelve `username`, `role`, un resumen de la persona asociada y un token JWT (ver ADR-016 para el detalle técnico de generación y validación).

Un login con la contraseña incorrecta responde `401` con el formato `ErrorResponseDTO` habitual y el mensaje «Credenciales erróneas». Ese texto no es propio del proyecto: lo genera Spring Security y lo traduce según el idioma de la aplicación (fijado a español, ver más abajo), así que podría cambiar si se actualiza la versión del framework. Lo fija un test de integración (Issue #109). Es la excepción que lanza el login (`BadCredentialsException`), que `GlobalExceptionHandler` convierte en `401`; sin ese handler, el `401` seguiría saliendo, pero por el punto de entrada de la seguridad y con otro mensaje («No autenticado. Se requiere un token válido.»), que no es correcto para un login fallido. Un login con un usuario que no existe da exactamente la misma respuesta (mismo `401`, mismo mensaje), de modo que no se puede deducir qué usuarios existen (test de integración de la Issue #120).

Rutas públicas (sin token) de la cadena principal: `/api/auth/login`, Swagger UI (`/swagger-ui/**`, `/swagger-ui.html`, `/v3/api-docs/**`) y las páginas de la web pública con sus recursos estáticos (ver "Web pública" más abajo). La consola H2 **ya no está en esta lista**: tiene su propia cadena, solo en el perfil `dev` (ver "Consola H2" más abajo).

Cualquier otra ruta exige un JWT válido en la cabecera `Authorization: Bearer <token>` (regla por defecto `anyRequest().authenticated()` en `SecurityConfig`). Sin token, o con uno inválido/caducado, la petición no queda autenticada.

`JwtAuthenticationFilter` captura la excepción de un token inválido, caducado o con firma incorrecta, la registra y deja seguir la petición como anónima: en una ruta pública responde con normalidad y en una protegida responde `401`.

Comprobado con tests de integración (Issue #120): responden `401` con el formato `ErrorResponseDTO` y el mensaje del punto de entrada un token que no es un JWT, un token caducado, un token firmado con otra clave, un token de USER con el rol cambiado a ADMIN sin volver a firmar, una cabecera que no es `Bearer <token>` (`Bearer` a secas, `Basic ...`, `bearer abc`) y un token válido sin el prefijo `Bearer`. Un token válido de USER en una ruta de ADMIN da `403`, no `401`.

**Cabecera `Authorization: Bearer ` con espacio final y token vacío:** con el servidor embebido (Tomcat) **no es alcanzable por HTTP**: el servidor recorta el espacio final, el filtro recibe `Bearer`, no empieza por `Bearer ` y deja la petición anónima, con `401` (comprobado con un socket crudo, con `nc` y con `curl`). Solo MockMvc, que entrega la cabecera sin recortar, hace que `JwtService` reciba una cadena vacía y lance `IllegalArgumentException` (que no es `JwtException`, y el filtro solo captura esta última). Por eso no hay un test de integración permanente de ese caso; sí lo hay a nivel unitario en `JwtService`. **Comprobado también por el dominio real de la demo (11/12/2026), a través de Cloudflare y Traefik:** `Bearer ` (con espacio), `Bearer x` y sin cabecera dan `401`.

**El rol sale del token:** el filtro toma la autoridad del claim `role` del JWT y **no lo contrasta con la base de datos**. El token dura 24 horas (`jwt.expiration`). Consecuencias, comprobadas con un servidor real (Issue #120, test de caracterización): con el token de un usuario ya borrado, una ruta que solo exige el rol (`GET /api/persons`) responde `200`, y una ruta cuyo Service consulta al usuario actual (`GET /api/persons/{id}`) responde `500` (`NoSuchElementException` sin handler de `CurrentUserProvider`). Del mismo modo, si se cambia el rol de un usuario, conserva el anterior hasta que caduque su token. Decisión pendiente (backlog): consultar al usuario en el filtro, acortar la caducidad o aceptarlo; relacionado con la revocación de tokens y con la persona `CANCELLED`, que puede autenticarse.

Una petición sin autenticar a una ruta protegida de la API (`/api/**`) responde `401` con el formato `ErrorResponseDTO` habitual, mediante un `CustomAuthenticationEntryPoint` propio (en el paquete `security`) registrado en `SecurityConfig` vía `.exceptionHandling(...)`, sustituyendo al `Http403ForbiddenEntryPoint` por defecto de Spring Security. Ese mismo punto de entrada, para cualquier ruta que no empiece por `/api/`, no escribe el JSON: llama a `response.sendError(404)` (ver «Web pública»).

### Consola H2

Implementado (Issue #127 del Sprint 8).

La consola H2 es una herramienta de desarrollo y solo existe en el perfil `dev`. Hay dos cerrojos independientes:

- **Propiedades.** El fichero base (`application.properties`) la deja cerrada de forma explícita (`spring.h2.console.enabled=false`, y `spring.jpa.show-sql=false`); solo `application-dev.properties` la activa (junto con su ruta, `show-sql` y `format_sql`). Un perfil nuevo (`demo`, `prod` o ninguno) nace cerrado, sin tener que acordarse de cerrarlo. El valor `false` está escrito aposta: con las herramientas de desarrollo de Spring Boot en el classpath, la consola podría activarse por defecto si no se dice nada.
- **Cadena de seguridad propia.** La consola ya no figura en la cadena principal. Vive en una segunda cadena, `h2ConsoleFilterChain`, con `@Profile("dev")` y `@Order(1)` (se evalúa antes que la principal). Esa cadena solo atiende la ruta de la consola, con el matcher que trae Spring Boot (`PathRequest.toH2Console()`, que respeta la ruta configurada), permite el acceso, desactiva CSRF y relaja `X-Frame-Options` a `SAMEORIGIN` (la consola usa marcos). Todo eso afecta **solo** a la consola: la cadena principal conserva la cabecera por defecto (`DENY`), de modo que la API y la web no se pueden incrustar en un marco de otro sitio. Antes de esta issue, esa relajación estaba en la cadena principal y afectaba a toda la aplicación.

El matcher importa: un matcher de **texto** (`securityMatcher("/h2-console/**")`) **no recogía la consola**, porque es un servlet independiente de Spring MVC. Con él, la petición la atendía la cadena principal (comprobado con `curl`: respondía `404` y `X-Frame-Options: DENY`). Con el matcher de Spring Boot, la atiende la cadena de la consola. La cabecera `X-Frame-Options` es una forma rápida de ver qué cadena ha atendido una petición: `SAMEORIGIN` es la de la consola y `DENY`, la principal.

Comportamiento comprobado a mano:

| Perfil | `GET /h2-console` | Cabecera | Consultas SQL en el log |
|---|---|---|---|
| `dev` | `302` (redirige al login de la consola; se puede entrar) | `X-Frame-Options: SAMEORIGIN` | Sí |
| `demo` (en local, en Docker y en la demo desplegada) | `404` (la atiende la cadena principal: ruta no `/api/` sin autenticar) | `X-Frame-Options: DENY` | No |

En `dev`, `GET /api/persons` sin token sigue respondiendo `401`: la cadena de la consola no atiende ninguna otra ruta.

*(Pendiente: Swagger sigue abierto en todos los perfiles. Se cerrará en `prod` con las propiedades de springdoc (`springdoc.api-docs.enabled` y `springdoc.swagger-ui.enabled`), Issue #136. Ver `BACKLOG.md`.)*

### Demo pública

Implementado (Issues #126 a #133, #138 y #139 del Sprint 8). Está en `https://club.dlosada.dev` (Swagger en `/swagger-ui/index.html`). Es una instancia con **datos ficticios y cuentas públicas a propósito**, aparte de la futura producción real del club.

**Cuentas.** El perfil `demo` (`DemoDataInitializer`) crea tres usuarios con los roles de siempre: `demo-admin` (ADMIN), `demo-entrenador` (ENTRENADOR) y `demo-usuario` (USER). Las tres comparten una **contraseña pública**, que figura en el README: es una decisión, no un descuido. La alternativa (una contraseña privada para ADMIN) dejaría fuera de una prueba a un reclutador, y con datos ficticios y reinicio periódico el riesgo está acotado. La contraseña sale de `demo.password` en `application-demo.properties` y **no puede reutilizarse en ningún otro sitio**. Cualquiera puede entrar como ADMIN en la demo: puede crear, modificar y borrar datos, e incluso dar de alta usuarios (`POST /api/app-users` devuelve la contraseña generada, que da igual con datos ficticios). La demo **no es de solo lectura**.

**Qué es público y qué no.**

| Dato | ¿Público? | Dónde vive |
|---|---|---|
| Contraseña de las cuentas de la demo | Sí, a propósito | `application-demo.properties` y README |
| Clave de test del JWT (`application-test.properties`) | Sí, solo para tests; no va en el jar | Repositorio |
| **Clave de firma de los tokens de la demo (`JWT_SECRET`)** | **No, nunca** | Variable del panel de despliegue (solo en ejecución) y gestor de contraseñas |
| Token del túnel de Cloudflare | **No, nunca** | Variable del panel de despliegue y gestor de contraseñas |

La diferencia entre la contraseña de las cuentas y la clave de firma es importante: quien tenga la clave de firma puede fabricar un token válido para cualquier usuario y rol sin saber ninguna contraseña. La aplicación no arranca fuera del perfil `test` sin `JWT_SECRET`, y la de la demo es distinta de la de desarrollo y de la de los tests.

**Swagger detrás de un proxy HTTPS.** El HTTPS lo pone Cloudflare; dentro de la red del servidor la petición llega en HTTP. Sin más, el documento OpenAPI declaraba su servidor con `http` y el navegador bloqueaba las llamadas de «Try it out» (contenido mixto, error «Load failed» en Safari). `OpenApiConfig` declara `servers = @Server(url = "/")`: el servidor es relativo, es decir, el mismo origen que la página. Comprobado de punta a punta con la demo desplegada: login, **Authorize**, `GET /api/persons` y cierre de sesión (`401`).

**Cómo llega el tráfico.** Navegador → Cloudflare (HTTPS) → túnel `demo-club` (conexión que abre el servidor hacia fuera, sin puertos abiertos) → `cloudflared` en el servidor → proxy de Coolify (Traefik) → contenedor de la aplicación. El túnel tiene **una sola ruta publicada** (`club.dlosada.dev`), sin comodines en el DNS; el panel de Coolify y SSH no están publicados. En el panel de Coolify el dominio de la aplicación se escribe con `http://` (con `https://` el proxy redirigiría la petición HTTP interna y se formaría un bucle).

**Limitación de peticiones.** Una regla de Cloudflare sobre `/api/auth/login` (plan gratuito: una regla, periodo de 10 s, por IP): en la prueba, siete respuestas `401` y `429` en el octavo intento. No es exacta (Cloudflare avisa de un retraso de unos segundos) y es modesta: frena a un origen insistente, no a uno paciente. Se justifica por el coste del BCrypt de cada login más que por proteger la contraseña, que ya es pública. El crecimiento de datos lo acotan el límite de memoria del contenedor (1 GiB), el reinicio periódico y que la base sea H2 en memoria.

**Qué NO está.** No hay CORS configurado, y no hace falta: Swagger y la web comparten origen con la API. Es una decisión del Sprint 9, según dónde se sirva el backoffice (ver `BACKLOG.md`).

### Web pública

Implementado (Issues #91 a #99 del Sprint 6 — base Thymeleaf, portada, recursos estáticos, páginas El club, Agility, Escola y Contacte, página 404 y SEO).

Las páginas de la web (Controllers web, ADR-017) son públicas. Cada una tiene su propio matcher `permitAll`, en un bloque de `SecurityConfig` separado del de la API, sin verbo (cubre `GET` y `HEAD`) y sin patrones amplios. Hoy están abiertas la portada (`/`), El club (`/el-club`), Agility (`/agility`), Escola (`/escola`) y Contacte (`/contacte`); cualquier página nueva se añade con la suya (ver `docs/FRONTEND.md`). Cada página lista en su matcher las dos variantes de su ruta, con y sin barra final (por ejemplo, `/agility` y `/agility/`), porque Spring MVC las trata como rutas distintas: si solo se permitiera una, la otra caería en `anyRequest().authenticated()` y un anónimo recibiría `404`, no `401`, porque el punto de entrada responde `404` a toda ruta fuera de `/api/` (comprobado en la Issue #121 quitando la variante con barra del matcher y del `@GetMapping`).

Los recursos estáticos se abren por prefijo, en una línea propia: `/css/**`, `/img/**`, `/fonts/**` y las rutas exactas `/favicon.ico`, `/robots.txt` y `/sitemap.xml`. No hay `/js/**` porque la web no lleva JavaScript. Todo lo que cuelga de esos prefijos es público, así que nada que no deba verse puede colocarse en `static/`. Un recurso estático inexistente responde `404`: con el JSON por defecto de Spring Boot (no con `ErrorResponseDTO`) si la petición no pide `text/html`, y con la página personalizada si lleva `Accept: text/html`. Una página inexistente sin token responde `404` con la página personalizada (ver más abajo).

Una ruta inexistente o no pública fuera de `/api/` responde `404` a un anónimo, no `401`, y la web muestra `templates/error/404.html`. El mecanismo es el siguiente: `CustomAuthenticationEntryPoint` llama a `sendError(404)`, Tomcat reenvía la petición a `/error` (permitido por el matcher `DispatcherType.ERROR`) y Spring Boot elige la vista según la cabecera `Accept`: con `text/html` devuelve la plantilla; sin cabecera `Accept` o con `*/*` (es lo que envía `curl`) devuelve el JSON por defecto, con `status`, `error` y `path` (el `message` solo sale si `server.error.include-message` lo activa, y devtools lo hace desde el IDE; en los tests no sale). Con una cabecera `Accept` que no es HTML ni admite JSON (por ejemplo `text/css`), el `404` va sin cuerpo (comprobado; es comportamiento de Spring Boot, sin test). La página lleva `noindex` y no declara canónica. Un `GET /error` directo sin token responde `404`; **con un token válido responde `500`** con un JSON de Spring (`status` 999, `error` `None`), porque el controlador de errores no tiene ningún error previo que mostrar (comprobado con MockMvc y con servidor real; sin test a propósito, ver `BACKLOG.md`). Con un token válido, una ruta inexistente llega a Spring MVC y responde el mismo `404`. Una ruta con barra doble (`/el-club//`) responde `400`: lo decide el framework, no el proyecto. Las rutas `/api/**` no cambian: sin token, `401` con `ErrorResponseDTO` (también con `Accept: text/html`); con token, un `404` de Spring (JSON, o la página HTML si la petición pide `text/html`). `/api` a secas, sin barra final, no empieza por `/api/` y responde `404` a un anónimo (caracterización).

Comprobado con tests de integración (Issue #121, 17/12/2026), cada comprobación validada rompiendo a propósito la línea que la protege: `PublicWebIntegrationTest` (MockMvc, 47 ejecuciones) cubre las cinco páginas con y sin barra final y con `GET` y `HEAD`, los recursos estáticos, el `404` a un anónimo fuera de `/api/` y que `/api/**` sigue protegido. `PublicWebErrorPageIntegrationTest` (servidor real, 21 ejecuciones) cubre la página 404 y el JSON de Spring, porque MockMvc no hace el reenvío a `/error` (comprobado: el `404` llega sin cuerpo ni plantilla).

### Errores reenviados a `/error`

Los errores que no resuelve ningún `@ExceptionHandler` de `GlobalExceptionHandler` (por ejemplo, una ruta inexistente) los reenvía Spring internamente a `/error`, y ese reenvío vuelve a pasar por la cadena de seguridad sin autenticar. Sin tratamiento, el cliente recibía un `401` en lugar del código real del error, aunque su token fuera válido. `SecurityConfig` lo evita con `dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()`, colocado antes de `anyRequest().authenticated()`. No abre ninguna ruta: la petición original ya ha pasado por la seguridad, o ha sido rechazada, antes del reenvío.

Los errores de entrada más habituales tienen `@ExceptionHandler` propio con `ErrorResponseDTO` y responden `400`: cuerpo ilegible (`HttpMessageNotReadableException`), parámetro obligatorio ausente (`MissingServletRequestParameterException`), restricción incumplida en un parámetro de la URL (`ConstraintViolationException`) y elementos inválidos o nulos en una lista del cuerpo (`HandlerMethodValidationException`, hoy solo en `POST /api/receipt/generate-batch`).

En todos los errores de validación (cuerpo, parámetros de la URL y elementos de una lista), el `message` contiene únicamente los textos de las restricciones incumplidas, unidos por un espacio, sin nombre de campo ni posición del elemento. Por eso cada restricción lleva un `message` propio en español, que nombra el dato afectado, con mayúscula inicial y punto final. El idioma de la aplicación está fijado a español (`spring.web.locale=es_ES` y `spring.web.locale-resolver=fixed`), así que no depende de la cabecera `Accept-Language` ni de la JVM del servidor (comprobado ejecutando los tests de integración con otro idioma y otra zona horaria). El orden de los textos cuando hay varios errores no está garantizado.

El resto de errores sin handler (ruta inexistente, método no permitido (`405`, comprobado solo en las lecturas de Organizaciones), tipo de contenido no soportado, error de integridad de datos) devuelven su código correcto con el JSON por defecto de Spring Boot (ver `BACKLOG.md`). Sin token, una ruta inexistente fuera de `/api/` responde `404` (la web muestra la página 404) y una de `/api/` responde `401`, porque la seguridad actúa antes que Spring MVC (ver «Web pública»).

**Errores de integridad de datos.** La unicidad del email (Personas), de la abreviatura (Organizaciones) y del microchip y el pedigree (Perros) la comprueba el Service, y además la garantiza la restricción `unique` de la columna. Si la comprobación del Service no se ejecutara (dos altas simultáneas con el mismo valor, por ejemplo), la segunda petición recibiría un `DataIntegrityViolationException` sin handler propio: un `500` en lugar de un `409` (inferencia a partir de las rupturas de los tests de integración; no se ha probado con peticiones concurrentes). Del mismo modo, en el alta de licencias los ids y las fechas nulos solo los protege `@Valid`, y en Perros un `ownerId` nulo fallaría en `findById(null)`. Decisión pendiente en `BACKLOG.md`.

## Autorización por rol

Implementado (Issues #59, #84, #85, #86 y #88 — Organizaciones, Personas, Perros, Licencias, Recibos y líneas de recibo).

Regla común a todas las entidades: un rechazo por rol (`hasRole`/`hasAnyRole` en `SecurityConfig`) y un rechazo por "propios datos" (`AccessDeniedException` lanzada desde el Service) responden ambos `403` con el mismo formato `ErrorResponseDTO`: el primero a través de un `CustomAccessDeniedHandler` propio registrado en `SecurityConfig`, el segundo a través de `GlobalExceptionHandler`. Los textos son distintos: el del filtro es «No tienes permiso para realizar esta acción.» y el del Service es propio de cada recurso, así que los tests comprueban siempre el `message` para saber quién ha rechazado. Si faltara el handler de `AccessDeniedException` en `GlobalExceptionHandler`, el `403` de un Service no se convertiría en `500`: lo recogería el filtro de seguridad y respondería `403` con el texto genérico (comprobado con una ruptura en Recibos, Personas, Perros y Licencias); el handler solo aporta el mensaje propio.

Los matchers de `SecurityConfig` se escriben por verbo. Un matcher `GET` no se aplica a `HEAD`, así que cada `GET` restringido a un rol lleva un `HEAD` con las mismas rutas (en `/api/receipt/proposal`, que solo tiene `GET`, basta un matcher sin verbo).

Las restricciones por rol viven **solo en `SecurityConfig`**: los Services no las comprueban, y las pruebas unitarias de los Services (Sprint 7) no pueden verlas. Las verifica la matriz de roles de los tests de integración del Sprint 7, que **cubre hoy todas las entidades**, con usuarios y tokens reales de ADMIN, ENTRENADOR y USER y con cada comprobación validada rompiendo a propósito la línea de producción que la protege:

| Entidad | Issue | Clases de test (ejecuciones) |
|---|---|---|
| Recibos y líneas de recibo | #119 | `ReceiptIntegrationTest` (91) |
| Autenticación y alta de usuarios | #120 | `AuthIntegrationTest` (18), `AppUserIntegrationTest` (16), `DeletedUserTokenIntegrationTest` (2) |
| Organizaciones | #115 | `OrganizationIntegrationTest` (41) |
| Personas | #116 | `PersonSecurityIntegrationTest` (74), `PersonFlowIntegrationTest` (32) |
| Perros | #117 | `DogSecurityIntegrationTest` (89), `DogFlowIntegrationTest` (52) |
| Licencias | #118 | `CompetitionLicenseSecurityIntegrationTest` (70), `CompetitionLicenseFlowIntegrationTest` (44) |

La suite completa tiene 811 tests (con los 68 de la web pública y la página 404, Issue #121). Las restricciones de «propios datos», en cambio, sí están en el Service y las cubren además sus tests unitarios. Un `GET` o un `PUT` nuevo que se añada a un controller sin matcher de rol quedaría accesible a cualquier usuario autenticado, así que debe revisarse a propósito.

La propiedad se decide por `Person.id` (la persona del usuario, o el dueño del perro), nunca por `AppUser.id`. Los tests de Personas, Perros y Licencias lo comprueban con un fixture de **ids cruzados**: el `AppUser.id` del llamante coincide con el `Person.id` de otra persona, de modo que una comparación equivocada se nota.

### Organizaciones

Implementado (Issue #59; tests de integración en la Issue #115).

- ADMIN: puede crear (`POST`) y modificar (`PUT`) organizaciones.
- USER y ENTRENADOR: no pueden crear ni modificar organizaciones.

No hay restricción de "propios datos" aquí — una organización no pertenece a ningún socio. Todo rechazo por rol es del filtro: en esta entidad no existe `403` del Service.

- Verbo: la modificación es `PUT` (sustituye el recurso completo, como en Personas, Perros y Licencias) y el matcher de `SecurityConfig` usa el mismo verbo. Si se cambia el verbo o la ruta del endpoint hay que cambiar también el matcher: de lo contrario la ruta cae en `anyRequest().authenticated()` y cualquier usuario autenticado podría modificar organizaciones (comprobado con una ruptura: pasar la ruta al grupo `PATCH` deja entrar a USER y a ENTRENADOR).
- **No hay lecturas:** el controller solo tiene `POST` y `PUT`. Un `GET` a `/api/organizations` o a `/api/organizations/{id}` responde `405` a cualquier usuario autenticado (comprobado, solo el status; sin cuerpo con `ErrorResponseDTO`). Mientras no existan, no hay regla de lectura. Cuando se añada un `GET`, hay que poner su matcher (o decidir su ausencia) y escribir la regla aquí.
- Barra final: `POST /api/organizations/` responde `404` (el matcher del `POST` es una ruta exacta y no la cubre); `PUT /api/organizations/{id}/` da `403` del filtro a USER y `404` a ADMIN (el matcher `/api/organizations/**` sí la cubre). No revela nada sensible.
- La unicidad de la abreviatura (`409`) la comprueba el Service y la respalda la restricción de la columna (ver «Errores de integridad de datos»).

### Personas

Implementado (Issue #84; tests de integración en la Issue #116).

- ADMIN: acceso completo — puede crear, ver, listar, buscar y modificar cualquier persona, y cambiar el estado de membresía (`PATCH /{id}/status`).
- ENTRENADOR: puede crear (`POST`) personas únicamente con `MembershipType` de formación (`INITIATION_TRAINING` o `PERMANENT_TRAINING`); crear una persona con cualquier otro tipo de membresía está prohibido. Puede ver y modificar únicamente su propia persona (igual que USER).
- USER: no puede crear personas. Puede ver (`GET /{id}`) y modificar (`PUT /{id}`) únicamente su propia persona — comparando el `id` solicitado contra la persona asociada a su propio `AppUser`, no contra el rol en sí.
- USER y ENTRENADOR no pueden listar (`GET /api/persons`) ni buscar (`GET /api/persons/search`) personas — ambas operaciones quedan restringidas a ADMIN.
- Cambiar el `MembershipType` de la propia persona (vía `PUT /{id}`) está prohibido para USER y ENTRENADOR, igual que cambiar el `MembershipStatus` — ambos campos se consideran decisiones administrativas, no datos que el socio controle sobre sí mismo. El `MembershipType` lo rechaza el Service (`403`); el `MembershipStatus` no es modificable por `PUT` para nadie, porque la petición no lo incluye (si se envía en el cuerpo, se ignora: comportamiento por defecto de Jackson, fijado como caracterización en los tests).
- Nadie, excepto ADMIN, puede cambiar el `MembershipStatus` de ninguna persona (`PATCH /{id}/status`), ni siquiera la propia.
- La comprobación de "propios datos" (ownership) se hace antes de comprobar si el recurso existe: si el `id` solicitado no es el propio (y el rol no es ADMIN), se responde `403` sin revelar si esa persona existe o no.
- Dónde se aplica cada restricción: «USER no puede crear personas», «solo ADMIN lista y busca» y «solo ADMIN cambia el estado» están solo en `SecurityConfig` (el Service no las comprueba). En cambio, «ENTRENADOR solo crea personas de formación», «cambiar el `MembershipType` solo lo hace ADMIN» y la comprobación de «propios datos» están en `PersonServiceImpl`.
- La búsqueda trata `%` y `_` como comodines y un texto en blanco devuelve todas las personas (caracterización de los tests; sin impacto de seguridad, porque solo ADMIN busca). Los `409` por email duplicado se comprueban contra la base real.

*(Pendiente valorar (backlog): que ENTRENADOR pueda ver/listar personas en formación iniciación, más allá de su propio registro — por ahora fuera de alcance.)*

### Perros

Implementado (Issue #85; tests de integración en la Issue #117).

USER y ENTRENADOR tienen exactamente los mismos permisos sobre perros.

- ADMIN: acceso completo — puede dar de alta perros para cualquier propietario, ver cualquier perro, listar todos los perros (`GET /api/dogs`), buscar por nombre (`GET /api/dogs/name/{name}`) y por microchip (`GET /api/dogs/microchip/{microchip}`), consultar los perros de cualquier persona (`GET /api/dogs/person/{personId}`) y modificar cualquier perro (`PUT /{id}`).
- USER y ENTRENADOR: pueden dar de alta perros (`POST /api/dogs`) únicamente si el propietario indicado es su propia persona. Pueden ver (`GET /{id}`) y modificar (`PUT /{id}`) únicamente sus propios perros, y consultar los perros de una persona (`GET /person/{personId}`) únicamente si es su propia persona. La propiedad de un perro se determina por su propietario (`Person`), no por el usuario (`AppUser`) que hace la petición.
- USER y ENTRENADOR no pueden listar (`GET /api/dogs`) ni buscar por nombre o por microchip — esas tres operaciones quedan restringidas a ADMIN, incluso si el perro buscado es propio (la regla es por rol, no por propiedad). Son rechazos del filtro (GET y HEAD); el resto de rechazos son del Service.
- La comprobación de "propios datos" se hace antes de revelar si el recurso existe: si el perro, la persona o el propietario indicado no son propios (y el rol no es ADMIN), se responde `403` tanto si existen como si no. El `404` solo lo recibe ADMIN. Esta precedencia se aplica a peticiones con cuerpo válido: la validación del cuerpo (`@Valid`) se ejecuta antes que el Service, así que un `PUT` con cuerpo inválido sobre un perro ajeno o inexistente responde `400` con los errores de validación, igual para cualquier id (no revela si el perro existe).
- El propietario de un perro no se puede modificar mediante la actualización (ver `DOMAIN_PERROS.md`): el `ownerId` enviado en un `PUT` se ignora (aunque sigue siendo obligatorio en el cuerpo, porque comparte DTO con el alta). El traspaso entre propietarios será un caso de uso específico (pendiente, ver backlog).
- La actualización (`PUT /{id}`) sustituye el recurso completo: los campos opcionales que no se envíen (`sex`, `breed`, `pedigreeNumber`) quedan sin valor.
- `DogController` es el único que lleva `@Validated` a nivel de clase. Con `@Valid` solo en la clase y no en la interfaz `DogControllerDocs`, Hibernate Validator lanza `HV000151` en cada petición; con `@Valid` solo en la interfaz funciona (ver `BACKLOG.md`).

*(Riesgo asumido: al dar de alta o modificar un perro propio, USER y ENTRENADOR pueden deducir por la respuesta `409` si un microchip o número de pedigree ya está registrado en el club, aunque no puedan buscar por microchip. Solo se revela que existe, no a qué perro ni a qué propietario pertenece. Es inherente a la regla de unicidad: no se puede rechazar un duplicado sin indicar que lo es. Fijado como comportamiento documentado en los tests.)*

### Licencias — Issue #86

Implementado (Issue #86; tests de integración en la Issue #118). Las reglas de negocio de las licencias están en `DOMAIN_ORGANIZACIONES.md`.

USER y ENTRENADOR tienen exactamente los mismos permisos sobre licencias.

- ADMIN: puede crear licencias para cualquier binomio coherente (la persona debe ser el propietario del perro, también para ADMIN), consultar las licencias de cualquier perro (`GET /dog/{dogId}` y `GET /dog/{dogId}/current`) y corregir cualquier licencia (`PUT /{id}`). El borrado/anulación (solo ADMIN) no está implementado todavía (backlog).
- USER y ENTRENADOR: pueden crear licencias (`POST`) únicamente si la persona indicada es su propia persona y el perro indicado es suyo. Pueden consultar (`GET /dog/{dogId}` y `GET /dog/{dogId}/current`) únicamente las licencias de sus propios perros. **No pueden corregir ni borrar licencias**, ni siquiera las propias: la corrección queda restringida a ADMIN mediante `SecurityConfig` (`PUT /api/competition-licenses/**` con `hasRole("ADMIN")`), por lo que un USER o ENTRENADOR recibe `403` del filtro sea cual sea la licencia. El motivo es que la corrección podría usarse para renovar o alterar una licencia en lugar de registrar una nueva.
- La propiedad se determina por la persona (`Person`) propietaria del perro, no por el `AppUser`.
- Igual que en Personas y Perros, la comprobación de "propios datos" se hace antes de revelar si el recurso existe. Para USER y ENTRENADOR: si la persona o el perro indicados no son propios, se responde `403` tanto si existen como si no, y el `404` de persona o perro solo lo recibe ADMIN. Orden de comprobaciones de un alta: `@Valid` (400) → persona y perro propios (403, solo USER/ENTRENADOR) → organización existente (404) → persona y perro existentes (404, solo alcanzable por ADMIN) → el propietario del perro coincide con la persona de la licencia (400) → fechas (400) → solapamiento (409). Por tanto, la regla "el propietario del perro no coincide con la persona de la licencia" solo puede darse en peticiones de ADMIN. (Comprobado con rupturas: cada una de las dos propiedades del alta, la de persona y la de perro, la detectan sus propios casos.)
- La validación del cuerpo (`@Valid`) se ejecuta antes que el Service: un alta de USER/ENTRENADOR con cuerpo inválido responde `400` aunque la persona o el perro indicados sean ajenos. En cambio, la corrección (`PUT /{id}`) es rechazada con `403` por el filtro de `SecurityConfig` antes de llegar al Controller: USER y ENTRENADOR reciben `403` incluso con cuerpo inválido o con un id inexistente.
- La corrección (`PUT /{id}`) usa un DTO propio con solo `licenseNumber`, `startDate` y `endDate`: organización, persona y perro de una licencia no se pueden modificar; si se envían en el cuerpo, se ignoran. Solo la ejecuta ADMIN, por lo que no necesita comprobación de "propios datos" en el Service.
- Verbo: la corrección es `PUT` (sustituye los campos corregibles completos, como en Personas y Perros) y el matcher de `SecurityConfig` usa el mismo verbo. Si se cambia el verbo o la ruta del endpoint hay que cambiar también el matcher: de lo contrario la ruta cae en `anyRequest().authenticated()` y cualquier usuario autenticado podría corregir licencias (comprobado con una ruptura).
- Barra final: `PUT /{id}/` da `403` del filtro a USER y `404` a ADMIN (el matcher `/**` la cubre); las demás rutas con barra final dan `404`.
- El solapamiento (`409`) no tiene restricción de base de datos que lo respalde: solo lo protege la comprobación del Service (por organización, persona y perro; límites inclusivos). El `licenseNumber` no es único: dos perros de la misma persona pueden compartirlo en la misma organización.
- La visibilidad de las licencias es solo para ADMIN y la persona de la licencia (la propietaria actual del perro). El comportamiento tras una cesión (qué ve el propietario anterior) se decidirá al implementar la cesión (ver backlog).

### Recibos y líneas de recibo — Issue #88

Implementado (Issue #88; matriz de roles comprobada con tests de integración en la Issue #119). Las reglas de negocio de recibos y líneas están en `DOMAIN_RECIBOS.md`.

USER y ENTRENADOR tienen exactamente los mismos permisos sobre recibos y líneas de recibo.

- ADMIN: acceso completo. Puede consultar la propuesta de recibos (`GET /api/receipt/proposal`), generar recibos (`POST /api/receipt/generate` y `/generate-batch`), marcarlos como pagados o devueltos (`PATCH /{id}/pay` y `/{id}/return`), consultar cualquier recibo (`GET /{id}`) y los recibos o líneas de cualquier persona (`GET /by-person/{id}`), y crear, modificar y borrar líneas de recibo (`POST`, `PUT /{id}` y `DELETE /{id}` en `/api/receipt-lines`).
- USER y ENTRENADOR: solo lectura de sus propios datos. Pueden consultar un recibo (`GET /api/receipt/{id}`) únicamente si la persona del recibo es la suya, y los recibos y líneas de una persona (`GET /api/receipt/by-person/{id}` y `GET /api/receipt-lines/by-person/{id}`) únicamente si es su propia persona. Ven todas sus líneas, en cualquier estado (`PENDING`, `ISSUED`, `PAID`) y también las de importe negativo (abonos). El detalle de un recibo incluye sus líneas, así que la regla de propiedad del recibo cubre también las líneas que se ven a través de él. La propiedad se determina por la persona (`Person`) del recibo o de la línea, no por el usuario (`AppUser`).
- USER y ENTRENADOR no pueden generar, pagar ni devolver recibos, ni crear, modificar o borrar líneas, ni consultar la propuesta de preparación (`GET /api/receipt/proposal`), ni siquiera con datos propios. Esas operaciones se rechazan con `403` por rol en `SecurityConfig`, antes de llegar al Controller: un USER o ENTRENADOR recibe `403` incluso con cuerpo inválido o con un id inexistente. Un socio nunca marca nada como pagado, tampoco sus propios recibos.
- La comprobación de "propios datos" se hace antes de revelar si el recibo o la persona existen: si el recibo o la persona indicados no son propios (y el rol no es ADMIN), se responde `403` tanto si existen como si no. El `404` solo lo recibe ADMIN. La conversión de parámetros se hace antes del Service: un `{id}` no numérico o un `status` inválido en las lecturas responde `400` aunque la persona sea ajena (no revela nada, porque la respuesta es la misma para cualquier persona).
- Mecanismo en el detalle de un recibo (`GET /{id}`): como la comprobación va antes que la existencia, cuando el recibo no existe el Service no tiene propietario al que comparar y trata el caso como «no es propio» para cualquier usuario que no sea ADMIN. Por eso un USER o ENTRENADOR recibe `403` con un id inexistente, y solo ADMIN recibe `404`. Lo fijan los tests unitarios de la Issue #110 y los de integración de la Issue #119.
- Matchers de `SecurityConfig`: la restricción a ADMIN se aplica por verbo y prefijo (`POST` y `PATCH` sobre `/api/receipt/**`, `POST`, `PUT` y `DELETE` sobre `/api/receipt-lines/**`) y, para la propuesta, con un matcher sin verbo sobre `/api/receipt/proposal`, para que cubra también `HEAD` (un matcher con `HttpMethod.GET` no se aplica a `HEAD`). Las lecturas por id o por persona no tienen matcher de rol: pasan por `authenticated()` y se protegen en el Service. Un `GET` nuevo que se añada a estos controllers debe revisarse a propósito, porque quedaría accesible a cualquier usuario autenticado. Si se cambia el verbo o la ruta de un endpoint hay que cambiar también su matcher.
- Transaccionalidad (comprobada con tests de integración): si una línea de una generación de recibo falla, no queda ningún recibo ni línea modificada (ADR-013); en la generación en lote, cada recibo se confirma por separado.

---

## Referencias cruzadas

- La decisión técnica de autenticación (JWT) se documenta en `ARCHITECTURE_DECISIONS.md`
  (ADR-016).
- La relación entre roles y `MembershipType` de `Person` se documenta, cuando se
  decida, con referencia cruzada a `DOMAIN_PERSONAS.md`.
- Las reglas de personas que fijan los tests del Sprint 7 (estado inicial, email único, cambio de estado, búsqueda) están en `DOMAIN_PERSONAS.md`.
- Los pendientes de seguridad (persona `CANCELLED` que puede autenticarse, rol del token sin contrastar, revocación de tokens, errores de integridad de datos sin handler, producción real) y de operación de la demo (reinicio, router, Actuator) están en `BACKLOG.md`.