package ec.edu.uteq.presus.evaluacion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

@Service
class Actas {
    static class Incompletas extends RuntimeException {}
    private record Expediente(Acta.Estudiante estudiante, BigDecimal titulacion) {}

    private final JdbcTemplate jdbc;
    private final ArchivoActas archivos;
    private final ObjectMapper json;
    private final String base;

    Actas(JdbcTemplate jdbc, @Lazy ArchivoActas archivos, ObjectMapper json,
          @Value("${API_PUBLICA:http://localhost:8080}") String base) {
        this.jdbc = jdbc;
        this.archivos = archivos;
        this.json = json;
        this.base = base;
    }

    @Transactional(rollbackFor = IOException.class)
    public Acta generar(UUID docente, UUID solicitud, String observaciones) throws IOException {
        // Un solo generador por expediente, incluso si llegan peticiones a distintas réplicas.
        Expediente expediente = jdbc.query("""
                SELECT x.* FROM expediente_acta x
                WHERE solicitud_id = ? AND EXISTS (
                    SELECT 1 FROM tribunal_asignado t WHERE t.solicitud_id = x.solicitud_id AND t.docente_id = ?)
                FOR UPDATE
                """, (rs, i) -> new Expediente(new Acta.Estudiante(rs.getString("nombre_completo"),
                rs.getString("cedula"), rs.getString("correo"), rs.getString("carrera")),
                rs.getBigDecimal("nota_titulacion")), solicitud, docente).stream().findFirst().orElseThrow();

        List<Evaluacion> votos = jdbc.query("""
                SELECT * FROM evaluacion WHERE solicitud_id = ? ORDER BY docente_id FOR UPDATE
                """, Evaluaciones.FILA, solicitud);
        if (votos.size() != 3) {
            throw new Incompletas();
        }
        int version = jdbc.queryForObject("SELECT COALESCE(MAX(version), 0) + 1 FROM acta WHERE solicitud_id = ?",
                Integer.class, solicitud);
        BigDecimal suma = votos.stream().map(Evaluacion::calificacion).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tribunal = suma.divide(BigDecimal.valueOf(3), 2, RoundingMode.HALF_UP);
        // Conservar la precisión del promedio hasta redondear la nota final.
        BigDecimal promedio = suma.divide(BigDecimal.valueOf(3), java.math.MathContext.DECIMAL128);
        BigDecimal resultado = promedio.multiply(new BigDecimal("0.40"))
                .add(expediente.titulacion().multiply(new BigDecimal("0.60")))
                .setScale(2, RoundingMode.HALF_UP);
        UUID id = UUID.randomUUID();
        Acta acta = new Acta(id, solicitud, version, "GENERADA", tribunal, expediente.titulacion(),
                resultado, OffsetDateTime.now(), expediente.estudiante(), votos, base + "/api/v1/actas/" + id + "/pdf");
        guardarVersion(acta, observaciones);
        return acta;
    }

    private void guardarVersion(Acta acta, String observaciones) throws IOException {
        ObjectNode contenido = json.valueToTree(acta);
        contenido.put("observaciones", observaciones);
        jdbc.update("INSERT INTO acta (id, solicitud_id, version, fecha_generacion, contenido) VALUES (?, ?, ?, ?, ?)",
                acta.id(), acta.solicitudId(), acta.version(), acta.fechaGeneracion(), json.writeValueAsString(contenido));
        byte[] pdf = PdfActa.crear(acta, observaciones);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int estado) {
                if (estado == STATUS_ROLLED_BACK) {
                    archivos.eliminar(acta.id());
                }
            }
        });
        archivos.guardar(acta.id(), pdf);
    }

    public byte[] descargar(UUID docente, UUID id) {
        Integer acceso = jdbc.queryForObject("""
                SELECT COUNT(*) FROM acta a JOIN tribunal_asignado t ON t.solicitud_id = a.solicitud_id
                WHERE a.id = ? AND t.docente_id = ?
                """, Integer.class, id, docente);
        if (acceso == 0) {
            throw new NoSuchElementException();
        }
        return archivos.leer(id);
    }
}
