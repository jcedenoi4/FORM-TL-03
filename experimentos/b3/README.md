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
El token se genera en la misma terminal de PowerShell y vence en una hora. Para
mostrar el escalado a mano:

```powershell
docker compose up -d --build --wait
docker compose up -d --wait --scale evaluacion=3
$env:B3_TOKEN = python docs/api/token_demo.py
1..6 | ForEach-Object { (Invoke-WebRequest "http://localhost:8080/api/v1/evaluaciones?pagina=1&tamano=20" -Headers @{ Authorization = "Bearer $env:B3_TOKEN" } -UseBasicParsing).Headers["X-Replica"] }
docker compose logs gateway --no-log-prefix --tail 6
```

La medición definitiva se ejecutó con:

```powershell
$env:B3_TOKEN = python docs/api/token_demo.py
python experimentos/b3/carga.py --ruta "/api/v1/evaluaciones?pagina=1&tamano=20" --salida data/b3/evaluaciones.csv
python analysis/b3/analizar.py data/b3/evaluaciones.csv
```

`carga.py` no sobrescribe un CSV existente; para repetirla se indica otro nombre en
`--salida`. La repetición complementaria agrega `--calentamiento 3000` y guarda
`data/b3/evaluaciones_calentamiento3000.csv`.

## Estado

El 13/12/2026 se midió `GET /api/v1/evaluaciones` con el JWT del docente
`b225776d-02a5-425e-abbf-8309281ba809`, que integra el tribunal de los datos de
`deploy/db`. Las 3000 solicitudes respondieron 200 y, con tres réplicas, cada una
atendió 166 o 167 por repetición. El rendimiento medio fue de 1321 solicitudes/s
con una réplica y de 914 con tres, y el p95 pasó de 24,8 a 37,8 ms. La discusión
está en `docs/secciones/b3.tex`.

| Archivo | Contenido |
| --- | --- |
| `data/b3/evaluaciones*.csv` | Datos crudos, resumen por repetición y reparto por réplica |
| `data/b3/evaluaciones_calentamiento3000*.csv` | Repetición con 3000 solicitudes de calentamiento |
| `data/b3/preliminar_salud*.csv` | Verificación del 11/12 sobre `/actuator/health`, antes de la API |
| `data/b3/SHA256SUMS` | Sumas de todos los CSV de B3 |
| `docs/figuras/b3/` | Diagrama y gráficos |
| `evidencias/capturas/b3/` | Salidas de ejecución, muestra de CPU y capturas |

Si la ruta no responde 2xx desde todas las réplicas, el script se detiene e indica
los códigos HTTP recibidos, sin registrar datos.
