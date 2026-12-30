# Publicar Control TV en Google Play

## Qué hay en esta carpeta
| Archivo | Dónde va |
|---|---|
| `ControlTV-1.1.1.aab` | Pruebas → Crear versión |
| `icono-512.png` | Ficha de la tienda → Ícono |
| `portada-1024x500.png` | Ficha de la tienda → Gráfico de funciones |
| `captura-1.png` a `captura-6.png` | Ficha de la tienda → Capturas de teléfono |
| `ControlTV-anuncio.mp4` | Súbelo a YouTube y pega el enlace en Ficha de la tienda → Video |
| `ControlTV-voz.mp4`, `ControlTV-tutorial.mp4` | Redes sociales y ayuda; no van en la ficha |
| `Manual-ControlTV.pdf` | Para los testers y para tu página web |
| `privacidad.html` | Se sube a una página web pública |

## Pasos
1. Crea la cuenta en https://play.google.com/console/signup (pago único de 25 USD y verificación de identidad).
2. Completa los dos textos entre corchetes de `privacidad.html` y publícala en una dirección web pública.
3. **Crear app:** nombre de abajo, idioma español (Latinoamérica), tipo App, Gratis.
4. Completa **Contenido de la app** con las respuestas de abajo.
5. Completa la **ficha de la tienda** con los textos y las imágenes.
6. **Pruebas → Prueba cerrada:** sube el `.aab` y agrega los correos de Gmail de los testers.
7. Consigue **12 personas o más** que acepten la invitación y sigan inscritas **14 días seguidos** (cuentas personales creadas después del 13 de noviembre de 2023). Mejor 15 o más, por si alguien se sale.
8. Pide el **acceso a producción** en el Panel, responde las preguntas sobre la prueba y espera la revisión.

## Ficha de la tienda
**Nombre (máx. 30):** Control TV: remoto y mouse

**Descripción breve (máx. 80):** Controla tu Android TV o Google TV: botones, mouse, teclado y micrófono.

**Descripción completa:**

¿Se perdió el control otra vez? Usa tu celular.

Control TV maneja televisores y cajas con Android TV o Google TV por Wi-Fi, sin instalar nada en el televisor.

• Botones: flechas, OK, inicio, atrás, volumen, encendido y reproducción.
• Mouse: mueve una flecha en la pantalla con el dedo, haz clic y desplázate con dos dedos.
• Teclado: escribe desde el celular en lugar de buscar letra por letra.
• Dictado: habla y envía el texto al televisor.
• Micrófono: habla desde el celular para buscar en YouTube o usar el asistente del televisor, si tu televisor lo admite.
• Abre YouTube, Netflix, Prime Video y Disney+ con un toque, y cambia de canal.
• Manual incluido, con animaciones de cada gesto.
• Varios televisores: guarda todos los de tu casa.

Cómo empezar:
1. Conecta el celular y el televisor a la misma red Wi-Fi.
2. Elige tu televisor en la lista.
3. Escribe el código que aparece en la pantalla.

El mouse, y escribir en apps con teclado propio como YouTube, necesitan activar una vez la depuración en el televisor. La app te guía paso a paso. En esas apps el texto se envía sin tildes ni ñ.

Sin cuentas y sin anuncios. Funciona con televisores que tengan Android TV o Google TV; no con otros sistemas.

App independiente, sin relación con Google ni con los fabricantes de televisores. Android TV y Google TV son marcas de Google LLC. Las demás marcas son de sus dueños.

**Categoría:** Herramientas

## Contenido de la app
| Pregunta | Respuesta |
|---|---|
| Política de privacidad | La dirección web del paso 2 |
| Anuncios | No contiene |
| Público objetivo | 13 años o más |
| Clasificación de contenido | Utilidad; "No" a violencia, sexo, drogas y apuestas |
| Seguridad de los datos | No recopila ni comparte datos. Al dictar, el audio lo procesa el servicio de voz del celular; al hablarle al televisor, va cifrado a ese televisor y lo procesa la app que escucha (YouTube, por ejemplo) o su asistente. El desarrollador no lo recibe. Lee cada definición antes de confirmar: la declaración es tuya |
| App gubernamental, financiera o de salud | No |
| Acceso a la app | Tiene partes restringidas: usa el texto siguiente |

**Instrucciones para quien revisa la app:**
> No account is needed. The app requires a physical Android TV or Google TV device on the same Wi-Fi network. 1) Open the app and tap "Buscar mi televisor". 2) Choose the TV. 3) Enter the 6-character code shown on the TV. The optional mouse feature requires the TV owner to enable USB debugging on their own TV and approve the prompt on the TV screen. The app then starts the bundled open-source scrcpy-server on that TV to create a virtual mouse. Nothing is downloaded from the internet. Demo video: [ENLACE A UN VIDEO REAL DE LA APP CON EL TELEVISOR]

## Cuidado con
- **La firma.** Está en la carpeta `ControlTV-firma` de tu usuario de Windows, fuera del proyecto. Copia esa carpeta completa a un lugar seguro y no la compartas: hace falta para subir cada actualización.
- **Nombres y marcas.** No pongas "CR7", "Cristiano Ronaldo" ni su foto en la ficha: son marcas e imagen de otra persona.
- **El identificador** `com.controltv.app` queda fijo para siempre al subir la primera versión.
- **Los celulares con el APK instalado a mano** deben desinstalarlo antes de instalar la versión de la tienda, y vincular los televisores otra vez.

## Actualizaciones
Sube `versionCode` y `versionName` en `app/build.gradle.kts` y ejecuta `./gradlew :app:bundleRelease -Pplay`.
