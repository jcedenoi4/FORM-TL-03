"""B1: comparación de imágenes de Evaluación y actas, sin modificar la fuente."""
import argparse
import csv
import getpass
import hashlib
import json
import os
from pathlib import Path
import platform
import secrets
import shutil
import subprocess
import tempfile
import time
from datetime import datetime

ROOT = Path(__file__).resolve().parents[2]
SERVICE = ROOT / "src" / "evaluacion"
JAVA = Path("src/main/java/ec/edu/uteq/presus/evaluacion/EvaluacionApplication.java")
VARIANTS = {"single": "Dockerfile.single", "multi": "Dockerfile"}
FIELDS = [
    "fecha_hora", "repeticion", "variante", "orden", "commit",
    "fuente_sha256", "fuente_modificada_sha256", "imagen_id",
    "tamano_bytes", "build_sin_cache_s", "build_con_cache_s",
    "arranque_saludable_s", "estado_salud", "http_sin_token",
]


def timestamp():
    return datetime.now().astimezone().isoformat(timespec="seconds")


def run(args, log=None, timeout=1800):
    if log is None:
        p = subprocess.run(args, cwd=ROOT, capture_output=True, text=True,
                           encoding="utf-8", errors="replace", timeout=timeout)
        if p.returncode:
            raise RuntimeError(f"{' '.join(args[:3])}: {p.stderr.strip() or p.stdout.strip()}")
        return p.stdout.strip()
    with log.open("w", encoding="utf-8") as f:
        p = subprocess.run(args, cwd=ROOT, stdout=f, stderr=subprocess.STDOUT,
                           timeout=timeout)
    if p.returncode:
        raise RuntimeError(f"Falló {' '.join(args[:3])}; consultar {log}")
    return ""


def hash_tree(path):
    h = hashlib.sha256()
    for item in sorted(path.rglob("*")):
        if item.is_file():
            h.update(item.relative_to(path).as_posix().encode("utf-8"))
            h.update(b"\0")
            h.update(item.read_bytes())
            h.update(b"\0")
    return h.hexdigest()


def preflight():
    for file in [SERVICE / JAVA, SERVICE / "pom.xml",
                 SERVICE / "Dockerfile", SERVICE / "Dockerfile.single",
                 ROOT / "docker-compose.yml"]:
        if not file.is_file():
            raise RuntimeError(f"Falta {file.relative_to(ROOT)}")
    java_files = SERVICE.glob("src/main/java/**/*.java")
    if not any("@RestController" in file.read_text(encoding="utf-8")
               for file in java_files):
        raise RuntimeError("API REST pendiente: actualizar main antes de medir B1.")
    if not (ROOT / "deploy" / "db").is_dir():
        raise RuntimeError("Faltan las migraciones de PostgreSQL de la Parte A.")
    # El motor debe estar disponible; no iniciar ni detener proyectos ajenos.
    return json.loads(run(["docker", "info", "--format", "{{json .}}"], timeout=30))


def build(context, dockerfile, tag, no_cache, log):
    args = ["docker", "build", "--progress=plain", "-f",
            str(context / dockerfile), "-t", tag]
    if no_cache:
        args.append("--no-cache")
    args.append(str(context))
    t = time.perf_counter()
    run(args, log=log)
    return time.perf_counter() - t


def health(name, timeout=150):
    end = time.perf_counter() + timeout
    last = "starting"
    while time.perf_counter() < end:
        data = json.loads(run(["docker", "inspect", name, "--format", "{{json .State}}"],
                              timeout=15))
        last = data.get("Health", {}).get("Status", "sin-healthcheck")
        if last == "healthy":
            return last
        if not data.get("Running") or last == "unhealthy":
            break
        time.sleep(0.5)
    raise RuntimeError(f"El contenedor {name} no alcanzó healthy: {last}")


def measure_start(tag, project, env_file, name, out):
    try:
        t = time.perf_counter()
        run(["docker", "run", "-d", "--name", name,
             "--network", project + "_interna", "--env-file", str(env_file),
             "-e", "DB_URL=jdbc:postgresql://bd-evaluacion:5432/evaluacion",
             tag], log=out / (name + "-run.log"), timeout=120)
        state = health(name)
        elapsed = time.perf_counter() - t
        # La comprobación funcional evita medir accidentalmente el esqueleto.
        code = run(["docker", "exec", name, "curl", "-sS", "-o", "/dev/null",
                    "-w", "%{http_code}", "http://127.0.0.1:8003/api/v1/evaluaciones"],
                   timeout=15)
        if code != "401":
            raise RuntimeError(f"Consulta protegida sin token: HTTP {code}, esperado 401")
        return elapsed, state, code
    finally:
        # Solo se limpia el contenedor de esta repetición, nunca los ajenos.
        subprocess.run(["docker", "logs", name], cwd=ROOT,
                       stdout=(out / (name + "-app.log")).open("wb"),
                       stderr=subprocess.STDOUT, check=False, timeout=30)
        subprocess.run(["docker", "rm", "-f", name], cwd=ROOT,
                       capture_output=True, check=False, timeout=30)


def manifest(out):
    csv_path = out / "b1.csv"
    if csv_path.is_file():
        digest = hashlib.sha256(csv_path.read_bytes()).hexdigest()
        (out / "SHA256SUMS").write_text(f"{digest}  b1.csv\n", encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repeticiones", type=int, default=3)
    parser.add_argument("--preflight", action="store_true")
    args = parser.parse_args()
    if args.repeticiones < 3:
        parser.error("Se requieren al menos tres repeticiones por variante.")
    info = preflight()
    commit = run(["git", "rev-parse", "HEAD"], timeout=15)
    status = run(["git", "status", "--porcelain", "--", "src/evaluacion",
                  "deploy", "docker-compose.yml"], timeout=15)
    if status:
        raise RuntimeError("Hay cambios locales en aplicación/despliegue; revisar antes de medir.")
    print(f"Equipo: {platform.node()} | Usuario: {getpass.getuser()} | {timestamp()}", flush=True)
    print(f"Commit: {commit} | Docker: {info.get('ServerVersion')}", flush=True)
    if args.preflight:
        print("Preflight OK: código REST, migraciones, Docker y fuente versionada.")
        return
    ident = datetime.now().strftime("%Y%m%dt%H%M%S").lower() + "-" + secrets.token_hex(3)
    project = "b1-" + ident
    out = ROOT / "data" / "b1" / ident
    out.mkdir(parents=True, exist_ok=False)
    logdir = out / "logs"
    logdir.mkdir()
    metadata = {
        "inicio": timestamp(), "commit": commit, "usuario": getpass.getuser(),
        "equipo": platform.node(), "sistema": platform.platform(),
        "procesador": os.environ.get("PROCESSOR_IDENTIFIER", platform.processor()),
        "cpu_logicas_host": os.cpu_count(), "docker_version": info.get("ServerVersion"),
        "cpus_docker": info.get("NCPU"), "memoria_docker_bytes": info.get("MemTotal"),
        "arquitectura": info.get("Architecture"), "repeticiones": args.repeticiones,
        "condiciones": "Sin caché: --no-cache. Con caché: comentario en una línea Java. "
        "Base de datos aislada y preparada antes de cronometrar arranque.",
        "estado": "en ejecución",
    }
    metadata_path = out / "entorno.json"
    metadata_path.write_text(json.dumps(metadata, ensure_ascii=False, indent=2), encoding="utf-8")
    try:
        with tempfile.TemporaryDirectory(prefix="ga-pe-u2-b1-") as temp:
            temp = Path(temp)
            env_file = temp / ".env"
            env_file.write_text("DB_USUARIO=evaluacion\nDB_CONTRASENA=" + secrets.token_hex(24)
                                + "\nJWT_SECRET=" + secrets.token_hex(32)
                                + "\nMINIO_USUARIO=prueba_b1\nMINIO_CLAVE=" + secrets.token_hex(24) + "\n",
                                encoding="utf-8")
            # Descarga de bases fuera del cronómetro: no confundir pull con build.
            images = set()
            for dockerfile in VARIANTS.values():
                for line in (SERVICE / dockerfile).read_text(encoding="utf-8").splitlines():
                    if line.strip().upper().startswith("FROM "):
                        images.add(line.split()[1])
            for index, image in enumerate(sorted(images), 1):
                print(f"Preparando imagen base {image}", flush=True)
                run(["docker", "pull", image], log=logdir / f"base-{index}.log")
            compose = ["docker", "compose", "-p", project, "--env-file",
                       str(env_file), "-f", str(ROOT / "docker-compose.yml")]
            try:
                print("Preparando PostgreSQL de prueba (proyecto aislado).", flush=True)
                run(compose + ["up", "-d", "--wait", "--wait-timeout", "150", "bd-evaluacion"],
                    log=logdir / "bd-inicio.log", timeout=300)
                with (out / "b1.csv").open("x", newline="", encoding="utf-8") as output:
                    writer = csv.DictWriter(output, fieldnames=FIELDS)
                    writer.writeheader()
                    output.flush()
                    for rep in range(1, args.repeticiones + 1):
                        order = ("single", "multi") if rep % 2 else ("multi", "single")
                        for position, kind in enumerate(order, 1):
                            context = temp / f"r{rep}-{kind}"
                            shutil.copytree(SERVICE, context, ignore=shutil.ignore_patterns(
                                "target", ".git", ".idea", ".vscode", ".env", ".env.*",
                                "__pycache__", "*.log", "*.iml"))
                            original = hash_tree(context)
                            tag = f"evaluacion-b1:{ident}-{kind}"
                            print(f"\n[{timestamp()}] Repetición {rep}/{args.repeticiones} / {kind}", flush=True)
                            print("Construcción sin caché...", flush=True)
                            cold = build(context, VARIANTS[kind], tag, True,
                                         logdir / f"r{rep}-{kind}-sin-cache.log")
                            source = context / JAVA
                            with source.open("ab") as f:
                                f.write(f"\n// B1: cambio experimental {rep}.\n".encode("utf-8"))
                            changed = hash_tree(context)
                            print("Construcción con caché, tras cambiar una línea Java...", flush=True)
                            warm = build(context, VARIANTS[kind], tag, False,
                                         logdir / f"r{rep}-{kind}-con-cache.log")
                            image_id, size = run(["docker", "image", "inspect", tag,
                                                 "--format", "{{.Id}}|{{.Size}}"]).split("|")
                            print("Midiendo arranque hasta healthy...", flush=True)
                            startup, state, code = measure_start(tag, project, env_file,
                                f"{project}-r{rep}-{kind}", logdir)
                            row = dict(fecha_hora=timestamp(), repeticion=rep, variante=kind,
                                       orden=position, commit=commit, fuente_sha256=original,
                                       fuente_modificada_sha256=changed, imagen_id=image_id,
                                       tamano_bytes=int(size), build_sin_cache_s=round(cold, 6),
                                       build_con_cache_s=round(warm, 6),
                                       arranque_saludable_s=round(startup, 6),
                                       estado_salud=state, http_sin_token=code)
                            writer.writerow(row)
                            output.flush()
                            print(f"RESULTADO r{rep} {kind}: {size} bytes | "
                                  f"sin caché {cold:.3f}s | con caché {warm:.3f}s | "
                                  f"healthy {startup:.3f}s | HTTP {code}", flush=True)
                        # Comparación visible para la evidencia de la rúbrica.
                        print(run(["docker", "image", "ls", "evaluacion-b1",
                                   "--format", "{{.Repository}}:{{.Tag}}  {{.Size}}  {{.ID}}"]), flush=True)
            finally:
                # Solo red/volumen privados de este proyecto de prueba.
                try:
                    run(compose + ["down", "--volumes"], log=logdir / "bd-fin.log", timeout=180)
                except Exception as e:
                    print(f"Advertencia al limpiar proyecto {project}: {e}", flush=True)
        metadata["estado"] = "completo"
        print(f"\nB1 finalizado: {out / 'b1.csv'}", flush=True)
    except Exception as exc:
        metadata["estado"] = "incompleto"
        metadata["error"] = str(exc)
        raise
    finally:
        metadata["fin"] = timestamp()
        metadata_path.write_text(json.dumps(metadata, ensure_ascii=False, indent=2),
                                 encoding="utf-8")
        manifest(out)


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, OSError, subprocess.TimeoutExpired) as error:
        print(f"ERROR B1: {error}", flush=True)
        raise SystemExit(1)
