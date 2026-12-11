# B2 — Recuperación ante fallos

Mide tres cosas sobre el sistema en marcha:

| Escenario | Qué hace | Qué registra |
|---|---|---|
| E1 | `docker compose stop bd-evaluacion` | código y cuerpo de la API, código de `/actuator/health`, salud de los dos contenedores, tiempo hasta que la base vuelve a `healthy` y hasta la primera respuesta 200 |
| E2 | termina la JVM desde dentro (`docker exec … kill -15 1`) | tiempo hasta que la política de reinicio levanta el contenedor y hasta la primera respuesta 200, con `RestartCount` antes y después |
| E3 | inserta una fila y reinicia y recrea el contenedor de la base | si el dato sobrevive (persistencia del volumen `datos-evaluacion`) |

Está escrito en **Java 21**, el mismo lenguaje del servicio. No usa Maven ni dependencias: son
programas de un solo archivo que el JDK compila en memoria al ejecutarlos.

```powershell
chcp 65001
copy .env.example .env
docker compose up -d --wait
$env:B2_TOKEN = python docs/api/token_demo.py
java experimentos/b2/MedirB2.java --repeticiones 5
java analysis/b2/AnalizarB2.java
```

Salida: `data/b2/mediciones.csv` (una fila por escenario y repetición), `data/b2/resumen.csv` y
`docs/figuras/b2/recuperacion.png`.

Argumentos: `--repeticiones`, `--url` y `--salida` en el medidor; `--entrada`, `--salida` y
`--figura` en el análisis. `chcp 65001` solo mejora los acentos en la consola; los archivos siempre
se escriben en UTF-8.

La decisión de Java: el experimento acompaña al servicio (Spring Boot 21) y su autor mantiene un
solo lenguaje en su aporte. El experimento B3 está en Python porque su autor lo eligió así; cada
experimento documenta su herramienta y no se mezclan dentro de uno.

## Primera corrida (11 de diciembre de 2026, 16:31–16:33)

Cinco repeticiones con el sistema recién construido, en un equipo con Windows 11, Docker Desktop
y el servicio en Java 21.

| Escenario | Resultado |
|---|---|
| E1 · API con la base caída | **404** en `/api/v1/evaluaciones` (la ruta aún no existe) y `/actuator/health` en **200 / `UP`** |
| E1 · vuelve la base | primera respuesta 200 en **0,01 s** sin reiniciar el servicio |
| E2 · servicio terminado | contenedor reiniciado en **0,64–0,73 s**; primera respuesta 200 a los **4,48–5,42 s** (media **4,83 s**) |
| E3 · persistencia | la fila sobrevive al reinicio y a recrear el contenedor (1 → 1) |

Interpretación: el *liveness* no detecta la caída de la base porque el servicio todavía no la usa
(ver «Estado»). El reinicio de la política es casi inmediato (0,7 s), pero la JVM tarda unos 4 s en
volver a atender: la recuperación real la domina el arranque de la aplicación, no Docker.

## Estado

El 11/12/2026 el servicio solo expone `/actuator/health`: la Parte A todavía no implementa
`/api/v1/evaluaciones`. Por eso:

- **E1 mide la salud, no el error de negocio.** Como el servicio aún no usa PostgreSQL
  (`pom.xml` solo declara `web` y `actuator`), al detener la base el *liveness* sigue en `UP`
  y la API de datos responde 404, no 5xx. Es un hallazgo real: **el healthcheck no detecta la
  caída de la base**. El 5xx del contrato se medirá cuando la Parte A conecte la base.
- **E2 y E3 sí son definitivos**: no dependen de los endpoints. Miden la política de reinicio
  y la persistencia del volumen.

Cuando la Parte A esté integrada, se repite E1 y se reemplazan las filas de E1.

## Trampas que el programa evita

- **Tres formas de «matar» y solo una sirve para probar la política:**
  - `docker compose stop`: parada manual; `unless-stopped` la respeta y **no reinicia**.
  - `docker kill` desde el host: también cuenta como parada manual; el contenedor queda `Exited (137)`.
  - `docker kill -9 1` dentro del contenedor: el **PID 1 de un *namespace* ignora SIGKILL**.
  - **Sí funciona** `docker exec <id> kill -15 1`: la JVM atiende SIGTERM, el contenedor sale y la
    política lo levanta. Por eso E2 usa SIGTERM.
- El contenedor se reinicia en menos de un segundo, así que el estado `exited` casi no se observa:
  la evidencia del reinicio es que **`StartedAt` cambie**, no que el estado pase por `exited`.
- `docker compose down -v` borra el volumen: nunca se usa aquí, porque E3 depende de que el
  volumen sobreviva.
- Los decimales se escriben con `Locale.ROOT`: en un equipo configurado en español,
  `String.format("%.2f", …)` produce `3,26` y rompería el CSV.
