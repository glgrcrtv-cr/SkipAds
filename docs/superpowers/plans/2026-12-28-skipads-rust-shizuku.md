# SkipAds: daemon Rust bajo Shizuku Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Daemon Rust que, bajo Shizuku (uid 2000), salta anuncios en Facebook, Instagram, YouTube y Google Discover usando `uiautomator dump` + `input tap`, con reglas JSON que aceptan regex.

**Architecture:** Crate Rust independiente en `daemon/` dentro del repo. Lógica pura (reglas, parseo XML, matcher, decisión de sondeo) testeable en host sin dispositivo. Una capa de adaptador de shell (trait `Shell`) ejecuta `rish`, `uiautomator`, `input` y `dumpsys` en el teléfono; los tests usan un fake. El binario principal une todo en un bucle con intervalo adaptativo.

**Tech Stack:** Rust (edición 2021), crates `serde`, `serde_json`, `regex`, `quick-xml`, `thiserror`. Compilación cruzada `aarch64-linux-android` con `cargo-ndk`. Ejecución en Termux vía `rish`.

**Spec:** `docs/superpowers/specs/2026-12-28-skipads-rust-shizuku-design.md`

## Global Constraints

- Android: Honor X7, MagicOS 7.1 (Android 13), arm64.
- Sin permiso INTERNET en el flujo del daemon; sin dependencias de red en runtime.
- Sin dependencia del servicio Accessibility.
- Apps probadas: `com.facebook.katana`, `com.instagram.android`, `com.google.android.youtube`, `com.google.android.googlequicksearchbox` (Discover; paquete por verificar en dispositivo).
- Clave de regla por defecto: `跳过` (regex literal).
- Log en `/data/local/tmp/skipads.log`, rotación al superar 512 KiB.
- Intervalo de sondeo: 500 ms con app gestionada en primer plano; 2000 ms en otro caso.
- Dump UI en `/data/local/tmp/skipads_dump.xml`.

## Review Focus

1. Regex inválida en una regla: el daemon no debe caer; se registra error y la regla se omite. Test en Task 2.
2. Dump XML malformado o vacío (pantalla de bloqueo, app en transición): no debe tocar nada ni fallar. Test en Task 3.
3. Nodo sin `bounds` o con `bounds` degenerado (ancho o alto 0): no genera tap. Test en Task 4.
4. Coincidencia en nodo no clicable o fuera de pantalla: no genera tap sobre texto que no es anuncio por error de regex amplia. Test en Task 4.
5. Dump fallido (rish sin permiso, Shizuku caído): el bucle sigue, reintenta con backoff y no spamea el log. Test en Task 5.

---

### Task 1: Crate y modelo de reglas

**Files:**
- Create: `daemon/Cargo.toml`
- Create: `daemon/src/lib.rs`
- Create: `daemon/src/rules.rs`
- Test: `daemon/tests/rules_test.rs`

**Interfaces:**
- Consumes: nada.
- Produces:
  - `pub enum Action { Click, Back }`
  - `pub enum MatchField { Text, ContentDesc, ResourceId }`
  - `pub struct CompiledRule { pub class: Option<String>, pub pattern: regex::Regex, pub field: MatchField, pub action: Action }`
  - `pub struct PackageRules { pub package: String, pub rules: Vec<CompiledRule> }`
  - `pub fn load_rules(json: &str) -> (Vec<PackageRules>, Vec<RuleError>)`
  - `pub struct RuleError { pub package: String, pub index: usize, pub reason: String }`

- [ ] **Step 1: Escribir tests que fallan**

```rust
// daemon/tests/rules_test.rs
use skipads_daemon::rules::{load_rules, Action, MatchField};

#[test]
fn carga_regla_default_con_clave_por_defecto() {
    let (pkgs, errs) = load_rules(r#"[{"package":"com.a","rule":"default"}]"#);
    assert!(errs.is_empty());
    assert_eq!(pkgs[0].package, "com.a");
    assert_eq!(pkgs[0].rules[0].pattern.as_str(), "跳过");
    assert_eq!(pkgs[0].rules[0].action, Action::Click);
    assert_eq!(pkgs[0].rules[0].field, MatchField::Text);
}

#[test]
fn keyword_es_regex_y_match_default_text() {
    let json = r#"[{"package":"com.a","rule":"custom","custom_rules":[
        {"keyword":"^Omitir$","action":"click"}]}]"#;
    let (pkgs, errs) = load_rules(json);
    assert!(errs.is_empty());
    assert!(pkgs[0].rules[0].pattern.is_match("Omitir"));
    assert!(!pkgs[0].rules[0].pattern.is_match("Omitir ahora"));
}

#[test]
fn regex_invalida_se_reporta_y_no_tumba_la_carga() {
    let json = r#"[{"package":"com.a","rule":"custom","custom_rules":[
        {"keyword":"(abierto"},
        {"keyword":"ok"}]}]"#;
    let (pkgs, errs) = load_rules(json);
    assert_eq!(errs.len(), 1);
    assert_eq!(errs[0].package, "com.a");
    assert_eq!(errs[0].index, 0);
    assert_eq!(pkgs[0].rules.len(), 1);
}

#[test]
fn match_content_desc_y_resource_id() {
    let json = r#"[{"package":"com.a","rule":"custom","custom_rules":[
        {"keyword":"Patrocinado","match":"content-desc"},
        {"keyword":"ad_.*","match":"resource-id","action":"back"}]}]"#;
    let (pkgs, _) = load_rules(json);
    assert_eq!(pkgs[0].rules[0].field, MatchField::ContentDesc);
    assert_eq!(pkgs[0].rules[1].field, MatchField::ResourceId);
    assert_eq!(pkgs[0].rules[1].action, Action::Back);
}

#[test]
fn class_opcional_se_conserva() {
    let json = r#"[{"package":"com.a","rule":"custom","custom_rules":[
        {"keyword":"x","class":"com.a.MainActivity"}]}]"#;
    let (pkgs, _) = load_rules(json);
    assert_eq!(pkgs[0].rules[0].class.as_deref(), Some("com.a.MainActivity"));
}
```

- [ ] **Step 2: Ejecutar y confirmar fallo**

Run: `cd daemon && cargo test --test rules_test`
Expected: FAIL, módulo `rules` no existe.

- [ ] **Step 3: Implementar `rules.rs` y `lib.rs`**

Parsear con `serde_json::Value` (no derive estricto) para aceptar el JSON existente. `keyword` por defecto `跳过`; `action` por defecto `click`; `match` por defecto `text`; compilar con `regex::Regex::new`. Errores de regex van a `RuleError`, no a `panic`.

- [ ] **Step 4: Ejecutar y confirmar que pasa**

Run: `cd daemon && cargo test --test rules_test`
Expected: PASS, 5 tests.

- [ ] **Step 5: Commit**

```bash
git add daemon/Cargo.toml daemon/src daemon/tests/rules_test.rs
git commit -m "add rule model with regex keywords"
```

---

### Task 2: Parseo del dump de uiautomator

**Files:**
- Create: `daemon/src/dump.rs`
- Modify: `daemon/src/lib.rs` (añadir `pub mod dump;`)
- Test: `daemon/tests/dump_test.rs`

**Interfaces:**
- Consumes: nada de Task 1.
- Produces:
  - `pub struct Node { pub text: String, pub content_desc: String, pub resource_id: String, pub class: String, pub clickable: bool, pub bounds: Option<Rect> }`
  - `pub struct Rect { pub left: i32, pub top: i32, pub right: i32, pub bottom: i32 }` con `fn center(&self) -> (i32, i32)` y `fn is_valid(&self) -> bool` (ancho y alto > 0)
  - `pub fn parse_dump(xml: &str) -> Vec<Node>` (XML vacío o malformado devuelve `vec![]`, nunca `panic`)

- [ ] **Step 1: Escribir tests que fallan**

```rust
// daemon/tests/dump_test.rs
use skipads_daemon::dump::{parse_dump, Rect};

const XML: &str = r#"<?xml version='1.0'?><hierarchy>
<node text="Omitir" content-desc="" resource-id="com.a:id/skip" class="android.widget.Button"
      clickable="true" bounds="[100,200][300,400]"/>
<node text="" content-desc="Patrocinado" resource-id="" class="android.view.View"
      clickable="false" bounds="[0,0][0,0]"/>
</hierarchy>"#;

#[test]
fn parsea_nodos_con_atributos() {
    let nodes = parse_dump(XML);
    assert_eq!(nodes.len(), 2);
    assert_eq!(nodes[0].text, "Omitir");
    assert_eq!(nodes[0].resource_id, "com.a:id/skip");
    assert!(nodes[0].clickable);
    assert_eq!(nodes[0].bounds.unwrap().center(), (200, 300));
}

#[test]
fn bounds_degenerado_no_es_valido() {
    let nodes = parse_dump(XML);
    assert!(!nodes[1].bounds.unwrap().is_valid());
}

#[test]
fn xml_vacio_o_roto_devuelve_vacio() {
    assert!(parse_dump("").is_empty());
    assert!(parse_dump("<hierarchy><node text=\"x\"").is_empty());
}
```

- [ ] **Step 2: Ejecutar y confirmar fallo**

Run: `cd daemon && cargo test --test dump_test`
Expected: FAIL, módulo `dump` no existe.

- [ ] **Step 3: Implementar `dump.rs`**

Usar `quick_xml::Reader` en modo eventos, leer atributos de cada `<node>`. Si hay error de lectura, devolver lo acumulado hasta ahí o `vec![]` si el error ocurre antes del primer nodo. Parsear `bounds` con regex `\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]`.

- [ ] **Step 4: Ejecutar y confirmar que pasa**

Run: `cd daemon && cargo test --test dump_test`
Expected: PASS, 3 tests.

- [ ] **Step 5: Commit**

```bash
git add daemon/src/dump.rs daemon/src/lib.rs daemon/tests/dump_test.rs
git commit -m "parse uiautomator dump into nodes"
```

---

### Task 3: Matcher que decide la acción

**Files:**
- Create: `daemon/src/matcher.rs`
- Modify: `daemon/src/lib.rs` (añadir `pub mod matcher;`)
- Test: `daemon/tests/matcher_test.rs`

**Interfaces:**
- Consumes: `PackageRules`, `CompiledRule`, `MatchField`, `Action` (Task 1); `Node`, `Rect` (Task 2).
- Produces:
  - `pub enum Decision { Tap { x: i32, y: i32 }, Back, None }`
  - `pub fn decide(rules: &PackageRules, class: &str, nodes: &[Node]) -> Decision`

Reglas de `decide`:
- Solo considera reglas cuyo `class` sea `None` o igual a `class`.
- El campo comparado es `text`, `content_desc` o `resource_id` según `field`.
- Un nodo solo cuenta si `bounds` es válido. Para `Click` además exige `clickable == true`.
- Primera coincidencia en orden de reglas, luego de nodos. Para `Back` no se necesita `bounds`.

- [ ] **Step 1: Escribir tests que fallan**

Cubrir: tap en centro del nodo clicable que coincide; `Back` sin importar bounds; nodo no clicable no genera tap; nodo con bounds inválido no genera tap; clase distinta no coincide; sin coincidencias devuelve `None`.

```rust
// daemon/tests/matcher_test.rs (esqueleto, completar con builders de Node y PackageRules)
#[test]
fn tap_en_centro_del_primer_nodo_clicable_que_coincide() { /* assert_eq!(decide(..), Decision::Tap { x: 200, y: 300 }) */ }

#[test]
fn nodo_no_clicable_no_genera_tap() { /* assert_eq!(decide(..), Decision::None) */ }

#[test]
fn bounds_invalidos_no_generan_tap() { /* assert_eq!(decide(..), Decision::None) */ }
```

Escribir los tres tests completos con los builders de `Node` y `PackageRules` construidos en el propio archivo de test. Los valores de `bounds` son `[100,200][300,400]`, centro `(200,300)`.

- [ ] **Step 2: Ejecutar y confirmar fallo**

Run: `cd daemon && cargo test --test matcher_test`
Expected: FAIL, módulo `matcher` no existe.

- [ ] **Step 3: Implementar `matcher.rs`**

Recorrer reglas y, para cada una, recorrer nodos. Seleccionar el campo con `match`. Aplicar las reglas de arriba.

- [ ] **Step 4: Ejecutar y confirmar que pasa**

Run: `cd daemon && cargo test --test matcher_test`
Expected: PASS, todos los tests.

- [ ] **Step 5: Commit**

```bash
git add daemon/src/matcher.rs daemon/src/lib.rs daemon/tests/matcher_test.rs
git commit -m "decide tap or back from rules and nodes"
```

---

### Task 4: Adaptador de shell y bucle del daemon

**Files:**
- Create: `daemon/src/shell.rs`
- Create: `daemon/src/daemon.rs`
- Create: `daemon/src/main.rs`
- Modify: `daemon/src/lib.rs` (añadir `pub mod shell; pub mod daemon;`)
- Test: `daemon/tests/daemon_test.rs`

**Interfaces:**
- Consumes: todo lo anterior.
- Produces:
  - `pub trait Shell { fn foreground_package(&self) -> Result<String, ShellError>; fn dump_ui(&self) -> Result<String, ShellError>; fn tap(&self, x: i32, y: i32) -> Result<(), ShellError>; fn back(&self) -> Result<(), ShellError>; }`
  - `pub struct RishShell;` implementa `Shell` ejecutando `rish -c "..."` (`dumpsys window | grep mCurrentFocus`, `uiautomator dump /data/local/tmp/skipads_dump.xml` + `cat` del archivo, `input tap x y`, `input keyevent 4`).
  - `pub fn step(shell: &dyn Shell, rules: &[PackageRules], backoff: &mut Backoff) -> Duration` ejecuta un ciclo y devuelve el siguiente intervalo.
  - `pub struct Backoff` con `fn on_error(&mut self) -> Duration` (duplica hasta 30 s) y `fn on_ok(&mut self)`.

- [ ] **Step 1: Escribir tests que fallan**

Con un `FakeShell` en el test:
- Paquete gestionado en primer plano con botón coincidente: `step` llama a `tap` con el centro correcto y devuelve 500 ms.
- Paquete no gestionado: no llama `dump_ui`; devuelve 2000 ms.
- `dump_ui` falla: `step` no hace `tap`, devuelve intervalo de backoff (1 s, luego 2 s).
- Dump vacío: no hace `tap`.

- [ ] **Step 2: Ejecutar y confirmar fallo**

Run: `cd daemon && cargo test --test daemon_test`
Expected: FAIL, módulo `daemon` no existe.

- [ ] **Step 3: Implementar `shell.rs`, `daemon.rs`, `main.rs`**

`main.rs`: leer reglas desde `/sdcard/app_rules.json` (o ruta por argumento), registrar `RuleError` en el log, bucle infinito con `thread::sleep(step(...))`. Log con rotación a 512 KiB en `/data/local/tmp/skipads.log`. `RishShell` usa `std::process::Command`; no usa red.

- [ ] **Step 4: Ejecutar y confirmar que pasa**

Run: `cd daemon && cargo test`
Expected: PASS, suite completa (Tasks 1 a 4).

- [ ] **Step 5: Commit**

```bash
git add daemon/src/shell.rs daemon/src/daemon.rs daemon/src/main.rs daemon/src/lib.rs daemon/tests/daemon_test.rs
git commit -m "add shell adapter and polling loop"
```

---

### Task 5: Compilación cruzada y despliegue en Termux

**Files:**
- Create: `daemon/scripts/build-android.sh`
- Create: `daemon/scripts/deploy.sh`

**Interfaces:**
- Consumes: binario `skipads-daemon` (Task 4).
- Produces: `target/aarch64-linux-android/release/skipads-daemon` y copia en `~/bin/skipads-daemon` del teléfono.

- [ ] **Step 1: Escribir `build-android.sh`**

```bash
#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
cargo ndk -t arm64-v8a build --release
```

- [ ] **Step 2: Ejecutar y confirmar binario**

Run: `bash daemon/scripts/build-android.sh && file daemon/target/aarch64-linux-android/release/skipads-daemon`
Expected: salida que contenga `ELF 64-bit LSB ... ARM aarch64`.

- [ ] **Step 3: Escribir `deploy.sh`**

Copiar el binario al teléfono vía `adb push` a `/data/local/tmp/` y `chmod 755`. Mismo patrón que `ig_tuner_v1_install.sh` del proyecto social-tuner.

- [ ] **Step 4: Ejecutar y confirmar**

Run: `bash daemon/scripts/deploy.sh && adb shell ls -l /data/local/tmp/skipads-daemon`
Expected: archivo presente con permisos `-rwxr-xr-x`.

- [ ] **Step 5: Commit**

```bash
git add daemon/scripts/build-android.sh daemon/scripts/deploy.sh
git commit -m "add android build and deploy scripts"
```

---

### Task 6: Verificación en dispositivo (Facebook, Instagram, YouTube, Google Discover)

**Files:**
- Create: `daemon/rules/app_rules_cr.json` (reglas iniciales para las cuatro apps)
- Create: `docs/superpowers/notes/2026-12-28-device-verification.md` (resultados)

**Interfaces:**
- Consumes: todo lo anterior.
- Produces: reglas verificadas y notas de falsos positivos y latencia.

- [ ] **Step 1: Obtener `resource-id` y `content-desc` reales**

Run: `adb shell "rish -c 'uiautomator dump /data/local/tmp/d.xml && cat /data/local/tmp/d.xml'"` con cada app abierta en un anuncio.
Expected: XML con los nodos del anuncio; anotar `text`, `content-desc` y `resource-id` de cada uno.

- [ ] **Step 2: Escribir reglas iniciales en `app_rules_cr.json`**

Una entrada por app, usando el mismo formato que el spec. Confirmar que cada regex compila con `cargo test` (Task 1 expone `load_rules`).

- [ ] **Step 3: Ejecutar daemon en dispositivo y registrar resultados**

Run: `adb shell "rish -c '/data/local/tmp/skipads-daemon /sdcard/app_rules_cr.json'"`
Expected: en cada app, el anuncio se salta sin tocar elementos que no son anuncio. Registrar latencia y falsos positivos en `device-verification.md`.

- [ ] **Step 4: Ajustar reglas y repetir hasta cumplir Review Focus**

Expected: ningún falso positivo en las cuatro apps durante 15 minutos de uso.

- [ ] **Step 5: Commit**

```bash
git add daemon/rules/app_rules_cr.json docs/superpowers/notes/2026-12-28-device-verification.md
git commit -m "add verified rules for four target apps"
```

---

## Self-review (hecho)

- Cobertura del spec: Task 1 (reglas regex), Task 2 (dump), Task 3 (decisión), Task 4 (Shizuku y bucle, intervalos y backoff), Task 5 (build y despliegue), Task 6 (Facebook, Instagram, YouTube, Google Discover). Log y rotación en Task 4. Lista avanzada por regex en Task 1 y 6.
- Review Focus: cada línea tiene test en la tarea dueña (Tasks 1, 2, 3, 4).
- Consistencia de tipos: `Rect::center`, `Decision`, `PackageRules` usados con los mismos nombres en todas las tareas.
- Pendiente para el constructor: confirmar `uiautomator dump` en MagicOS 7.1 y `FLAG_SECURE` en las cuatro apps (Task 6).

Plan completo guardado en `docs/superpowers/plans/2026-12-28-skipads-rust-shizuku.md`. ¿Revisas el plan y eliges ejecución: **Subagent-driven** (un subagente por tarea con revisión entre tareas, más lento y más costoso) o **Native** (yo implemento todas las tareas en esta sesión, más rápido y barato, con una revisión final)? Recomiendo **Native**, porque las tareas dependen de interfaces ya fijadas en el plan y el costo de un error se limita a un daemon personal.
