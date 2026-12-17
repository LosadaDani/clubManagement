# Domain Rules — Organizaciones y Licencias de competición

> Este archivo forma parte de las reglas de dominio del proyecto. Ver también el índice en `docs/DOMAIN_RULES.md`.

## Organizaciones

Las organizaciones representan las entidades emisoras de licencias para la competición.

Una organización puede ser, por ejemplo:

- Federación Catalana (FCAG)
- Real Sociedad Canina de España (RSCE)
- Real Federación Española de Caza (RFEC)

Las organizaciones podrán mantenerse mediante operaciones de administración (alta, modificación y baja), aunque se espera que su contenido cambie muy pocas veces.
Las organizaciones no se eliminarán físicamente del sistema.
En caso de que una organización deje de estar operativa, se conservará su registro para mantener el histórico de licencias y relaciones asociadas. La gestión de su disponibilidad para nuevas operaciones se realizará mediante un estado de actividad cuando esta funcionalidad sea implementada.

### Abreviatura única

Implementado (comportamiento fijado por los tests de la Issue #114).

La abreviatura (`shortName`) de una organización no puede repetirse:

- **Alta:** si ya existe una organización con esa abreviatura, se responde `409`.
- **Modificación (`PUT`):** solo se comprueba cuando la abreviatura cambia. Si se modifica solo el nombre y la abreviatura se mantiene, no se consulta y la organización no choca consigo misma. Si la nueva abreviatura ya la tiene otra organización, se responde `409` y la organización no se modifica.

La comparación es exacta: no ignora mayúsculas ni espacios, y la unicidad real la garantiza también la base de datos (`unique = true`). *(Pendiente, ver `BACKLOG.md`, «Unicidad sensible a mayúsculas y espacios»: hoy `RSCE` y `rsce` podrían coexistir.)*

El **nombre** no tiene ninguna comprobación de unicidad: dos organizaciones pueden tener el mismo nombre. *(Pendiente de decidir, ver `BACKLOG.md`.)*

### Operaciones disponibles

Implementado (comportamiento fijado por los tests de integración de la Issue #115).

`OrganizationController` solo tiene `POST` (alta) y `PUT /{id}` (modificación). **No hay lecturas**: un `GET` a `/api/organizations` o a `/api/organizations/{id}` responde `405` a cualquier usuario autenticado (comprobado solo el status). Cuando se añadan, hay que decidir quién puede leer y poner su matcher en `SecurityConfig` (ver `DOMAIN_SEGURIDAD.md`, «Organizaciones»).
 
---

## Licencias de competición

Las licencias de competición permiten que un binomio formado por una persona y un perro participe en competiciones organizadas por una organización.

Cada licencia pertenece obligatoriamente a:

- una organización
- una persona
- un perro

Las licencias siempre estarán asociadas al binomio persona-perro.

Cada licencia tendrá una fecha de inicio y una fecha de fin de vigencia.

La vigencia de una licencia se determinará exclusivamente mediante dichas fechas.

No se almacenará un estado (activa, caducada, etc.), ya que esta información puede obtenerse a partir del periodo de vigencia.

La renovación de una licencia nunca modificará una licencia existente.

Cada renovación generará un nuevo registro con su propio periodo de vigencia, permitiendo conservar el histórico completo de licencias.

El número de licencia será asignado por la organización emisora.

El número de licencia no constituye un identificador único del sistema. Cada organización podrá seguir sus propias reglas de numeración, por lo que el mismo número podrá existir en organizaciones distintas o variar entre renovaciones. Hoy, dos perros de la misma persona pueden compartir el mismo número de licencia en la misma organización: es una CARACTERIZACIÓN fijada por los tests de integración de la Issue #118, porque el documento dice que el número no es un identificador único sin decirlo expresamente para este caso.

No podrán existir dos licencias cuyos periodos de vigencia se solapen para el mismo binomio (persona-perro) dentro de una misma organización.

La modificación del propietario de un perro no forma parte de la gestión de licencias.

Las cesiones de perros se implementarán mediante una funcionalidad específica, conservando el histórico tanto de propietarios como de licencias asociadas a cada binomio.

### Campos y validaciones

- `organizationId`, `personId`, `dogId`: obligatorios. La organización, la persona y el perro deben existir (404 si no).
- `licenseNumber`: obligatorio, no vacío, máximo 50 caracteres.
- `startDate`, `endDate`: obligatorias.
- La fecha de inicio no puede ser posterior a la de fin (pueden ser iguales). Si lo es, se responde `400`.

### Persona de la licencia

La persona de la licencia debe ser el **propietario actual del perro**. Esta regla se aplica a todos los roles, incluido ADMIN. Si la persona indicada no es la propietaria del perro, se responde `400`.

La única excepción prevista es la futura funcionalidad de cesión de perros: cuando un perro se ceda, existirá una licencia para el binomio formado por el perro y la persona a la que se cede. Las cesiones quedan fuera del alcance de la gestión actual de licencias (la cesión a una persona de otro club se decidirá cuando se implemente).

### Solapamiento de vigencia

Se considera que dos licencias de la misma organización, persona y perro se solapan cuando comparten al menos un día: `inicio1 <= fin2` y `inicio2 <= fin1` (límites **inclusivos**: el día de fin cuenta como vigente, igual que en la consulta de licencias vigentes). Por ejemplo, una licencia que termina el 31/12 y otra que empieza el 31/12 se solapan; la siguiente puede empezar el 1/1.

La comprobación se aplica al crear y al corregir una licencia (en la corrección, excluyendo la propia licencia). Si existe solapamiento se responde `409`. El orden de las comprobaciones es: existencia de los recursos (404), propietario (400), fechas (400) y, por último, solapamiento (409).

Dentro de las comprobaciones de existencia, el orden fijado por los tests de la Issue #113 es organización antes que persona y perro; el orden entre persona y perro **no está definido** y no se debe suponer.

### Duración por organización

*(Regla de negocio documentada; su aplicación automática queda pendiente, ver `BACKLOG.md`. Por ahora el sistema solo valida que `startDate` no sea posterior a `endDate`.)*

En la práctica las licencias son anuales para las organizaciones con las que trabaja el club:

- FCAG: empieza siempre el 1 de septiembre y termina el 31 de agosto del año siguiente. *(Pendiente de confirmar.)*
- RSCE: un año desde la fecha de inicio (termina el día anterior al primer aniversario).
- Otras organizaciones (por ejemplo RFEC): sin regla definida por ahora.

### Corrección de una licencia

La corrección existe únicamente para subsanar errores al registrar la licencia, no para renovarla ni para alterarla. Una licencia nueva (renovación) siempre es un registro nuevo.

- Solo ADMIN puede corregir licencias. Se asume que ADMIN aplica las reglas anteriores; el front deberá advertir de que la corrección solo debe usarse para errores.
- Solo se pueden corregir el número de licencia y las fechas de inicio y fin. La organización, la persona y el perro de una licencia **no se pueden modificar**: si se registró con una persona, un perro o una organización erróneos, la licencia debe anularse (borrarse) y crearse otra. La anulación/borrado (solo ADMIN) no está implementada todavía (ver `BACKLOG.md`).
- Se vuelven a validar el orden de las fechas y el solapamiento.

### Visibilidad

Solo pueden ver una licencia ADMIN y la persona de la licencia (rol USER o ENTRENADOR).

### Endpoints actuales (`/api/competition-licenses`)

- `POST /` — crear una licencia.
- `GET /dog/{dogId}` — todas las licencias de un perro.
- `GET /dog/{dogId}/current` — licencias vigentes hoy de un perro.
- `PUT /{id}` — corregir una licencia (solo ADMIN).

Las reglas de quién puede invocar cada operación están en `DOMAIN_SEGURIDAD.md`.
 
---

## Referencias cruzadas

- La persona y el perro que forman el binomio de cada licencia se rigen por las reglas descritas en `docs/DOMAIN_PERSONAS.md` y `docs/DOMAIN_PERROS.md` respectivamente.
- Las reglas de autorización por rol de las licencias están en `DOMAIN_SEGURIDAD.md` (sección "Licencias — Issue #86").