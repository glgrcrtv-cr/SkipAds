# Filtros híbridos — Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Una lista de filtros mixta (DNS avanzado + cosmética para apps nativas, con traducción de sintaxis web) que SkipAds importa y aplica.

**Architecture:** Toda la lógica de parseo y coincidencia vive en un paquete Java puro `com.vindroid.skipads.filter` (sin imports de Android), probado con JUnit en la JVM. La capa Android (VPN, accesibilidad, overlay, UI) solo adapta: `AccessibilityNodeInfo` → `NodeView`, paquetes DNS → `DnsRules.decide()`.

**Tech Stack:** Java 8 (source/target 1.8), Android SDK 36, minSdk 29, JUnit 4.13.2 (solo `testImplementation`), GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-10-filtros-hibridos-design.md`

## Global Constraints

- Java, sin dependencias nuevas en runtime; único añadido: `testImplementation 'junit:junit:4.13.2'`.
- minSdk 29, targetSdk 36, `applicationId com.vindroid.skipads.cr`.
- Las reglas JSON actuales (`AppRules/*.json`, `RuleSettings`) siguen funcionando igual.
- Nada en `com.vindroid.skipads.filter` importa `android.*`.
- Textos de interfaz y motivos de rechazo en español.
- Reglas con ruta, siblings (`+`, `~`), `:nth-*`, `:xpath`, `:style`, `:remove`, scriptlets y `$$`: descartadas con motivo, nunca degradadas.
- Límites: recorrido 40 de profundidad / 2 000 nodos; `:has` 12 niveles; clic sube 8 niveles; máx. 6 recuadros; área máx. de `hide` 60 %; TTL sintético 60 s; regex DNS máx. 200; rechazadas visibles máx. 200.
- Experimentales (`$color=auto`, DNS `$app=`, inspector, regex DNS) solo actúan con el interruptor "Experimental" activado.

## Pruebas locales

El entorno no tiene SDK de Android. Las pruebas del paquete puro se corren con
`scripts/test-filter.sh` (javac + JUnit de `/opt/gradle-*/lib`, sobreescribible con
`JUNIT_CP`). El APK completo se compila en GitHub Actions (`assembleDebug`
+ `testDebugUnitTest`).

## Review Focus

1. Listas enormes (100 000 líneas tipo OISD/HaGeZi): parseo lineal, sin compilar regex por línea DNS; debe cargar en < 2 s en la JVM.
2. Archivos con BOM, CRLF, tabulaciones y comentarios al final de línea (`dominio # nota`).
3. Dominios en mayúsculas, con punto final o comodín inicial (`*.ads.com`): normalizados o rechazados con motivo, nunca bloqueo erróneo.
4. Selectores malformados (paréntesis o comillas sin cerrar, regex inválida): rechazo con motivo, jamás excepción que corte la importación.
5. La app sale de primer plano o cambia de pantalla con recuadros visibles: todos se retiran (verificación manual en Task 8).

---

### Task 1: Base de pruebas y paquete puro

**Files:**
- Modify: `app/build.gradle` (bloque `dependencies`)
- Create: `scripts/test-filter.sh`
- Create: `app/src/main/java/com/vindroid/skipads/filter/Outcome.java`
- Test: `app/src/test/java/com/vindroid/skipads/filter/OutcomeTest.java`
- Modify: `.github/workflows/apk.yml` (paso `sh gradlew testDebugUnitTest` antes de `assembleDebug`)

**Interfaces:**
- Produces: `final class Outcome { static final Outcome OK; static final Outcome NOT_MINE; static Outcome reject(String reason); boolean ok(); boolean mine(); String reason(); }`

- [ ] **Step 1:** Test `rejectKeepsReason`: `assertEquals("ruta no soportada", Outcome.reject("ruta no soportada").reason())`, `assertFalse(...ok())`, `assertTrue(Outcome.OK.ok())`, `assertFalse(Outcome.NOT_MINE.mine())`.
- [ ] **Step 2:** `scripts/test-filter.sh`: compila `app/src/main/java/com/vindroid/skipads/filter/*.java` y `app/src/test/java/com/vindroid/skipads/filter/*.java` a `/tmp/filter-build`, ejecuta `org.junit.runner.JUnitCore` con todas las clases `*Test`. Sale con código ≠0 si algo falla. Ejecutarlo: falla (no existe `Outcome`).
- [ ] **Step 3:** Implementar `Outcome`.
- [ ] **Step 4:** `sh scripts/test-filter.sh` → `OK (1 test)`.
- [ ] **Step 5:** Commit `test: base JUnit y paquete filter`.

### Task 2: Reglas DNS (`DnsRules`, `Rewrite`, `DnsLine`)

**Files:**
- Create: `filter/Rewrite.java`, `filter/Verdict.java`, `filter/DnsRules.java`, `filter/DnsLine.java` (bajo `app/src/main/java/com/vindroid/skipads/`)
- Test: `filter/DnsLineTest.java`, `filter/DnsRulesTest.java`

**Interfaces:**
- Consumes: `Outcome`.
- Produces:
  - `final class Rewrite { enum Kind {A, AAAA, HOST, RCODE} final Kind kind; final byte[] addr; final String host; final int rcode; static Rewrite parse(String value) /* null si inválido */ }` — acepta `1.2.3.4`, `::1`, `host.tld`, `NOERROR;CNAME;host.tld`, `NOERROR;A;1.2.3.4`, `NXDOMAIN`, `REFUSED`.
  - `final class Verdict { enum Kind {PASS, NXDOMAIN, ANSWER, EMPTY, RCODE, RESOLVE_HOST} final Kind kind; final byte[] addr; final String host; final int rcode; }`
  - `final class DnsRules { void block(String d, boolean important); void allow(String d); void rewrite(String d, Rewrite r, boolean important); Verdict decide(String name, int qtype, String app); int blocks(); int allows(); int rewrites(); }` (`qtype`: 1=A, 28=AAAA; `app` puede ser null; Task 9 añade `$app` y regex)
  - `final class DnsLine { static Outcome apply(String line, DnsRules dns) }` — `NOT_MINE` si la línea contiene `##`, `#@#`, `#?#`, `#$#`, `#%#`.

- [ ] **Step 1: Tests `DnsLineTest`** (línea → efecto):
  - `||ads.com^` y `0.0.0.0 ads.com` y `ads.com` → `decide("x.ads.com",1,null).kind == NXDOMAIN`.
  - `@@||ok.ads.com^` + `||ads.com^` → `ok.ads.com` y `a.ok.ads.com` → `PASS`; `b.ads.com` → `NXDOMAIN`.
  - `||ads.com^$important` + `@@||ads.com^` → `NXDOMAIN`.
  - `||t.com^$dnsrewrite=1.2.3.4` → A: `ANSWER` con `addr {1,2,3,4}`; AAAA: `EMPTY`.
  - `1.2.3.4 t.com` (hosts) → igual que la anterior.
  - `||t.com^$dnsrewrite=NOERROR;CNAME;safe.tld` → `RESOLVE_HOST`, `host "safe.tld"`.
  - `||t.com^$dnsrewrite=REFUSED` → `RCODE`, `rcode 5`.
  - `||facebook.com/ads^` → `reject`, motivo contiene `"ruta"`; y luego `decide("facebook.com",1,null) == PASS`.
  - `||x.com^$third-party` → `reject` con motivo `"modificador no soportado: third-party"`.
  - `ADS.COM.` → bloquea `ads.com`; `*.ads.com` → bloquea `x.ads.com` (comodín inicial = sufijo); `*ads*.com` → `reject`.
  - `"﻿||bom.com^\r"` → bloquea `bom.com`; `ads.com # nota` → bloquea `ads.com`.
  - `example.com##.ad` → `NOT_MINE`.
- [ ] **Step 2:** `sh scripts/test-filter.sh` → falla.
- [ ] **Step 3:** Implementar. `decide`: búsqueda por sufijo como `DnsList.blocks()` actual (para en el TLD); orden: `important` → `allow` → `rewrite` → `block` → `PASS`. Reescritura A en consulta AAAA (y viceversa) → `EMPTY`. Sin `Pattern` en la ruta de líneas DNS (parseo manual con `indexOf`).
- [ ] **Step 4: Test de volumen** `bigListLoadsFast`: 100 000 líneas `||d<i>.com^` + 1 000 `@@` en < 2 000 ms y `blocks() == 100000`.
- [ ] **Step 5:** Tests pasan. Commit `feat(dns): bloqueo, excepciones y dnsrewrite`.

### Task 3: Respuestas DNS sintéticas y servicio VPN

**Files:**
- Create: `filter/DnsAnswer.java`
- Test: `filter/DnsAnswerTest.java`
- Modify: `DnsList.java` (pasa a envolver `DnsRules`; `parse()` y `blocks()` desaparecen), `DnsFilterService.java:110-130` (`handle`)

**Interfaces:**
- Consumes: `DnsRules.decide`, `Verdict`.
- Produces:
  - `final class DnsAnswer { static int qtype(byte[] query, int end); static byte[] rcode(byte[] query, int end, int rcode); static byte[] answer(byte[] query, int end, int qtype, List<byte[]> addrs, int ttl); static List<byte[]> addresses(byte[] reply, int qtype) /* extrae A/AAAA de una respuesta real */ }`
  - `DnsList`: `static DnsList load(Context)` (usa `FilterList` desde Task 5; hasta entonces `DnsLine` línea a línea), `DnsRules rules()`.

- [ ] **Step 1: Tests** con una consulta A real para `t.com` (bytes fijos en el test):
  - `answer(q,end,1,[{1,2,3,4}],60)`: flags `0x8180`, ANCOUNT 1, puntero `0xC00C`, TYPE 1, TTL 60, RDLENGTH 4, RDATA `1.2.3.4`.
  - `rcode(q,end,3)` → byte 3 `== 0x83`, ANCOUNT 0 (igual que el `nxdomain` actual).
  - `answer` con lista vacía → NOERROR, ANCOUNT 0.
  - `addresses(respuestaConCnameYDosA, 1)` → 2 direcciones (salta el CNAME).
- [ ] **Step 2:** Falla. **Step 3:** Implementar.
- [ ] **Step 4:** En `DnsFilterService.handle`: `Verdict v = mList.rules().decide(name, DnsAnswer.qtype(query,end), null)`; `NXDOMAIN`→`rcode(…,3)`, `RCODE`→`rcode(…,v.rcode)`, `ANSWER`→`answer(…,[v.addr],60)`, `EMPTY`→`answer(…,[],60)`, `RESOLVE_HOST`→ construir consulta para `v.host` con el mismo qtype, `forward()`, `addresses()`, `answer(…,60)`; `PASS`→`forward`. `sBlocked` cuenta todo lo que no es `PASS`.
- [ ] **Step 5:** Tests pasan; commit `feat(dns): respuestas sintéticas en el VPN`.

### Task 4: Parser de selectores

**Files:**
- Create: `filter/Selector.java`, `filter/Step.java`, `filter/AttrCond.java`, `filter/SelectorParser.java`, `filter/SelectorException.java`
- Test: `filter/SelectorParserTest.java`

**Interfaces:**
- Produces:
  - `final class AttrCond { enum Field {TEXT, DESC, ID, CLS, LINK, CLICKABLE, SCROLLABLE} enum Op {EQ, CONTAINS, STARTS, ENDS, REGEX, PRESENT} final Field field; final Op op; final String value; final java.util.regex.Pattern regex; }`
  - `final class Step { String type /* null = cualquiera; si no, fragmento de className */; boolean clickable; List<AttrCond> attrs; List<Selector> has; List<Selector> not; List<AttrCond> hasText /* Field.LINK sobre el subárbol */; char combinator /* ' ' o '>' respecto al paso anterior; 0 en el primero */ }`
  - `final class Selector { final List<Step> steps; final int upward; final Selector upwardTo; final boolean web; final String action /* de :click() etc., o null */; boolean hasCondition(); }`
  - `final class SelectorParser { static Selector parse(String s) throws SelectorException }` — `SelectorException.getMessage()` = motivo en español.
- Tabla de traducción: la de la sección 3 del spec, literal (`div|span|section|article|li|ul` → cualquiera; `a|button` → clickable; `aria-label|title|alt` → DESC; `id|class|data-testid` → ID **solo si** `web`; `href` → LINK; `role=button|link` → clickable; resto de `role` → ignorado). En sintaxis nativa, `[class…]` → `CLS` y `[cls…]` → `CLS` siempre.

- [ ] **Step 1: Tests:**
  - `div[role=" "]:has(a[href*="/ /"])` → `web == true`, 1 paso, `has` con 1 selector cuyo paso tiene `clickable` y `LINK CONTAINS "/ /"`; `hasCondition() == true`.
  - `div[role=" "]` → `hasCondition() == false`.
  - `node:has([link*="Patrocinado"])` → `web == false`.
  - `[text~=/^(Omitir|Skip)$/i]:click()` → `REGEX` con `CASE_INSENSITIVE`, `action "click"`.
  - `Button[desc^="Publicidad"]` → `type "Button"`, `DESC STARTS`.
  - `div[class*="sponsored"]` → `ID CONTAINS`; `node[class*="Frame"]` → `CLS CONTAINS`.
  - `FrameLayout > [text="Anuncio"]` → 2 pasos, combinator `'>'`.
  - `[text="Patrocinado"]:upward(3)` → `upward 3`; `:upward(FrameLayout)` → `upwardTo` no nulo.
  - `:has-text(/promo/i)` y `:not([id*=menu])` se parsean.
  - Rechazos (motivo exacto contenido): `a + b` → `"combinador no soportado"`; `div:nth-child(2)` → `"pseudo no soportado: nth-child"`; `div:has(a` → `"paréntesis sin cerrar"`; `[text="x]` → `"comillas sin cerrar"`; `[text~=/(/]` → `"regex inválida"`.
- [ ] **Step 2:** Falla. **Step 3:** Implementar como parser descendente a mano (sin regex global).
- [ ] **Step 4:** Pasan. Commit `feat(cosmetica): parser de selectores con traducción web`.

### Task 5: Lista unificada (`FilterList`, `CosmeticRule`, `DomainMap`)

**Files:**
- Create: `filter/CosmeticRule.java`, `filter/DomainMap.java`, `filter/ImportStats.java`, `filter/FilterList.java`
- Test: `filter/FilterListTest.java`
- Modify: `DnsList.java` (`load` usa `FilterList`)

**Interfaces:**
- Consumes: `DnsLine`, `DnsRules`, `SelectorParser`, `Selector`, `Outcome`.
- Produces:
  - `final class DomainMap { static String toPackage(String hostOrPkg) }` — tabla del spec (facebook.com, instagram.com, youtube.com, tiktok.com, x.com, twitter.com, threads.net; acepta `m.`/`www.`); si ya es paquete (≥2 puntos y sin TLD conocido de la tabla) lo devuelve tal cual; si no mapea → null.
  - `final class CosmeticRule { final String pkg /* "*" = global */; final Set<String> excluded; final Selector selector; final String action /* hide por defecto */; final String color /* null, "#RRGGBB" o "auto" */; final String app /* $app */; final String raw; }`
  - `final class ImportStats { int dnsBlock, dnsAllow, dnsRewrite, cosmetic, cosmeticWeb, rejected, comments; String summary() /* "DNS: N bloqueos, N excepciones, N reescrituras · Cosméticas: N (N web: puede no tener efecto en la app) · Rechazadas: N" */ }`
  - `final class FilterList { static FilterList parse(java.io.BufferedReader r) throws java.io.IOException; DnsRules dns(); List<CosmeticRule> forPackage(String pkg); Set<String> packages(); ImportStats stats(); List<String[]> rejected() /* {línea, motivo}, máx. 200 */ }`

- [ ] **Step 1: Tests:**
  - `||instagram.com##div:has(a[href*="x"])` → `forPackage("com.instagram.android")` tamaño 1, `action "hide"`, `stats().cosmeticWeb == 1`.
  - `com.facebook.katana##[text="Publicidad"]$action=swipe` → `action "swipe"`; `…:click()` → `"click"`; si ambos, gana `$action`.
  - `*##[text="Anuncio"]` + `*,~com.whatsapp##[text="Promo"]` → `forPackage("com.whatsapp")` contiene solo la primera.
  - `x.com,instagram.com##[text="Ad"]` → en `com.twitter.android` y `com.instagram.android`.
  - `com.x##[text="A"]` + `com.x#@#[text="A"]` → `forPackage("com.x")` vacío.
  - `desconocido.org##[text="A"]` → rechazada `"dominio sin app conocida"`.
  - `##div[role=" "]` → rechazada `"selector sin condiciones"`.
  - `example.com#%#//scriptlet(...)` y `example.com##+js(x)` → rechazadas `"scriptlet no soportado"`; `example.com$$script` → `"filtrado HTML no soportado"`.
  - `$color=#112233` y `$color=auto` se guardan; `$color=rojo` → rechazada.
  - Mezcla: `! comentario`, `[Adblock Plus 2.0]`, `||ads.com^`, una cosmética → `stats().comments == 2`, `dnsBlock == 1`, `cosmetic == 1`.
  - `packages()` incluye los paquetes de las cosméticas (no `"*"`).
  - 300 líneas inválidas → `rejected().size() == 200`, `stats().rejected == 300`.
- [ ] **Step 2:** Falla. **Step 3:** Implementar; separar cabecera por el primer `##`/`#@#`; `$…` final solo si va después del cierre de selector; sufijo `:accion()` lo deja en `Selector.action`.
- [ ] **Step 4:** `DnsList.load` lee `dns_list.txt` con `FilterList.parse` y guarda la instancia (`static FilterList current(Context)` cacheado, invalidado al importar). Pasan los tests. Commit `feat: lista unificada DNS + cosmética`.

### Task 6: Coincidencia sobre el árbol (`NodeView`, `SelectorMatcher`)

**Files:**
- Create: `filter/NodeView.java`, `filter/SelectorMatcher.java`
- Test: `filter/FakeNode.java` (en test), `filter/SelectorMatcherTest.java`

**Interfaces:**
- Consumes: `Selector`, `Step`, `AttrCond`.
- Produces:
  - `interface NodeView { String cls(); String text(); String desc(); String id(); List<String> extras() /* hint, tooltip, stateDescription y strings de getExtras */; boolean clickable(); boolean scrollable(); boolean visible(); int childCount(); NodeView child(int i); NodeView parent(); int[] bounds() /* {l,t,r,b} */; }`
  - `final class SelectorMatcher { static List<NodeView> find(NodeView root, Selector s, int[] screen, boolean areaGuard); static NodeView clickTarget(NodeView n) /* sube hasta 8 niveles al primer clickable, o null */ }`
- Semántica: `LINK` busca en text, desc, id y extras. Para `A:has(B)` devuelve solo el ancestro de B **más cercano** que cumple A. `:upward(n)`/`:upward(sel)` sustituye el objetivo. Con `areaGuard`, descarta objetivos con área > 60 % de `screen`. Solo nodos `visible()`. Límites 40/2000/12.

- [ ] **Step 1: Tests** con árbol falso (raíz pantalla 1080×2400 → `RecyclerView` → 2 tarjetas `FrameLayout`; la tarjeta 2 contiene `TextView text "Patrocinado"` y un botón clicable `desc "Más información"`):
  - `node:has([link*="Patrocinado"])` → devuelve **solo** la tarjeta 2 (no RecyclerView ni raíz).
  - Mismo selector con la tarjeta 2 ocupando 70 % de la pantalla y `areaGuard=true` → vacío; con `false` → 1.
  - `[text="Patrocinado"]:upward(1)` → tarjeta 2.
  - `[text="Patrocinado"]:upward(FrameLayout)` → tarjeta 2.
  - `FrameLayout > [text="Patrocinado"]` → TextView; `RecyclerView > [text="Patrocinado"]` → vacío.
  - `[link*="promo"]` con el texto solo en `extras` → coincide.
  - `:not([text="Patrocinado"])` combinado con `TextView` → no devuelve el de "Patrocinado".
  - `clickTarget(TextView)` → tarjeta 2 si es clicable; árbol de 10 niveles sin clicable → null.
  - Árbol de 5 000 nodos → `find` visita ≤ 2 000 (contador en `FakeNode`).
- [ ] **Step 2:** Falla. **Step 3:** Implementar. **Step 4:** Pasan. Commit `feat(cosmetica): matcher sobre NodeView`.

### Task 7: Integración en el servicio y la app

**Files:**
- Create: `AccessibilityNodeView.java` (adaptador de `AccessibilityNodeInfo` → `NodeView`; `extras()` usa `getHintText`, `getTooltipText`, `getStateDescription` y los valores `CharSequence` de `getExtras()`)
- Modify: `CustomRule.java` (campo `CosmeticRule cosmetic` + `static CustomRule from(CosmeticRule c)`), `RuleSettings.java` (`getRule(pkg)` añade las cosméticas de `FilterList.current(ctx).forPackage(pkg)`; si el paquete no tiene JSON, crea un `Rule` tipo custom solo con ellas; `getManagedApps()` une `FilterList.packages()`), `SkipAdsService.java`, `LabelFinder.java`, `MainActivity.java`

**Interfaces:**
- Consumes: `FilterList.current`, `SelectorMatcher.find/clickTarget`, `CosmeticRule`.
- Produces: `static Rule RuleSettings.withCosmetic(Rule base, List<CosmeticRule> extra)`; `boolean CustomRule.isCosmetic()`.

- [ ] **Step 1:** `LabelFinder`: si `rule.isCosmetic()`, el "label visible" es `!SelectorMatcher.find(new AccessibilityNodeView(root), sel, screen, false).isEmpty()`; así `swipe/scroll/mute/fade` cosméticos usan el bucle actual con su cerrojo y tiempos.
- [ ] **Step 2:** `SkipAdsService.performRule`: para cosméticas `click` → `clickTarget(primer resultado)`; `back` → `GLOBAL_ACTION_BACK`. Atajo: selector de un paso con solo `[id=…]` `EQ` → `root.findAccessibilityNodeInfosByViewId(id.contains(":id/") ? id : pkg + ":id/" + id)`.
- [ ] **Step 3:** `MainActivity`: tras importar (archivo o URL) mostrar `stats().summary()` en un `AlertDialog` con botón "Ver rechazadas" (lista `línea — motivo`); enviar `Constants.ACTION_RULE_UPDATE` para que el servicio recargue y llame a `updateServiceInfo()`.
- [ ] **Step 4:** Commit, push y verificar en Actions que `testDebugUnitTest` y `assembleDebug` pasan. Prueba manual en el Honor X7: `com.facebook.katana##[desc^="Publicidad"]$action=swipe` se comporta como la regla JSON actual.
- [ ] **Step 5:** Commit `feat: reglas cosméticas en el servicio de accesibilidad`.

### Task 8: Acción `hide` (`HideOverlay`)

**Files:**
- Create: `HideOverlay.java`
- Modify: `SkipAdsService.java` (eventos `TYPE_VIEW_SCROLLED`/`TYPE_WINDOW_CONTENT_CHANGED`/`TYPE_WINDOW_STATE_CHANGED` → `HideOverlay.update`), `Rule.java` (`ACTION_HIDE = "hide"`)

**Interfaces:**
- Consumes: `SelectorMatcher.find(..., areaGuard=true)`, `CosmeticRule.color`.
- Produces: `final class HideOverlay { HideOverlay(AccessibilityService s); void update(String pkg, List<int[]> bounds, List<Integer> colors); void clear(); }`

- [ ] **Step 1:** Implementar: una `View` por recuadro, `TYPE_ACCESSIBILITY_OVERLAY`, `FLAG_NOT_TOUCHABLE|FLAG_NOT_FOCUSABLE|FLAG_LAYOUT_IN_SCREEN|FLAG_LAYOUT_NO_LIMITS`, `Gravity.TOP|LEFT`, posición/tamaño = límites; máx. 6; clave = regla + id + límites redondeados a 16 px (reusar vista si la clave existe, mover con `updateViewLayout`); color por defecto `0xFF000000` o `$color`.
- [ ] **Step 2:** `clear()` al cambiar de paquete en primer plano, en `TYPE_WINDOW_STATE_CHANGED` de otra ventana, en `onInterrupt` y `onDestroy`.
- [ ] **Step 3:** Commit, push, Actions verde. Prueba manual (Review Focus 5): con una regla `hide` sobre un texto visible, hacer scroll (sigue), salir al inicio (desaparece), rotar pantalla (se recoloca o desaparece).
- [ ] **Step 4:** Commit `feat: acción hide con recuadros sobre el anuncio`.

### Task 9: Experimentales

**Files:**
- Create: `Experimental.java` (`static boolean on(Context)`, preferencia `"experimental"`), `Inspector.java`
- Modify: `filter/DnsLine.java`, `filter/DnsRules.java` (`$app=` y `/regex/`), `filter/DnsRulesTest.java`, `DnsFilterService.java`, `HideOverlay.java`, `SkipAdsService.java`, `MainActivity.java` + `activity_main.xml` (interruptor "Experimental" y botón "Capturar pantalla (inspector)")

**Interfaces:**
- Produces: `DnsRules.decide(name, qtype, app)` aplica reglas con `$app` solo si `app` coincide (null → no aplica); `DnsRules.setExperimental(boolean)`; `static void Inspector.dump(AccessibilityService s)` → `Download/skipads-arbol-<fecha>.json` vía `MediaStore.Downloads`.

- [ ] **Step 1: Tests (JVM):** `||t.com^$app=com.instagram.android` → `decide("t.com",1,"com.instagram.android") == NXDOMAIN`, con `"com.other"` o `null` → `PASS`; con `setExperimental(false)` → `PASS` siempre. `/^ads\d+\./` → bloquea `ads12.x.com` solo con experimental; la regla 201 se rechaza `"límite de 200 regex"`.
- [ ] **Step 2:** Falla → implementar → pasan.
- [ ] **Step 3:** `DnsFilterService`: con experimental, `app` = paquete de `getPackageManager().getNameForUid(connectivityManager.getConnectionOwnerUid(IPPROTO_UDP, local, remote))`; `-1` → null y se cuenta en `sUnattributed`.
- [ ] **Step 4:** `$color=auto` (experimental): `takeScreenshot(DEFAULT_DISPLAY, …)` como máximo una vez cada 2 s, color del píxel 4 px por encima del borde superior; sin permiso o error → negro.
- [ ] **Step 5:** Inspector: JSON `{cls,id,text,desc,extras,clickable,bounds,children}` del árbol completo (mismos límites), disparado desde el botón y desde una acción en la notificación del servicio.
- [ ] **Step 6:** Commit, push, Actions verde; prueba manual del inspector en Instagram. Commit `feat: opciones experimentales`.

### Task 10: Documentación, ejemplo y versión

**Files:**
- Create: `AppRules/filtros-ejemplo.txt` (una línea de cada tipo: DNS bloqueo, `@@`, `dnsrewrite`, `hide` nativo, traducción web, `:click()`, `*`/`~`)
- Modify: `README.md`, `RELEASE_NOTES.md` (sección "Listas de filtros" con la tabla de sintaxis), `app/build.gradle` (`versionName "1.0.7.0"`, `versionCode 100030000`), `.github/workflows/apk.yml` (adjuntar `filtros-ejemplo.txt` al release)

- [ ] **Step 1:** Test JVM `ejemploCargaSinRechazos`: `FilterList.parse` de `AppRules/filtros-ejemplo.txt` → `stats().rejected == 0`.
- [ ] **Step 2:** Escribir docs y ejemplo; tests pasan.
- [ ] **Step 3:** Commit, push, Actions verde. Commit `docs: listas de filtros y versión 1.0.7.0`.
