# B1 — Efecto del multi-stage build

Responsable: Cedeño Intriago Jilmar Jesus.

## Día 2 — Procedimiento de medición

1. Actualizar el repositorio y comprobar que la Parte A esté implementada.
2. Abrir Docker Desktop y verificar que usa contenedores Linux.
3. Desde la raíz del repositorio:

```powershell
python .\experimentos\b1\medir_b1.py --preflight
python .\experimentos\b1\medir_b1.py
```

Se requieren Python 3 (sin bibliotecas externas), Docker Engine, Docker
Compose v2 y acceso al registro de las imágenes base. No se necesita el
archivo .env del entorno grupal: el script genera credenciales desechables
y crea una base PostgreSQL aislada con las migraciones del repositorio.
No detiene contenedores existentes ni realiza una limpieza global de Docker.

### Condiciones

- Se prueban las dos variantes a partir de la misma versión del código.
- Tres repeticiones por variante, alternando el orden de construcción.
- Las imágenes base se descargan antes de empezar el cronómetro.
- Construcción sin caché: `docker build --no-cache`.
- Construcción con caché: se añade un comentario Java a una copia temporal,
  sin cambiar el archivo original ni modificar las dependencias. Se vuelve
  a construir sin `--no-cache`.
- Tamaño: bytes obtenidos de `docker image inspect` después de reconstruir. La cifra mostrada por docker image ls puede representar almacenamiento en disco; la comparación usa siempre el mismo atributo Size en bytes del inspect.
- Arranque: tiempo transcurrido desde `docker run` hasta `healthy`, con
  PostgreSQL operativo. Se verifica además HTTP 401 al consultar sin JWT.
- Se conserva el código del commit, el hash de la fuente, el entorno de
  Docker y los registros de construcción para comprobar reproducibilidad.

### Resultados y evidencias

Cada ejecución crea un directorio con fecha, hora y un identificador único
en `data/b1/`. Contiene `b1.csv`, `entorno.json`, `logs/` y
`SHA256SUMS` del CSV. Los resultados parciales se conservan como tales;
solo una ejecución con estado completo y tres mediciones por variante
debe pasar al análisis del día 3.

Las evidencias del día 2 pueden tomarse del terminal real con el usuario,
equipo, fecha y hora que imprime el programa. Guardar las capturas en
`evidencias/capturas/b1/`. Para mostrar ambas imágenes, una vez acabada la
ejecución:

```powershell
Get-Date
whoami
hostname
docker image ls evaluacion-b1
```

No modificar capturas, CSV ni logs para simular datos. Los tiempos,
tablas, gráficos y conclusiones se analizan después, en el día 3.

## Ejecución del 11/12/2026

- Código evaluado: 982b310.
- Inicio: 19:17:35; fin: 19:29:36 (UTC-05:00).
- Resultado: seis filas válidas, tres por variante, healthy y HTTP 401 en todas.
- Datos originales: [b1.csv](../../data/b1/20261211t191735-6d19f3/b1.csv).
- Entorno: [entorno.json](../../data/b1/20261211t191735-6d19f3/entorno.json).
- Integridad: [SHA256SUMS](../../data/b1/20261211t191735-6d19f3/SHA256SUMS).
- Capturas: [ejecución completa](../../evidencias/capturas/b1/b1-01-ejecucion-experimento.png)
  y [tamaños y mediciones](../../evidencias/capturas/b1/b1-02-tamanos-y-mediciones.png).

El comando terminó correctamente y eliminó solo el proyecto PostgreSQL
temporal del experimento, conservando las imágenes para comprobar su tamaño.

## Día 3 - Análisis de las mediciones

Desde la raíz del repositorio, con R 4.6 o posterior:

```powershell
Rscript analysis/b1/analizar_b1.R
```

El script verifica el SHA-256 y las seis filas de la ejecución del 11/12/2026.
Genera el [resumen CSV](../../data/b1/20261211t191735-6d19f3/b1_resumen.csv)
con medias, desviaciones estándar muestrales, mínimos, máximos y reducciones
porcentuales. También genera [las tablas](../../docs/figuras/b1/tablas_b1.tex)
y los gráficos de [tamaño](../../docs/figuras/b1/b1-tamano-promedio.png) y
[tiempos](../../docs/figuras/b1/b1-tiempos-promedio.png) usados en la
[sección B1](../../docs/secciones/b1.tex) del informe.
