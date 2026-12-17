# Domain Rules

Las reglas de dominio se han separado por área. Ver:

- `docs/DOMAIN_PERSONAS.md` — Person, MembershipType, MembershipStatus, altas/bajas.
- `docs/DOMAIN_PERROS.md` — Dog.
- `docs/DOMAIN_ORGANIZACIONES.md` — Organization y CompetitionLicense.
- `docs/DOMAIN_RECIBOS.md` — Receipt, ReceiptLine, cuotas, recibos.
- `docs/DOMAIN_SEGURIDAD.md` — Usuarios, roles, autenticación, rutas públicas y autorización por entidad.

Otros documentos (no son reglas de negocio):

- `docs/FRONTEND.md` — Decisiones de producto y diseño de la web pública.
- `docs/ARCHITECTURE_DECISIONS.md` — Decisiones de arquitectura (ADR).

---

## Nuevas reglas

Cada área nueva con reglas de negocio propias tendrá su archivo `docs/DOMAIN_<ÁREA>.md` y se añadirá a la lista de arriba. Las reglas que fijan los tests y no estaban escritas se anotan en el documento de su área, marcadas como caracterización.