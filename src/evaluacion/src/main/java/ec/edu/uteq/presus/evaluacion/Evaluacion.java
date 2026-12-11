package ec.edu.uteq.presus.evaluacion;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

record Evaluacion(UUID id, UUID solicitudId, UUID docenteId, BigDecimal calificacion,
                  String observaciones, @JsonFormat(shape = JsonFormat.Shape.STRING) OffsetDateTime actualizadoEn) {}
