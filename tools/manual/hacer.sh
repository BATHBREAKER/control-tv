#!/bin/sh
# Genera docs/Manual-ControlTV.pdf: sh tools/manual/hacer.sh <carpeta de trabajo>
D=$(cd "$(dirname "$0")" && pwd -W)
"/c/Program Files/Google/Chrome/Application/chrome.exe" --headless=new --allow-file-access-from-files --no-pdf-header-footer --user-data-dir="$1/perfil-manual" --print-to-pdf="$D/../../docs/Manual-ControlTV.pdf" "file:///$D/manual.html"
