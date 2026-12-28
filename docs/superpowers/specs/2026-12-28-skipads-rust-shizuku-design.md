# SkipAds: daemon Rust bajo Shizuku (diseño)

Fecha: 2026-12-28
Estado: aprobado en la conversación (enfoque B)

## Intención

Saltar anuncios en el Honor X7 (MagicOS 7.1, Android 13) sin depender del servicio de Accessibility. El daemon corre con privilegios de shell (uid 2000) vía Shizuku/rish, lee la UI con `uiautomator dump` y toca con `input`.

## Objetivos

- Probar y garantizar en: Facebook (`com.facebook.katana`), Instagram (`com.instagram.android`), YouTube (`com.google.android.youtube`), Google Discover (dentro de la app de Google, `com.google.android.googlequicksearchbox`, paquete por verificar en el teléfono).
- Resto de apps: cubiertas por listas de bloqueo avanzadas con regex (no se prueban una por una).
- Reglas con regex sobre texto, content-desc y resource-id.
- Daemon en Rust, compilado para `aarch64-linux-android`, corriendo en Termux.

## No objetivos

- No hay app ni UI nueva. Se conserva la app Java solo como referencia.
- No se distribuye por Play Store.
- No se garantiza cobertura de apps fuera de las cuatro probadas.

## Anti-objetivos

- No depender del servicio Accessibility.
- No usar red (sin permiso INTERNET en el flujo del daemon).
- No tocar elementos que no sean anuncios (falsos positivos peores que anuncio visible).

## Restricciones

- Shizuku y rish activos; el daemon no arranca sin ellos.
- `uiautomator dump` es lento (aprox. 0.3 a 1 s) y no ve ventanas con FLAG_SECURE.
- Termux, Termux:Boot y tmux ya instalados en el teléfono.

## Enfoque elegido: B

Bucle del daemon:
1. Leer la app en primer plano (`dumpsys window` → `mCurrentFocus`).
2. Si el paquete está en la lista gestionada, hacer `uiautomator dump` a `/data/local/tmp/`.
3. Parsear el XML (crate `quick-xml`).
4. Evaluar reglas del paquete con `regex`.
5. Si hay coincidencia: tap en el centro de `bounds` con `input tap x y`, o `input keyevent 4` para `back`.
6. Si el paquete no está gestionado, dormir más tiempo.

Enfoques descartados: A (JNI dentro de la app Java) porque no usa Shizuku; C (híbrido) porque suma dos piezas a sincronizar sin ventaja clara para cuatro apps.

## Formato de reglas

Extiende el JSON actual de `app_rules.json`, sin romper compatibilidad:

```json
[
  {"package": "com.facebook.katana", "rule": "custom", "custom_rules": [
    {"keyword": "^Omitir$", "action": "click"},
    {"keyword": "Patrocinado|Sponsored", "action": "click", "match": "content-desc"}
  ]}
]
```

- `keyword` pasa a ser regex (compilado una vez al cargar).
- `match` opcional: `text` (por defecto), `content-desc`, `resource-id`.
- `class` opcional, igual que hoy.
- `action`: `click` o `back`.
- Regla `default` mantiene `跳过` como regex literal.

## Decisiones tomadas por mí (revisables)

- Intervalo de sondeo: 500 ms cuando la app gestionada está en primer plano, 2 s en otro caso.
- Log en `/data/local/tmp/skipads.log`, rotación simple por tamaño.
- Arranque: vía `rish` desde Termux; Termux:Boot queda para después.

## Lo que queda para el constructor

- Confirmar que `uiautomator dump` funciona en MagicOS 7.1 sin root.
- Obtener `resource-id` y `content-desc` reales de Facebook, Instagram, YouTube y Google Discover en el teléfono.
- Pruebas en dispositivo: falsos positivos, latencia real, comportamiento con FLAG_SECURE.
