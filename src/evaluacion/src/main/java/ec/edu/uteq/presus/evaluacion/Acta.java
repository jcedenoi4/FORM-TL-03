package ec.edu.uteq.presus.evaluacion;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

record Acta(UUID id, UUID solicitudId, int version, String estado, BigDecimal notaTribunal,
            BigDecimal notaTitulacion, BigDecimal notaFinal,
            @JsonFormat(shape = JsonFormat.Shape.STRING) OffsetDateTime fechaGeneracion,
            Estudiante estudiante, List<Evaluacion> evaluaciones, String documentoUrl) {
    record Estudiante(String nombreCompleto, String cedula, String correo, String carrera) {}
}
