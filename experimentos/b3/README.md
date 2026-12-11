# B3 — Escalado horizontal

Nginx (`deploy/nginx/default.conf`) es el punto de entrada en `localhost:8080` y
reparte por round robin entre las réplicas del servicio `evaluacion`. Las réplicas
se descubren por el DNS de Docker, por lo que basta con `--scale` para pasar de una
a tres sin reiniciar el gateway.

`carga.py` levanta la composición, recrea `evaluacion` con 1 y 3 réplicas, espera a
que el gateway responda desde todas, envía 100 solicitudes de calentamiento y
registra 500 solicitudes de 20 clientes concurrentes. Repite tres veces y alterna el
orden de los escenarios. El CSV crudo guarda una fila por solicitud con la latencia,
el código HTTP y la réplica que atendió (cabecera `X-Replica`).
`analysis/b3/analizar.py` calcula el resumen por corrida, el reparto por réplica y
los gráficos de `docs/figuras/b3/`.

Requiere el archivo `.env` de la raíz, Docker Desktop y Python 3.12 con matplotlib.
Para mostrar el escalado a mano:

```powershell
docker compose up -d --build --wait
docker compose up -d --wait --scale evaluacion=3
1..6 | ForEach-Object { (Invoke-WebRequest http://localhost:8080/actuator/health -UseBasicParsing).Headers["X-Replica"] }
docker compose logs gateway --tail 6
```

La prueba preliminar se ejecutó con:

```powershell
python experimentos/b3/carga.py --ruta /actuator/health --salida data/b3/preliminar_salud.csv
python analysis/b3/analizar.py data/b3/preliminar_salud.csv
```

## Estado

El 11/12/2026 se verificó el gateway con una y tres réplicas y se ejecutó una
prueba preliminar sobre `/actuator/health`, la única ruta que expone hoy el
servicio. Sus datos tienen el prefijo `preliminar_salud` y sirven para comprobar el
balanceo y los scripts; no son el resultado de B3, porque esa ruta no valida JWT
ni consulta PostgreSQL.

La medición definitiva queda pendiente de que la Parte A implemente
`GET /api/v1/evaluaciones` y la emisión del JWT. Con el token del docente
`b225776d-02a5-425e-abbf-8309281ba809`, que integra el tribunal de los datos de
`deploy/db/02-datos.sql`:

```powershell
$env:B3_TOKEN = "<token emitido por la Parte A>"
python experimentos/b3/carga.py --ruta "/api/v1/evaluaciones?pagina=1&tamano=20" --salida data/b3/evaluaciones.csv
python analysis/b3/analizar.py data/b3/evaluaciones.csv
```

Si la ruta no responde 2xx desde todas las réplicas, el script se detiene e indica
los códigos HTTP recibidos, sin registrar datos.
