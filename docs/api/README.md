# API del taller y de la práctica

El contrato `openapi.yaml` incluye cinco operaciones. La aplicación implementa
las cuatro de evaluaciones. La generación del acta sigue pendiente.

## Ejecución en Postman

1. Con [el despliegue activo](../../README.md#despliegue-grupal), ejecutar
   `python docs/api/token_demo.py | Set-Clipboard` en PowerShell desde la raíz.
   El script firma un token de una hora para el primer docente de `deploy/db/02-datos.sql`.
2. Importar `evaluacion-actas.postman_collection.json` y
   `evaluacion-actas.postman_environment.json`. Seleccionar el entorno local.
   Pegar el JWT en el valor local de `token`, sin el prefijo Bearer.
   Si se cambió `GATEWAY_PORT`, ajustar también `base_url`.
3. En el Runner marcar las solicitudes 1 a 5 y ejecutarlas en orden.

| Solicitud | Resultado esperado |
| --- | --- |
| GET /api/v1/evaluaciones | 200 con la página de evaluaciones visibles |
| POST /api/v1/evaluaciones | 201 con Location al crear, 409 si el docente ya evaluó ese expediente |
| GET /api/v1/evaluaciones/{evaluacionId} | 200 con los datos de la evaluación |
| PATCH /api/v1/evaluaciones/{evaluacionId} | 200 con la nota corregida a 9 |
| GET /api/v1/evaluaciones sin JWT | 401 con NO_AUTENTICADO |

La primera solicitud guarda el identificador si la evaluación de demostración
ya existe, por ejemplo después de B2. En una base inicial el POST lo obtiene
de la respuesta de creación. Así se puede repetir la prueba con el mismo volumen.
