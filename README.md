# Control TV

Convierte tu celular Android en el control de televisores y cajas con **Android TV** o **Google TV**, por Wi-Fi. Sin anuncios, sin cuentas y sin instalar una app en el televisor.

<p>
<img src="docs/play/captura-1.png" width="24%" alt="Botones del control">
<img src="docs/play/captura-2.png" width="24%" alt="Mouse con un dedo">
<img src="docs/play/captura-4.png" width="24%" alt="Hablarle a YouTube">
<img src="docs/play/captura-5.png" width="24%" alt="Abrir apps">
</p>

<a href="https://github.com/BATHBREAKER/control-tv/releases/latest/download/ControlTV.apk"><img src="docs/descargar.svg" width="300" alt="Descargar Control TV para Android"></a>

Abre el archivo en el celular y, si Android lo pide, permite instalar apps desde el navegador. Si ya la tienes, instálala encima: no pierdes tus televisores. [Novedades y versiones anteriores](https://github.com/BATHBREAKER/control-tv/releases)

**[Manual en PDF](docs/Manual-ControlTV.pdf)** · [Guía de infrarrojo](docs/Guia-Infrarrojo.pdf) · Videos: [anuncio](videos/ControlTV-anuncio.mp4), [voz](videos/ControlTV-voz.mp4), [tutorial](videos/ControlTV-tutorial.mp4), [infrarrojo](videos/ControlTV-infrarrojo.mp4), [todas las funciones](videos/ControlTV-funciones.mp4)

## Por qué existe

Mi mujer quería manejar la tele desde el celular y luchaba con aplicaciones llenas de anuncios. Tocó resolver.

## Qué hace

- Botones, volumen, encendido, reproducción y canales.
- Mouse: mueve una flecha en la tele con el dedo.
- Escribe o dicta desde el celular.
- Habla por el micrófono del celular para buscar en YouTube o usar el asistente del televisor, si el televisor lo admite.
- Abre YouTube, Netflix, Prime Video y Disney+.
- Maneja televisores sin Wi-Fi por infrarrojo, si el celular tiene emisor. Trae códigos de 633 marcas, ayuda a encontrar el correcto y permite arreglar un solo botón. Comprobado en un LG, un Riviera y un Blaupunkt hecho por KTC, cuyo código encontró la propia app. Con un Android TV conectado por Wi-Fi puede buscarlo sola: el celular envía señales y el televisor avisa cuál entendió. [Cómo se hizo](docs/BUSCAR-CODIGO-IR.md).
- Maneja televisores sin Wi-Fi por Bluetooth: el celular se empareja como si fuera el control. Necesita Android 9 o superior y que el celular lo permita. En prueba: todavía no se ha comprobado con un televisor real.
- Si un televisor no aparece, revisa la red y explica por qué: redes distintas, router que aísla los equipos, ajuste apagado en el LG o Samsung, o modelo no compatible.
- Trae su manual, con cada gesto animado.

## Qué esperar

La app no hace magia: hace lo que el televisor y el celular permiten.

- **Por Wi-Fi**, los dos tienen que estar en la misma red y el televisor encendido.
- **Por infrarrojo**, el celular necesita un emisor. Muchos no lo tienen.
- **No todos los botones sirven en todos los televisores.** Encenderlo es lo que más falla: apagados, muchos se desconectan. Conserva el control original.
- La app no arregla el Wi-Fi ni cambia el router; te dice qué encontró y qué puedes hacer.

Qué se probó, en qué televisor y qué falta: **[pruebas](docs/PRUEBAS.md)**.

## Cómo se usa

1. Conecta el celular y el televisor al mismo Wi-Fi.
2. Toca tu televisor en la lista.
3. Escribe el código que aparece en la tele.

El mouse, y escribir en apps con teclado propio como YouTube, necesitan activar una vez la depuración por USB en el televisor. La app te guía. Úsala solo en la red de tu casa: esa conexión no va cifrada.

Necesita Android 8 o superior. **LG (webOS) y Samsung (Tizen, desde 2016) están en prueba:** solo se han comprobado con televisores simulados. Lo mismo pasa con **VIDAA**, el sistema de Hisense que usan algunos Riviera: solo los modelos que no piden código, y sin mouse. Los Riviera con Google TV o Android TV se manejan como cualquier Android TV. No funciona con Roku.

## Estado

La app se usa en televisores reales. Falta confirmar en ellos los botones de canales y de cada app, y la «Depuración inalámbrica» todavía no es compatible. El detalle está en el [roadmap](docs/ROADMAP.md).

## Compilar

Necesitas JDK 21 y el SDK de Android 36.

```
./gradlew :core:test :app:assembleRelease
```

El APK queda en `app/build/outputs/apk/release/`.

| Carpeta | Contenido |
|---|---|
| `core/` | Comunicación con el televisor, en Kotlin puro, con pruebas y un televisor simulado |
| `app/` | Interfaz con Jetpack Compose |
| `docs/` | Manual, roadmap y guía para Google Play |
| `tools/` | Lo que genera los videos, la música y el manual |

## Hecho con IA

El código, el manual y los videos los escribió [Claude](https://claude.com), de Anthropic. El problema, las decisiones y las pruebas en televisores reales son de una persona.

## Créditos

El mouse usa [scrcpy](https://github.com/Genymobile/scrcpy) (Apache 2.0). El resto está en [LICENCIAS](docs/LICENCIAS.md).

App independiente, sin relación con Google ni con los fabricantes de televisores. Las marcas mencionadas son de sus dueños.
