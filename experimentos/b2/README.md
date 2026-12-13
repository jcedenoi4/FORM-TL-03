# B2 — Recuperación ante fallos

Mide qué responde el servicio cuando cae su base, cuánto tarda en volver tras terminarse su
proceso y si los datos sobreviven al reinicio del contenedor.

| Escenario | Qué hace | Qué registra |
|---|---|---|
| Control | pide la ruta protegida sin token | código de rechazo (401) |
| E1 | detiene `bd-evaluacion` y consulta con un JWT válido | código y cuerpo de `/api/v1/evaluaciones`, código de `/actuator/health`, tiempo hasta el error y hasta la primera respuesta 200 al volver la base |
| E2 | termina la JVM desde dentro (`docker exec … kill -15 1`) | tiempo hasta que la política de reinicio levanta el contenedor y hasta la primera respuesta 200 |
| E3 | inserta una fila, reinicia y recrea el contenedor de la base | si el dato sobrevive (volumen `datos-evaluacion`) |

Escrito en **Java 21**, el mismo lenguaje del servicio. Sin Maven ni dependencias: son
programas de un solo archivo que el JDK compila en memoria. El token HS256 se firma dentro del
programa con el `JWT_SECRET` del `.env`; no hay credenciales escritas en el código.

```powershell
chcp 65001
copy .env.example .env
docker compose up -d --wait
java experimentos/b2/MedirB2.java --repeticiones 5
java analysis/b2/AnalizarB2.java
```

Salidas: `data/b2/mediciones.csv` (una fila por escenario y repetición), `resumen.csv`
(tiempos), `resumen_codigos.csv` (códigos por escenario) y `docs/figuras/b2/recuperacion.png`.

Argumentos: `--repeticiones`, `--url`, `--salida`, `--ruta` y `--docente` en el medidor;
`--entrada`, `--salida` y `--figura` en el análisis. Si se pasa `--token`, se usa ese en lugar
de firmarlo.

## Corrida definitiva (13 de diciembre de 2026)

Cinco repeticiones con la Parte A integrada y PostgreSQL conectado, en Windows 11 con Docker
Desktop y Java 21.

| Escenario | Código | Tiempo |
|---|---|---|
| Sin token | 401 (5 de 5) | — |
| API con la base detenida | 500 (5 de 5) | 2,05 s (2,05–2,07) |
| Salud con la base detenida | 503 (5 de 5) | — |
| API al volver la base | 200 (5 de 5) | 0,41 s (0,07–1,69) |
| Servicio terminado y reiniciado | 200 (5 de 5) | 7,62 s (6,03–9,05) |
| Persistencia tras reiniciar la base | 200 (1 de 1) | — |
| Persistencia tras recrear el contenedor | 200 (1 de 1) | — |

El contenedor vuelve a estar en marcha en 0,67–0,76 s; el resto del tiempo es el arranque de la
JVM. Los 2,05 s del error los impone el plazo del *pool* (`connection-timeout` de 2000 ms), no
la base. El primer intento tras la caída de la base tarda 1,69 s y el resto 0,07–0,12 s: es el
coste de descartar las conexiones rotas del *pool*.

La captura `evidencias/capturas/b2/b2-01-ejecucion-completa.png` es una corrida de
**demostración** de una sola repetición (13/12, 14:07), hecha para dejar evidencia con identidad
del equipo. Sus tiempos (2,065 s y 7,758 s) difieren en milésimas de la serie de cinco
repeticiones de la tabla, que es la que se analiza en el informe.

## Estado

**Definitiva.** La corrida preliminar del 11 de diciembre se hizo con un servicio sin base de
datos conectada: la API respondía 404 y el *healthcheck* seguía en `UP`. Esa corrida queda como
antecedente de las expectativas que la corrida definitiva refutó; los datos que cuentan son los
del 13 de diciembre.

## Trampas que el programa evita

- **Tres formas de «matar» y solo una sirve para probar la política:**
  - `docker compose stop`: parada manual; `unless-stopped` la respeta y **no reinicia**.
  - `docker kill` desde el host: también cuenta como parada manual; el contenedor queda `Exited (137)`.
  - `docker kill -9 1` dentro del contenedor: el **PID 1 de un *namespace* ignora SIGKILL**.
  - **Sí funciona** `docker exec <id> kill -15 1`: la JVM atiende SIGTERM, el contenedor sale y la
    política lo levanta. Por eso E2 usa SIGTERM.
- El reinicio es tan rápido que el estado `exited` casi no se observa: la evidencia es que
  **`StartedAt` cambie**, no que el estado pase por `exited`.
- `docker compose down -v` borra el volumen: nunca se usa aquí, porque E3 depende de que sobreviva.
- Los decimales se escriben con `Locale.ROOT`: en un equipo en español `String.format("%.2f", …)`
  produce `3,26` y rompería el CSV.
