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

## Instalacion
Instale `SkipAds-cr-*-debug.apk`, cargue `reglas-reels.json` con **Select rule config** y active el servicio de accesibilidad. El identificador es `com.vindroid.skipads.cr`, asi que se instala junto al original. Comprobacion de integridad en `SHA256.txt`.
