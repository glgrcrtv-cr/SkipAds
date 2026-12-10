# Filtros híbridos: DNS avanzado + cosmética para apps nativas

Fecha: 2026-12-10 · Rama: `mejoras` (base v1.0.6.0)

## Intención

El usuario quiere que SkipAds cargue listas de filtros en formatos avanzados
(reglas DNS con redirección, reglas cosméticas `##`, selectores con
`[href*=…]` como `||instagram.com##div[role=" "]:has(a[href*="/ /"])`) y que
sumen opciones experimentales para regular anuncios en apps Android
avanzadas (Facebook, Instagram…). Hoy `DnsList.parse()` descarta en
silencio todo lo que no sea `||dominio^`, hosts o dominio suelto.

## Objetivos

1. Un solo archivo de lista (por archivo o URL, como ya existe) con sintaxis
   mixta. Un parser nuevo la reparte entre dos motores: DNS y cosmético.
2. DNS: bloqueo (actual), excepciones `@@`, redirección `$dnsrewrite` y
   hosts con IP distinta de 0.0.0.0 tratados como reescritura.
3. Cosmética nativa: `||paquete##selector` o `paquete##selector`, con un
   selector tipo CSS sobre el árbol de accesibilidad.
4. Traducción de sintaxis web cuando haya equivalente (híbrido); lo que no
   se pueda traducir se descarta, se cuenta y se muestra.
5. Nueva acción `hide`: recuadro opaco sobre los límites exactos del nodo
   del anuncio.
6. Opciones experimentales marcadas como tales (ver abajo).

## No objetivos

- Inyectar CSS o JS en WebViews (`#$#`, `#%#`, `##+js()`, scriptlets).
- Filtrado HTML (`$$`), `$redirect`, `$removeparam`: requieren MITM.
- Bloqueo por ruta de URL (`||d.com/ads^`): el DNS solo ve el dominio.
- Soporte de DoH/DoT: si el sistema usa DNS privado, el VPN no ve consultas.

## Anti-objetivos (fallaría aunque "funcione")

- **Sobrebloqueo**: convertir `||facebook.com/ads^` en bloqueo de
  `facebook.com`. Las reglas con ruta se descartan, nunca se degradan.
- Recuadros que tapen contenido que no es anuncio o que se queden pegados
  tras el scroll.
- Gasto de batería: recorrer el árbol completo con miles de reglas en cada
  evento.
- Importar una lista y que todo se descarte sin aviso.

## Restricciones

- Java, sin dependencias nuevas (solo `org.json` y lo ya incluido).
- minSdk 29, targetSdk 36; dispositivo real Honor X7, Android 13 (MagicOS 7.1).
- Compilación por GitHub Actions (`.github/workflows/apk.yml`),
  `applicationId com.vindroid.skipads.cr`.
- Las reglas JSON actuales (`AppRules/*.json`, `RuleSettings`) siguen
  funcionando igual.

## Enfoques considerados

| Enfoque | Qué hace | Contra |
|---|---|---|
| A. Cosmética nativa | Sintaxis propia sobre atributos de accesibilidad + `hide` | Hay que escribir selectores nuevos |
| B. Listas web en WebViews | Lee uBlock/AdGuard tal cual | Sin root no puede ocultar; solo afecta navegadores internos |
| **C. Híbrido (elegido por el usuario)** | A + traducir sintaxis web cuando hay equivalente | Más trabajo de parser |

## Diseño

### 1. Parser unificado `FilterList`

- Sustituye a `DnsList.parse()` como punto de entrada; `DnsList` queda
  como motor DNS (consulta `blocks/rewrite`).
- Cada línea se clasifica: comentario (`!`, `#` al inicio seguido de
  espacio, `[Adblock…]`), DNS, cosmética (`##`, `#@#`, `#?#`), o
  no soportada.
- Resultado persistido: el texto original en `dns_list.txt` (nombre
  heredado) y, al cargar, dos estructuras en memoria: `DnsList` y
  `CosmeticRules` (mapa paquete → lista de reglas).
- Estadística de importación: bloqueos, excepciones, reescrituras,
  cosméticas por app, no traducidas. Se muestra en el toast/diálogo y las
  no traducidas se pueden ver (primeras 200 líneas con motivo).

### 2. Motor DNS

| Sintaxis | Efecto |
|---|---|
| `||d^`, `d`, `0.0.0.0 d` | NXDOMAIN (actual) |
| `@@||d^` | Excepción; gana sobre bloqueo y reescritura, misma lógica de subdominios |
| `||d^$dnsrewrite=1.2.3.4` | Respuesta A |
| `||d^$dnsrewrite=::1` | Respuesta AAAA |
| `||d^$dnsrewrite=host.tld` o `NOERROR;CNAME;host.tld` | Se resuelve `host.tld` aguas arriba y se responde con sus registros bajo el nombre original (sin CNAME en la respuesta) |
| `||d^$dnsrewrite=NXDOMAIN\|REFUSED` | Ese rcode |
| `1.2.3.4 d` (hosts) | Igual que `dnsrewrite=1.2.3.4` |
| `$important` | Gana sobre `@@` |
| Otros modificadores (`$client`, `$ctag`, `$third-party`…) | Línea descartada y contada |

- Tipo de consulta: la reescritura A solo responde a consultas A; a una
  AAAA del mismo nombre responde NOERROR sin respuestas (y viceversa).
- TTL de respuestas sintéticas: 60 s.
- Se mantiene la búsqueda por sufijo de `DnsList.blocks()`; se añaden
  mapas `exceptions`, `rewrites`, `important`.

### 3. Motor cosmético

**Cabecera.** `||X##sel`, `X##sel`, `X,Y##sel`, `##sel` (global = todas las
apps gestionadas). `X` puede ser un paquete (`com.instagram.android`) o un
dominio, que se mapea con una tabla interna:

| Dominio | Paquete |
|---|---|
| facebook.com | com.facebook.katana |
| instagram.com | com.instagram.android |
| youtube.com | com.google.android.youtube |
| tiktok.com | com.zhiliaoapp.musically |
| x.com / twitter.com | com.twitter.android |
| threads.net | com.instagram.barcelona |

Los paquetes de la lista se suman a `getManagedApps()` para que el servicio
reciba sus eventos.

**Selector (subconjunto de CSS sobre `AccessibilityNodeInfo`).**

| Pieza | Nativo | Traducción web |
|---|---|---|
| Tipo | `*`, `node`, nombre corto de clase (`Button`, `ImageView`) → `className` contiene | `div`, `span`, `section`, `article` → cualquier nodo; `a`, `button` → `clickable` |
| `[text OP v]` | texto | — |
| `[desc OP v]` | contentDescription | `aria-label`, `title`, `alt` |
| `[id OP v]` | viewIdResourceName | `id`, `class` (CSS), `data-testid` |
| `[class OP v]` | className | — (en web es CSS, ver fila anterior: la sintaxis nativa usa `[cls …]` para clase Android) |
| `[link OP v]` | "href nativo": busca en texto, desc, id, hint, tooltip, stateDescription y los valores de texto de `getExtras()` | — |
| `[href OP v]` | — | se traduce a `[link OP v]` |
| `[role=button\|link]` | — | `clickable` |
| `[role=…]` vacío o desconocido | — | se ignora el atributo (no la regla) |
| `[clickable]`, `[scrollable]` | flags | — |
| `OP` | `=`, `*=`, `^=`, `$=`, `~=/regex/` | igual |
| `:has(sel)` | algún descendiente (prof. ≤ 12) cumple | igual |
| `:has-text(t)` / `:has-text(/re/)` | texto o desc en el subárbol | igual (uBO) |
| `:not(sel)` | negación | igual |
| `:upward(n)` / `:upward(sel)` | el objetivo es el ancestro | igual (uBO) |
| ` ` y `>` | descendiente / hijo | igual |
| `+`, `~`, `:nth-*`, `:xpath`, `:style`, `:remove` | — | regla descartada |

Nota de diseño: en la sintaxis nativa, `class` significa `className` de
Android; cuando el resto del selector es web (`div`, `a`, `href`, `aria-*`),
`class` se trata como CSS y va a `id`. La regla se marca "web" si usa
alguna etiqueta HTML o atributo web.

Valores: se recortan solo los espacios de los extremos (`"/ /"` queda
literal); un atributo que queda vacío (`[role=" "]`) se ignora. Las
etiquetas (`div`, `a`→clickable) **no cuentan como condición**: si el
selector no conserva al menos una condición de texto, desc o id, se
descarta (evita ocultar todo).

**Qué nodo es el objetivo.** Para `A:has(B)` se toma el ancestro **más
cercano** a B que cumple A (no todos los ancestros). Guardia de área: un
objetivo de `hide` que ocupe más del 60 % de la pantalla se descarta para
ese evento (la regla sigue activa). `:upward()` permite subir a propósito.

**`##var:href`.** Es el caso del ejemplo del usuario: reglas `##` con
`[href…]`. Se cubre con la fila `href` de la tabla; no hay sintaxis de
variables aparte.

**Modificadores** al final: `$action=hide|swipe|scroll|click|back|mute|fade`
(por defecto `hide`), `$app=paquete`, y los experimentales abajo.
Forma corta equivalente, al final del selector: `:click()`, `:back()`,
`:hide()`, `:swipe()`… (`pkg##[text~=/^(Omitir|Skip)$/i]:click()`).

**Cabecera ampliada.** `*##sel` = todas las apps gestionadas;
`*,~com.x.app##sel` = todas menos esa (negación estilo uBO, por regla, no
por paquete entero).

**Atajo por id.** Si el selector es solo `[id=…]` exacto, se usa
`findAccessibilityNodeInfosByViewId` (sin recorrer el árbol); el id corto
se completa como `paquete:id/valor`.

**Clic.** Si el nodo objetivo no es clicable, se sube al primer ancestro
clicable (máx. 8 niveles).

**Excepción** `X#@#sel`: elimina la regla cosmética idéntica de esa app.

**Ejecución.** Las reglas cosméticas se convierten en `CustomRule` con un
matcher compilado (`SelectorMatcher`) y entran en el mismo flujo de
`SkipAdsService` que las JSON: `click`/`back` por `attempt()`, y
`swipe/scroll/mute/fade` por el bucle de etiquetas, con el mismo cerrojo de
un salto por anuncio y tiempos adaptativos (un acierto del selector cuenta
como "etiqueta visible"). `hide` tiene su propio ciclo (sección 4). Para cada evento solo se evalúan las reglas
del paquete en primer plano. Recorrido del árbol limitado (profundidad 40,
2 000 nodos) y con el mismo throttle actual.

### 4. Acción `hide`

- Un recuadro `TYPE_ACCESSIBILITY_OVERLAY` por nodo coincidente, con sus
  `getBoundsInScreen`, no táctil, color sólido (por defecto negro con
  alfa 255; `$color=#RRGGBB`).
- Se recalcula en `TYPE_VIEW_SCROLLED` y `TYPE_WINDOW_CONTENT_CHANGED` y
  sigue al anuncio durante el scroll; se acepta un desfase de 100–200 ms
  (preferible a dejar ver el anuncio). Se retira si el nodo ya no existe, cambia de ventana o la app pasa a
  segundo plano. Máximo 6 recuadros simultáneos.
- Clave del recuadro: regla + `viewIdResourceName` + límites aproximados,
  para no parpadear.

### 5. Experimentales (desactivados por defecto, interruptor en la app)

1. `$color=auto`: usa `AccessibilityService.takeScreenshot` (API 30+) para
   tomar el color del píxel justo encima del nodo y pintar el recuadro de
   ese color, así se nota menos.
2. **DNS por app** `||d^$app=com.instagram.android`: usa
   `ConnectivityManager.getConnectionOwnerUid` (API 29+, disponible al dueño
   del VPN) para saber qué app hizo la consulta. Si el dueño es
   desconocido (resolver del sistema, -1), la regla **no se aplica** y la
   consulta cuenta como "sin atribuir" en las estadísticas. Advertencia en
   la interfaz: la caché DNS del sistema es compartida entre apps.
3. **Inspector**: botón en la notificación/app que guarda el árbol de
   accesibilidad de la pantalla actual (clase, id, texto, desc, límites)
   en un JSON en Descargas, para escribir selectores.
4. Reglas DNS con regex `/patrón/`: evaluadas después del mapa, con límite
   de 200 reglas regex.

**Informe honesto.** Las reglas web traducidas cuentan aparte en el
resumen ("web: puede no tener efecto en la app nativa"), porque las apps
nativas casi nunca exponen enlaces.

**Origen.** Sintaxis `:click()`, `*`, `~paquete` y el atajo por id vienen
del borrador `SkipAds.md` aportado por el usuario; su código Kotlin no se
usa (el proyecto es Java y Kotlin añadiría el plugin y la stdlib).

## Lo que decidió el usuario

- Quiere un equivalente para apps de `##div:has(a[href*="…"])`: es
  `##node:has([link*="…"])` (o `paquete##…`).

- Enfoque híbrido (C).
- Formato de ejemplo: `||instagram.com##div[role=" "]:has(a[href*="/ /"])`.
- DNS con redirección y cosmética; opciones experimentales bienvenidas.

## Decisiones mías (revisables)

- Un solo archivo de lista para ambos motores, mismo botón de importación.
- Tabla dominio → paquete integrada.
- `hide` como acción por defecto de las reglas cosméticas.
- Reglas con ruta, siblings o scriptlets: descartadas, nunca degradadas.
- CNAME aplanado (se responde con las IP del destino).
- Experimentales detrás de un interruptor.

## Para el constructor

- Estructura interna de clases y nombres exactos (sugeridos: `FilterList`,
  `CosmeticRules`, `SelectorParser`, `SelectorMatcher`, `HideOverlay`).
- Pruebas unitarias JVM para parser DNS y parser de selectores (no
  requieren dispositivo); el matcher se prueba con un árbol simulado.
- Textos de la interfaz en español.
