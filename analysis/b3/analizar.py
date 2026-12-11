"""Resume un CSV crudo de B3 y genera los gráficos de una y tres réplicas."""
import argparse
import csv
import statistics
from collections import Counter, defaultdict
from pathlib import Path

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402

RAIZ = Path(__file__).resolve().parents[2]
COLORES = {1: "#257de0", 3: "#f47230"}
PERCENTILES = [50, 90, 95, 99]
COLUMNAS = ["replicas", "repeticion", "solicitudes", "exitosas", "fallidas", "errores_pct", "duracion_s",
            "solicitudes_s", "media_ms", "min_ms", "max_ms", "p50_ms", "p90_ms", "p95_ms", "p99_ms"]

plt.rcParams.update({
    "font.size": 9, "axes.spines.top": False, "axes.spines.right": False,
    "axes.grid": True, "axes.grid.axis": "y", "grid.color": "#e0e0e0", "grid.linewidth": 0.6,
    "axes.axisbelow": True, "axes.edgecolor": "#9c9c9c",
})


def leer(ruta):
    with ruta.open(encoding="utf-8", newline="") as archivo:
        corridas = defaultdict(list)
        for fila in csv.DictReader(archivo):
            corridas[int(fila["replicas"]), int(fila["repeticion"])].append(fila)
    return corridas


def resumir(replicas, repeticion, filas):
    latencias = [float(f["latencia_ms"]) for f in filas]
    exitosas = sum(200 <= int(f["estado_http"]) < 300 for f in filas)
    duracion = max(float(f["inicio_ms"]) + float(f["latencia_ms"]) for f in filas) / 1000
    cuantiles = statistics.quantiles(latencias, n=100, method="inclusive")
    return {
        "replicas": replicas, "repeticion": repeticion, "solicitudes": len(filas), "exitosas": exitosas,
        "fallidas": len(filas) - exitosas, "errores_pct": (len(filas) - exitosas) / len(filas) * 100,
        "duracion_s": duracion, "solicitudes_s": len(filas) / duracion, "media_ms": statistics.fmean(latencias),
        "min_ms": min(latencias), "max_ms": max(latencias),
        **{f"p{p}_ms": cuantiles[p - 1] for p in PERCENTILES},
    }


def guardar(ruta, columnas, filas):
    with ruta.open("w", encoding="utf-8", newline="") as archivo:
        escritor = csv.writer(archivo, lineterminator="\n")
        escritor.writerow(columnas)
        escritor.writerows(filas)


def nombre(replicas):
    return f"{replicas} réplica" + ("s" if replicas > 1 else "")


def barras(eje, escenarios, valores, titulo, unidad):
    for posicion, replicas in enumerate(escenarios):
        eje.bar(posicion, statistics.fmean(valores[replicas]), width=0.55, color=COLORES[replicas])
        eje.scatter([posicion] * len(valores[replicas]), valores[replicas], s=12, color="#1f1f1f", zorder=3)
    eje.set_xticks(range(len(escenarios)), [nombre(r) for r in escenarios])
    eje.set_title(titulo, fontsize=9)
    eje.set_ylabel(unidad)
    eje.set_ylim(bottom=0)


def graficar_comparacion(resumen, ruta):
    escenarios = sorted({fila["replicas"] for fila in resumen})
    por_escenario = lambda clave: {r: [f[clave] for f in resumen if f["replicas"] == r] for r in escenarios}
    figura, ejes = plt.subplots(1, 3, figsize=(10, 3), layout="constrained", width_ratios=[1, 2, 1])

    barras(ejes[0], escenarios, por_escenario("solicitudes_s"), "Rendimiento", "solicitudes/s")

    ancho = 0.8 / len(escenarios)
    for indice, replicas in enumerate(escenarios):
        posiciones = [p + (indice - (len(escenarios) - 1) / 2) * ancho for p in range(len(PERCENTILES))]
        medias = [statistics.fmean(por_escenario(f"p{p}_ms")[replicas]) for p in PERCENTILES]
        ejes[1].bar(posiciones, medias, width=ancho * 0.92, color=COLORES[replicas], label=nombre(replicas))
    ejes[1].set_xticks(range(len(PERCENTILES)), [f"p{p}" for p in PERCENTILES])
    ejes[1].set_title("Latencia por percentil (media de las repeticiones)", fontsize=9)
    ejes[1].set_ylabel("ms")
    ejes[1].legend(frameon=False)

    errores = por_escenario("errores_pct")
    barras(ejes[2], escenarios, errores, "Errores", "%")
    tope = max(max(v) for v in errores.values()) or 1
    ejes[2].set_ylim(0, tope * 1.2)
    for posicion, replicas in enumerate(escenarios):
        fallidas = sum(por_escenario("fallidas")[replicas])
        total = sum(por_escenario("solicitudes")[replicas])
        ejes[2].text(posicion, statistics.fmean(errores[replicas]) + tope * 0.04, f"{fallidas} de {total}",
                     ha="center", fontsize=8)
    figura.savefig(ruta, dpi=200)
    plt.close(figura)


def graficar_reparto(reparto, ruta):
    corridas = sorted({(r, rep) for r, rep, _, _ in reparto if r > 1})
    if not corridas:
        return
    figura, eje = plt.subplots(figsize=(5, 2.8), layout="constrained")
    maximo = max(sum(1 for f in reparto if (f[0], f[1]) == c) for c in corridas)
    ancho = 0.8 / maximo
    for posicion, corrida in enumerate(corridas):
        filas = [f for f in reparto if (f[0], f[1]) == corrida]
        total = sum(f[3] for f in filas)
        for indice, fila in enumerate(filas):
            x = posicion + (indice - (len(filas) - 1) / 2) * ancho
            eje.bar(x, fila[3] / total * 100, width=ancho * 0.92, color=COLORES[3])
            eje.text(x, fila[3] / total * 100 + 1, str(fila[3]), ha="center", fontsize=7)
    eje.axhline(100 / maximo, color="#666666", linewidth=0.8, linestyle="--")
    eje.set_xticks(range(len(corridas)), [f"Repetición {rep}" for _, rep in corridas])
    eje.set_ylabel("% de las solicitudes")
    eje.set_title(f"Solicitudes atendidas por cada réplica ({maximo} réplicas)", fontsize=9)
    eje.set_ylim(0, 100)
    figura.savefig(ruta, dpi=200)
    plt.close(figura)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv", type=Path, help="CSV crudo generado por experimentos/b3/carga.py")
    parser.add_argument("--figuras", type=Path, default=RAIZ / "docs" / "figuras" / "b3")
    args = parser.parse_args()

    corridas = leer(args.csv)
    resumen = [resumir(r, rep, filas) for (r, rep), filas in sorted(corridas.items())]
    reparto = [(r, rep, replica, veces) for (r, rep), filas in sorted(corridas.items())
               for replica, veces in sorted(Counter(f["replica"] for f in filas).items())]

    base = args.csv.with_suffix("")
    guardar(base.with_name(base.name + "_resumen.csv"), COLUMNAS,
            [[f"{fila[c]:.3f}" if isinstance(fila[c], float) else fila[c] for c in COLUMNAS] for fila in resumen])
    guardar(base.with_name(base.name + "_reparto.csv"), ["replicas", "repeticion", "replica", "solicitudes"], reparto)

    args.figuras.mkdir(parents=True, exist_ok=True)
    graficar_comparacion(resumen, args.figuras / f"{base.name}_comparacion.png")
    graficar_reparto(reparto, args.figuras / f"{base.name}_reparto.png")

    for replicas in sorted({f["replicas"] for f in resumen}):
        filas = [f for f in resumen if f["replicas"] == replicas]
        print(f"{nombre(replicas)}: {statistics.fmean(f['solicitudes_s'] for f in filas):.1f} sol/s, "
              f"media {statistics.fmean(f['media_ms'] for f in filas):.2f} ms, "
              f"p95 {statistics.fmean(f['p95_ms'] for f in filas):.2f} ms, "
              f"errores {sum(f['fallidas'] for f in filas)}")


if __name__ == "__main__":
    main()
