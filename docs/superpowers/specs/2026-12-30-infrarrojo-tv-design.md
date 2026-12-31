# Infrarrojo para televisores: diseño

**Estado:** programado en la 1.4.0 y probado con un emisor simulado; falta comprobarlo con un celular y televisores reales. Los números salen de analizar los dos bancos de códigos el 2026-12-30.

## Para qué

Que un celular con emisor infrarrojo controle también televisores sin Wi-Fi, viejos o de marcas que la app no maneja por la red.

**Alcance: solo controles de televisor.** Quedan fuera aires acondicionados, decodificadores, barras de sonido, ventiladores, proyectores y cualquier otro aparato, aunque los bancos traigan sus códigos.
**Sería un fracaso si:** cambia algo del control por Wi-Fi, o si se ofrece infrarrojo en un celular que no lo tiene.

## Qué ve la persona

1. En la lista de televisores aparece «Agregar por infrarrojo», solo si el celular tiene emisor.
2. Elige la marca en un buscador.
3. La app dice «Apunta al televisor» y prueba **subir el volumen**: «¿Subió el volumen?» Sí / No. No empieza por el encendido porque apagaría la tele a mitad de la prueba.
4. Con «Sí», prueba silencio y una flecha para distinguir controles parecidos, y guarda el televisor con el nombre que la persona quiera.
5. Se abre el control de siempre, solo con los botones que ese control tiene. Dice «Infrarrojo: apunta al televisor» en vez de «Conectado».

Si ninguna señal funciona, ofrece repetir más cerca, elegir otra marca o «No encuentro mi marca».

**No se puede por infrarrojo:** mouse, texto, abrir apps, hablarle al televisor, ver el nivel de volumen ni saber si la orden llegó.

## Códigos

| Banco | Licencia | Controles de TV |
|---|---|---|
| [flipperdevices/IRDB](https://github.com/flipperdevices/IRDB), solo `categories/TVs` | MIT | 3051 |
| [Flipper-IRDB](https://github.com/logickworkshop/Flipper-IRDB), solo `TVs` | CC0 | 406 |

- Juntos: 640 marcas. 628 tienen subir volumen y, de esas, 598 usan 6 señales distintas o menos.
- Las señales se prueban de la más repetida a la menos repetida en la marca. Con 3 intentos se cubre el 92 % de los controles Samsung del banco, el 96 % de LG y el 100 % de Sony; en Skyworth, solo el 25 %. Es cobertura del banco, no de los televisores que hay en las casas.
- `BuildIrCodes`, junto a las pruebas de `core/`, filtra, unifica nombres de botones, quita repetidos y genera un solo archivo comprimido para la app (menos de 1 MB). No se usa internet.
- Alrededor de un tercio de los controles no trae las cuatro flechas con un nombre reconocible.

## Marcas que se venden en Ecuador

Muchas marcas locales ensamblan televisores de otros fabricantes, así que su control puede coincidir con el de otra marca.

- **Con códigos propios en los bancos (controles):** Hyundai 7, RCA 28, Prima 25, Westinghouse 18, Daewoo 5, Panavox 5, Sankey 1, TCL 22, Hisense 37, Skyworth 31, Konka 30, AOC 12, Sharp 18, JVC 8, Philco 5, Xiaomi 2, además de Samsung, LG y Sony.
- **Sin códigos con ese nombre:** Riviera, Indurama, Global, Diggio, Innova, Tekno y StarGold. «Innovation» es otra marca.

Para las que faltan:

1. **Aparecen en el buscador** y prueban primero las señales de marcas emparentadas. Riviera empieza por Hisense (ver abajo) y sigue con RCA; Indurama y Global empiezan por RCA, porque en Ecuador se vende [un mismo control para las cuatro](https://www.tecnotrade.com.ec/producto/control-remoto-smart-tv-rca-riviera-indurama-global-rc-tv030/). Es una pista, no una prueba: Riviera usa varios modelos de control, y ese podría enviar códigos que no están en los bancos.
2. **«No encuentro mi marca»** prueba las señales más comunes entre todas las marcas. Las 20 primeras cubren el 30 % de los controles del banco y las 50 primeras el 41 %. Sirve de último recurso y se puede detener y retomar.
3. **Importar un archivo `.ir`** con el control original grabado. El emisor del celular no recibe señales, así que grabarlo requiere un Flipper Zero o un receptor aparte. Lo que se confirme así se agrega a la app para todos.

Si el televisor es un smart TV con Android TV o Google TV, conviene el Wi-Fi: la app lo ofrece primero.

### Riviera

No se encontró ningún proyecto ni código infrarrojo publicado con ese nombre. Lo que se sabe (2026-12-30):

| Modelo | Sistema | Camino |
|---|---|---|
| `RLED-GLT…` (recientes) | Google TV, según tiendas | Wi-Fi, con el control que la app ya tiene |
| `RLED-AND…` | Android TV | Igual. [Otro proyecto](https://github.com/fundedtradersclub-code/control-tv) probó el mismo protocolo en un AND43HIKA32E |
| `RLED-DSU…HIK…` | VIDAA, de Hisense: probado por ese proyecto en un DSU55HIK6155 | Wi-Fi por el puerto 36669 (no está en la app) o infrarrojo |
| `RLED-DSU…CHG…` y no smart | Linux u otro, sin confirmar | Infrarrojo |

- `HIK` parece indicar fabricación de Hisense; en los otros códigos (`CHG`, `CHM`, `TP`) el fabricante no está confirmado.
- Que el televisor sea de Hisense no garantiza que su control envíe los códigos de Hisense: hay que probarlo.
- Ese proyecto no tiene licencia: sirve para saber qué funciona, no para copiar código. Para VIDAA hay referencias MIT: [ha-vidaa-tv](https://github.com/techmarkai/ha-vidaa-tv) (sin PIN, equipos anteriores) y [vidaa-toolkit](https://github.com/Akhilgovind02/vidaa-toolkit) (con PIN y un certificado de cliente que su licencia no cubre).

## Señales

- Familias que hay que programar: NEC, Samsung, RC5, RC6, Sony (SIRC), Panasonic (Kaseikyo), RCA y Pioneer. Las señales ya grabadas se envían tal cual.
- Referencia para los tiempos: [Arduino-IRremote](https://github.com/Arduino-IRremote/Arduino-IRremote) (MIT).
- Android no envía señales de 2 segundos o más: hay 2 en los bancos y se descartan.
- Mantener presionado repite el volumen y las flechas. RC5 y RC6 alternan un bit en cada pulsación nueva; sin eso, el TV toma dos toques como uno.

## Caminos considerados

| Camino | A favor | En contra |
|---|---|---|
| **Códigos dentro de la app y señales propias en Kotlin (elegido)** | Sin internet ni dependencias; se prueba en la PC | Hay que programar 8 familias |
| Partir de SupIR o Android IR Blaster | Ya existen | Son GPL: obligarían a publicar toda la app bajo GPL |
| Descargar los códigos al agregar el TV | App más liviana | Necesita internet y ahorra menos de 1 MB |

## Riesgos abiertos

1. **Hace falta un celular con infrarrojo.** El emulador no tiene. En la PC se comprueba que la señal sea correcta, no que el televisor responda.
2. **Origen de los códigos.** El banco de `flipperdevices` se declara MIT, pero no dice de dónde salió cada control. Revisarlo antes de publicar en Google Play.
3. **Calidad desigual.** Son aportes de muchas personas: puede haber botones mal nombrados.

4. **Marcas ecuatorianas sin códigos.** Riviera y las demás pueden no funcionar hasta tener un control original para grabar.

## Orden de trabajo

1. Prueba mínima en un celular real: detectar el emisor y subir el volumen de un televisor.
2. Señales y sus pruebas en `core/`.
3. Herramienta que arma el archivo de códigos.
4. Agregar por marca, guardar y mostrar el control.
5. Marcas emparentadas, «No encuentro mi marca» e importar `.ir`.

## Blaupunkt hecho por KTC (2026-12-30)

Resuelto el 2026-12-31: ver `docs/BUSCAR-CODIGO-IR.md`. Lo que sigue es lo que se sabía antes.

Visto en un Blaupunkt con Google TV (Android 11, placa Realtek), leyendo por adb sin cambiar nada:

- Su receptor se llama `IR_KTCIR`. La tabla de códigos del televisor no se puede leer sin permisos de fábrica.
- El receptor (`/dev/input/event0`) anuncia `MSC_SCAN`: con `getevent -l` y el control original debería verse el código de cada botón. Falta probarlo.
- El banco trae un control KTC (NEC, dirección 0x20) y dos Blaupunkt. La señal de subir volumen de KTC es la 112 de las comunes en la 1.4.0, así que quien probó las 150 ya la envió.
- De 814 señales distintas para subir volumen, la 1.4.0 solo ofrecía 150. Desde la 1.4.1 se puede seguir con el resto (desde la 1.4.2, saltando las 150), y los 69 controles que no traen ese botón se prueban con otro.

## Riviera real y botones sueltos (2026-12-30)

- Un Riviera real obedeció la señal 26 de su lista (NEC, dirección 0x40, volumen 0x1A). Funcionó todo menos OK.
- Más de 30 controles del banco comparten esa señal y coinciden en volumen, silencio y encendido, pero traen códigos distintos para OK, menú, flechas y atrás.
- Desde la 1.5.0 la búsqueda pregunta también por OK, y en Ayuda está «Arreglar un botón»: prueba las otras señales de la misma familia y cambia solo ese botón. Para ese control hay 19 señales de OK.
- Falta anotar qué código de OK sirve en ese Riviera, para ponerlo primero.
