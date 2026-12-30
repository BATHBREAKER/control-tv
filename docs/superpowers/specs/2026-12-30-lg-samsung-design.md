# LG y Samsung por Wi-Fi: diseño

**Estado:** programado y probado con televisores simulados (tareas 1 a 7 del plan). Nada se ha probado aún en un LG o un Samsung real.

## Para qué

Que Control TV sirva también en casas con televisores LG (webOS) y Samsung (Tizen, 2016 o posterior), con cualquier celular Android 8+, sin instalar nada en el televisor y sin emisor infrarrojo.

**No incluye:** infrarrojo (etapa aparte), Roku, Samsung anteriores a 2016, hablarle al asistente de LG o Samsung.
**Sería un fracaso si:** cambia algo para quien ya usa un Android TV, o si se anuncia como compatible antes de probarlo en televisores reales.

## Qué ve la persona

1. Los LG y Samsung aparecen en la misma lista que los Android TV.
2. Al tocar uno nuevo, la app dice «Acepta el aviso que aparece en el televisor». No hay código que escribir.
3. Se abre el control de siempre, sin los botones que esa marca no admite.
4. Si el televisor está apagado, el botón de encendido intenta despertarlo por la red.

| | LG | Samsung |
|---|---|---|
| Flechas, OK, Atrás, Inicio, volumen, silencio, canales, números, guía, entrada, reproducción | Sí | Sí |
| Nivel de volumen en pantalla | Sí | No: el botón dice «Vol» |
| Táctil | Mouse y deslizar, sin activar nada | Solo deslizar |
| Escribir y dictar como texto | Sí | Sí |
| Botón Borrar | Sí | No: enviar otro texto reemplaza el anterior (por confirmar) |
| Abrir YouTube, Netflix, Prime Video y Disney+ | Sí | Sí |
| Mantener y hablar | No | No |

## Cómo se comunica

**LG.** WebSocket con JSON (SSAP) en `wss://TV:3001`; los modelos antiguos solo tienen `ws://TV:3000`. Al vincular, el TV entrega una `client-key`. Botones y mouse van por un segundo WebSocket, cuya dirección da el TV.

**Samsung.** `http://TV:8001/api/v2/` describe el televisor. El control es un WebSocket en `wss://TV:8002`, que entrega un `token`; los modelos sin token usan `ws://TV:8001`.

**Encender.** Wake-on-LAN a las MAC guardadas al vincular (en LG, la del cable y la del Wi-Fi). Depende de un ajuste del televisor; la app lo explica y no promete que encendió.

## Caminos considerados

| Camino | A favor | En contra |
|---|---|---|
| **Protocolos propios en Kotlin (elegido)** | Igual que el resto de `core/`, sin dependencias, probable en la PC | Hay que escribir un WebSocket mínimo |
| Connect SDK (Apache 2.0) | Hecho para Android | Dependencia grande y poco activa para lo que se necesita |
| OkHttp para el WebSocket | Muy probado | Primera dependencia de red del proyecto. Es el plan B si el propio da problemas |

## Licencias

- LG: se adapta el registro de `aiowebostv` (Apache 2.0) y se consulta `lgtv2` (MIT). Van en `docs/LICENCIAS.md` y en «Privacidad y licencias».
- Samsung: `samsung-tv-ws-api` es LGPL. Sirve para entender el protocolo; **no se copia ni se traduce su código**.

## Seguridad

- La clave de LG y el token de Samsung se guardan como los datos actuales: en almacenamiento privado y sin copias de seguridad.
- La huella del certificado se fija al vincular. Es una protección débil en LG: según `lgtv2`, todos sus televisores comparten certificado y llave.
- Si un televisor se vinculó por `wss`, nunca se baja a `ws`.
- Por `ws` nada va cifrado: la app avisa que se use solo en la red de casa.

## Lo aprendido con Android TV, aplicado aquí

| Problema en Android TV | En LG y Samsung |
|---|---|
| YouTube usa su propio teclado y descarta el texto | Es probable que pase igual. El texto no se borra del celular si el TV no avisó que tiene un campo abierto, y la app explica qué hacer |
| El texto se perdía sin aviso | LG informa el foco (`registerRemoteKeyboard`) y Samsung, la apertura de su teclado (`imeStart`). Sin ese dato se envía igual y se avisa |
| Un celular reemplazaba a otro al vincularse | En Samsung cada celular usa un nombre propio y estable: «Control TV» y cuatro caracteres |
| Algunos menús ignoran el mouse | Puede pasar en LG: la Ayuda sugiere Deslizar o los botones. En Samsung no hay mouse: ni el clic ni el movimiento son confiables |
| El TV olvida al celular o cambia de IP | Se vuelve a pedir el permiso, o se busca de nuevo por su identificador |
| Apagado, el TV no responde | Wake-on-LAN. Un LG en reposo puede seguir conectado: se mira su estado para no apagarlo otra vez |

Otros criterios: «Aceptar» en Samsung cierra el teclado (`SendInputEnd`), porque ENTER escribiría la letra resaltada. Antes de abrir una app en Samsung se pregunta cuál de sus números está instalado. La conexión de botones de LG no exige latido, como en el SDK de LG.

Documentación: [Connect SDK](https://github.com/ConnectSDK/Connect-SDK-Android-Core), [servicio de teclado de webOS](https://webosose.org/docs/reference/ls2-api/com-webos-service-ime), [teclado de Samsung](https://developer.samsung.com/smarttv/develop/guides/user-interaction/keyboardime.html).

## Riesgos abiertos

1. **Sin televisor de prueba.** Los simulados prueban que hacemos lo que creemos que es el protocolo, no que el TV lo acepte. La compatibilidad se anuncia después de la lista de comprobación real.
2. **Registro de LG.** Los proyectos abiertos usan un registro firmado que se presenta como «LG Remote App» de LG Electronics. La app intenta primero uno sin firma, que no lleva nombre, y usa el firmado si el TV rechaza el otro o no le permite los botones; en ese segundo caso el TV puede preguntar dos veces. Revisar esto antes de publicar en Google Play.
3. **Samsung cambia entre modelos.** Algunos piden permiso en cada conexión; se corrige en el TV con «Notificación de acceso → Solo la primera vez».
