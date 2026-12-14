# GA-PE-U2 — Práctica experimental de la Unidad 2

PFC BCCP: Sistema de gestión de documentos de pre-sustentaciones.
Microservicio seleccionado: Evaluación y actas. Se conserva el taller FORM-TL-03
y su contrato original en `docs/api/openapi.yaml`.

## Estado de la práctica

- Día 1 (Jilmar): Dockerfile de una etapa, Dockerfile multietapa, .dockerignore y base Java 21 / Spring Boot con healthcheck.
- Día 2 (Jilmar): [script y protocolo B1](experimentos/b1/README.md); tres repeticiones por variante ejecutadas, CSV original y evidencias guardados.
- Día 3 (Jilmar): [análisis B1](experimentos/b1/README.md#día-3---análisis-de-las-mediciones), CSV de resumen, tablas, gráficos, discusión y conclusión en el informe.
- B3 (Darwin): gateway Nginx y [medición con una y tres réplicas](experimentos/b3/README.md) sobre la consulta autenticada de evaluaciones; CSV, gráficos, evidencias y análisis en el informe.
- Parte A (Leonel): evaluaciones con JWT y PostgreSQL, generación de actas y descarga de versiones en PDF desde MinIO. [Pruebas con Postman y emisión del token](docs/api/README.md).
- B2 (Angello): [protocolo de recuperación y persistencia](experimentos/b2/README.md). Para medir la API protegida se requiere un token vigente.

## Organización

| Ruta | Contenido |
| --- | --- |
| src/evaluacion/ | Microservicio, Dockerfile multietapa y Dockerfile.single |
| deploy/ | Scripts iniciales de PostgreSQL y configuración de Nginx |
| experimentos/ | Scripts de B1, B2 y B3 |
| data/ | CSV experimentales y SHA256SUMS, al ejecutar los experimentos |
| analysis/ | Scripts de análisis |
| docs/api/ | Contrato del taller, colección Postman y token local |
| docs/figuras/ | Gráficos y diagramas |
| docs/secciones/ | Secciones del informe |
| evidencias/capturas/ | Capturas reales de ejecución |

## Comprobación de la contenerización (día 1)

Requiere Docker Desktop activo con motor Linux. Desde la raíz:

```powershell
docker build -f src/evaluacion/Dockerfile.single -t evaluacion:b1-single src/evaluacion
docker build -f src/evaluacion/Dockerfile -t evaluacion:b1-multi src/evaluacion
docker image ls evaluacion
```

Para comparar los arranques en B1, usar la misma base, variables de entorno y
versión del código en las dos variantes. El indicador de salud consulta PostgreSQL.

## Despliegue grupal

En el primer arranque, copiar `.env.example` a `.env`. Reemplazar la contraseña
y definir un `JWT_SECRET` aleatorio de al menos 32 bytes. Configurar también
`MINIO_USUARIO` y una `MINIO_CLAVE` propia de al menos ocho caracteres.
Si ya se tenía un archivo `.env`, añadir esas dos variables y conservar los
datos de acceso de PostgreSQL. Desde la raíz, ejecutar
`docker compose up --build -d --wait` y consultar
`http://localhost:8080/actuator/health`. Portainer escucha en `http://localhost:9000`.
Los archivos de `deploy/db` se ejecutan al inicializar el volumen de PostgreSQL.

Si el volumen ya existía antes de integrar las actas, aplicar la migración
una vez con la base en marcha. El script conserva las notas que ya existan.

```powershell
docker compose exec -T bd-evaluacion sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f /docker-entrypoint-initdb.d/03-actas.sql'
```

El servicio guarda cada PDF en el bucket privado `actas-bccp`. Compose usa
la [imagen comunitaria de MinIO](https://github.com/intikhab49/minio-from-source)
fijada en el archivo de despliegue y limita su acceso a la red interna.

El punto de entrada es el gateway Nginx en `http://localhost:8080`; el microservicio
no publica su puerto para poder escalarlo con `docker compose up -d --scale evaluacion=3`.

Para las pruebas autenticadas de B2 y B3, ejecutar en la misma terminal de PowerShell
que se usará para medir (Python 3). Renovar el token después de una hora.

```powershell
$env:B2_TOKEN = python docs/api/token_demo.py
$env:B3_TOKEN = $env:B2_TOKEN
```

## Informe LaTeX

Archivo principal: `docs/informe_practica.tex`. Desde docs, con MiKTeX o TeX Live
y las dependencias Latin Modern, TikZ, biblatex, biblatex-ieee, biber,
babel con español, geometry, hyperref y graphicx:

```text
pdflatex informe_practica.tex
biber informe_practica
pdflatex informe_practica.tex
pdflatex informe_practica.tex
```

## Evidencias de ejecución

El 12 de diciembre de 2026 se realizaron siete pruebas en Postman,
todas aprobadas, incluyendo la autenticación JWT, el registro de
evaluaciones y la generación y descarga de actas en PDF.

- [Capturas de ejecución](evidencias/capturas/parte-a)
- [Informe de la práctica](docs/informe_practica.pdf)

## Video de respaldo

[GA-PE-U2 — SUM · Demostración y experimentos · PFC BCCP (Grupo CMSZ)](https://youtu.be/-8_Mf1vDeQc)

Video no listado. Muestra la demostración del sistema contenerizado —clon del
repositorio, `.env`, `docker compose up` y las pruebas en Postman— y los tres
experimentos de la práctica. Participan los cuatro integrantes con rostro y voz.
