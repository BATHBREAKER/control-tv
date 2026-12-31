# Cómo se encuentra el infrarrojo de un televisor sin código publicado

Caso resuelto: **Blaupunkt Google TV 32TBKGHD**, fabricado por KTC, con el control original dañado (31 de diciembre de 2026). Sus 28 botones están en [controles/Blaupunkt-32TBKGHD-KTC.ir](controles/Blaupunkt-32TBKGHD-KTC.ir).

## La idea

Nadie había publicado el código y no había un control del cual copiarlo. Pero el televisor es un Android TV y, por Wi-Fi, puede decir qué tecla acaba de recibir. Entonces el celular envía señales infrarrojas, una tras otra, y el propio televisor confirma cuál entendió. Nadie tiene que mirar la pantalla.

El Wi-Fi solo hace falta esa vez, para descubrir el código. Lo que queda es un control infrarrojo normal: sirve sin internet, y a cualquiera que tenga el mismo televisor le basta con elegir la marca en la app. Por eso vale la pena hacerlo aunque el televisor ya se maneje por Wi-Fi.

## Qué hace falta

- Un celular con emisor infrarrojo.
- Un Android TV o Google TV en el mismo Wi-Fi, ya agregado en la app y con el permiso del mouse aceptado (es la depuración por red).
- El celular quieto, a uno o dos metros, apuntando al televisor.

Un televisor que no sea Android no puede contestar. Para esos queda la prueba por marca, en la que la persona dice qué señal funcionó.

## Pasos en la app

1. **Agregar por infrarrojo → Búsqueda automática con** *tu televisor* **→ Empezar.**
2. No tocar nada. Encontrar el código toma hasta 10 minutos y aprender los botones, unos 4 más. La tele puede abrir aplicaciones o apagarse y encenderse.
3. **Guardar** y probar cada botón.
4. Si uno quedó mal: **Ayuda → Arreglar un botón**, elegirlo y tocar **Buscarlo solo con** *tu televisor*. Los demás no cambian.
5. **Ayuda → Compartir este control** crea el archivo `.ir`.

## Agregar ese control a la app

Así, quien tenga el mismo televisor solo elige la marca:

1. Guardar el archivo en `docs/controles/` como `Marca-Modelo-Fabricante.ir`.
2. `python tools/agregar_control.py docs/controles/ARCHIVO.ir Marca Fabricante`
3. `./gradlew :core:test`
4. Anotarlo en la tabla de abajo.

## Cómo funciona por dentro

| Etapa | Qué hace | Dónde |
|---|---|---|
| Escuchar | Abre `getevent` por ADB y traduce cada número de tecla a un botón. Solo lee | `AdbEar` |
| Buscar | Envía 4.182 señales o más: primero las confirmadas en televisores reales, después las de controles conocidos y al final las 256 direcciones NEC de 8 bits. La búsqueda larga agrega las de 16 bits y toma horas | `IrHunt.find` |
| Confirmar | El aviso llega tarde por el Wi-Fi: repite las últimas señales, una por una, hasta saber cuál fue | `IrHunt.confirm` |
| Aprender | Con la dirección ya conocida, prueba los botones de controles parecidos y después las 256 órdenes. Cada acierto se repite para confirmarlo | `IrHunt.known`, `IrHunt.complete` |
| Protegerse | Se detiene si llega una tecla de servicio del fabricante, vuelve a encender la tele si la apagó y se reconecta si se corta el Wi-Fi | `IrHunt.learn`, `HuntFlow` |

## Lo que enseñó este televisor

- **Una tecla puede avisar dos veces.** Con el volumen y el silencio, KTC envía primero un número propio (765, 766 o 764) y unos 10 ms después la tecla normal (114, 115 o 113). La app leía el primero, no lo reconocía y descartaba el segundo: por eso faltaban justo esos botones. Se corrigió en la 1.8.4.
- **Mirar antes de suponer.** Las versiones 1.8.2 y 1.8.3 rodeaban el problema con el historial de volumen del televisor, porque se creyó que no anunciaba esas teclas. En una de esas búsquedas «bajar volumen» quedó sin funcionar. Grabar `getevent` durante una búsqueda real mostró la causa, y el rodeo se quitó.
- **El botón «menú»** de los controles con Google TV es la tecla 204 (`NOTIFICATION`): abre el panel de ajustes.
- **Copiar el código, no transcribirlo.** La dirección se anotó como `404`, pero es `4040`; el archivo `.ir` lo aclaró. Los códigos se pasan siempre con «Compartir este control».
- **La misma dirección no basta.** Otras marcas del banco usan `4040` con otras órdenes: en ellas `ea15` sube el volumen y aquí es la flecha arriba. Por eso cada botón se confirma con el televisor.

## Para investigar otro caso

Desde una computadora autorizada en el televisor, sin cambiar nada en él:

```
adb connect IP-DEL-TELEVISOR:5555
adb shell getevent -i     # cómo se llama el receptor
adb shell getevent -t     # cada tecla, en vivo, mientras el celular busca
adb disconnect
```

El tercer campo es el número de la tecla en hexadecimal: `0072` es 114, bajar volumen.

## Televisores confirmados

| Televisor | Fabricante | Protocolo y dirección | Botones | Archivo |
|---|---|---|---|---|
| Blaupunkt 32TBKGHD (Google TV, Android 11) | KTC | NECext 4040 | 28 | [abrir](controles/Blaupunkt-32TBKGHD-KTC.ir) |
