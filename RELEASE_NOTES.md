Fork de SkipAds con acciones para saltar anuncios de Reels en Facebook. Compilacion de depuracion, sin probar de forma amplia.

## Acciones
- `swipe` y `scroll`: saltan el anuncio al detectar la etiqueta, un solo salto por anuncio.
- `mute`: silencia mientras la etiqueta esta visible.
- `fade`: capa oscura breve durante el salto (`alpha`, `hold`, `out`).
- `click` y `back`: pulsar un boton o volver.

## Filtros avanzados
`match`, `field`, `node`, `clickable`, `x_min`, `x_max`, `y_min`, `y_max`, `unless` e `inside`.

## Tiempos
Aprende la duracion de la transicion (salida, asentamiento, gesto) y ajusta espera, reintento y fundido. Reinicio desde la app.

## Otros
- Activacion del servicio con Shizuku.
- Filtro DNS local (NXDOMAIN) con lista de dominios desde archivo o URL.

## Novedades 1.0.7.0: listas de filtros híbridas
- Una lista mezcla DNS (bloqueo, `@@`, `$important`, `$dnsrewrite`, hosts con IP) y reglas cosméticas para apps nativas (`paquete##selector`).
- Selectores sobre el árbol de accesibilidad con `:has`, `:not`, `:has-text`, `:upward`, `[link*=…]` y traducción de sintaxis web (`div:has(a[href*=…])`).
- Acción `hide`: recuadro opaco sobre el anuncio; forma corta `:click()`, `:hide()`…
- Resumen al importar con líneas rechazadas y su motivo.
- Experimental: color automático, DNS por app, regex DNS e inspector de pantalla.
- Ejemplo: `filtros-ejemplo.txt`. Detalles en el README.

## Instalacion
Instale `SkipAds-cr-*-debug.apk`, cargue `reglas-reels.json` con **Select rule config** y active el servicio de accesibilidad. El identificador es `com.vindroid.skipads.cr`, asi que se instala junto al original. Comprobacion de integridad en `SHA256.txt`.
