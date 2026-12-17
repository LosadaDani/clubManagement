# Frontend — Decisiones y pendientes

> Decisión técnica en `ARCHITECTURE_DECISIONS.md` (ADR-017). Este documento
> recoge las decisiones de producto y diseño, y lo que queda por decidir. Se
> actualiza al cerrar cada issue del Sprint 6.
>
> Hay dos cosas distintas: **el proyecto** (ManagementClub, con su web pública
> en Thymeleaf, que describe este documento) y **la web publicada** en
> agilitymaresme.com, que vive en un repositorio aparte (`agilitymaresme-web`,
> HTML estático) con su propio README y su `docs/HOSTING.md`. Ver «Publicación
> (#101, hecha)».

## Alcance de la primera versión (web pública)

Cinco páginas, solo en catalán, sin endpoints públicos nuevos de API:

| Página              | URL            | Nota                                    |
|---------------------|----------------|-----------------------------------------|
| Inicio              | `/`            | Mismo URL que la web actual             |
| El club             | `/el-club`     | Nueva                                   |
| Qué es el Agility   | `/agility`     | Nueva                                   |
| Formación           | `/escola`      | Reutiliza la URL de la web actual       |
| Contacto            | `/contacte`    | Nueva; `/contactans` (web actual) se redirige |

Fuera de la primera versión: Horarios, Vídeos, Lliga interna, Competición,
noticias, formulario de contacto, backoffice, versión en castellano y página
de socios y sus perros (ver «Pendiente de decidir»).

## Decidido

* Thymeleaf servido desde la API, mismo proceso, sin CORS (ADR-017).
* Fragmentos estándar para cabecera, pie y menú. Sin Layout Dialect.
* Permisos `permitAll` página a página; nunca patrones amplios.
* Las páginas y los recursos estáticos tienen cada uno su línea en
  `SecurityConfig`, separadas de login, Swagger y H2: matchers exactos para las
  páginas (las cinco: `"/"`, `"/el-club"`, `"/agility"`, `"/escola"` y `"/contacte"`, cada una con su variante con barra salvo la portada) y por prefijo para los recursos (`/css/**`, `/img/**`,
  `/fonts/**`) y rutas exactas para `/favicon.ico`, `/robots.txt` y `/sitemap.xml`. No hay `/js/**` porque la web no lleva
  JavaScript (#92).
* Estructura de plantillas (#92): `templates/index.html` y los fragmentos
  `templates/fragments/head.html`, `header.html` y `footer.html`. Los
  fragmentos reciben parámetros (`head(titol, descripcio, ruta)` y `header(activa)`,
  que marca la página actual con `aria-current="page"`). Los enlaces y recursos
  usan `@{...}`. Los `srcset` se construyen con `th:srcset` por concatenación,
  porque la sustitución literal `|...|` no admite `@{...}`.
* Verificado con la aplicación en marcha (#92): la portada responde `200` a
  `GET` y `HEAD` sin token; el HTML servido no contiene atributos `th:` ni
  `xmlns:th`; los 17 recursos se sirven con el `Content-Type` correcto
  (`image/webp`, `font/ttf`, `image/x-icon`, `text/css`); no hay listado de
  directorios; las páginas aún no creadas responden `401`; y `/api/**` sigue
  protegido.
* Barra final de las URLs (#94): para Spring MVC, `/el-club` y `/el-club/` son
  rutas distintas. Cada página acepta las dos: su `@GetMapping` lleva las dos
  rutas (`{"/el-club", "/el-club/"}`) y el matcher `permitAll` de
  `SecurityConfig` también. La versión oficial es la que no lleva barra, y se
  declara con `<link rel="canonical">`. Una redirección `301` de una a otra, si
  se quiere, se hace en el servidor web delantero (ver «Para la publicación»).
  Verificado en #94: `GET` y `HEAD` a las dos variantes dan `200` y sirven
  exactamente el mismo HTML.
* Etiqueta canónica (#94): el fragmento `head` recibe la ruta
  (`head(titol, descripcio, ruta)`) y escribe
  `<link rel="canonical" href="https://agilitymaresme.com" + ruta>`. La URL base
  está en un solo sitio, el propio fragmento. Cada plantilla pasa su ruta sin
  barra final (`'/'` en la portada y `'/el-club'` en El club), también cuando se
  visita la variante con barra.
* Un único Controller web (`PublicWebController`, paquete `controller.web`)
  agrupa las páginas públicas: son vistas sin lógica ni datos, y un Controller
  por página no aportaría nada.
* El club (#94), texto en catalán en `club.html`: fundación en 1992 («un dels
  primers clubs d'agility d'Espanya», dato real aportado por el club), club
  social esportiu, federado en la FCAG (participa en sus competiciones y
  organiza pruebas), colaboración con la RSCE, dos pistas de competición y dos
  recintos cerrados pequeños, palmarés resumido sin nombres ni fechas (con
  permiso de los socios) y dirección. No se incluye lo que solo tenía sentido
  para organizar pruebas (iluminación, cronómetro, aparcamiento y pernocta).
  Fotos: grupo, pista natural y pista artificial.
* Maquetación de El club (#94): el texto va primero. Rejilla común de dos
  columnas iguales desde 900 px: entradilla (P1 y P2) con la foto de grupo a su
  lado (panorámica recortada en píxeles desde 1100 px; por debajo, la
  original), P3 y P4 en dos columnas CSS, las dos pistas una por columna, y
  dirección con botón. Por debajo de 900 px, una sola columna con el mismo
  orden del HTML. Se compararon antes otras disposiciones en maquetas
  (ya borradas, ver «Material de diseño»); se
  descartaron las que dejaban huecos grandes o empujaban el texto bajo el
  pliegue (con la foto de grupo a ancho completo, a 1280x800 el primer párrafo
  quedaba fuera de la primera pantalla).
* Texto sin justificar y sin separación silábica (#94): se probó
  `text-align: justify` con `hyphens: auto` desde 1100 px y se descartó. Chrome
  parte palabras de forma distinta según el ancho, parte una palabra entre dos
  columnas («Bri-tish») y, en una prueba aparte, puede partir «col·laborem» por
  el punto volado (`col·-` / `laborem`), que no es la forma normativa. No usar
  `hyphens: auto` en el texto en catalán sin resolver antes ese caso.
* Dirección y mapa (#94): botón «Com arribar» a Google Maps
  (`target="_blank"`, `rel="noopener noreferrer"`, con aviso oculto de pestaña
  nueva), sobre un bloque azul marino que da contraste suficiente al botón
  naranja (7,07:1). No se incrusta ningún mapa: un `iframe` de Google contacta
  con sus servidores al cargar la página y chocaría con la decisión de no usar
  cookies ni terceros.
* Imágenes de El club (#94): pistas con `srcset` de 800 y 1200 px (pantallas
  2x); foto de grupo de 800 y 1477 px (el original no da más, y a 2x se verá
  algo blanda). WebP sin EXIF ni GPS. `loading="lazy"` solo en las imágenes
  que no se ven al cargar.
* CSS: los nombres de clase de la página de El club (`.text`, `.foto`, `.cos`,
  `.pistes`, `.visita`, `.pagina`) son globales en `main.css`. No chocan con
  nada hoy; no reutilizarlos con otro significado en otras páginas.
* Verificado con la aplicación en marcha (#94): las cuatro combinaciones (con y
  sin barra, `GET` y `HEAD`) dan `200`; una sola canónica en cada página; el
  HTML de la portada solo cambia en la canónica; todos los recursos dan `200`;
  sin desbordamiento horizontal de 360 a 1440 px; el primer párrafo se ve sin
  hacer scroll a 1280x800; se cargan las tres fuentes. Solo comprobado en Chrome.
* Agility (#95), texto en catalán en `agility.html`, escrito para quien no
  conoce el agility o lo practica poco. Secciones: qué es (con el vínculo entre
  el gos y su guía como idea central), los obstáculos (16 a 22 según el nivel,
  numerados; salto de barra, doble y de longitud, mur y roda; túneles
  flexibles; eslalon de 12 palos; passarel·la, balancí y empalissada, con
  «A-frame» entre paréntesis), la competición (dos pistas, agility con todos
  los obstáculos y jumping sin los de contacto; gana quien suma menos faltas
  y refusadas y más velocidad entre las dos pistas), para qué perros (cualquier
  raza o cruzado; cuatro alturas, petita, mitjana, intermèdia y gran, con los
  nombres de la RSCE entre paréntesis; competición desde los 18 meses),
  campeonatos (FCAG en liga con Copa Catalunya; RFEC con ligas autonómicas o
  zonales y Campeonato de España; RSCE con niveles y puntos en pruebas
  puntuables) y cómo empezar (curso de iniciación, enlace a Escola). No se
  detallan los niveles de cada entidad. Los datos del texto los ha confirmado
  el club.
* Maquetación de Agility (#95), a partir de tres maquetas comparadas (A: tira
  de las seis fotos en una banda azul; B: fotos repartidas junto al texto; C:
  tira dentro de la sección). Se elige la B. Apertura en dos columnas desde 1100
  px (título y entradilla sobre azul marino a la izquierda, foto hasta el borde
  a la derecha), porque con la foto a ancho completo el primer párrafo quedaba
  fuera de la primera pantalla. Cada sección es una fila de texto (hasta 35rem)
  con una foto de 22rem a la derecha desde 900 px; una columna por debajo. La
  foto va siempre a la derecha para que el orden del HTML sea el visual en todos
  los anchos. «Els obstacles» ocupa todo el ancho en dos columnas CSS, un
  párrafo por columna (`break-inside: avoid`), con las dos fotos debajo, cada
  una bajo su columna. Diferencia máxima entre columnas: una línea.
* Sin cursivas ni pies de foto (#95): el proyecto solo tiene Inter 400 y 600
  rectas y `font-synthesis: none`, por lo que los términos extranjeros van
  rectos. No se añade Inter Italic. Los pies de foto se quitaron; la
  información queda en el `alt`.
* «A-frame» no se parte en el guion a ningún ancho (`span` con
  `white-space: nowrap`, no `&#8209;`, porque no se ha comprobado que Inter
  tenga ese glifo).
* Margen del texto de la apertura sin `100vw` (#95): `100vw` incluye la barra de
  desplazamiento y descuadra el texto unos 7 px respecto al logo con barra
  clásica. Se usa `container-type: inline-size` y la unidad `cqw`. Navegadores
  anteriores a 2022 (Chrome < 105, Safari < 16, Firefox < 110) ignorarían esa
  declaración y el texto quedaría a 16 px del borde, legible pero sin alinear.
* Título de las páginas: «Titular · Club d'Agility Maresme» (como El club).
* Verificado con la aplicación en marcha (#95): `/agility` y `/agility/` dan
  `200` con `GET` y `HEAD` y el mismo HTML; una sola canónica
  (`https://agilitymaresme.com/agility`) en las dos; sin atributos `th:`; texto
  servido idéntico al de la plantilla; las 14 imágenes dan `200` e
  `image/webp`; sin desbordamiento horizontal de 360 a 1440 px; el primer
  párrafo se ve sin scroll a 1280x800; a 2x la apertura elige la versión de
  1600 px; navegación con Tab completa con contorno visible (17,35:1);
  `/escola` responde `401`, que es lo esperado hasta su issue. Solo en Chrome.
* URL de Contacte (#97): `/contacte`, no la `/contactans` de la web actual. La
  clave con la que el menú marca la página activa es `'contacte'` (la etiqueta
  que manda la página y compara `header.html`; deben coincidir). `/contactans`
  responde `404` a un anónimo (no `401`: el punto de entrada responde `404` fuera de `/api/`) hasta que se añada la redirección `301` (ver «Para la
  publicación»).
* Escola (#96), texto en catalán en `escola.html`: el curso de iniciación al
  agility es obligatorio para formar parte del club; son 10 sesiones en las que
  se presentan los obstáculos al perro, se enseña al guía a conducirlo en pista
  y a formar a su compañero con nuevos retos, con una parte básica de
  obediencia; una o dos sesiones por semana según se convenga y adaptadas a cada
  perro, en grupos reducidos; el perro puede empezar desde los 3 meses con las
  vacunas al día, aunque se recomienda desde los 6 meses (ya hay vínculo con el
  guía y los entrenamientos pueden alargarse). Los socios tienen clases de
  niveles superiores, normalmente divididas entre perros que aún no han
  competido y perros competidores. No se publican precios, fechas ni horarios.
  Título «Escola d'agility»; el menú la llama «Formació».
* Maquetación de Escola (#96): apertura igual que la de El club (título y
  entradilla sobre fondo claro, con las mismas medidas); dos filas de texto con
  foto, en dos columnas iguales desde 900 px (foto de 560x420 desde 1232 px); y
  «Com començar» como bloque azul marino a todo el ancho del contenedor, con el
  botón «Contacta'ns» a `/contacte`. En «Classes per nivells» el texto es corto
  y bajo él queda un hueco de hasta unos 280 px junto a la foto; se acepta. Si
  molesta, la solución es centrar el texto en vertical solo en esa fila.
* Maquetación de Contacte (#97): apertura en banda azul marino (título y
  entradilla) y, desde 900 px, dos columnas iguales: a la izquierda un bloque
  azul marino con los datos (dirección, teléfono, correo) y, debajo, los dos
  botones («Escriu-nos per WhatsApp» y «Com arribar»); a la derecha, la foto. Los
  datos y botones van en el bloque oscuro porque el naranja solo se usa sobre
  fondo oscuro. A 360x640 y a 1280x800 los datos caben enteros sin scroll.
* WhatsApp (#97): enlace `https://wa.me/34600434201` con un mensaje prellenado
  en catalán de cinco líneas: saludo, nombre, nombre del perro, cómo es el perro
  (raza, edad, carácter) y qué busca en el club; los campos van entre corchetes
  para que quien escribe los sustituya. Se abre en pestaña nueva y no carga nada
  de terceros hasta pulsarlo. Solo se publican un teléfono (que es también el
  de WhatsApp) y un correo del club.
* Fondo del lienzo (#96/#97): `html { background: var(--marino) }`. En ventanas
  más altas que una página corta (Contacte), la franja bajo el pie es marina en
  lugar de clara, y el rebote del scroll en macOS e iOS se ve marino, como la
  cabecera y el pie. No cambia ninguna maquetación (verificado en las cinco
  páginas).
* Verificado con la aplicación en marcha (#96 y #97): `/escola`, `/escola/`,
  `/contacte` y `/contacte/` dan `200` con `GET` y `HEAD` y el mismo HTML; una
  sola canónica sin barra; sin atributos `th:`; texto servido idéntico al de las
  plantillas; ningún enlace del sitio a `/contactans` y todos los internos (y
  las 44 rutas de recursos) dan `200`; sin desbordamiento horizontal de 360 a
  2560 px; a 2x las fotos eligen la versión de 1200 px; navegación con Tab
  completa con contorno visible (17,35:1) y sin transiciones con
  `prefers-reduced-motion`. Alturas y entradillas de la portada, El club y
  Agility, iguales que antes. Solo en Chrome; el WhatsApp se ha comprobado
  decodificando el enlace, no abriéndolo en la app.
* Página 404 (#98): `templates/error/404.html`, sin Controller. Cuando una
  petición con `Accept: text/html` acaba en un `404`, Spring Boot la reenvía a
  `/error` y usa esa plantilla. Para que un visitante anónimo la vea,
  `CustomAuthenticationEntryPoint` responde `404` (con `sendError`) a las rutas
  que no empiezan por `/api/`, y `401` JSON a las de la API; `SecurityConfig` no
  cambia (ver `DOMAIN_SEGURIDAD.md` y ADR-017). Texto en catalán: título
  «Pàgina no trobada», una frase y el botón «Torna a l'inici» a `/`.
* Maquetación y SEO de la 404 (#98): sin diseño nuevo (la apertura de El club,
  la entradilla de Escola y el botón existente; 4 líneas de CSS con prefijo
  `er-`). Cabecera con `header(null)`, de modo que ningún enlace lleva
  `aria-current`. `<head>` propio, sin `<link rel="canonical">`, con
  `<meta name="robots" content="noindex">` y `lang="ca"`. Todos los enlaces y
  recursos son absolutos desde la raíz, porque la página se sirve en la URL
  que escribió el visitante (por ejemplo, `/a/b/c`).
* Verificado con la aplicación en marcha (#98): `/no-existe` con
  `Accept: text/html`, sin token, con un `Bearer` inválido y con un usuario
  autenticado da `404` con la página; en una ruta anidada, byte a byte igual y
  con CSS, logo y fuentes cargados. `curl` sin `Accept` recibe el JSON de
  Spring. `/api/no-existe` y `/api/persons` sin token dan `401` con
  `ErrorResponseDTO`. `GET /error` directo da `404`. Las nueve rutas de las
  cinco páginas siguen idénticas byte a byte. Sin `th:` sin resolver, un solo
  `<h1>`, sin desbordamiento de 360 a 2560 px, Tab con contorno visible y
  nada de terceros. Un recurso estático inexistente sin `Accept` devuelve el
  JSON de Spring con `No static resource css/no-existe.css.` (solo desde el IDE, donde devtools activa el `message`; en los tests no sale. La ruta que pidió
  el visitante, no una interna); con `Accept: text/html`, la página 404. Solo en
  Chrome.
* Títulos (#99): de las cinco páginas, se ajustaron los de El club («El club ·
  Club d'Agility Maresme a Argentona», 44 caracteres), Escola («Escola d'agility
  a Argentona · Club d'Agility Maresme», 53) y Contacte («Contacte i com
  arribar · Club d'Agility Maresme», 47) para incluir la búsqueda local. La
  portada y Agility no cambian. Las descripciones se mantienen (entre 91 y 143
  caracteres). Inventario previo: ninguna página repetía título ni descripción
  y solo llevaban `alt` vacío las dos copias de la marca de agua, que es
  decorativa y va con `aria-hidden`.
* `robots.txt` y `sitemap.xml` (#99): archivos estáticos en `static/`, abiertos
  en `SecurityConfig` en la línea de los recursos estáticos (rutas exactas).
  `robots.txt` permite todo, bloquea `/api/` y apunta al sitemap. No lista
  Swagger ni la consola H2 (no deben existir en producción y listarlas las
  anunciaría) ni la página 404 (su `noindex` solo funciona si Google puede
  leerla). `sitemap.xml` tiene las cinco URL canónicas (la portada con barra,
  el resto sin ella), sin `lastmod`, `changefreq` ni `priority`.
* Open Graph (#99): `head.html` escribe 11 etiquetas `og:*` (`type`,
  `site_name`, `locale` = `ca_ES`, `title`, `description`, `url`, `image` y los
  datos de la imagen: `type`, `width`, `height`, `alt`). Título y descripción
  son los mismos que los de la página, y `og:url` coincide con la canónica.
  La URL base se define una vez en el fragmento (`th:with` en su elemento raíz)
  y la usan la canónica, `og:url` y `og:image`. Sin `twitter:*`. La 404 tiene
  su propio `<head>` y no lleva `og:*`.
* Imagen para compartir (#99): `static/img/og-maresme-1200.jpg`, 1200x630, JPEG
  de calidad 80, 30 KB, sin EXIF, ICC ni XMP. Es la variante C de las maquetas:
  fondo azul marino liso y el logo centrado (520x254, reducido, nunca
  ampliado), sin texto. Se prefirió a una con la foto de la pista porque en la
  miniatura cuadrada de WhatsApp el logo se ve entero y no depende de permisos
  de fotografías ni muestra viviendas del fondo. Sustituirla cuando haya logo
  vectorial. Si cambia el contenido, cambiar también el nombre, porque las
  plataformas guardan la vista previa de cada URL.
* Verificado con la aplicación en marcha (#99): `/robots.txt` y `/sitemap.xml`
  dan `200` (`text/plain` y `application/xml`) con y sin token, con `GET` y
  `HEAD`, con cualquier `Accept`; el XML está bien formado (`xmllint`) y las
  cinco `<loc>` coinciden con las canónicas servidas; los tres títulos nuevos
  son los acordados; las cinco páginas solo cambian en las 11 líneas `og:*`
  (diff del HTML antes y después) y en los tres `<title>`; la 404 sigue igual
  byte a byte, sin `og:*` ni canónica; `og:title`, `og:description` y `og:url`
  coinciden con el título, la descripción y la canónica; la imagen se sirve con
  `200`, `image/jpeg` y los mismos bytes que el archivo. No se ha podido
  comprobar la vista previa real en WhatsApp, Telegram ni Facebook (la web no
  está publicada y `og:image` apunta a producción) ni la validación del sitemap
  contra el esquema oficial. Solo en Chrome y con `curl`.
* Marca de agua de la banda (#100): lo que se anotó como «una imagen de la
  portada no termina de cargar a 360 y 768 px» no era un fallo ni un
  `<source>` vacío. Por debajo de 900 px el CSS oculta la marca
  (`display: none`) y su `<img>` llevaba `loading="lazy"`; como la caja mide
  0x0 nunca se acerca a la pantalla y el navegador aplaza la carga para
  siempre (`complete=false`, `currentSrc` vacío). Sin efecto visible. El GIF de
  1 px no ahorraba nada, porque el hero usa el mismo `marca-perro.webp`.
  Solución: la marca es un `<img>` sin `<source>` y sin `lazy`, dentro de su
  `<picture class="marca-aigua" aria-hidden="true">`. Si el hero deja de usar ese
  archivo, habrá que volver a valorar un `<source>` o el `lazy`.
* Marca de agua de la banda en móvil (#100, pasos 4 y 5): por debajo de 900 px
  la marca de la banda estaba oculta (`display: none`), mientras que la del hero
  sí se veía. Se compararon varias posiciones en una maqueta
  (ya borrada) y se elige la H, el mismo
  tratamiento que el hero: la marca se muestra entre el vel y el texto
  (`z-index: 1`), en la esquina inferior derecha (`right: -40px; bottom: -20px`)
  y con `width: min(320px, 89vw)`. Se descartaron las variantes que desplazaban
  el contenido de la banda (hasta 120 y 263 px). La frase no se solapa con la
  marca en ningún ancho medido (360 a 899 px, y 320 y 340 px), así que el naranja
  del texto conserva 4,98:1 (5,06-5,09:1 a 768 px) y el blanco 12,23:1, igual que
  sin marca. El `89vw` solo actúa por debajo de 360 px, donde 320 px de marca
  tocarían la frase. A partir de 900 px no cambia nada: la regla de escritorio
  sigue igual (la marca pasa de 320 a 324 px y de `bottom: -20px` a `0`). La
  altura de la banda y de la página no cambia. Hay un solo archivo
  (`marca-perro.webp`, una petición).
* Limpieza (#100): los 14 comentarios HTML explicativos de las plantillas
  pasan a comentarios de Thymeleaf (`<!--/* ... */-->`), que no se sirven (el
  HTML servido ya no enseña rutas internas como `docs/...`); quedan unas
  líneas en blanco. Los comentarios de los fragmentos `head`, `header` y
  `footer` ya estaban fuera del elemento con `th:fragment` y no se servían. Los
  títulos del pie pasan de `<h2>` a `<p class="peu-titol">` (mismo aspecto:
  0 de 479 propiedades de estilo distintas): el pie ya se identifica como
  `contentinfo` y el menú del pie con `aria-label`, y así ningún `<h2>`
  repite el `<h1>`. En CSS se quitan dos declaraciones de `.es-fila` que otra
  regla pisaba y se corrigen comentarios. `<picture>` con un solo `<img>`, en las
  marcas de agua, se deja como está.
* Fuentes WOFF2 (#100): `static/fonts/inter-400.woff2`, `inter-600.woff2` y
  `barlow-condensed-700.woff2` (99.868 bytes en total, frente a los 790.824 de
  los TTF). Ningún `OFL.txt` declara «Reserved Font Name». Subconjunto con
  `pyftsubset --flavor=woff2 --layout-features='*' --name-IDs='*'
  --glyph-names --unicodes=U+0020-007E,U+00A0-00FF,U+0100-017F,U+2010-2015,
  U+2018-201E,U+2022,U+2026,U+20AC,U+2192,U+2197`. Hay que conservar las
  características de maquetación (`locl` con idioma `CAT` da la «l·l») y
  `--glyph-names`: sin esa opción las capturas a 1x salían distintas en Chrome
  de macOS (500.540 píxeles), y no se sabe por qué. `→` y `↗` se usan en los
  botones. Una web con otro símbolo lo pintaría con una fuente del sistema; los
  TTF originales y el comando estaban en `docs/design/assets/fonts/` (fuera de
  Git), borrados el 17/12/2026 (las fuentes son OFL y se pueden descargar de nuevo; el comando está en este mismo punto). Sin los TTF en `static/`, y con las tres fuentes cargadas con
  `font-display: swap`. Capturas idénticas antes y después (22 de 22).
* Logo de la cabecera (#100): `static/img/logo-maresme-300.webp`, 300x155,
  WebP de calidad 80 sin metadatos, 7.860 bytes (antes, 65.300 bytes de 480x248
  sin pérdida). Se muestra a 112 px (menos de 900 px) o 140 px, así que cubre
  pantallas 2x. Se eligió 300x155 y no 280 de ancho porque la altura del logo
  marca la de la cabecera y 60:31 solo se mantiene con 300x155; 280x144 y
  280x145 desplazaban toda la página. El fondo del logo ya no es exactamente
  `#0F1839` (varía hasta 3 unidades por canal); si se nota en pantalla, subir
  la calidad. El logo vectorial, cuando llegue, lo sustituirá.
* `fetchpriority="high"` (#100): en la imagen del hero de El club, Agility,
  Escola y Contacte (la portada ya lo tenía). Es la imagen LCP a 1280x800; a
  360x640 el LCP es texto.
* Lighthouse (#100), antes y después del paso de rendimiento (versión 12.8.2,
  Chrome 156, una pasada por caso, simulado y en local): rendimiento móvil de
  63-66 a 95-99 y escritorio de 94-97 a 100; accesibilidad, buenas prácticas
  y SEO en 100 en las diez pasadas. Peso móvil de la portada de 1.389 a
  658 KiB (fuentes de 774 a 99 KiB). Siguen avisos de entorno
  (`uses-text-compression`, `bf-cache`, caché de estáticos) y avisos reales
  menores (imágenes responsivas, CSS sin minificar). La medida que importa será
  la del servidor real.
* Verificado (#100, pasos 2 y 3): las 18 capturas del paso 2 (seis páginas por
  360, 768 y 1280 px) idénticas píxel a píxel; en el paso 3, 22 de 22 idénticas
  tras las fuentes, solo la caja del logo distinta tras el logo e idénticas
  tras `fetchpriority`; el HTML servido solo cambia en lo previsto; 404, robots,
  sitemap y las cinco páginas siguen igual. Solo en Chrome.
* Verificado (#100, paso 5), con Chrome headless y la aplicación en marcha: tras
  aplicar la marca de la banda, la portada a 900 y 1280 px y las otras cinco
  páginas a 360, 768 y 1280 px (15 capturas) quedan con 0 píxeles distintos; la
  banda a 360, 390, 414, 600, 768 y 899 px coincide píxel a píxel con la maqueta
  H; el cambio queda dentro de la banda. A 1x y a 2x (360 y 768 px) ni las letras
  ni el rectángulo de la frase tocan la marca ni su contorno. Margen mínimo
  entre las letras y la marca a 360 px: 13,9 px (blanco) y 24,4-24,6 px
  (naranja); a 320 px, 18,4 y 29,1 px; con la fuente de reserva a 320 px
  (`system-ui` y Arial), de 9,2 a 14,9 px y naranja a 4,98:1 (antes del retoque
  de `89vw`, 3,33 y 3,43:1). Alturas sin cambios, sin peticiones nuevas, sin
  recursos rotos ni `th:` sin resolver. No comprobado: Firefox, texto ampliado
  al 200 % a 320 px, anchos de menos de 320 px ni la fuente de reserva de Android
  e iOS. Con DPR 2 el naranja a 768 px da 5,06:1 y no 5,09:1; sale igual sin
  marca, así que no depende de ella (posiblemente por la versión de la foto que
  se sirve; no comprobado).
* Móvil real (#100): el enlace de WhatsApp (con el mensaje prellenado, saltos
  de línea y acentos), el teléfono, el correo y la maquetación se probaron en
  un iPhone con Safari y en un Android con Chrome, entrando por la red local.
  Fue antes del paso de fuentes y logo. Después de la marca de la banda (paso 5)
  se repitió la maquetación en un iPhone con Safari y en Safari de escritorio,
  sin incidencias.
* Idioma de la respuesta (#100): la web responde con `Content-Language: es-ES`
  y `<html lang="ca">`. Se deja así. Google usa el `lang` del HTML. La solución
  correcta es un `LocaleResolver` propio (un bean llamado `localeResolver`: `es_ES`
  en `/api/**` y `ca` en el resto), pero se hará cuando llegue el castellano con
  `/es/...`, para no hacerlo dos veces. Descartadas: `response.setLocale` en el
  Controller (lo sobrescribe `DispatcherServlet`), `LocaleChangeInterceptor`
  (no funciona con el resolver fijo), cambiar `spring.web.locale` a `ca`
  (rompe los mensajes de la API) y un filtro con la cabecera a mano.
* Publicación (#101): la web se publicó como sitio estático desde un repositorio
  aparte. Ver la sección «Publicación (#101, hecha)». La web publicada no envía
  `Content-Language`, así que el pendiente del idioma de la respuesta solo
  afecta a la aplicación.
* Con un `Authorization` inválido, caducado o de firma incorrecta,
  `JwtAuthenticationFilter` registra la excepción y trata la petición como
  anónima: una ruta pública responde `200` y una protegida `401`. Verificado
  en #91 (`GET /` con `Bearer abc` devuelve `200`).
* Los Controllers web no aparecen en Swagger (verificado con `GET /`) y no usan
  interfaz `*ControllerDocs`.
* Tests de integración de la web pública y de la 404 (#121): `PublicWebIntegrationTest`
  (MockMvc) y `PublicWebErrorPageIntegrationTest` (servidor real, porque MockMvc no
  hace el reenvío a `/error`). Ver `DOMAIN_SEGURIDAD.md` («Web pública»).
* Si existe `templates/index.html`, Spring Boot registra además una *welcome
  page* para `/`. El `@GetMapping("/")` del Controller web tiene prioridad, así
  que el resultado es el mismo; conviene saberlo al depurar.
* Catalán primero. Castellano después, con URLs `/es/...` y `hreflang`.
* Sin fechas de eventos en la web (se quedan obsoletas).
* Contacto como texto y enlaces (`mailto:`, `tel:`, WhatsApp y mapa), sin
  formulario.
* Página 404 personalizada para navegadores (hecha en #98; ver más abajo).
* Tipografías del sistema o alojadas en el propio proyecto, sin cargar fuentes
  desde servidores de terceros (privacidad y velocidad).
* Tipografía elegida: Barlow Condensed para los titulares (peso 700 de partida)
  e Inter 18pt para el texto (400 y 600 de partida). Ambas con licencia OFL.
  Se elige Inter para el texto porque es la única de las probadas en la que la
  «l·l» (col·laboració) se dibuja bien; en Barlow el punto queda pegado. En
  producción: archivos WOFF2 con subconjunto latino en `static/fonts/`, con su
  `OFL.txt` (ver «Fuentes WOFF2» más abajo). Pruebas en
  la muestra de tipografías (ya borrada, ver «Material de diseño»).
* Texto y SEO: una intención de búsqueda por página, un solo `<h1>`, `title` y
  `meta description` propios, `alt` en todas las imágenes. Longitudes de
  referencia: título hasta unos 60 caracteres y descripción hasta unos 155
  (Google corta por píxeles, no por caracteres, y reescribe la descripción
  con frecuencia). Patrón del título: «Página · Club d'Agility Maresme»; la
  portada pone la marca primero. Sin cifras, precios ni fechas que no estén ya
  publicadas.
* El texto es provisional y se irá refinando.
* Sin testimonios, cifras ni datos inventados: solo contenido real del club.
* Sin analítica ni cookies de seguimiento en la primera versión (por tanto,
  sin banner de cookies).

## Dirección de diseño

* Tono: mezcla de deportivo (energía del logo) y familiar (cercanía, grupo),
  con un punto de seriedad.
* Estructura visual de partida: cabecera oscura con el azul marino del logo y
  el resto de la página sobre fondo claro. Se revisará al ver la maqueta, porque
  los referentes de abajo son mayoritariamente oscuros.
* Sin React ni framework de frontend: HTML y CSS con Thymeleaf.
* Acento: naranja (opción 1 del muestrario de botones, ya borrado)
  en los botones; se mantiene de momento y es revisable. Variable CSS para
  cambiarlo en un solo sitio. Sobre fondo claro el botón naranja sólido se distingue poco del
  fondo (2,31:1; el texto sí cumple): si molesta, borde más oscuro, sombra suave
  o una banda de color detrás. Decidido en #100: el botón de la página 404
  («Torna a l'inici») se queda en naranja sobre fondo claro; es la única
  excepción a la regla de usar el naranja solo sobre fondo oscuro.
* Logo: hoy solo existe una imagen JPEG con fondo azul marino (`#0F1839`). La
  cabecera usa ese mismo color. Para la web se generará una versión recortada y
  optimizada en `static/img/`; el original no va en `static/`. Se buscará una
  versión con fondo transparente (PNG o SVG).
* Fotos: el club tiene bastantes y se pueden pedir o hacer más según haga falta.
  Autoría, permisos y marcas: ver «Fotos: autoría, permisos y marcas».
* Referentes estéticos: naturalgos.net, miperro10.es, y las capturas del
  portfolio de un diseñador de webs de clubes caninos (Agility Pawer, Agility
  Almozara y Mi Perro 10). Solo se toman rasgos de estilo; no se copian
  diseños, formas de marca, imágenes ni código.
* Rasgos que gustan: enlaces a las secciones integrados con las imágenes
  (Pawer); secciones integradas en las fotos, con un toque deportivo pero serio
  (Almozara); sencilla, moderna y deportiva a la vez (Mi Perro 10).
* Maquetas estáticas de la portada (v1, v2 y v3, ya borradas; ver «Material de diseño»), con informes
  que también se borraron. Punto de partida para pasar la portada
  a plantillas Thymeleaf. La v2 quitó las formas decorativas de la v1, separó
  el texto de la cabecera de la foto, quitó el subtítulo «Curs d'iniciació a
  l'agility», ajustó el encuadre de la banda nocturna y presentó el año como
  «Des de 1992». La v3 añadió la marca de agua del perro del logo.
* Portada decidida:
  * Cabecera con la foto del atardecer (variante A).
  * Marca de agua del perro del logo al 16 % (variable `--marca-opacitat`), en
    la cabecera y en la banda nocturna.
  * Tesela «Formació» con la foto de cachorros jugando en pista
    (`formacio-cadells`), en lugar del caniche saltando.
  * Teselas «El club» y «Contacte» sin intercambiar. «Contacte» sigue con la
    foto de grupo, provisional hasta repetirla.
  * Tesela «Agility» con la foto de un border negro saltando una valla
    (`tesela-agility-border-800.webp`, recortada en píxeles a 4:3), que sustituye
    a la anterior. `tesela-agility-800.webp` se borró en #100.
  * Alineación del texto de la cabecera con el logo: se deja como está en la
    maqueta.
  * Textos de la maqueta en catalán revisados por Dani, que los da por
    correctos. Siguen siendo provisionales hasta los textos definitivos.
* Fotos de perros: no repetir un perro dentro de una misma página ni entre
  páginas de contenido. La portada es una excepción aceptada. No se publican
  fotos con terceros reconocibles (por ejemplo, público de fondo) salvo permiso
  o recorte.
* Repeticiones entre la portada y El club (aceptadas hasta tener todas las
  secciones): `club-natural` es también la tesela «El club», la foto de grupo es
  la tesela «Contacte» y la pista artificial es la banda nocturna.
* Página de Agility (#95): apertura con la foto del Shetland corriendo (la
  alternativa descartada para la cabecera de la portada), y seis fotos de
  perros distintos repartidas entre las secciones: eslalon y empalissada en
  «Els obstacles», salto de longitud en «La competició», balancí en «Per a quins
  gossos», passarel·la en «Campionats» y túnel en «Com començar». La foto de la
  passarel·la no ilustra el texto de «Campionats» y se mantiene por equilibrio
  visual. Se descartó la foto de túnel de un perro que ya salía en la
  empalissada.
* Marca de agua y contraste: con la marca al 16 %, el texto naranja sobre el
  contorno blanco del perro no cumple 4,5:1 (4,36:1 en la cabecera, 3,04:1 en
  la banda). En la maqueta ningún texto se solapa con la marca, y por eso todo
  cumple. Al pasarlo a plantillas hay que mantener el texto fuera de la marca
  (por ejemplo, con una máscara que deje limpia la zona del texto) y volver a
  medir si cambian la frase, el tamaño de letra o la opacidad. La marca solo
  incluye la mitad delantera del perro, recortada del JPEG del logo. Aclaración
  (#100): el 4,36:1 y el 3,04:1 son el peor caso teórico, el de una letra
  naranja que se solapara con el contorno blanco. En la página real no se
  solapa en ningún ancho medido, y el naranja mide 4,98:1 o más. El margen más
  ajustado es el de la banda a 360 px, con 13,9 px entre las letras blancas y la
  marca; si se alarga «Club d'Agility Maresme, des de 1992.» o cambia su tamaño,
  hay que volver a medir (el comentario de `main.css` lo recuerda). Caso límite
  aceptado: con el texto ampliado al 200 % a 360 px, el naranja sobre el
  contorno bajaría a 3,36:1 (medido en el paso 4).
  Evitarlo exigiría bajar la opacidad hasta el 6,5 %, casi invisible para todos,
  u ocultar la marca en móvil.

## Datos del club

* Nombre: Club d'Agility Maresme
* Ubicación: Sot de Can Calopa, s/n, 08310 Argentona (Barcelona)
* Correo: info@agilitymaresme.com
* Teléfono: 600 434 201
* Fundado el 4 de octubre de 1992 (en la web se presenta como «Des de 1992»)
* Formación: curso de iniciación al agility (10 sesiones, obligatorio para ser
  socio) y clases de niveles superiores para los socios
* Federado en la FCAG (participa en sus competiciones y organiza pruebas) y
  colaboración con la RSCE (participa y organiza pruebas de ambas entidades)

Los datos están confirmados por el club. El código postal es el del municipio
de Argentona (08310, según la web del Ajuntament); no se ha comprobado un
código distinto para el paraje de Sot de Can Calopa.

## Fotos: autoría, permisos y marcas

Regla: que una foto no lleve firma visible no significa que no tenga autor.
Para cada foto que se publique hay que confirmar autor, permiso de uso y, si
procede, crédito. Las firmas de fotógrafo no se recortan sin que el fotógrafo
lo acepte; si no, se acredita. Las comprobaciones de firma se hicieron sobre el
tercio inferior de cada imagen (más un zoom a la del salto), no sobre toda la
imagen.

| Foto (nombre en la maqueta) | Marca o autoría observada | Estado y acción |
|---|---|---|
| `cabecera-atardecer` (caniche en salto, atardecer) | Firma «Lucía Marín» abajo, en el centro, en el original; el EXIF la nombra autora y copyright. La versión de la maqueta ya está recortada por abajo y no la muestra; al optimizar se elimina el EXIF | Es la foto definitiva de la cabecera. Confirmar permiso y que el recorte de la firma esté aceptado; decidir crédito en la página (por ejemplo, en el pie) |
| `formacio-cadells` (cachorros jugando en pista; `formacio-cadells.HEIC`) | Hecha por un socio, que se la ha pasado a Dani. Foto añadida a los assets | Confirmar si aparecen personas o menores. Pasar el HEIC a WebP/JPEG y quitar EXIF y GPS |
| Interior con collie negro y guía (`96CB0B50`, no usada en la maqueta) | Firma «Antonio Luna · Fotografía creativa» abajo, en el centro, grande | No usar sin permiso y crédito, o sin su aceptación a recortarla |
| `agility-collie-azul` (collie y guía en pista azul) | Sin firma de fotógrafo vista | Autoría por confirmar |
| `fuchur-jump-2` (caniche saltando, fondo verde) | Sin firma vista (zoom en la esquina inferior) | Autoría por confirmar |
| `grupo-club` (foto de grupo) | Incluye a una menor | Autorización del padre confirmada. Repetir la foto con más socios y sustituirla |
| `9EB7979A` (selección, camiseta del presidente) | Sin firma vista | Uso aprobado por el club; autoría por confirmar |
| `club-natural` y `club-artificial` (pista) | Hechas por Dani con iPhone; sin firma | Publicables. Se exportan sin EXIF ni GPS |
| `escola-cadell-slalom` (cachorro border en un slalom de entrenamiento) | Firma «© JRC» abajo a la izquierda | La firma está recortada, con la aceptación del autor (recorte 4:3 que la deja fuera; comprobado a 1:1). Permiso de autor y de dueño confirmado. Perro distinto de los de otras páginas |
| `escola-caniche-salt` y `contacte-sheltie-salt` (Escola y Contacte) | Sin firma de fotógrafo vista; los postes llevan la marca del fabricante del obstáculo, que no importa | Permiso de autores y dueños confirmado. Perros distintos de los de otras páginas (confirmado por el club). Sin crédito de momento |
| Fotos de perros en acción (tesela de Agility de la portada, las de la página de Agility y la del Shetland) | Sin metadatos de autoría (llegaron por mensajería) | Permiso de los autores y de los dueños de los perros confirmado por el club. Sin crédito de momento (ver «Pendiente de decidir»). En las de Agility: perros distintos comprobados por el club; la guía de la apertura es la propietaria del perro; en la del túnel se ve de fondo a personas no reconocibles |
| `caniche-pasarela`, `caniche-salto-valla`, `caniche-rosette`, `_DSC7092`, `IMG-20240630-WA0017`, `1141AAAA` | Sin firma vista en el tercio inferior | Autoría por confirmar. `caniche-rosette` conserva GPS en el original; se elimina al exportar |

Todas las imágenes web se exportan sin EXIF ni GPS.

## Pendiente de decidir

* Página 404: una imagen divertida, más adelante (sin decidir). El `<head>` de
  `error/404.html` está duplicado respecto al fragmento `head` (cambiar el CSS
  o el favicon obliga a tocar los dos); se deja así. La alternativa es
  `th:if="${ruta != null}"` en la canónica del fragmento.
* Imágenes (#100): son el 80 % del peso de la portada. Las teselas se sirven a
  800 px para mostrarse a 328-574 px y la banda de escritorio pesa mucho. Es la
  siguiente mejora de peso; hay que cuidar las pantallas 2x.
* Logo (#100): si a 2x el logo de 300x155 se ve blando, subir la calidad del
  WebP (no cambia la maquetación mientras mida lo mismo).
* Material de diseño (17/12/2026): se borraron `docs/design/` y `docs/reviews/` (estaban fuera de Git; sin copia de respaldo, por decisión de Dani). Se perdieron
  las maquetas HTML, los informes y capturas de verificación, los TTF de las fuentes y
  los scripts que generaban las imágenes y los subconjuntos. Las fotos originales las conserva Dani en otra carpeta; no se ha confirmado dónde queda el JPEG del logo.
  Si hace falta rehacer imágenes o fuentes, habrá que escribir los scripts de nuevo.
* Móvil real: tras el paso de fuentes, logo y marca de la banda se ha probado en
  un iPhone con Safari y en Safari de escritorio. Falta repetirlo en Android con
  Chrome (WhatsApp, teléfono, correo, texto con «l·l», logo y marca) y probar en
  Firefox.
* Dos proyectos (#101): un cambio en las plantillas de este proyecto no llega a
  la web publicada. Hay que llevarlo al repositorio `agilitymaresme-web` (a mano,
  o repitiendo la exportación) y subirlo al hosting. La exportación inicial se
  hizo con scripts temporales que no están en Git: están en
  `docs/reviews/capturas-web-estatica-paso1/scripts/` del repositorio de la web
  (fuera de Git), así que conviene incluirlos en la copia de seguridad.
* Backoffice y rutas fuera de `/api/` (#98): un anónimo que pida una ruta no
  pública fuera de `/api/` recibe `404`, no `401`. Si el backoffice se sirve
  con páginas fuera de `/api/`, decidir allí cómo se lleva al visitante al
  login.
* Experiencia del backoffice ante un token caducado (ir al login o al inicio).
  El backend ya lo trata como anónimo; con el token en cabecera no afecta a la
  web pública, pero cambiaría si se guardara en cookie.
* Dónde se guarda el token en el backoffice (memoria, localStorage o cookie).
  Si el token se leyera de un sitio donde pueda llegar vacío (por ejemplo una
  cookie), tratar el token vacío como inválido: `JwtAuthenticationFilter` solo
  captura `JwtException` y un token vacío lanza `IllegalArgumentException`.
  Con la cabecera `Authorization` no se llega a ese caso: el servidor recorta
  el espacio final (deducido, no verificado en el código de Tomcat).
* Mecanismo del castellano (plantillas por idioma, o bundles con idioma
  explícito solo para la web). Ver ADR-017. La portada responde hoy con
  `Content-Language: es-ES` (por el idioma fijo de la aplicación) aunque la
  plantilla declara `lang="ca"`. Ver «Idioma de la respuesta (#100)»: la
  solución es un `LocaleResolver` propio por ruta, al añadir `/es/...`.
* Logo con fondo transparente y versión para fondo claro. El logo vectorial
  original (SVG, PDF o AI) se está gestionando con el club. Daría fondo
  transparente, calidad a cualquier tamaño y el perro entero para la marca de
  agua. Sin él, vectorizar el perro por capas de color.
* Selección de fotos para cada página, con la autoría y los permisos de
  «Fotos: autoría, permisos y marcas». Hechas las cinco páginas. Más adelante,
  fotos de la entrada, de iniciación y primeros planos de obstáculos.
* Crédito de fotógrafos en la página (por ejemplo, en el pie): decidir
  formato y confirmar el permiso de cada autor antes de publicar. La foto del
  atardecer ya es la definitiva de la portada y está recortada sin la firma.
  El permiso de Lucía Marín se está gestionando; de momento se sigue adelante
  con esa foto. De momento las páginas se publican sin crédito.
* Agility (#95): la foto de la empalissada solo tiene versión de 800 px (el
  original mide 1080x720) y en pantallas 2x se verá algo blanda. Sustituirla por
  una de mayor resolución cuando haya una.
* El hover del botón «Com arribar» (contraste 9,56:1 según la maqueta) no se
  ha vuelto a medir en la página real. La página de El club solo se ha
  probado en Chrome (no en Firefox ni Safari).
* Página de socios y sus perros (foto y palmarés). Propuesta: fuera de la
  primera versión; cuando se haga, página aparte enlazada desde «El club», no
  una sección dentro de ella. Condiciones: consentimiento de cada socio para
  lo que se publique (nombre, foto, menores), palmarés verificado y sin fechas
  que caduquen, y decidir si los datos van fijos en la plantilla o salen del
  dominio de perros con un campo «publicable» (en ese caso, issue propia en
  un sprint posterior). Para una primera prueba se puede poner en «El club»
  una franja pequeña con 3 o 4 perros.
* Tecnología del backoffice.
* Aviso legal.
* Textos definitivos.

## Publicación (#101, hecha)

La primera versión se publicó el 5 de noviembre de 2026 en
https://agilitymaresme.com como **sitio estático**, desde un repositorio aparte
(`agilitymaresme-web`, privado). Es la exportación del HTML que servía este
proyecto en ese momento (idéntico byte a byte, comprobado con sha256, y con 0
píxeles de diferencia en 18 capturas), más un `.htaccess`, un script de
comprobación y su documentación. Desde entonces son dos proyectos:

* **La web publicada** (`agilitymaresme-web`): es la fuente de verdad de lo que
  ven los visitantes. HTML escrito a mano. Se actualiza subiendo `public/` al
  hosting por FTPS con Cyberduck. Su README y `docs/HOSTING.md` cubren la rutina
  de actualización, las comprobaciones y qué hacer si algo falla.
* **El proyecto** (ManagementClub): su web pública con Thymeleaf (ADR-017) sigue
  siendo parte del proyecto y puede evolucionar por separado.

Por qué estático: el hosting contratado (Dinahosting, hosting compartido Linux
con Apache) no ejecuta Java, y un VPS para la aplicación no se justifica de
momento para el club. La aplicación seguirá su camino y se desplegará cuando haya
un servidor propio.

Lo que se verificó en el hosting real:

* Hosting: Apache con `.htaccess`, carpeta web `www`, un único usuario FTP
  (con FTPS; el plan no admite cuentas secundarias). No hay Java. Esa cuenta ve
  también `Maildir` y el resto de la carpeta personal.
* Correo: los dos buzones del club están en este mismo hosting, así que no se
  puede cancelar. Registros que no se tocan: `A mail`, `MX`, SPF
  (`v=spf1 a mx ~all`), DKIM (`default._domainkey`), `autoconfig` y
  `autodiscover`.
* DNS en Dinahosting. Los registros `A` del dominio y de `www` ya apuntaban al
  hosting y no se cambiaron.
* HTTPS: certificado de Let's Encrypt con renovación automática, que cubre el
  dominio y `www`. El hosting redirige de HTTP a HTTPS por su cuenta y termina el
  HTTPS en un proxy: Apache cree que la petición es `http`. Por eso las
  redirecciones del `.htaccess` llevan la URL completa
  (`https://agilitymaresme.com/...`) y no se mira `%{HTTPS}`; la redirección de
  HTTP a HTTPS en el `.htaccess` haría un bucle y no se usa.
* `www` se redirige al dominio sin `www` con `301` (`.htaccess`).
* Redirecciones `301` de las URLs antiguas, con y sin barra final:
  `/contactans` a `/contacte`, `/horaris` a `/escola`, `/competicio` a `/agility`
  y `/lliga-interna` a `/el-club`. `/video-agility-maresme` queda en `404`.
* Las páginas se sirven sin extensión y con las dos variantes (`/el-club` y
  `/el-club/`) mediante una reescritura interna a `el-club.html`, sin redirigir.
* Compresión y caché en el `.htaccess`: HTML con `no-cache`, CSS 1 hora,
  imágenes y fuentes 30 días, favicon 7 días, `robots.txt` y `sitemap.xml` 1
  hora. En el hosting la portada pasa de 7123 a 1853 bytes y el CSS de 25717 a
  7223. Si una imagen cambia, hay que cambiar también su nombre.
* Cabeceras: `X-Content-Type-Options`, `X-Frame-Options` y `Referrer-Policy`.
  Sin HSTS ni CSP, y sin `Content-Language`.
* Los directorios (`/img/`) responden `404` con la página propia: no hay listado.
* `robots.txt` de la web publicada: `User-agent: *`, `Disallow:` vacío y la
  línea `Sitemap:`; sin `/api/`, que no existe en el sitio estático.
* Search Console: propiedad de prefijo `https://agilitymaresme.com/`, verificada
  con un archivo HTML que está en `public/` y no se debe borrar. La gestionan la
  cuenta del club y Dani como propietarios. Sitemap enviado y en estado
  «Correcto».
* No se usó entorno de pruebas (`beta.`): la web anterior estaba caída y no había
  nada que proteger.
* Google Business Profile (20/11/2026): ficha del club creada y verificada por
  SMS. Descripción genérica, sin cursos, precios
  ni horarios, y sin teléfono ni enlaces dentro del texto (Google no los admite).
* PageSpeed Insights (19/11/2026, sobre la web publicada): portada y `/agility`
  en escritorio, 100 en las cuatro categorías; portada en móvil, 100; `/agility`
  en móvil, 98 en rendimiento (Speed Index 3,6 s, LCP 1,8 s; el resto de
  métricas en verde). Avisos sin puntuación y sin acción prevista: entrega de
  imágenes, CSS sin minificar, caché del CSS (1 hora, porque su nombre no
  cambia) y bloqueo del renderizado por el CSS. Si se quiere bajar el Speed
  Index de `/agility`, mirar el «Desglose de LCP» de móvil. Sin datos de
  usuarios reales todavía (la web es nueva).
* Rich Results Test: no aplica, la web no lleva datos estructurados (solo Open
  Graph). Se podría añadir un JSON-LD de organización deportiva más adelante.
* Sin CI/CD por ahora: subida manual. Se retomará cuando haya servidor propio.
  Si se hace, sin acciones de terceros que reciban la contraseña (por ejemplo
  `lftp`), sin borrado remoto, solo desde `main` y con la verificación en dos
  pasos activada en GitHub. Primero conviene un workflow que solo ejecute
  `scripts/check_site.py`, sin credenciales.
* Fechas: el dominio vence el 9/6/2027; el hosting se renueva en un año (anotar la
  fecha exacta del panel); el certificado caduca el 24/1/2027 y se renueva solo
  (revisar a mediados de enero).

## Para desplegar la aplicación (pendiente)

Nada de esto afecta a la web publicada. Es lo que habrá que hacer el día que la
aplicación se despliegue en un servidor. Estos puntos se reparten entre los
sprints del roadmap (`PROJECT_OVERVIEW.md`): perfiles, Swagger y consola H2, JWT
y base de datos en el Sprint 8; Maven wrapper, compresión y caché, y proxy en el
Sprint 10.

* Cerrar o restringir a ADMIN Swagger y la consola H2 en producción.
* Externalizar clave de firma y expiración del JWT (ADR-016). La clave ya sale de
  `${JWT_SECRET}`.
* Perfiles de configuración: hoy todo está en un único `application.properties`.
  Separar desarrollo y producción. Propuesta: la base lleva los valores seguros
  y el perfil `dev` activa las comodidades (consola H2, Swagger, `show-sql`,
  `format_sql`, `spring.thymeleaf.cache=false`); así, si en el servidor se olvida
  activar un perfil, arranca cerrado. `ddl-auto` y la base de datos (H2 en
  memoria a MySQL) se revisan con MySQL. Comprobar que `DevDataInitializer` lleva
  `@Profile("dev")` y si `SecurityConfig` desactiva `frameOptions` por la consola
  H2.
* Maven wrapper: `./mvnw` no funciona (falta
  `.mvn/wrapper/maven-wrapper.properties`). Regenerarlo o quitarlo antes de
  cualquier despliegue o integración continua.
* Compresión y caché de los estáticos: activar `server.compression.enabled` (los
  tipos de texto habituales ya vienen por defecto) y fijar
  `spring.web.resources.cache.*` con versión en el nombre de los archivos, o
  hacerlo en el servidor delantero (uno solo).
* Detrás de un proxy, `server.forward-headers-strategy` para que los enlaces y
  las redirecciones usen el host y el esquema originales.
* Dominio en el código: en este proyecto, `fragments/head.html` (variable `base`),
  `static/sitemap.xml` y `static/robots.txt`. El `robots.txt` de este proyecto
  todavía bloquea `/api/`, a diferencia del de la web publicada.
* Si algún día la aplicación sirve la web pública, hay que reproducir lo que hoy
  hace el `.htaccess`: redirecciones `301` (métodos de `PublicWebController` que
  devuelvan `ResponseEntity<Void>` con `HttpStatus.MOVED_PERMANENTLY` y `Location`
  relativa, más un `permitAll` por ruta y variante en `SecurityConfig`), `www` al
  dominio sin `www`, compresión, caché y cabeceras. Los navegadores guardan los
  `301` casi para siempre: probar con `curl -i`.
* Primera versión con base de datos real: la aplicación necesita un `DataSource`
  para arrancar; en producción, H2 en memoria sin datos de prueba (comprobar que
  no hay un `data.sql` con usuarios y contraseñas conocidas). El servidor
  delantero solo debe dejar pasar las rutas públicas y bloquear `/api/**`,
  Swagger y la consola H2.
* Revisión del aviso legal.