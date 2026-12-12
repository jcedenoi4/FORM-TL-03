# Bitácora — GA-PE-U2

Registrar cada sesión real con fecha, integrantes presentes, trabajo efectuado,
problemas, solución y enlaces a los commits correspondientes. No completar
sesiones retroactivamente ni atribuir tareas no realizadas.

| Fecha | Integrantes presentes | Trabajo realizado | Problemas y solución | Commit |
| --- | --- | --- | --- | --- | 
| 10/12/2026 | Jilmar (aporte asignado) | Preparación local de la estructura y base de contenerización B1 con apoyo de Codex | El contrato del taller tiene dos consultas y la implementación REST todavía está pendiente; no se pudieron medir las imágenes finales | [c1c9abd](https://github.com/jcedenoi4/FORM-TL-03/commit/c1c9abdd025054d05dd424da0952ebdfb7656cfc) |
| 10/12/2026 | Leonel Zambrano | Parte A. Migración de PostgreSQL para registrar evaluaciones por docente y expediente y guardar el historial de correcciones. Se utilizó Codex para preparar y ejecutar la prueba SQL. | En PostgreSQL 18.6 se verificó el rechazo de notas fuera de rango, duplicados y docentes ajenos al tribunal. Se comprobó que repetir una corrección sin cambios no duplica el historial. Los endpoints HTTP y JWT quedan pendientes. | [366ab60](https://github.com/jcedenoi4/FORM-TL-03/commit/366ab60d896d7c10be3df1b2812dea87122559d3) |
| 11/12/2026 | Leonel Zambrano | Parte A. Se implementaron las cuatro operaciones de evaluaciones con JDBC y JWT, se actualizó Postman y se habilitó el envío del token para B2. Se usó Codex para programar y verificar los cambios. | Se corrigió el formato de actualizadoEn. Pasaron cinco pruebas con MockMvc y H2. Se comprobó el SQL por separado con PostgreSQL 18.6. Se usaron dependencias locales de Spring 6.1.2 porque Maven no pudo descargar el proyecto completo. Queda pendiente la demostración con Docker y Postman. | Pendiente |
| 11/12/2026 | Jilmar Cedeño | B1: se preparó el script de medición con apoyo de Codex y se ejecutó en el equipo personal. Tres repeticiones por imagen, tamaños en bytes, tiempos sin caché y con caché, y arranque hasta healthy. | La terminal restringida no permitía acceder a Docker; se ejecutó desde VS Code con Docker Desktop. Las seis mediciones fueron válidas y la consulta sin token devolvió HTTP 401. Se comprobó la integridad del CSV y se guardaron dos capturas reales. | Pendiente |
