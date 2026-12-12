"""Prepara volúmenes separados para 4300; nunca borra ni arranca servicios.

Sin argumentos solo muestra el plan. --aplicar escribe únicamente tres nombres
de volúmenes en .env.prod. No copia SMTP, contraseñas, datos ni teléfonos de dev.
"""
import argparse
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PREFIX = "sge-jd-prod-inicial-20261212"
VOLUMES = {
    "SGEJD_ORACLE_VOLUME": PREFIX + "-oracle",
    "SGEJD_KEYCLOAK_VOLUME": PREFIX + "-keycloak",
    "SGEJD_KEYCLOAK_DB_VOLUME": PREFIX + "-identidad",
}


def update_environment(text):
    lines = [line for line in text.splitlines()
             if not any(line.startswith(key + "=") for key in VOLUMES)]
    return "\n".join(lines + [key + "=" + value for key, value in VOLUMES.items()]) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--aplicar", action="store_true")
    args = parser.parse_args()
    path = ROOT / ".env.prod"
    if not path.is_file():
        raise SystemExit("Falta .env.prod. No se modifica ningún entorno.")
    text = path.read_text(encoding="utf-8-sig")
    print("4300 usará estos volúmenes independientes:")
    for name in VOLUMES.values():
        print(" -", name)
    print("Los volúmenes anteriores y los datos de 4200 se conservan.")
    print("Solo cuentas iniciales de Lucy/Lisandro; sin copiar celulares ni sesiones.")
    if args.aplicar:
        path.write_text(update_environment(text), encoding="utf-8")
        print("Selección guardada. No se han iniciado ni detenido servicios.")
    else:
        print("Vista previa: no se cambió ningún archivo ni servicio.")


if __name__ == "__main__":
    main()
