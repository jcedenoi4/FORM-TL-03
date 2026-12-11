package ec.edu.uteq.presus.evaluacion;

import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class EvaluacionControllerTest {
    private static final String RUTA = "/api/v1/evaluaciones";
    private final String clave = UUID.randomUUID().toString();
    private final UUID docente = UUID.randomUUID();
    private final UUID colega = UUID.randomUUID();
    private final UUID solicitud = UUID.randomUUID();
    private MockMvc api;

    @BeforeEach
    void preparar() {
        var fuente = new DriverManagerDataSource("jdbc:h2:mem:evaluaciones;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        var jdbc = new JdbcTemplate(fuente);
        jdbc.execute("DROP ALL OBJECTS");
        jdbc.execute("""
                CREATE TABLE tribunal_asignado (solicitud_id uuid, docente_id uuid,
                    PRIMARY KEY (solicitud_id, docente_id))
                """);
        jdbc.execute("""
                CREATE TABLE evaluacion (id uuid PRIMARY KEY, solicitud_id uuid, docente_id uuid,
                    calificacion numeric(6,3), observaciones varchar(1000),
                    actualizado_en timestamp with time zone DEFAULT current_timestamp,
                    UNIQUE (solicitud_id, docente_id),
                    FOREIGN KEY (solicitud_id, docente_id) REFERENCES tribunal_asignado)
                """);
        jdbc.update("INSERT INTO tribunal_asignado VALUES (?, ?), (?, ?)", solicitud, docente, solicitud, colega);
        api = MockMvcBuilders.standaloneSetup(new EvaluacionController(new Evaluaciones(jdbc)))
                .addInterceptors(new AccesoJwt(clave))
                .setControllerAdvice(new ErroresApi()).build();
    }

    private String token(UUID usuario, String secreto, long vigencia) {
        var llave = new SecretKeySpec(secreto.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        return "Bearer " + Jwts.builder().subject(usuario.toString())
                .expiration(Date.from(Instant.now().plusSeconds(vigencia)))
                .signWith(llave, Jwts.SIG.HS256).compact();
    }

    private String autorizacion(UUID usuario) {
        return token(usuario, clave, 300);
    }

    private String registrar() throws Exception {
        String cuerpo = """
                {"solicitudId":"%s","calificacion":8.75,"docenteId":"%s"}
                """.formatted(solicitud, colega);
        String ruta = api.perform(post(RUTA).header("Authorization", autorizacion(docente))
                        .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.actualizadoEn").isString())
                .andExpect(jsonPath("$.docenteId").value(docente.toString()))
                .andExpect(jsonPath("$.observaciones").value(""))
                .andReturn().getResponse().getHeader("Location");
        assertNotNull(ruta);
        return ruta;
    }

    @Test
    void registroConsultaPaginacionYCorreccionParcial() throws Exception {
        String ruta = registrar();
        api.perform(patch(ruta).header("Authorization", autorizacion(docente))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"observaciones\":\"Anexo revisado\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.calificacion").value(8.75));
        api.perform(patch(ruta).header("Authorization", autorizacion(docente))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"calificacion\":0}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.observaciones").value("Anexo revisado"));
        api.perform(get(ruta).header("Authorization", autorizacion(colega)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.calificacion").value(0.0));
        api.perform(get(RUTA).param("solicitudId", solicitud.toString()).header("Authorization", autorizacion(docente)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.elementos[0].solicitudId").value(solicitud.toString()));
        api.perform(get(RUTA).param("pagina", "2").header("Authorization", autorizacion(docente)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.elementos").isEmpty());
    }

    @Test
    void rechazaDuplicadoYCorreccionDeUnColega() throws Exception {
        String ruta = registrar();
        api.perform(post(RUTA).header("Authorization", autorizacion(docente)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"solicitudId\":\"" + solicitud + "\",\"calificacion\":9}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("EVALUACION_DUPLICADA"));
        api.perform(patch(ruta).header("Authorization", autorizacion(colega))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"calificacion\":9}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void ocultaExpedientesAjenos() throws Exception {
        String ajeno = autorizacion(UUID.randomUUID());
        String ruta = registrar();
        api.perform(get(RUTA).header("Authorization", ajeno)).andExpect(jsonPath("$.total").value(0));
        api.perform(get(ruta).header("Authorization", ajeno)).andExpect(status().isNotFound());
        api.perform(get(RUTA).param("solicitudId", solicitud.toString()).header("Authorization", ajeno))
                .andExpect(status().isNotFound());
        api.perform(post(RUTA).header("Authorization", ajeno).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"solicitudId\":\"" + solicitud + "\",\"calificacion\":10}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void exigeFirmaYVigencia() throws Exception {
        api.perform(get(RUTA)).andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.codigo").value("NO_AUTENTICADO"));
        for (String invalido : new String[]{"Bearer ", "Bearer invalido", token(docente, clave, -60),
                token(docente, UUID.randomUUID().toString(), 60)}) {
            api.perform(get(RUTA).header("Authorization", invalido)).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void validaCamposYParametros() throws Exception {
        String ruta = registrar();
        for (String cuerpo : new String[]{"{}", "{\"calificacion\":11}", "{\"calificacion\":-1}",
                "{\"observaciones\":null}", "{\"calificacion\":\"8\"}", "{\"observaciones\":\"" + "a".repeat(1001) + "\"}"}) {
            api.perform(patch(ruta).header("Authorization", autorizacion(docente))
                            .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"));
        }
        for (String sufijo : new String[]{"?tamano=101", "?pagina=0", "?pagina=x", "/invalido"}) {
            api.perform(get(RUTA + sufijo).header("Authorization", autorizacion(docente)))
                    .andExpect(status().isBadRequest());
        }
    }
}
