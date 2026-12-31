# Control TV: diseño y roadmap

App Android para controlar por Wi-Fi cualquier Android TV / Google TV: botones, mouse, teclado y dictado.

## Objetivos

- Encontrar los televisores de la red y vincularlos con un código, sin conocimientos técnicos.
- Mover el puntero desde el celular, como un táctil.
- Escribir y dictar, también en apps con teclado propio (YouTube).
- Volumen, silencio, encendido, flechas, Inicio, Atrás y reproducción.
- En español, sin cuentas, sin anuncios y sin instalar una app en el TV.

**Fuera de alcance:** control fuera de casa, duplicar pantalla. Lo comprobado por Wi-Fi es Android TV / Google TV; LG, Samsung, VIDAA e infrarrojo están en la fase 4.

## Cómo funciona

| Función | Vía | Requisito en el TV |
|---|---|---|
| Botones, volumen, texto | Android TV Remote v2 (TLS, puertos 6466 y 6467) | Ninguno: se vincula con un código |
| Mouse y teclado físico virtual | ADB (puerto 5555) + scrcpy-server (UHID) | Activar la depuración una vez |
| Hablarle a YouTube o al asistente | Android TV Remote v2: audio del micrófono, directo al TV | Que el televisor admita voz por este medio |
| Dictado | Reconocimiento de voz del celular; se envía como texto | Ninguno |

Si ADB está apagado, todo funciona menos el puntero; el táctil pasa a "deslizar para moverse".

### Alternativas descartadas

- **Mouse por Bluetooth como vía principal:** segundo emparejamiento y no todos los celulares lo permiten. Desde la 1.7.0 existe como control aparte, para usar sin Wi-Fi.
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
- [x] Manual en PDF (`docs/Manual-ControlTV.pdf` y `docs/Guia-Infrarrojo.pdf`, se generan con `tools/manual/hacer.sh`)
- [x] Videos: anuncio, voz y tutorial (`videos/`, se generan con `tools/video/hacer.mjs`)

### Fase 2: más televisores
- [x] Varios celulares vinculados al mismo TV sin borrarse entre sí
- [x] Xiaomi MiTV-AFKR0: vínculo, volumen, texto, mouse y YouTube. El menú Configuración del TV ignora dónde apunta el mouse (abre lo resaltado); también pasa con el clic propio de Android
- [ ] "Depuración inalámbrica" con código, para los TV sin puerto 5555
- [x] Mouse por Bluetooth como alternativa (1.7.0, falta un televisor real)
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
- [x] Infrarrojo en televisores reales: LG y Riviera (en el Riviera hubo que corregir OK con «Arreglar un botón»)
- [ ] Infrarrojo en Indurama
- [ ] Riviera con Android TV: anotar modelo y qué señal de OK sirvió, para ponerla primero

### Fase 5: que cualquiera pueda usarlo (1.6.0)
- [x] Mouse: la app revisa primero si la depuración ya está encendida y solo entonces muestra la guía de 7 pasos (TV simulado)
- [x] Permiso del mouse con flechas en la misma pantalla. Sale solo en la pestaña Táctil; si nadie acepta en 2 minutos, se pide otra vez con un toque (TV simulado)
- [ ] Repetir ese permiso en un televisor real
- [x] Infrarrojo: ayuda dentro de la prueba, y seguir otro día donde se dejó
- [x] Guía de infrarrojo en PDF (`docs/Guia-Infrarrojo.pdf`), capítulo en el manual y video (`videos/ControlTV-infrarrojo.mp4`)

### Fase 6: sin Wi-Fi y sin el control original (1.7.0)
- [x] El celular como control Bluetooth: botones, mouse, teclado y números (televisor simulado; el registro como control, comprobado en Android 16)
- [ ] Probarlo en el Blaupunkt 32TBKGHD y anotar si hay que aceptar algo en la tele
- [ ] Ver si enciende el televisor apagado
- [x] Búsqueda infrarroja automática (1.8.0): el celular envía y el televisor confirma por Wi-Fi, con el mismo permiso del mouse. Prueba 4.182 señales en unos 10 minutos, incluidas las 256 direcciones NEC de 8 bits; la búsqueda larga cubre las de 16 bits en unas horas (televisor simulado)
- [x] Correrla en el Blaupunkt 32TBKGHD: apareció `NECext 404 ea15` (dirección 0404), que no está en el banco. Obedece flechas, Inicio y números por infrarrojo
- [x] 1.8.1: completar un control a medias aunque la tele se apague en la búsqueda, y compartirlo como archivo `.ir`
- [x] 1.8.2: oír también el volumen y el silencio en los televisores que no anuncian esas teclas (KTC), y tomar el engranaje de Google TV como «menú»
- [x] 1.8.3: saber qué señal movió el volumen por la hora que anota el televisor, aunque avise tarde
- [ ] Completar sus botones y agregar el control al banco como KTC y Blaupunkt
- [x] ADB: un comando que contestaba y cerraba al instante se tomaba como fallo

### Siguiente, en este orden
1. **Blaupunkt por infrarrojo.** No obedeció ninguna señal del banco. Su control original está dañado: no sirve para copiarlo. El televisor (modelo 32TBKGHD, placa KTC, procesador RTD2841A) recibe por `IR_KTCIR`; su tabla de señales está en el núcleo y no se puede leer sin ser administrador, pero sí se ve en vivo cada tecla que reconoce. Con eso trabaja la búsqueda automática.
2. **LG por Wi-Fi.** El LG de prueba no aparece en la red. Falta su modelo: si es anterior a 2014 usa otro sistema (NetCast) que habría que agregar.
3. **Compartir un control encontrado.** Hecho en la 1.8.1.
4. **Aprender de lo que funciona.** Poner primero las señales confirmadas por marca. Ya se hace con Riviera; hoy se anotan a mano y la app no envía datos a nadie.
5. **Números y apps** en «Arreglar un botón».
6. **Antes de Google Play:** revisar el origen de los códigos infrarrojos (`docs/LICENCIAS.md`) y actualizar ficha y capturas.
