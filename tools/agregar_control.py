"""Agrega al banco de la app un control confirmado en un televisor real, delante de los demás de su marca.

    python tools/agregar_control.py docs/controles/Blaupunkt-32TBKGHD-KTC.ir Blaupunkt KTC

El archivo .ir sale de la app: Ayuda → Compartir este control. Repetirlo no lo duplica. Si se vuelve a generar el banco
con BuildIrCodes, hay que correrlo otra vez con cada archivo de docs/controles.
"""
import gzip, pathlib, re, sys

BANK = pathlib.Path(__file__).parent.parent / "app/src/main/assets/ir-codes.bin"


def number(four_bytes):
    """«15 EA 00 00», el menor primero, es ea15."""
    return "%x" % int("".join(reversed(four_bytes.split())), 16)


def main(file, brands):
    text = pathlib.Path(file).read_text(encoding="utf8").replace("\r\n", "\n")
    buttons = {
        m[1].upper(): f"{m[2]} {number(m[3])} {number(m[4])}"
        for m in re.finditer(r"name: (\w+)\ntype: parsed\nprotocol: (\w+)\naddress: ([\w ]+)\ncommand: ([\w ]+)", text)
    }
    if not buttons:
        sys.exit("El archivo no trae botones.")
    head, body = gzip.decompress(BANK.read_bytes()).decode().split("\n-\n")
    signals, remotes = head.split("\n"), body.split("\n")
    place = {s: i for i, s in enumerate(signals)}
    for signal in buttons.values():
        if signal not in place:
            place[signal] = len(signals)
            signals.append(signal)
    line = ",".join(f"{name}={place[signal]}" for name, signal in sorted(buttons.items()))
    for brand in brands:
        own = [r for r in remotes if r.split("\t")[0] == brand]
        if any(r.split("\t")[2] == line for r in own):
            print(f"{brand}: ya estaba")
            continue
        weight = max((int(r.split("\t")[1]) for r in own), default=0) + 1
        remotes.insert(remotes.index(own[0]) if own else len(remotes), f"{brand}\t{weight}\t{line}")
        print(f"{brand}: agregado con {len(buttons)} botones")
    with open(BANK, "wb") as out, gzip.GzipFile("", "wb", 9, out, 0) as bank:
        bank.write(("\n".join(signals) + "\n-\n" + "\n".join(remotes)).encode())


if __name__ == "__main__":
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2:])
