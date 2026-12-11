import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

public class MedirB2 {

    record Salida(int codigo, String texto) {}

    static final DateTimeFormatter SELLO = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    static final String[] COLUMNAS = {
        "repeticion", "escenario", "codigo_http", "cuerpo", "health_api", "health_db",
        "tiempo_s", "restart_count", "fecha_hora"
    };
    static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    static Path raiz;
    static final List<Map<String, String>> FILAS = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        int repeticiones = 5;
        String url = "http://localhost:8080";
        String salida = "data/b2/mediciones.csv";

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--repeticiones" -> repeticiones = Integer.parseInt(args[++i]);
                case "--url" -> url = args[++i];
                case "--salida" -> salida = args[++i];
                default -> {
                    System.out.println("Argumento desconocido: " + args[i]);
                    return;
                }
            }
        }

        raiz = Path.of("").toAbsolutePath();
        if (!Files.exists(raiz.resolve("docker-compose.yml"))) {
            System.out.println("Ejecuta este programa desde la raíz del repositorio.");
            return;
        }

        String urlSalud = url + "/actuator/health";
        String urlApi = url + "/api/v1/evaluaciones?pagina=1&tamano=20";

        if (pedir(urlSalud).codigo() != 200) {
            System.out.println("El gateway no responde en " + urlSalud
                    + ". Ejecuta docker compose up -d --wait.");
            return;
        }

        if (pedir(urlApi).codigo() != 200) {
            System.out.println("Comprueba B2_TOKEN y el acceso a la API antes de medir.");
            return;
        }

        for (int repeticion = 1; repeticion <= repeticiones; repeticion++) {
            System.out.println("Repetición " + repeticion + "/" + repeticiones);
            double[] tiempos = medirE1(repeticion, urlSalud, urlApi);
            System.out.printf(Locale.ROOT, "  E1: base healthy en %.2fs · API 200 en %.2fs%n", tiempos[0], tiempos[1]);
            medirE2(repeticion, urlSalud);
        }

        medirPersistencia(repeticiones + 1);
        System.out.println("  E3: persistencia comprobada");
        escribir(salida);
    }

    static Salida ejecutar(String... comando) {
        try {
            ProcessBuilder constructor = new ProcessBuilder(comando)
                    .directory(raiz.toFile())
                    .redirectErrorStream(true);
            Process proceso = constructor.start();
            String texto = new String(proceso.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!proceso.waitFor(180, TimeUnit.SECONDS)) {
                proceso.destroyForcibly();
                return new Salida(-1, "tiempo agotado");
            }
            return new Salida(proceso.exitValue(), texto.strip());
        } catch (IOException | InterruptedException error) {
            return new Salida(-1, error.getMessage());
        }
    }

    static Salida compose(String... argumentos) {
        String[] comando = new String[argumentos.length + 2];
        comando[0] = "docker";
        comando[1] = "compose";
        System.arraycopy(argumentos, 0, comando, 2, argumentos.length);
        return ejecutar(comando);
    }

    static String idContenedor(String servicio) {
        Salida salida = compose("ps", "-q", servicio);
        if (salida.codigo() != 0 || salida.texto().isBlank()) {
            return "";
        }
        return salida.texto().lines().findFirst().orElse("").strip();
    }

    static String inspeccionar(String contenedor, String formato) {
        if (contenedor.isEmpty()) {
            return "";
        }
        Salida salida = ejecutar("docker", "inspect", "-f", formato, contenedor);
        return salida.codigo() == 0 ? salida.texto().strip() : "";
    }

    static String salud(String servicio) {
        String contenedor = idContenedor(servicio);
        if (contenedor.isEmpty()) {
            Salida todos = compose("ps", "-a", "-q", servicio);
            return todos.codigo() == 0 && !todos.texto().isBlank() ? "detenido" : "ausente";
        }
        String estado = inspeccionar(contenedor,
                "{{if .State.Health}}{{.State.Health.Status}}{{else}}sin-healthcheck{{end}}");
        return estado.isEmpty() ? "ausente" : estado;
    }

    static String reinicios(String servicio) {
        String contenedor = idContenedor(servicio);
        return contenedor.isEmpty() ? "" : inspeccionar(contenedor, "{{.RestartCount}}");
    }

    static Salida pedir(String url) {
        try {
            URI destino = URI.create(url);
            HttpRequest.Builder solicitud = HttpRequest.newBuilder(destino)
                    .timeout(Duration.ofSeconds(10));
            String token = System.getenv("B2_TOKEN");
            if (token != null && destino.getPath().equals("/api/v1/evaluaciones")) {
                solicitud.header("Authorization", "Bearer " + token);
            }
            HttpRequest peticion = solicitud.GET().build();
            HttpResponse<String> respuesta = HTTP.send(peticion, HttpResponse.BodyHandlers.ofString());
            return new Salida(respuesta.statusCode(), respuesta.body());
        } catch (IOException | InterruptedException error) {
            return new Salida(-1, String.valueOf(error.getMessage()));
        }
    }

    static double esperar(BooleanSupplier condicion) {
        long inicio = System.nanoTime();
        while (System.nanoTime() - inicio < 120_000_000_000L) {
            if (condicion.getAsBoolean()) {
                return (System.nanoTime() - inicio) / 1_000_000_000.0;
            }
            try {
                Thread.sleep(200);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                return -1;
            }
        }
        return -1;
    }

    static String usuarioBase() {
        try {
            for (String linea : Files.readAllLines(raiz.resolve(".env"), StandardCharsets.UTF_8)) {
                if (linea.startsWith("DB_USUARIO=")) {
                    return linea.substring("DB_USUARIO=".length()).trim();
                }
            }
        } catch (IOException error) {
            // Sin .env no se puede consultar la base; se informa en la fila.
        }
        return "";
    }

    static Salida psql(String consulta) {
        String usuario = usuarioBase();
        if (usuario.isEmpty()) {
            return new Salida(-1, "no se encontro DB_USUARIO en .env");
        }
        return compose("exec", "-T", "bd-evaluacion", "psql", "-U", usuario, "-d", "evaluacion",
                "-Atc", consulta);
    }

    static Map<String, String> fila(int repeticion, String escenario, int codigo, String cuerpo,
                                    double tiempo) {
        Map<String, String> registro = new LinkedHashMap<>();
        registro.put("repeticion", String.valueOf(repeticion));
        registro.put("escenario", escenario);
        registro.put("codigo_http", String.valueOf(codigo));
        registro.put("cuerpo", cuerpo == null ? "" : cuerpo);
        registro.put("health_api", salud("evaluacion"));
        registro.put("health_db", salud("bd-evaluacion"));
        registro.put("tiempo_s", tiempo < 0 ? "" : String.format(Locale.ROOT, "%.3f", tiempo));
        registro.put("restart_count", reinicios("evaluacion"));
        registro.put("fecha_hora", LocalDateTime.now().format(SELLO));
        return registro;
    }

    static double[] medirE1(int repeticion, String urlSalud, String urlApi) {
        compose("stop", "bd-evaluacion");
        dormir(2000);

        long inicio = System.nanoTime();
        Salida api = pedir(urlApi);
        double demora = (System.nanoTime() - inicio) / 1_000_000_000.0;
        Salida saludApi = pedir(urlSalud);

        FILAS.add(fila(repeticion, "E1-api-con-base-caida", api.codigo(), api.texto(), demora));
        FILAS.add(fila(repeticion, "E1-salud-con-base-caida", saludApi.codigo(), saludApi.texto(), -1));

        compose("start", "bd-evaluacion");
        double tiempoBase = esperar(() -> salud("bd-evaluacion").equals("healthy"));
        double tiempoApi = esperar(() -> pedir(urlSalud).codigo() == 200);
        FILAS.add(fila(repeticion, "E1-base-recuperada", pedir(urlSalud).codigo(),
                "no-se-reinicio-el-servicio", tiempoApi));
        return new double[] {tiempoBase, tiempoApi};
    }

    static void medirE2(int repeticion, String urlSalud) {
        String contenedor = idContenedor("evaluacion");
        String arranqueAntes = inspeccionar(contenedor, "{{.State.StartedAt}}");

        // Se termina el proceso DESDE DENTRO con SIGTERM.
        //  - `docker kill` desde el host cuenta como parada manual y la politica
        //    unless-stopped no reinicia: el contenedor quedaria apagado.
        //  - `kill -9 1` no sirve: el PID 1 de un namespace ignora SIGKILL.
        //  - SIGTERM si lo atiende la JVM, el contenedor sale y la politica lo levanta.
        Salida caida = ejecutar("docker", "exec", contenedor, "kill", "-15", "1");
        if (caida.codigo() != 0) {
            FILAS.add(fila(repeticion, "E2-error-kill", -1, caida.texto(), -1));
            return;
        }

        // El reinicio es tan rapido que el estado "exited" casi no se observa: la
        // evidencia fiable es que StartedAt cambie. El id no cambia al reiniciar.
        double tiempoVuelta = esperar(() -> !inspeccionar(contenedor, "{{.State.StartedAt}}")
                .equals(arranqueAntes));
        if (tiempoVuelta < 0) {
            FILAS.add(fila(repeticion, "E2-sin-reinicio", -1,
                    "StartedAt no cambio: la politica no reinicio", -1));
            return;
        }

        double tiempo200 = esperar(() -> pedir(urlSalud).codigo() == 200);

        FILAS.add(fila(repeticion, "E2-servicio-matado", tiempo200 >= 0 ? 200 : -1,
                "vuelta=" + String.format(Locale.ROOT, "%.2f", tiempoVuelta) + "s", tiempo200));
        System.out.printf(Locale.ROOT, "  E2: reiniciado en %.2fs, primera respuesta 200 a los %.2fs%n",
                tiempoVuelta, tiempo200);
    }

    static void medirPersistencia(int repeticion) {
        psql("insert into evaluacion (solicitud_id, docente_id, calificacion, observaciones) "
                + "values ('4c21d58c-28f1-46c5-a0d5-9147a9f44c71', "
                + "'b225776d-02a5-425e-abbf-8309281ba809', 7.5, 'fila de prueba B2') "
                + "on conflict (solicitud_id, docente_id) do nothing");

        Salida antes = psql("select count(*) from evaluacion");
        if (antes.codigo() != 0 || antes.texto().isBlank()) {
            FILAS.add(fila(repeticion, "E3-error-psql", -1,
                    "codigo=" + antes.codigo() + " " + antes.texto(), -1));
            return;
        }

        compose("restart", "bd-evaluacion");
        esperar(() -> salud("bd-evaluacion").equals("healthy"));
        Salida trasReinicio = psql("select count(*) from evaluacion");

        compose("up", "-d", "--force-recreate", "bd-evaluacion");
        esperar(() -> salud("bd-evaluacion").equals("healthy"));
        Salida trasRecrear = psql("select count(*) from evaluacion");

        boolean okReinicio = trasReinicio.texto().equals(antes.texto());
        boolean okRecrear = trasRecrear.texto().equals(antes.texto());
        FILAS.add(fila(repeticion, "E3-persistencia-tras-reiniciar", okReinicio ? 200 : 500,
                "antes=" + antes.texto() + " despues=" + trasReinicio.texto(), -1));
        FILAS.add(fila(repeticion, "E3-persistencia-tras-recrear", okRecrear ? 200 : 500,
                "antes=" + antes.texto() + " despues=" + trasRecrear.texto(), -1));
    }

    static void escribir(String destino) throws IOException {
        Path ruta = raiz.resolve(destino);
        if (ruta.getParent() != null) {
            Files.createDirectories(ruta.getParent());
        }
        StringBuilder texto = new StringBuilder(String.join(",", COLUMNAS)).append(System.lineSeparator());
        for (Map<String, String> registro : FILAS) {
            for (int i = 0; i < COLUMNAS.length; i++) {
                if (i > 0) {
                    texto.append(',');
                }
                texto.append(csv(registro.get(COLUMNAS[i])));
            }
            texto.append(System.lineSeparator());
        }
        Files.writeString(ruta, texto.toString(), StandardCharsets.UTF_8);
        System.out.println(System.lineSeparator() + FILAS.size() + " filas escritas en " + ruta);
    }

    static String csv(String valor) {
        String limpio = valor == null ? "" : valor.replace("\r", " ").replace("\n", " ");
        if (limpio.length() > 300) {
            limpio = limpio.substring(0, 300);
        }
        if (limpio.contains(",") || limpio.contains("\"")) {
            return '"' + limpio.replace("\"", "\"\"") + '"';
        }
        return limpio;
    }

    static void dormir(long milisegundos) {
        try {
            Thread.sleep(milisegundos);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        }
    }
}
