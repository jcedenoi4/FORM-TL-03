# GA-PE-U2 — Práctica experimental de la Unidad 2

PFC BCCP: Sistema de gestión de documentos de pre-sustentaciones.
Microservicio seleccionado: Evaluación y actas. Se conserva el taller FORM-TL-03
y su contrato original en `docs/api/openapi.yaml`.

## Estado de la práctica

- Día 1 (Jilmar): Dockerfile de una etapa, Dockerfile multietapa, .dockerignore y base Java 21 / Spring Boot con healthcheck.
- Día 2 (Jilmar): script de B1 y ejecución de tres repeticiones, pendiente.
- Día 3 (Jilmar): CSV, tablas, gráficos, discusión y conclusiones, pendiente.
- B3 (Darwin): gateway Nginx, escalado a tres réplicas y scripts de carga verificados sobre /actuator/health; la medición con la API queda pendiente de la Parte A (ver experimentos/b3).
- Parte A y B2: pendientes de los integrantes responsables. La composición y el módulo son bases de integración; todavía no implementan los endpoints, JWT ni persistencia.

## Organización

| Ruta | Contenido |
| --- | --- |
| src/evaluacion/ | Microservicio, Dockerfile multietapa y Dockerfile.single |
| deploy/ | Scripts iniciales de PostgreSQL y configuración de Nginx |
| experimentos/ | Scripts de B1, B2 y B3 |
| data/ | CSV experimentales y SHA256SUMS, al ejecutar los experimentos |
| analysis/ | Scripts de análisis |
| docs/api/ | Contrato del taller y futura colección Postman |
| docs/figuras/ | Gráficos y diagramas |
| docs/secciones/ | Secciones del informe |
| evidencias/capturas/ | Capturas reales de ejecución |

## Comprobación de la contenerización (día 1)

Requiere Docker Desktop activo con motor Linux. Desde la raíz:

```powershell
docker build -f src/evaluacion/Dockerfile.single -t evaluacion:b1-single src/evaluacion
docker build -f src/evaluacion/Dockerfile -t evaluacion:b1-multi src/evaluacion
docker image ls evaluacion
docker run -d --name evaluacion-b1-prueba evaluacion:b1-multi
docker inspect --format '{{.State.Health.Status}}' evaluacion-b1-prueba
docker rm -f evaluacion-b1-prueba
```

La comprobación es preliminar, no reemplaza B1. Para las mediciones definitivas
se debe integrar primero la API funcional y probar ambas variantes con la misma
versión del código y las mismas condiciones de ejecución.

## Despliegue grupal (base)

Crear localmente .env a partir de .env.example, reemplazar las credenciales de ejemplo
y ejecutar `docker compose up --build -d`. Completar y validar la Parte A antes de la
demostración. No publicar .env ni secretos.

El punto de entrada es el gateway Nginx en `http://localhost:8080`; el microservicio
no publica su puerto para poder escalarlo con `docker compose up -d --scale evaluacion=3`.

## Informe LaTeX

Archivo principal: `docs/informe_practica.tex`. Desde docs, con MiKTeX o TeX Live
y biblatex, biber, babel y graphicx:

```text
pdflatex informe_practica.tex
biber informe_practica
pdflatex informe_practica.tex
pdflatex informe_practica.tex
```

## Video de respaldo

Pendiente de grabación e incorporación del enlace por el equipo.
