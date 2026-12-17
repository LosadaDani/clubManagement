# Development Guide

## 1. Arquitectura por capas

### Controller

Responsabilidades:

* Recibir peticiones HTTP.
* Validar RequestDTO.
* Invocar al Service.
* Devolver ResponseEntity.

No contiene lógica de negocio.

Cuando un Controller implemente una interfaz `*ControllerDocs`, las restricciones de Bean Validation aplicadas a los parámetros de los métodos deberán mantener una configuración consistente entre la interfaz y la implementación.

Las restricciones como `@Valid`, `@NotBlank`, `@NotNull`, etc. deberán mantenerse en ambos lados cuando formen parte de la validación del método.

Los tests de integración del Sprint 7 han comprobado que, hoy, `@Valid` está declarado a la vez en el controller y en su interfaz `*ControllerDocs`, y que Spring hereda las anotaciones de parámetro de la interfaz: **quitarlo solo de uno de los dos lados no desactiva la validación**, y para desactivarla hay que quitarlo en los dos. Hay una excepción: `DogController`, el único con `@Validated` a nivel de clase. Si en él se deja `@Valid` solo en el controller (y se quita de la interfaz), Hibernate Validator lanza `ConstraintDeclarationException: HV000151` en cada petición (53 errores en la suite de Perros). Por eso la convención es declarar `@Valid` en la interfaz `*ControllerDocs` (el contrato), que funciona en todos los casos, y no depender nunca de la anotación puesta solo en el controller. Mantener también la del controller es una redundancia deliberada; quien la modifique debe cambiar ambos sitios (ver `BACKLOG.md`).

Las anotaciones propias de Spring MVC, como `@RequestBody`, `@PathVariable`, `@RequestParam`, etc., se aplicarán en la implementación del Controller.

Si el Controller utiliza validación sobre parámetros de sus métodos, por ejemplo mediante `@NotBlank` o `@NotNull`, deberá utilizar `@Validated`.

Esta configuración evita conflictos de Hibernate Validator al validar métodos que sobrescriben los definidos en `*ControllerDocs`.

Excepción: los Controllers web (paquete `controller.web`) devuelven nombres de vista Thymeleaf en lugar de `ResponseEntity`. Solo sirven la web pública, no contienen lógica de negocio y no exponen entidades. Ver ADR-017.

### Service

Responsabilidades:

* Implementar reglas de negocio.
* Validar condiciones funcionales.
* Lanzar excepciones.
* Utilizar Repositories y Mappers.

Un Service cuya lógica dependa de la fecha actual recibe un `java.time.Clock` por constructor y usa `LocalDate.now(clock)`, nunca `LocalDate.now()` a secas (ADR-018). Así los tests pueden fijar la fecha.

#### Validación de reglas de negocio

Las reglas de negocio que no puedan expresarse mediante restricciones de la base de datos o anotaciones JPA deberán implementarse en la capa Service.

Ejemplos:

* Validación de periodos de vigencia.
* Comprobación de solapamiento entre licencias.
* Reglas temporales.
* Validaciones que involucren varias entidades.

No deben utilizarse restricciones JPA para resolver reglas de negocio que requieran comparar varios registros o aplicar lógica temporal. Estas validaciones deberán realizarse siempre en el Service.

### Repository

Responsabilidades:

* Acceso a base de datos.
* Consultas derivadas de Spring Data.
* Consultas JPQL cuando sea necesario.

No contiene lógica de negocio.

### Mapper

Responsabilidades:

* Conversión entre DTO y Entity.

No accede a base de datos.

### DTO

Se utilizan DTO independientes para Request y Response. Nunca se exponen directamente las entidades JPA.

Cuando un ResponseDTO necesite información de otra entidad relacionada, se utilizará un SummaryDTO en lugar del ResponseDTO completo.

Mientras los casos de uso de creación y actualización compartan el mismo contrato de entrada, se reutilizará el mismo RequestDTO. Solo se crearán DTO específicos cuando las necesidades funcionales sean diferentes.
 
---

## 2. Convenciones del proyecto

* Constructor Injection.
* Mapper manual.
* DTO Request y Response separados.
* Bean Validation en RequestDTO.
* Excepciones personalizadas.
* Swagger documentado.
* Código limpio y legible.
* Operaciones transaccionales mediante `@Transactional` cuando una operación implique múltiples modificaciones persistentes.
* Fechas con `Clock` inyectado (ver ADR-018).

Sobre Swagger: las respuestas `401` y `403` y el esquema de autenticación (`bearerAuth`) se declaran de forma global en `OpenApiConfig` (un `OperationCustomizer` las añade a todas las operaciones salvo las de `AuthController`, que es público). Por eso, en los `*ControllerDocs` cada endpoint documenta solo sus respuestas funcionales (`200`, `201`, `400`, `404`, `409`...) y no repite el `401` ni el `403`. Un controller público nuevo debería excluirse en ese mismo customizer.

Sobre los mensajes de validación: cada restricción de Bean Validation lleva un `message` propio en español (frase completa, con mayúscula inicial y punto final, que nombra el dato afectado), porque el `message` de la respuesta de error contiene solo ese texto, sin el nombre del campo. Sin `message` propio, el texto por defecto (por ejemplo, "no debe ser nulo") no diría qué dato falta. Si la restricción está en un parámetro de un `*ControllerDocs`, el mismo `message` va en la interfaz y en la implementación.
 
---

## 3. Flujo de desarrollo

Cada nueva funcionalidad sigue el siguiente orden:

1. Revisar las reglas de dominio aplicables.
2. Revisar las decisiones arquitectónicas relacionadas.
3. Entity
4. Repository
5. DTO
6. Mapper
7. Service
8. Tests unitarios del Service (ver sección 5)
9. Controller
10. Tests de integración del endpoint, con la matriz de roles (ver sección 5)
11. Swagger
12. Pruebas con Postman, mientras el dominio no esté cubierto por los tests de integración
13. Revisión de código
14. Actualización de documentación cuando corresponda.
15. Commit final con `Closes #N` (cierra la issue)

Los pasos 8 y 10 se aplican a las funcionalidades nuevas desde el Sprint 7. Los dominios anteriores quedaron cubiertos con los tests de integración del propio sprint (Personas, Perros, Organizaciones y Licencias, a fecha del 16/12/2026).

Cuando la funcionalidad añada o cambie un endpoint, antes de las pruebas se revisa su protección: qué matcher de `SecurityConfig` lo cubre y si necesita comprobación de propiedad en el Service. Un endpoint sin matcher de rol cae en `anyRequest().authenticated()` y queda accesible a cualquier usuario autenticado, y un matcher con `HttpMethod.GET` no se aplica a `HEAD`. Si se cambia el verbo o la ruta de un endpoint, hay que cambiar también su matcher. Las pruebas incluyen siempre a USER y ENTRENADOR, además de ADMIN, y un caso de ADMIN con éxito en cada grupo de rechazos (ver `DOMAIN_SEGURIDAD.md`).

Cuando la funcionalidad añada o cambie una página de la web pública (Controller web, ver ADR-017), la revisión es la inversa: la ruta debe tener su propio matcher `permitAll` en `SecurityConfig`, sin verbo o cubriendo `GET` y `HEAD`, y sin patrones amplios. Sin matcher, la página cae en `anyRequest().authenticated()` y los visitantes reciben `404` (el punto de entrada responde `404` fuera de `/api/`; comprobado en la Issue #121). Las pruebas incluyen la ruta sin token, con `HEAD` y con barra final, y comprueban que `/api/**` sigue protegido.

### Issues y commits

* Una sola issue en `In progress` a la vez.
* Los commits intermedios llevan `Refs #N`; el commit final, `Closes #N`, cuando la funcionalidad está probada y la documentación actualizada. `N` es el número de la issue en GitHub.
* Al llegar a `main`, GitHub cierra la issue y el Project la pasa a `Done`.
* Con una rama por issue, el `Closes #N` va en la descripción de la PR.
* Los sprints son milestones de GitHub (`S7`, `S8`...). Los epics son temáticos (tests, base de datos y perfiles, backoffice, dockerización...): cada issue de trabajo cuelga de su epic como sub-issue, lleva el label `epic <tema>` y el milestone del sprint en el que se hace.

---

## 4. Definition of Done

Una historia se considera finalizada cuando:

* Funcionalidad implementada.
* Código revisado.
* Swagger actualizado.
* Tests unitarios y de integración en verde (`mvn test`).
* Pruebas completadas.
* Documentación actualizada cuando corresponda.
* Commit final con `Closes #N`.
* Issue cerrada.

---

## 5. Tests

Convenciones fijadas en el Sprint 7. Los tests usan solo JUnit 5, Mockito, AssertJ y MockMvc (lo que trae `spring-boot-starter-test`, más `spring-security-test`), sobre H2 en memoria. Se ejecutan con `mvn test` (el wrapper `mvnw` está pendiente de reparar, Sprint 10). `mvn test` genera además el informe de cobertura de JaCoCo, solo para consulta en local y sin publicarlo: `target/site/jacoco/index.html` y un CSV por clase en `target/site/jacoco/jacoco.csv`. Excluye los inicializadores de datos de dev y demo y la clase de arranque. La cobertura se consulta; no es un objetivo ni un umbral de la CI. Para leer un informe fiable hay que usar `mvn clean test`: `jacoco.exec` se acumula entre ejecuciones y, sin `clean`, puede dar cifras de restos de pruebas anteriores.

### 5.1 Qué se prueba en cada capa

| Tipo | Qué arranca | Qué comprueba | Qué NO ve |
|---|---|---|---|
| **Unitario de Service** | Solo la clase probada; el resto son mocks | Reglas de negocio y sus ramas, y el orden de las comprobaciones | Los matchers de `SecurityConfig`, `@Valid`, el formato HTTP de los errores, `@Transactional`, las consultas reales |
| **Integración** (`@SpringBootTest` + MockMvc) | Toda la aplicación y la base H2 | Quién puede llamar a cada ruta (matriz ADMIN, ENTRENADOR, USER y sin token), códigos HTTP y mensajes de error, `@Valid`, rollback transaccional | Cada rama de una regla de negocio (de eso se ocupan los unitarios) |
| **Repositorio** (`@DataJpaTest`, pendiente) | Solo JPA y la base | Las consultas propias (solapamiento y vigencia de licencias), no los `findBy...` derivados | — |

Los casos salen de las **reglas de dominio** (`DOMAIN_*.md`), no de lo que el código ya hace. Lo que el código hace y ningún documento recoge se prueba como **caracterización**, con un comentario `CARACTERIZACIÓN` en el test, y se anota en el documento o en el backlog.

### 5.2 Tests unitarios de Service

* Una clase de test por Service, en el mismo paquete (`src/test/java/.../service/impl`; los de `security` en su paquete espejo). `@ExtendWith(MockitoExtension.class)`, sin Spring.
* `@Mock` para lo que toca el exterior (repositorios, otros Services, `CurrentUserProvider`, `PasswordEncoder`, `AuthenticationManager`). Los mappers van como `@Spy` inicializado (`= new XMapper()`). Si el Service recibe un `Clock`, se declara un `@Spy Clock` fijo (`Clock.fixed(...)`).
* Nombre del método: `metodo_condicion_resultado` (por ejemplo, `deleteReceiptLine_whenNotPending_throwsInvalidBusinessRule`). Un nombre, un significado: las constantes se llaman por lo que son (`PERSON_ID`, `OTHER_PERSON_ID`, `MISSING_ID`).
* Estructura Given / When / Then. Cada test crea **solo lo que el código bajo prueba lee**.
* `any(Clase.class)` en los matchers; `any()` o `isNull()` (con un comentario que lo explique) solo cuando el argumento puede ser `null`.
* `verify(mock, never())` cuando el mock solo se lee; `verifyNoInteractions(mock)` cuando no debe tocarse. Si el **orden de las comprobaciones** importa (permisos antes que existencia, existencia antes que fechas), el test lo fija con `verifyNoInteractions` o con un escenario que contenga a la vez varias violaciones.
* `@ParameterizedTest` cuando una regla afecta a varios valores (`@EnumSource` con `EXCLUDE`, `@CsvSource`, `@NullAndEmptySource`). El parámetro **se usa** en el cuerpo del test.
* `ArgumentCaptor` **solo cuando el Service crea el objeto** que se guarda; si el objeto lo ha creado el test, se inspecciona directamente. `save` se prepara con `thenAnswer(inv -> inv.getArgument(0))` cuando el Service usa su resultado.
* Mockito estricto: ningún `when` que el test no use.
* Importes con `isEqualByComparingTo("...")`, nunca `isEqualTo` sobre un `BigDecimal` (la escala cuenta). Fechas siempre fijas, nunca `now()`.
* Cuando dos caminos del código dan el mismo resultado visible (dos `409`, dos `403`, dos `401`), el test comprueba además **lo que los distingue** (el `message`).

### 5.3 Tests de integración

* Heredan de `AbstractIntegrationTest` (`@SpringBootTest`, `@AutoConfigureMockMvc`, `@ActiveProfiles("test")`), que ofrece los helpers: usuario con rol (con persona y email derivados del nombre de usuario), token (`bearer(usuario)`), persona, perro, organización, licencia, recibo y línea.
* **Autenticación:** un `AppUser` real por rol con su JWT, obtenido del bean `JwtService`. **No** se usa `@WithMockUser`: `CurrentUserProvider` busca al usuario en la base, así que un usuario simulado no existiría. El login real por HTTP solo se ejercita en `AuthIntegrationTest`.
* **Aislamiento:** `cleanDatabase()` antes de cada test, con `deleteAllInBatch()` de hijos a padres (líneas, licencias, recibos, perros, usuarios, organizaciones y personas). **Sin `@Transactional`** en las clases de test, porque ocultaría errores de `LAZY` y de transacción. Los ids nunca se escriben a mano: se usan los que devuelve `save` y `NON_EXISTENT_ID`.
* **Independencia de la máquina:** ningún test depende del idioma, la zona horaria ni de variables de entorno (la clave del JWT se lee con `@Value`). Las fechas de los datos son fijas y amplias. Excepción: cuando el código compara con la fecha del sistema o de la base de datos (por ejemplo, las licencias vigentes), son relativas a hoy, con un margen de al menos 30 días, y ningún dato empieza ni termina hoy. Un caso de borde del día solo se admite como CARACTERIZACIÓN, indicando que depende del reloj. No se ejecutan en paralelo: todos los contextos comparten la misma base en memoria.
* **Helpers:** `expectError`, `send` y `build` van privados en cada clase (`ReceiptIntegrationTest` tiene un `expectError` privado: uno `protected` en la clase base con la misma firma no compilaría). El fixture de ids cruzados es `createCallerWithCrossedIds`, en `AbstractIntegrationTest`; `PersonSecurityIntegrationTest` conserva una versión privada (lógica duplicada: unificar es opcional). El fixture usa entre 10 y 156 usuarios de relleno según el orden de ejecución, con un máximo de 5.000.
* **La matriz:** para cada endpoint, ADMIN, ENTRENADOR, USER y sin token. Se parametrizan USER y ENTRENADOR cuando sus permisos son iguales (permite detectar un matcher en el que se cambia `ADMIN` por `TRAINER`). **Cada grupo de rechazos lleva su control positivo de ADMIN** en la misma clase: un `403` solo cuenta si hay un caso de éxito que demuestre que la ruta funciona.
* **Dos clases de `403`:** el del filtro (rol insuficiente, `message` «No tienes permiso para realizar esta acción.») y el del Service («propios datos», con el mensaje propio del recurso). Se comprueba siempre el `message`. Los `404` y `409` se comprueban con `status` y `message`.
* **«403 antes que 404»:** para cada lectura de un recurso, un USER que pide uno inexistente recibe `403` y ADMIN recibe `404`.
* **`HEAD`:** un caso por familia de rutas; solo se comprueba el `status`, porque el servlet descarta el cuerpo.
* **Transacciones:** el rollback de `generateReceipt` y el lote se comprueban mirando la base de datos con los repositorios.
* **Servidor real:** solo cuando MockMvc no puede observarlo, en una clase aparte con `RANDOM_PORT`: el código HTTP (por ejemplo, el token de un usuario borrado) o el cuerpo que sale del reenvío a `/error` (la página 404 y el JSON de Spring), porque MockMvc no hace ese reenvío (comprobado en la #121: el `404` llega sin cuerpo ni plantilla). Si hace falta controlar la cabecera `Accept`, se usa `java.net.http.HttpClient` y no `TestRestTemplate`, que envía la suya. Los casos sin regla documentada se marcan como caracterización.

### 5.4 La ruptura de comprobación

Un test que nunca se ha visto fallar no demuestra nada. Para cada comprobación (cada `assert` o `verify` relevante):

1. Se **rompe a propósito la línea de `src/main`** que la protege: invertir una condición, `&&` por `||`, cambiar una constante, quitar un setter, mover una comprobación de orden, cambiar `ADMIN` por otro rol en un matcher, quitar `@Transactional`.
2. Se ejecuta y se comprueba que el test **cae, y por qué `assert`**.
3. Se revierte con `git checkout -- src/main` y se comprueba que `git diff HEAD -- src/main` queda vacío.

Si una ruptura **no cae**, no se arregla de inmediato: o falta un caso (una ruptura sin ningún `assert` es la señal) o el código es redundante. Se anota cuál de las dos es. Si una ruptura solo cae por una excepción incidental o por Mockito estricto (sin ningún `assert`), se busca otra equivalente que sí caiga por `assert`; si no existe, se declara explícitamente.

Los tests de rechazo también se prueban en sentido contrario («cerrar demasiado»): cambiar `ADMIN` por `TRAINER` en un matcher debe hacer caer los controles positivos de ADMIN.

Qué se puede romper: las plantillas de la web (`templates/`) cuando son la línea que protege un `assert` (la canónica, la página 404). **No** se rompen los ficheros de configuración (`application.properties`): cambian el comportamiento global y no son la línea protegida. Un `assert` que no se ha visto fallar se declara en el informe con su motivo.

Un `assert` que comprueba algo que ya aparece en otro sitio no protege nada. En la #121, comprobar `href="/"` en la página 404 lo cumplían los enlaces de la cabecera aunque el botón «Torna a l'inici» apuntara a otra ruta: hay que comprobar el elemento concreto, no una cadena que pueda estar en otra parte.

### 5.5 Qué no se prueba, y dónde se cubre

* Las restricciones por rol viven en `SecurityConfig`, no en los Services: se cubren solo con los tests de integración.
* Las validaciones de Bean Validation de los DTO: integración (`@Valid`).
* La unicidad real y las consultas: base de datos (integración o tests de repositorio).
* El rollback de `@Transactional` y la transaccionalidad del lote: integración.
* La conversión de excepciones a HTTP y el formato `ErrorResponseDTO`: integración.

### 5.6 Cuando los tests los genera un asistente

El trabajo va en dos fases, con parada obligatoria entre ellas:

1. **Plan.** Antes de escribir un solo test, el asistente entrega una tabla de casos (escenario, qué se comprueba, regla de dominio de la que sale, ruptura prevista) y una lista de discrepancias entre el código y la documentación. Quien revisa valida el plan.
2. **Implementación**, una clase cada vez, con un informe por clase: tests creados, tabla test → ruptura → resultado, rupturas que no cayeron, rupturas detectadas solo por una excepción incidental (sin ningún `assert`), `mvn test` completo y comprobación de que `src/main` queda idéntico a HEAD.

Quien revisa lee el informe antes que el código, comprueba en la ventana de commit que solo hay ficheros de test, repite dos o tres rupturas a mano y entiende al menos un test antes de aceptar. Se hace un commit por clase, para que cada informe parta de un estado limpio.
 
---

> La antigua sección "Guía para asistentes IA" no está aquí: son instrucciones de comportamiento, no material de referencia, así que van en el campo "Instrucciones del proyecto" en lugar de en la base de conocimiento.