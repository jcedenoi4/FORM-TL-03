"""B3: carga contra el gateway Nginx con una y tres réplicas de evaluacion.

Cada escenario usa el mismo número de solicitudes y de clientes. Cada cliente
tiene su propia conexión persistente y envía la siguiente solicitud cuando
recibe la respuesta anterior. Antes de medir, las réplicas se recrean y se
calientan con solicitudes que no se registran.
"""
import argparse
import csv
import http.client
import os
import statistics
import subprocess
import threading
import time
from pathlib import Path
from urllib.parse import urlsplit

RAIZ = Path(__file__).resolve().parents[2]
COLUMNAS = ["replicas", "repeticion", "cliente", "inicio_ms", "latencia_ms", "estado_http", "replica"]


def compose(*argumentos):
    resultado = subprocess.run(["docker", "compose", *argumentos], cwd=RAIZ,
                               capture_output=True, text=True, encoding="utf-8")
    if resultado.returncode != 0:
        raise SystemExit(f"Falló docker compose {' '.join(argumentos)}:\n{resultado.stderr.strip()}")


def rafaga(url, cabeceras, total, clientes):
    partes = urlsplit(url)
    ruta = f"{partes.path}?{partes.query}" if partes.query else partes.path
    pendientes = iter(range(total))
    candado = threading.Lock()
    salida = threading.Barrier(clientes)
    resultados = []

    def cliente(numero):
        conexion = http.client.HTTPConnection(partes.hostname, partes.port, timeout=15)
        salida.wait()
        while True:
            with candado:
                if next(pendientes, None) is None:
                    break
            inicio = time.perf_counter()
            try:
                conexion.request("GET", ruta, headers=cabeceras)
                respuesta = conexion.getresponse()
                respuesta.read()
                estado, replica = respuesta.status, respuesta.getheader("X-Replica", "")
            except (OSError, http.client.HTTPException):
                conexion.close()
                estado, replica = 0, ""
            resultados.append((numero, inicio, time.perf_counter() - inicio, estado, replica))
        conexion.close()

    hilos = [threading.Thread(target=cliente, args=(numero,)) for numero in range(1, clientes + 1)]
    for hilo in hilos:
        hilo.start()
    for hilo in hilos:
        hilo.join()
    return resultados


def exitosa(estado):
    return 200 <= estado < 300


def esperar_replicas(url, cabeceras, replicas, limite_s=120):
    fin = time.monotonic() + limite_s
    while time.monotonic() < fin:
        muestra = rafaga(url, cabeceras, 30, 3)
        if all(exitosa(fila[3]) for fila in muestra) and len({fila[4] for fila in muestra}) == replicas:
            return
        time.sleep(1)
    estados = sorted({fila[3] for fila in muestra})
    raise SystemExit(f"{url} no respondió 2xx desde {replicas} réplica(s) en {limite_s} s; "
                     f"últimos códigos HTTP: {estados}")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--ruta", required=True, help="Ruta GET que se mide, por ejemplo /api/v1/evaluaciones")
    parser.add_argument("--salida", type=Path, required=True, help="CSV crudo, normalmente en data/b3/")
    parser.add_argument("--solicitudes", type=int, default=500)
    parser.add_argument("--clientes", type=int, default=20)
    parser.add_argument("--calentamiento", type=int, default=100)
    parser.add_argument("--repeticiones", type=int, default=3)
    parser.add_argument("--replicas", type=int, nargs="+", default=[1, 3])
    parser.add_argument("--gateway", default=f"http://127.0.0.1:{os.environ.get('GATEWAY_PORT', '8080')}")
    args = parser.parse_args()

    if not args.ruta.startswith("/"):
        parser.error(f"la ruta debe empezar con /: {args.ruta}")
    if args.salida.exists():
        raise SystemExit(f"{args.salida} ya existe: los datos crudos no se sobrescriben.")
    url = args.gateway + args.ruta
    # El token lo emite la Parte A; se pasa por variable de entorno para no dejarlo en el historial.
    cabeceras = {"Authorization": f"Bearer {os.environ['B3_TOKEN']}"} if os.environ.get("B3_TOKEN") else {}

    compose("up", "-d", "--wait", "bd-evaluacion", "evaluacion", "gateway")
    args.salida.parent.mkdir(parents=True, exist_ok=True)
    with args.salida.open("w", newline="", encoding="utf-8") as archivo:
        escritor = csv.writer(archivo, lineterminator="\n")
        escritor.writerow(COLUMNAS)
        for repeticion in range(1, args.repeticiones + 1):
            # Se alterna el orden para que ningún escenario corra siempre primero.
            orden = args.replicas if repeticion % 2 else list(reversed(args.replicas))
            for replicas in orden:
                compose("up", "-d", "--wait", "--no-deps", "--force-recreate",
                        "--scale", f"evaluacion={replicas}", "evaluacion")
                esperar_replicas(url, cabeceras, replicas)
                if args.calentamiento:
                    rafaga(url, cabeceras, args.calentamiento, args.clientes)
                resultados = rafaga(url, cabeceras, args.solicitudes, args.clientes)

                origen = min(fila[1] for fila in resultados)
                for cliente, inicio, duracion, estado, replica in sorted(resultados, key=lambda fila: fila[1]):
                    escritor.writerow([replicas, repeticion, cliente, f"{(inicio - origen) * 1000:.3f}",
                                       f"{duracion * 1000:.3f}", estado, replica])
                archivo.flush()

                fin = max(fila[1] + fila[2] for fila in resultados)
                exitosas = sum(exitosa(fila[3]) for fila in resultados)
                media = statistics.fmean(fila[2] for fila in resultados) * 1000
                print(f"{replicas} réplica(s), repetición {repeticion}: {exitosas}/{len(resultados)} exitosas, "
                      f"{len(resultados) / (fin - origen):.1f} sol/s, media {media:.2f} ms", flush=True)


if __name__ == "__main__":
    main()
