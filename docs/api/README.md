# API del taller y de la práctica

El contrato `openapi.yaml` incluye cuatro operaciones de evaluaciones y una
de generación de actas. El campo `documentoUrl` permite descargar el PDF con
el mismo JWT a través del gateway.

## Ejecución en Postman

1. Con [el despliegue activo](../../README.md#despliegue-grupal), ejecutar
   `python docs/api/token_demo.py | Set-Clipboard` en PowerShell desde la raíz.
   El script firma un token de una hora para el primer docente de `deploy/db/02-datos.sql`.
2. Importar `evaluacion-actas.postman_collection.json` y
   `evaluacion-actas.postman_environment.json`. Seleccionar el entorno local.
   Pegar el JWT en el valor local de `token`, sin el prefijo Bearer.
   Si se cambió `GATEWAY_PORT`, ajustar también `base_url`.
3. En el Runner ejecutar las siete solicitudes en orden. La sexta guarda el
   identificador del acta que usa la séptima para descargar el documento.

| Solicitud | Resultado esperado |
| --- | --- |
| GET /api/v1/evaluaciones | 200 con la página de evaluaciones visibles |
| POST /api/v1/evaluaciones | 201 con Location al crear, 409 si el docente ya evaluó ese expediente |
| GET /api/v1/evaluaciones/{evaluacionId} | 200 con los datos de la evaluación |
| PATCH /api/v1/evaluaciones/{evaluacionId} | 200 con la nota corregida a 9 |
| GET /api/v1/evaluaciones sin JWT | 401 con NO_AUTENTICADO |
| POST /api/v1/actas | 201 con tres evaluaciones, versión y nota final |
| GET /api/v1/actas/{id}/pdf | 200 con un PDF, solo para el tribunal |

La primera solicitud guarda el identificador si la evaluación de demostración
ya existe, por ejemplo después de B2. En una base inicial el POST lo obtiene
de la respuesta de creación. Así se puede repetir la prueba con el mismo volumen.

El script `deploy/db/03-actas.sql` carga dos notas ficticias, 9 y 8,5.
La nota del docente de demostración se corrige a 9 en la cuarta solicitud.
Con 9,2 en Titulación II la nota final es 9,05. Cada nueva generación conserva
el PDF anterior. Para verificar el 409 por notas incompletas, ejecutar la sexta
solicitud antes del primer registro en una base recién inicializada.
