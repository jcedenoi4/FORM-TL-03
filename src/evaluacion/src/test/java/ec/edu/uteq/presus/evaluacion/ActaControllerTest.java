package ec.edu.uteq.presus.evaluacion;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.aop.framework.ProxyFactory;
import software.amazon.awssdk.core.exception.SdkClientException;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ActaControllerTest {
    private static final String RUTA = "/api/v1/actas";
    private final String clave = UUID.randomUUID().toString();
    private final UUID solicitud = UUID.randomUUID();
    private final UUID docente = UUID.randomUUID();
    private final Map<UUID, byte[]> documentos = new HashMap<>();
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
    private JdbcTemplate jdbc;
    private MockMvc api;
    private boolean falla;

    @BeforeEach
    void preparar() {
        var fuente = new DriverManagerDataSource("jdbc:h2:mem:" + solicitud + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(fuente);
        jdbc.execute("""
                CREATE TABLE expediente_acta(solicitud_id uuid PRIMARY KEY, nombre_completo text,
                    cedula text, correo text, carrera text, nota_titulacion numeric(4,2));
                CREATE TABLE tribunal_asignado(solicitud_id uuid, docente_id uuid);
                CREATE TABLE evaluacion(id uuid, solicitud_id uuid, docente_id uuid, calificacion numeric(4,2),
                    observaciones text, actualizado_en timestamp with time zone);
                CREATE TABLE acta(id uuid PRIMARY KEY, solicitud_id uuid, version integer,
                    fecha_generacion timestamp with time zone, contenido text, UNIQUE(solicitud_id,version))
                """);
        jdbc.update("INSERT INTO expediente_acta VALUES (?, 'Estudiante A', '0000000001', 'a@example.org', 'Software', 9.20)", solicitud);
        votar(docente, 8.75);
        votar(UUID.randomUUID(), 9.0);
        var archivos = new ArchivoActas() {
            public void guardar(UUID id, byte[] pdf) {
                documentos.put(id, pdf);
                if (falla) throw SdkClientException.create("Almacén de prueba sin conexión");
            }
            public byte[] leer(UUID id) { return documentos.get(id); }
            public void eliminar(UUID id) { documentos.remove(id); }
        };
        var servicio = new Actas(jdbc, archivos, mapper, "http://localhost:8080");
        var proxy = new ProxyFactory(servicio);
        var transacciones = new TransactionInterceptor();
        transacciones.setTransactionManager(new DataSourceTransactionManager(fuente));
        transacciones.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        proxy.addAdvice(transacciones);
        api = MockMvcBuilders.standaloneSetup(new ActaController((Actas) proxy.getProxy()))
                .addInterceptors(new AccesoJwt(clave)).setControllerAdvice(new ErroresApi()).build();
    }

    private void votar(UUID id, double calificacion) {
        jdbc.update("INSERT INTO tribunal_asignado VALUES (?,?)", solicitud, id);
        jdbc.update("INSERT INTO evaluacion VALUES (?, ?, ?, ?, '', CURRENT_TIMESTAMP)",
                UUID.randomUUID(), solicitud, id, calificacion);
    }

    private String token(UUID usuario) {
        var llave = new SecretKeySpec(clave.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        return "Bearer " + Jwts.builder().subject(usuario.toString())
                .expiration(Date.from(Instant.now().plusSeconds(120))).signWith(llave).compact();
    }

    private String crear(UUID usuario, int estado) throws Exception {
        return api.perform(post(RUTA).header("Authorization", token(usuario))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"solicitudId\":\"" + solicitud + "\",\"observaciones\":\"Revisión\"}"))
                .andExpect(status().is(estado)).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void exigeTresNotasYPermiso() throws Exception {
        api.perform(post(RUTA)).andExpect(status().isUnauthorized());
        assertTrue(crear(docente, 409).contains("EVALUACIONES_INCOMPLETAS"));
        assertTrue(crear(UUID.randomUUID(), 404).contains("RECURSO_NO_ENCONTRADO"));
        api.perform(post(RUTA).header("Authorization", token(docente))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        assertTrue(documentos.isEmpty());
    }

    @Test
    void conservaElPdfYLosValoresDeCadaVersion() throws Exception {
        votar(UUID.randomUUID(), 8.5);
        var primera = mapper.readTree(crear(docente, 201));
        assertEquals(1, primera.get("version").asInt());
        assertEquals(3, primera.get("evaluaciones").size());
        assertEquals(8.75, primera.get("notaTribunal").asDouble());
        assertEquals(9.02, primera.get("notaFinal").asDouble());
        jdbc.update("UPDATE evaluacion SET calificacion = 10 WHERE docente_id = ?", docente);
        var segunda = mapper.readTree(crear(docente, 201));
        assertEquals(2, segunda.get("version").asInt());
        assertNotEquals(primera.get("id"), segunda.get("id"));
        assertEquals(9.19, segunda.get("notaFinal").asDouble());
        String ruta = primera.get("documentoUrl").asText().replace("http://localhost:8080", "");
        api.perform(get(ruta).header("Authorization", token(UUID.randomUUID()))).andExpect(status().isNotFound());
        byte[] pdf = api.perform(get(ruta).header("Authorization", token(docente)))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andReturn().getResponse().getContentAsByteArray();
        try (var documento = PDDocument.load(pdf)) {
            String texto = new PDFTextStripper().getText(documento);
            assertTrue(texto.contains("9.02"));
            assertTrue(texto.contains("Revisión"));
        }
    }

    @Test
    void reintentoTrasFalloDeAlmacenamiento() throws Exception {
        votar(UUID.randomUUID(), 8.5);
        falla = true;
        assertTrue(crear(docente, 500).contains("ERROR_INTERNO"));
        assertTrue(documentos.isEmpty());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM acta", Integer.class));
        falla = false;
        assertEquals(1, mapper.readTree(crear(docente, 201)).get("version").asInt());
    }
}
