# SkipAds APK con daemon Rust integrado (diseño)

Fecha: 2026-12-28
Estado: enfoque B aprobado por el usuario ("si el binario se puede agregar al apk, perfecto")

## Intención

La APK SkipAds incluye el daemon Rust y lo arranca con Shizuku como uid 2000, sin servicio Accessibility en el flujo nuevo. Objetivo: saltar anuncios en Facebook, Instagram, YouTube y Google Discover, más listas regex.

## Enfoque B

- El binario compilado en CI se copia a `app/src/main/jniLibs/arm64-v8a/libskipads_daemon.so`.
- `packaging.jniLibs.useLegacyPackaging = true` para que Android lo extraiga a `nativeLibraryDir` como archivo ejecutable.
- La app arranca `<nativeLibraryDir>/libskipads_daemon.so /sdcard/app_rules.json` con `Shizuku.newProcess` (shell, uid 2000).
- Detener: la app ejecuta `pkill -f libskipads_daemon` con Shizuku.
- Reglas: la app copia `AppRules/app_rules.json` (preset del repo, en `assets/`) a `/sdcard/app_rules.json` si no existe. Usa `MANAGE_EXTERNAL_STORAGE` ya declarado.

## Objetivos

- Botón Iniciar/Detener y estado en `MainActivity`.
- Pedir permiso de Shizuku al iniciar, si no está concedido.
- CI compila Rust, copia el `.so`, compila la APK debug y la publica como artefacto y como prerelease.

## No objetivos

- No se borra ni se modifica el servicio Accessibility existente (`SkipAdsService.java`); queda sin cambios y sin usarse en el flujo nuevo.
- No se rediseña la UI más allá de los botones nuevos.
- No se publica en Play Store.

## Restricciones

- Solo arm64-v8a (Honor X7).
- minSdk 29, targetSdk 36.
- Shizuku debe estar activo en el teléfono.

## Riesgos (no verificables aquí)

- El shell (uid 2000) debe poder ejecutar el `.so` desde `nativeLibraryDir`. Verificar en el teléfono.
- La API de Shizuku `newProcess` puede requerir reflexión según la versión de `dev.rikka.shizuku:api`. Verificar al compilar.

## Decisiones tomadas por mí (revisables)

- Versión de Shizuku API: `13.1.5` (`api` y `provider`).
- Arranque automático al abrir la app: no; solo con el botón.
- Log: el daemon escribe en `/data/local/tmp/skipads.log` (sin cambios).

## Lo que queda para el constructor

- Confirmar `newProcess` en la versión elegida.
- Confirmar ejecución del `.so` desde el shell en el teléfono.
