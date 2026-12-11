package ec.edu.uteq.presus.evaluacion;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

@Repository
class Evaluaciones {
    record Pagina(int pagina, int tamano, long total, List<Evaluacion> elementos) {}

    private static final RowMapper<Evaluacion> FILA = (rs, indice) -> new Evaluacion(
            rs.getObject("id", UUID.class), rs.getObject("solicitud_id", UUID.class),
            rs.getObject("docente_id", UUID.class), rs.getBigDecimal("calificacion"),
            rs.getString("observaciones"), rs.getObject("actualizado_en", OffsetDateTime.class));

    private static final String VISIBLES = """
            FROM evaluacion e JOIN tribunal_asignado t ON e.solicitud_id = t.solicitud_id
            WHERE t.docente_id = ?
            """;

    private final JdbcTemplate jdbc;

    Evaluaciones(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private void verificarTribunal(UUID docente, UUID solicitud) {
        Integer cantidad = jdbc.queryForObject("""
                SELECT count(*) FROM tribunal_asignado WHERE docente_id = ? AND solicitud_id = ?
                """, Integer.class, docente, solicitud);
        if (cantidad == 0) {
            throw new NoSuchElementException();
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Pagina listar(UUID docente, UUID solicitud, int pagina, int tamano) {
        if (solicitud != null) {
            verificarTribunal(docente, solicitud);
        }
        String filtro = VISIBLES + " AND e.solicitud_id = COALESCE(CAST(? AS uuid), e.solicitud_id)";
        long total = jdbc.queryForObject("SELECT count(*) " + filtro, Long.class, docente, solicitud);
        List<Evaluacion> filas = jdbc.query("SELECT e.* " + filtro +
                " ORDER BY e.actualizado_en DESC, e.id LIMIT ? OFFSET ?",
                FILA, docente, solicitud, tamano, (pagina - 1L) * tamano);
        return new Pagina(pagina, tamano, total, filas);
    }

    public Evaluacion consultar(UUID docente, UUID id) {
        return jdbc.query("SELECT e.* " + VISIBLES + " AND e.id = ?", FILA, docente, id)
                .stream().findFirst().orElseThrow();
    }

    @Transactional
    public Evaluacion registrar(UUID docente, UUID solicitud, BigDecimal nota, String observaciones) {
        verificarTribunal(docente, solicitud);
        UUID id = UUID.randomUUID();
        // La clave única de PostgreSQL también protege dos registros simultáneos.
        jdbc.update("""
                INSERT INTO evaluacion (id, solicitud_id, docente_id, calificacion, observaciones)
                VALUES (?, ?, ?, ?, ?)
                """, id, solicitud, docente, nota, observaciones);
        return consultar(docente, id);
    }

    @Transactional
    public Evaluacion corregir(UUID docente, UUID id, BigDecimal nota, String observaciones) {
        // El disparador de deploy/db registra la corrección en la misma transacción.
        int filas = jdbc.update("""
                UPDATE evaluacion
                SET calificacion = COALESCE(?, calificacion), observaciones = COALESCE(?, observaciones)
                WHERE id = ? AND docente_id = ?
                """, nota, observaciones, id, docente);
        if (filas == 0) {
            throw new NoSuchElementException();
        }
        return consultar(docente, id);
    }
}
