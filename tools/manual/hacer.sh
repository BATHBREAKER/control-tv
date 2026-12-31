#!/bin/sh
# Genera docs/Manual-ControlTV.pdf y docs/Guia-Infrarrojo.pdf: sh tools/manual/hacer.sh <carpeta de trabajo>
D=$(cd "$(dirname "$0")" && pwd -W)
pdf() { "/c/Program Files/Google/Chrome/Application/chrome.exe" --headless=new --allow-file-access-from-files --no-pdf-header-footer --user-data-dir="$1/perfil-manual" --print-to-pdf="$D/../../docs/$2" "file:///$D/manual.html$3"; }
pdf "$1" Manual-ControlTV.pdf
pdf "$1" Guia-Infrarrojo.pdf "#infrarrojo"
