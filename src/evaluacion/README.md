# Evaluación y actas (BCCP)

Spring Boot 3 y Java 21. Docker Compose suministra `DB_URL`, `DB_USUARIO`,
`DB_CONTRASENA` y `JWT_SECRET`. El servicio escucha en el puerto 8003.
Nginx reenvía el token y cada réplica valida la firma HS256, la caducidad
y el identificador del docente que viene en `sub`.

Los miembros del tribunal pueden consultar las notas de su expediente.
Solo el autor de una evaluación puede corregirla. PostgreSQL impide dos
registros del mismo docente en una solicitud y conserva el historial de cambios.

Desde esta carpeta, `mvn test` ejecuta las pruebas de la API con MockMvc y
una base H2 en memoria. Para probar el despliegue con PostgreSQL, seguir
la [guía de Postman](../../docs/api/README.md).
