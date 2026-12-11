# SkipAds

android skip ads

Modified version (2026-12-05): Spanish/English keywords, retry and rule loading fixes, `cover`, `mute` and `swipe` actions, Shizuku activation, `scroll` action.

# How to use

1. Get accessibility permissions.  
   Each brand of mobile phone entrance has a slight difference, please find yourself.
2. Load the configuration file.  
   You can put the file(*.json) in the /sdcard root directory.

## Listas de filtros (DNS + cosmética)

Una sola lista de texto (botón **Lista DNS**, por archivo o URL) mezcla reglas DNS y reglas cosméticas para apps. Al importar se muestra un resumen y las líneas rechazadas con su motivo. Ejemplo completo: `AppRules/filtros-ejemplo.txt`.

### DNS (filtro VPN local)

| Sintaxis | Efecto |
| :-- | :-- |
| `\|\|d.com^`, `d.com`, `0.0.0.0 d.com` | NXDOMAIN para el dominio y subdominios |
| `@@\|\|d.com^` | Excepción (gana sobre bloqueo y reescritura) |
| `\|\|d.com^$important` | Gana sobre `@@` |
| `\|\|d.com^$dnsrewrite=1.2.3.4` / `=::1` | Responde con esa IP (A / AAAA) |
| `\|\|d.com^$dnsrewrite=NOERROR;CNAME;otro.com` | Responde con las IP de `otro.com` |
| `\|\|d.com^$dnsrewrite=REFUSED` | Responde con ese código |
| `1.2.3.4 d.com` (hosts) | Igual que `dnsrewrite=1.2.3.4` |

Las reglas con ruta (`||d.com/ads^`) se rechazan: el DNS solo ve el dominio y bloquear el dominio entero rompería la app.

### Cosmética para apps nativas

`destino##selector[$modificadores]`

- **destino**: paquete (`com.instagram.android`), dominio conocido (`instagram.com`, `facebook.com`, `youtube.com`, `tiktok.com`, `x.com`, `threads.net`), `*` (todas las apps gestionadas) y `~paquete` para excluir.
- **selector** (sobre el árbol de accesibilidad):

| Pieza | Significado |
| :-- | :-- |
| `node`, `*`, `Button`, `FrameLayout` | Cualquier nodo / clase Android que contiene ese nombre |
| `[text…]`, `[desc…]`, `[id…]`, `[cls…]` | Texto, descripción, id de vista, clase |
| `[link…]` | "href nativo": texto, descripción, id, hint, tooltip y extras |
| `=`, `*=`, `^=`, `$=`, `~=/regex/i` | Igual, contiene, empieza, termina, regex (`i` para ignorar mayúsculas; otras banderas se rechazan) |
| `:has(sel)`, `:not(sel)`, `:has-text(t)` | Descendiente, negación, texto en el subárbol |
| `:upward(n)`, `:upward(sel)` | Aplicar al ancestro |
| ` ` y `>` | Descendiente / hijo directo |

- **acción**: `$action=hide|swipe|scroll|click|back|mute|fade` o forma corta `:click()`, `:hide()`… Por defecto `hide`: un recuadro opaco sobre el anuncio (`$color=#RRGGBB`).
- **Sintaxis web**: `div`, `span`… = cualquier nodo; `a`/`button` = pulsable; `aria-label`/`title`/`alt` → desc; `class`/`id`/`data-testid` → id; `href` → link. Las apps nativas casi nunca exponen enlaces, por eso el resumen cuenta aparte las reglas web ("puede no tener efecto en la app").
- **No soportado** (rechazado con motivo): scriptlets (`#%#`, `+js()`), inyección CSS (`#$#`), filtrado HTML (`$$`), `+`/`~`, `:nth-*`, listas con coma.
- Excepción: `destino#@#selector`.

### Experimental (interruptor en la app)

- `$color=auto`: el recuadro toma el color del fondo (captura de pantalla, Android 11+).
- `||d.com^$app=com.paquete`: bloqueo DNS solo para esa app (si no se puede atribuir la consulta, no se aplica).
- `/regex/`: regla DNS por expresión regular (máx. 200).
- **Inspector**: guarda en Descargas el árbol de accesibilidad de la pantalla para escribir selectores.

### Diagnóstico local de accesibilidad

- **Registro de diagnóstico local**: captura durante un máximo de 10 minutos el árbol visible de un paquete indicado por el usuario, con hasta 300 muestras y 2 MB. Solo guarda etiquetas que coinciden con términos publicitarios reconocidos; omite texto general, extras y capturas de pantalla. El registro queda en el almacenamiento privado excluido de copias de seguridad y solo se exporta al detener la sesión.

# Rule config

| Name         | Type      | Description                                        |
| :------------- | :---------- | :--------------------------------------------------- |
| package      | String    | `*Required*` package name                          |
| rule         | String    | `*Required*` value:`default`, `custom`             |
| custom_rules | JSONArray | when rule is`custom` need this, see `custom rules` |

`custom_rules`

| Name    | Type   | Description                                                              |
| :-------- | :------- | :------------------------------------------------------------------------- |
| keyword | String | `*Optional*` triggered keyword, default value:`跳过`                     |
| class   | String | `*Optional*` the class name of the triggered                             |
| action  | String | `*Optional*` value:`click`, `back`, default value: `click`, see `action` |

`AppRules/apps_comunes_es.json` configura YouTube, Instagram, Vivaldi y Google Discover con reglas predeterminadas, y añade reglas experimentales de Facebook para etiquetas exactas «Publicidad», «Patrocinado» y «Sponsored». En Facebook intenta avanzar el contenido, silenciarlo y mostrar un fundido breve; no oculta ni bloquea el anuncio. Verifica las etiquetas en tu versión antes de usarlo, ya que el árbol de accesibilidad y los paquetes pueden variar.

`action`

| Name  | Description           |
| :------ | :---------------------- |
| click | click the view        |
| back  | click the back button |

```json
[
{"package": "com.test.app1", "rule": "default"},
{"package": "com.test.app2", "rule": "custom", "custom_rules":[
    {"keyword": "以后再说", "class": "com.test.app2.MainActivity", "action": "click"},
    {"keyword": "马上更新", "action": "back"}
]}
]
```
