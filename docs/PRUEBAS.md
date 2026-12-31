# Qué se probó y qué falta

Actualizado el 31 de diciembre de 2026, con la versión 1.9.0.

**Televisor real** quiere decir que alguien lo usó. **Simulado** quiere decir que la app habló con un programa que imita al televisor: sirve para encontrar errores, pero no garantiza que uno real responda igual.

## Resumen

| Televisores | Conexión | Televisor real | Simulado |
|---|---|---|---|
| Android TV y Google TV | Wi-Fi | Sí: Blaupunkt 32TBKGHD y Xiaomi MiTV-AFKR0 | Sí |
| LG | Infrarrojo | Sí: funcionó completo | Sí |
| LG (webOS) | Wi-Fi | **No.** El LG de prueba no apareció | Sí |
| Samsung (Tizen, desde 2016) | Wi-Fi | **No** | Sí |
| Samsung | Infrarrojo | **No** | Sí |
| VIDAA: Hisense y algunos Riviera | Wi-Fi | **No** | Sí |
| Riviera | Infrarrojo | Sí: hubo que cambiar OK con «Arreglar un botón» | Sí |
| Blaupunkt 32TBKGHD (KTC) | Infrarrojo | Sí: 28 botones | Sí |
| Indurama | Infrarrojo | **No** | Sí |
| Cualquiera que acepte un control Bluetooth | Bluetooth | **No** | Sí |

## LG

- **Infrarrojo:** comprobado en un televisor real. Todo funcionó.
- **Wi-Fi:** ese mismo televisor no apareció, aunque estaba en la misma red. Todavía no se sabe por qué. Puede ser la red, un ajuste del televisor o un modelo de 2013 o anterior, que usa otro sistema (NetCast).
- **Qué se hizo en la 1.9.0:** la app también escucha los anuncios de los LG, busca en redes más grandes y trae «¿No aparece tu televisor?».
- **Qué falta:** abrir ese diagnóstico junto al LG, tocar **Compartir informe** y anotar aquí el modelo, el año y la conclusión.

## Samsung

- **Wi-Fi:** botones, texto y apps funcionan con el televisor simulado. Falta uno real de 2016 o posterior. Los anteriores no son compatibles por Wi-Fi; el diagnóstico los reconoce y lo dice.
- **Infrarrojo:** los códigos están incluidos. Falta probarlos en uno real.

## Diagnóstico de red (1.9.0)

| Caso | Resultado | Cómo se probó |
|---|---|---|
| LG y Samsung en la red | Aparecen en la lista y se conectan | Televisores simulados |
| Escribir la IP del televisor | Se conecta directo | Samsung simulado |
| LG que no completa la conexión | Lo reconoce y dice qué hacer | LG simulado |
| Celular y televisor en redes distintas | Lo explica con las dos direcciones | Emulador |
| IP de un equipo que no existe | «Esa dirección no responde» | Emulador |
| Wi-Fi sin internet, con datos móviles encendidos | Se queda en el Wi-Fi y conecta con el LG | Emulador, LG simulado |
| Compartir el informe | Se abre el menú para compartir, sin claves ni nombre del Wi-Fi | Emulador |
| Escuchar los anuncios de la red | Encontró dos televisores Android, con marca y modelo | Red real, desde una computadora |
| Router que aísla los equipos, LG o Samsung con el permiso apagado, LG de 2013 o anterior, Samsung anterior a 2016 | Da la conclusión correcta | Solo pruebas automáticas |

Falta correrlo en un celular real.

Además hay 116 pruebas automáticas, que se corren antes de publicar: `./gradlew :core:test`.

## Cómo ayudar

Prueba en tu televisor y cuéntalo en [Issues](https://github.com/BATHBREAKER/control-tv/issues): marca, modelo (está en la etiqueta de atrás), si usaste Wi-Fi, infrarrojo o Bluetooth, y qué botones no funcionaron. Issues es público: si agregas el informe de red, revisa antes que no quieras quitar algo.

El caso del Blaupunkt, paso a paso, está en [Cómo se encuentra el infrarrojo de un televisor sin código publicado](BUSCAR-CODIGO-IR.md).
