# Control TV: diseño y roadmap

App Android para controlar por Wi-Fi cualquier Android TV / Google TV: botones, mouse, teclado y dictado.

## Objetivos

- Encontrar los televisores de la red y vincularlos con un código, sin conocimientos técnicos.
- Mover el puntero desde el celular, como un táctil.
- Escribir y dictar, también en apps con teclado propio (YouTube).
- Volumen, silencio, encendido, flechas, Inicio, Atrás y reproducción.
- En español, sin cuentas, sin anuncios y sin instalar una app en el TV.

**Fuera de alcance:** control fuera de casa, duplicar pantalla. Hoy solo funciona con Android TV / Google TV; LG, Samsung y VIDAA están en la fase 4.

## Cómo funciona

| Función | Vía | Requisito en el TV |
|---|---|---|
| Botones, volumen, texto | Android TV Remote v2 (TLS, puertos 6466 y 6467) | Ninguno: se vincula con un código |
| Mouse y teclado físico virtual | ADB (puerto 5555) + scrcpy-server (UHID) | Activar la depuración una vez |
| Hablarle a YouTube o al asistente | Android TV Remote v2: audio del micrófono, directo al TV | Que el televisor admita voz por este medio |
| Dictado | Reconocimiento de voz del celular; se envía como texto | Ninguno |

Si ADB está apagado, todo funciona menos el puntero; el táctil pasa a "deslizar para moverse".

### Alternativas descartadas

- **Mouse por Bluetooth:** segundo emparejamiento y no todos los celulares lo permiten. Queda como plan B.
- **App auxiliar en el TV:** hay que instalar y mantener dos apps, y el puntero sería simulado.

### Seguridad

- El certificado del TV se guarda al vincular; si cambia, la app no se conecta y pide vincular de nuevo.
- Las claves viven en el almacenamiento privado de la app, fuera de las copias de seguridad.
- ADB da mucho control sobre el TV: la app avisa que se use solo en la red de casa.

## Estructura

- `core/`: Kotlin puro (protocolos, ADB, mouse). Se prueba en la PC, sin celular.
- `app/`: interfaz con Jetpack Compose, búsqueda de televisores y dictado.

## Roadmap

### Fase 0: viabilidad
- [x] Mouse virtual visible en el Blaupunkt
- [x] Escribir en un campo normal, con ñ y tildes
- [x] Escribir en YouTube (ahí, sin ñ ni tildes)

### Fase 1: primera versión
Marcado = comprobado en el Blaupunkt o en el Xiaomi.
- [x] Ingreso manual de IP
- [x] Vinculación con código y reconexión automática
- [x] Volumen, escribir (con ñ y tildes) y borrar en campos normales
- [x] Diseño blanco y turquesa
- [ ] Búsqueda automática: hecha, falta probarla en un celular real
- [x] Táctil desde la app: puntero, clic, arrastrar y desplazar con dos dedos (Xiaomi)
- [x] Modo "deslizar" (TV simulado)
- [x] Conexión del mouse desde la app (Xiaomi)
- [x] Guía de 7 pasos para activar la depuración, con los nombres de menú de Android TV; falta seguirla completa en un televisor
- [ ] Dictado: hecho, falta probarlo en un celular real

- [x] Cambio entre Mouse y Deslizar (Google TV virtual)
- [x] Avisos visibles y nueva vinculación automática si el TV olvida el celular (TV simulado, `FakeTv`)
- [x] Hablarle a YouTube desde el micrófono del celular (TV real)
- [ ] Abrir apps y cambiar canales: hechos y probados con el TV simulado; falta confirmar cada botón en un TV real
- [x] Manual dentro de la app, con gestos animados
- [x] Manual en PDF (`docs/Manual-ControlTV.pdf`, se genera con `tools/manual/hacer.sh`)
- [x] Videos: anuncio, voz y tutorial (`videos/`, se generan con `tools/video/hacer.mjs`)

### Fase 2: más televisores
- [x] Varios celulares vinculados al mismo TV sin borrarse entre sí
- [x] Xiaomi MiTV-AFKR0: vínculo, volumen, texto, mouse y YouTube. El menú Configuración del TV ignora dónde apunta el mouse (abre lo resaltado); también pasa con el clic propio de Android
- [ ] "Depuración inalámbrica" con código, para los TV sin puerto 5555
- [ ] Mouse por Bluetooth como alternativa
- [ ] Pruebas en otras marcas

### Fase 3: publicación
- [x] Firma definitiva, ícono, ficha y política de privacidad (`docs/play/GUIA.md`)
- [ ] Publicar la política en una página web
- [ ] Google Play

### Fase 4: otras marcas
Diseño en `docs/superpowers/specs/2026-12-30-lg-samsung-design.md` y plan en `docs/superpowers/plans/2026-12-30-lg-samsung.md`.
- [x] LG (webOS) por Wi-Fi: botones, volumen, mouse, texto y apps (TV simulado, `FakeSmartTvs`)
- [x] Samsung (Tizen, 2016 o posterior) por Wi-Fi: botones, texto y apps (TV simulado, `FakeSmartTvs`)
- [x] VIDAA (Hisense y algunos Riviera) por Wi-Fi, modelos sin código: botones, volumen y apps (TV simulado, `FakeVidaa`)
- [ ] VIDAA nuevos, que piden código y un certificado de Hisense: falta aclarar si se puede usar
- [ ] Comprobar VIDAA y un Riviera con Google TV en televisores reales
- [ ] Comprobar LG y Samsung en televisores reales antes de anunciarlos
- [x] Infrarrojo, solo para televisores y en celulares con emisor: marcas, prueba de señales, archivos `.ir` (emisor simulado). Diseño en `docs/superpowers/specs/2026-12-30-infrarrojo-tv-design.md`
- [ ] Comprobar el infrarrojo con un celular y televisores reales, empezando por Indurama y Riviera
