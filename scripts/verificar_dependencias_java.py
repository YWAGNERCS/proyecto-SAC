"""Consulta versiones resueltas en OSV. No usa ni envía datos del negocio.

mvn -q dependency:tree -DoutputType=json -DoutputFile=target/dependencias.json
python scripts/verificar_dependencias_java.py target/dependencias.json --salida target/seguridad-dependencias.json
"""
import argparse
import json
from pathlib import Path
import urllib.error
import urllib.request


def paquetes(root):
    found = {}
    def walk(node):
        group = node.get("groupId", "")
        if node.get("scope") != "test" and group and not group.startswith("com.bomerp"):
            name = group + ":" + node["artifactId"]
            version = node["version"]
            found[(name, version)] = {"package": {"ecosystem": "Maven", "name": name}, "version": version}
        for child in node.get("children", []):
            walk(child)
    walk(root)
    if not found:
        raise ValueError("El árbol no contiene dependencias revisables.")
    return list(found.values())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("arbol", type=Path)
    parser.add_argument("--salida", type=Path, required=True)
    args = parser.parse_args()
    try:
        queries = paquetes(json.loads(args.arbol.read_text(encoding="utf-8")))
        findings = []
        for offset in range(0, len(queries), 1000):
            batch = queries[offset:offset + 1000]
            request = urllib.request.Request("https://api.osv.dev/v1/querybatch",
                data=json.dumps({"queries": batch}).encode(), headers={"Content-Type": "application/json"})
            with urllib.request.urlopen(request, timeout=45) as response:
                results = json.load(response)["results"]
            if len(results) != len(batch):
                raise ValueError("OSV no devolvió un resultado para cada dependencia.")
            for query, result in zip(batch, results):
                if result.get("vulns"):
                    findings.append({"paquete": query["package"]["name"], "version": query["version"],
                                     "avisos": [v["id"] for v in result["vulns"]]})
        report = {"consultadas": len(queries), "hallazgos": findings}
        args.salida.parent.mkdir(parents=True, exist_ok=True)
        args.salida.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print(f"Dependencias revisadas: {len(queries)}. Con avisos publicados: {len(findings)}.")
        for item in findings:
            print(item["paquete"], item["version"], ", ".join(item["avisos"]))
        return 1 if findings else 0
    except (OSError, ValueError, KeyError, urllib.error.URLError):
        print("No se pudo completar el análisis de dependencias. No se considera aprobado; vuelva a consultar.")
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
