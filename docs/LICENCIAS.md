# Componentes de terceros

- **scrcpy-server 5.2** (`app/src/main/assets/scrcpy-server`), © Genymobile y Romain Vimont. Licencia Apache 2.0. https://github.com/Genymobile/scrcpy
- **Sofia Sans Extra Condensed, Red Hat Text y Spline Sans Mono** (`app/src/main/res/font`). SIL Open Font License 1.1. https://github.com/google/fonts
- **aiowebostv** (registro de `LgTv.kt`, adaptado a Kotlin). Licencia Apache 2.0. https://github.com/home-assistant-libs/aiowebostv
- **Códigos infrarrojos** (`app/src/main/assets/ir-codes.bin`, generado con `BuildIrCodes`): solo la carpeta de televisores de Flipper-IRDB (CC0, https://github.com/logickworkshop/Flipper-IRDB) y de IRDB, © Flipper Zero (MIT, https://github.com/flipperdevices/IRDB). El segundo no dice de dónde salió cada control: revisarlo antes de publicar en Google Play. Los de `docs/controles` los encontró la propia app en televisores reales.

Referencias consultadas para el protocolo: androidtvremote2 (Apache 2.0), OpenTV-Remote (MIT) y HoangTran0410/tv-remote (MIT). Para LG, lgtv2 (MIT). Para Samsung, samsung-tv-ws-api (LGPL 3.0): solo se leyó para conocer el protocolo, sin copiar su código. Para VIDAA, ha-vidaa-tv (MIT), y fundedtradersclub-code/control-tv (sin licencia): del segundo solo se tomaron datos del protocolo, sin copiar su código.
