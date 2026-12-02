# Domain Rules — Perros

> Este archivo forma parte de las reglas de dominio del proyecto. Ver también el índice en `docs/DOMAIN_RULES.md`.

## Perros

- Todo perro pertenece a una única persona.
- El microchip identifica de forma única al perro.
- El microchip se almacena como String, es obligatorio, es único y tiene exactamente 15 dígitos numéricos.
- La fecha de nacimiento es obligatoria para comprobar si puede comenzar a competir, y debe ser anterior a la fecha actual.
- El sexo es opcional.
- La raza es opcional.
- El número de pedigree es opcional y es único. Si se envía vacío o solo con espacios se trata como "sin pedigree" y se guarda sin valor (`null`); varios perros sin pedigree pueden coexistir. La unicidad solo se comprueba entre números de pedigree informados.
- El número de federación no pertenece a Dog, sino a la futura entidad CompeticionPerro.
- Un perro puede modificar sus datos personales (nombre, raza, fecha de nacimiento, sexo, microchip y número de pedigree).
- La actualización de un perro (`PUT /api/dogs/{id}`) sustituye el recurso completo: los campos opcionales que no se envíen (sexo, raza, número de pedigree) quedan sin valor.
- El propietario del perro no podrá modificarse mediante la funcionalidad de actualización. La cesión de un perro entre propietarios se implementará como un caso de uso específico para mantener el histórico de propietarios. Por simplicidad, la petición de actualización comparte DTO con el alta, así que el campo `ownerId` sigue siendo obligatorio en el cuerpo, pero su valor se ignora.
### Unicidad de microchip y pedigree

Implementado (comportamiento fijado por los tests de la Issue #112).

- **Alta:** un microchip ya registrado y un número de pedigree ya registrado se rechazan con `409`, y el mensaje indica cuál de los dos es el repetido.
- **Modificación:** la unicidad de cada uno solo se comprueba cuando su valor cambia. Un perro que conserva su microchip o su pedigree no choca consigo mismo. Un perro al que se le pone un pedigree vacío o en blanco pasa a no tener pedigree y no se consulta nada.
- Si una misma petición repite a la vez el microchip y el pedigree de otros perros, el orden en que se avisa de uno u otro **no está definido**.
- La comparación es exacta: no ignora mayúsculas ni espacios (el microchip no se ve afectado, porque solo admite 15 dígitos). *(Pendiente para el pedigree, ver `BACKLOG.md`, «Unicidad sensible a mayúsculas y espacios».)*
### Búsqueda por nombre

Implementado (comportamiento fijado por los tests de la Issue #112).

`GET /api/dogs/name/{name}` (solo ADMIN) devuelve los perros cuyo nombre **contiene** el texto indicado, sin distinguir mayúsculas y minúsculas. El texto se usa tal cual: no se recortan espacios ni se normaliza. Si no hay coincidencias, la lista es vacía.
 
---

## Referencias cruzadas

- Las licencias de competición (`CompetitionLicense`) están asociadas obligatoriamente a un perro, dentro del binomio persona-perro, y las cesiones de perros entre propietarios conservan el histórico de licencias asociadas a cada binomio. Las reglas completas de licencias se documentan en `docs/DOMAIN_ORGANIZACIONES.md` (sección "Licencias de competición").
 