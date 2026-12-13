import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;

public class AnalizarB2 {

    static final Map<String, String> ETIQUETAS = Map.of(
            "E1-sin-token", "E1 sin token",
            "E1-api-con-base-caida", "E1 API con base caída",
            "E1-salud-con-base-caida", "E1 salud con base caída",
            "E1-base-recuperada", "E1 base recuperada",
            "E2-servicio-matado", "E2 servicio reiniciado",
            "E3-persistencia-tras-reiniciar", "E3 tras reiniciar",
            "E3-persistencia-tras-recrear", "E3 tras recrear");

    record Resumen(String escenario, String descripcion, int n, double media, double minimo,
                   double maximo, String codigos) {}

    public static void main(String[] args) throws Exception {
        String entrada = "data/b2/mediciones.csv";
        String salida = "data/b2/resumen.csv";
        String figura = "docs/figuras/b2/recuperacion.png";

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--entrada" -> entrada = args[++i];
                case "--salida" -> salida = args[++i];
                case "--figura" -> figura = args[++i];
                default -> {
                    System.out.println("Argumento desconocido: " + args[i]);
                    return;
                }
            }
        }

        Path rutaEntrada = Path.of(entrada);
        if (!Files.exists(rutaEntrada)) {
            System.out.println("No existe " + rutaEntrada.toAbsolutePath()
                    + ". Ejecuta primero experimentos/b2/MedirB2.java");
            return;
        }

        List<String[]> registros = leerCsv(rutaEntrada);
        if (registros.isEmpty()) {
            System.out.println("El CSV no tiene filas.");
            return;
        }

        int colEscenario = indice(registros.get(0), "escenario");
        int colTiempo = indice(registros.get(0), "tiempo_s");
        int colCodigo = indice(registros.get(0), "codigo_http");

        Map<String, List<Double>> tiempos = new LinkedHashMap<>();
        Map<String, List<String>> codigos = new LinkedHashMap<>();
        int persistenciaOk = 0;
        int persistenciaTotal = 0;

        for (int i = 1; i < registros.size(); i++) {
            String[] fila = registros.get(i);
            String escenario = fila[colEscenario];
            tiempos.putIfAbsent(escenario, new ArrayList<>());
            codigos.putIfAbsent(escenario, new ArrayList<>());
            codigos.get(escenario).add(fila[colCodigo]);
            try {
                tiempos.get(escenario).add(Double.parseDouble(fila[colTiempo]));
            } catch (NumberFormatException ignorado) {
                // La celda puede estar vacía: no entra en la media.
            }
            if (escenario.startsWith("E3-")) {
                persistenciaTotal++;
                if ("200".equals(fila[colCodigo])) {
                    persistenciaOk++;
                }
            }
        }

        List<Resumen> resumen = new ArrayList<>();
        for (Map.Entry<String, List<Double>> entrada2 : tiempos.entrySet()) {
            List<Double> valores = entrada2.getValue();
            if (valores.isEmpty()) {
                continue;
            }
            double suma = 0;
            double minimo = Double.MAX_VALUE;
            double maximo = -Double.MAX_VALUE;
            for (double valor : valores) {
                suma += valor;
                minimo = Math.min(minimo, valor);
                maximo = Math.max(maximo, valor);
            }
            resumen.add(new Resumen(entrada2.getKey(),
                    ETIQUETAS.getOrDefault(entrada2.getKey(), entrada2.getKey()),
                    valores.size(), redondear(suma / valores.size()), redondear(minimo),
                    redondear(maximo), String.join("/", codigos.get(entrada2.getKey()))));
        }

        escribirResumen(Path.of(salida), resumen);
        Path rutaCodigos = Path.of(salida).resolveSibling("resumen_codigos.csv");
        escribirCodigos(rutaCodigos, new ArrayList<>(codigos.keySet()), codigos);
        System.out.println("Resumen de códigos en " + rutaCodigos.toAbsolutePath());
        System.out.printf(Locale.ROOT, "%-34s %-2s %7s %7s %7s  %s%n", "Escenario", "n", "media", "min", "max", "códigos");
        for (Resumen fila : resumen) {
            System.out.printf(Locale.ROOT, "%-34s %-2d %7.2f %7.2f %7.2f  %s%n", fila.descripcion(), fila.n(),
                    fila.media(), fila.minimo(), fila.maximo(), fila.codigos());
        }
        if (persistenciaTotal > 0) {
            System.out.printf(Locale.ROOT, "%nPersistencia: %d de %d comprobaciones conservaron los datos%n",
                    persistenciaOk, persistenciaTotal);
        }
        dibujar(Path.of(figura), resumen);
        System.out.println("Figura en " + Path.of(figura).toAbsolutePath());
    }

    static int indice(String[] encabezado, String columna) {
        for (int i = 0; i < encabezado.length; i++) {
            if (encabezado[i].equals(columna)) {
                return i;
            }
        }
        throw new IllegalArgumentException("Falta la columna " + columna);
    }

    static double redondear(double valor) {
        return Math.round(valor * 100.0) / 100.0;
    }

    static List<String[]> leerCsv(Path ruta) throws IOException {
        List<String> lineas = Files.readAllLines(ruta, StandardCharsets.UTF_8);
        List<String[]> filas = new ArrayList<>();
        for (String linea : lineas) {
            if (!linea.isBlank()) {
                filas.add(partirLinea(linea));
            }
        }
        return filas;
    }

    static String[] partirLinea(String linea) {
        List<String> campos = new ArrayList<>();
        StringBuilder actual = new StringBuilder();
        boolean entreComillas = false;
        for (int i = 0; i < linea.length(); i++) {
            char caracter = linea.charAt(i);
            if (entreComillas) {
                if (caracter == '"' && i + 1 < linea.length() && linea.charAt(i + 1) == '"') {
                    actual.append('"');
                    i++;
                } else if (caracter == '"') {
                    entreComillas = false;
                } else {
                    actual.append(caracter);
                }
            } else if (caracter == '"') {
                entreComillas = true;
            } else if (caracter == ',') {
                campos.add(actual.toString());
                actual.setLength(0);
            } else {
                actual.append(caracter);
            }
        }
        campos.add(actual.toString());
        return campos.toArray(String[]::new);
    }

    static void escribirCodigos(Path ruta, List<String> orden, Map<String, List<String>> codigos)
            throws IOException {
        if (ruta.getParent() != null) {
            Files.createDirectories(ruta.getParent());
        }
        StringBuilder texto = new StringBuilder("escenario,descripcion,n,codigos,exitosos,no_exitosos")
                .append(System.lineSeparator());
        for (String escenario : orden) {
            List<String> lista = codigos.get(escenario);
            int exitosos = 0;
            for (String codigo : lista) {
                try {
                    int valor = Integer.parseInt(codigo);
                    if (valor >= 200 && valor < 300) {
                        exitosos++;
                    }
                } catch (NumberFormatException ignorado) {
                    // Un código no numérico cuenta como fallo, no se ignora.
                }
            }
            texto.append(escenario).append(',')
                    .append('"').append(ETIQUETAS.getOrDefault(escenario, escenario)).append('"').append(',')
                    .append(lista.size()).append(',')
                    .append('"').append(String.join("/", lista.stream().distinct().toList())).append('"').append(',')
                    .append(exitosos).append(',')
                    .append(lista.size() - exitosos).append(System.lineSeparator());
        }
        Files.writeString(ruta, texto.toString(), StandardCharsets.UTF_8);
    }

    static void escribirResumen(Path ruta, List<Resumen> resumen) throws IOException {
        if (ruta.getParent() != null) {
            Files.createDirectories(ruta.getParent());
        }
        StringBuilder texto = new StringBuilder("escenario,descripcion,n,media_s,min_s,max_s,codigos")
                .append(System.lineSeparator());
        for (Resumen fila : resumen) {
            texto.append(fila.escenario()).append(',')
                    .append('"').append(fila.descripcion()).append('"').append(',')
                    .append(fila.n()).append(',')
                    .append(String.format(Locale.ROOT, "%.2f", fila.media())).append(',')
                    .append(String.format(Locale.ROOT, "%.2f", fila.minimo())).append(',')
                    .append(String.format(Locale.ROOT, "%.2f", fila.maximo())).append(',')
                    .append(fila.codigos()).append(System.lineSeparator());
        }
        Files.writeString(ruta, texto.toString(), StandardCharsets.UTF_8);
    }

    static void dibujar(Path ruta, List<Resumen> resumen) throws IOException {
        if (ruta.getParent() != null) {
            Files.createDirectories(ruta.getParent());
        }
        int ancho = 1000;
        int alto = 520;
        int margenIzquierdo = 90;
        int margenInferior = 110;
        int margenSuperior = 70;

        BufferedImage imagen = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = imagen.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, ancho, alto);

        g.setColor(new Color(0x1F, 0x2A, 0x37));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        g.drawString("B2 · tiempos de recuperación (media de las repeticiones)", margenIzquierdo, 38);
        g.setFont(new Font("SansSerif", Font.PLAIN, 13));
        g.setColor(new Color(0x55, 0x5F, 0x6D));
        g.drawString("segundos", 20, margenSuperior - 10);

        double maximo = 0;
        for (Resumen fila : resumen) {
            maximo = Math.max(maximo, fila.media());
        }
        if (maximo <= 0) {
            maximo = 1;
        }

        int base = alto - margenInferior;
        int altoUtil = base - margenSuperior;
        int anchoUtil = ancho - margenIzquierdo - 40;
        int separacion = resumen.isEmpty() ? anchoUtil : anchoUtil / resumen.size();
        int anchoBarra = Math.max(20, (int) (separacion * 0.55));

        g.setColor(new Color(0xDD, 0xE2, 0xE8));
        g.setStroke(new BasicStroke(1f));
        for (int i = 0; i <= 4; i++) {
            int y = base - (altoUtil * i) / 4;
            g.drawLine(margenIzquierdo, y, ancho - 30, y);
            g.setColor(new Color(0x77, 0x81, 0x8D));
            g.setFont(new Font("SansSerif", Font.PLAIN, 11));
            g.drawString(String.format(Locale.ROOT, "%.1f", maximo * i / 4), 48, y + 4);
            g.setColor(new Color(0xDD, 0xE2, 0xE8));
        }

        for (int i = 0; i < resumen.size(); i++) {
            Resumen fila = resumen.get(i);
            int altura = (int) Math.round((fila.media() / maximo) * altoUtil);
            int x = margenIzquierdo + i * separacion + (separacion - anchoBarra) / 2;
            int y = base - altura;

            g.setColor(new Color(0x2F, 0x55, 0x97));
            g.fillRect(x, y, anchoBarra, altura);
            g.setColor(new Color(0x1F, 0x2A, 0x37));
            g.setFont(new Font("SansSerif", Font.BOLD, 12));
            g.drawString(String.format(Locale.ROOT, "%.2f", fila.media()), x, y - 6);

            g.setFont(new Font("SansSerif", Font.PLAIN, 11));
            String etiqueta = fila.descripcion().replace("E1 ", "").replace("E2 ", "");
            dibujarEtiqueta(g, etiqueta, x + anchoBarra / 2, base + 16);
        }

        g.setColor(new Color(0x1F, 0x2A, 0x37));
        g.setStroke(new BasicStroke(1.4f));
        g.drawLine(margenIzquierdo, base, ancho - 30, base);

        g.dispose();
        ImageIO.write(imagen, "png", ruta.toFile());
    }

    static void dibujarEtiqueta(Graphics2D g, String texto, int centroX, int y) {
        String[] palabras = texto.split(" ");
        StringBuilder linea = new StringBuilder();
        List<String> lineas = new ArrayList<>();
        for (String palabra : palabras) {
            if (linea.length() + palabra.length() > 12 && linea.length() > 0) {
                lineas.add(linea.toString());
                linea.setLength(0);
            }
            if (linea.length() > 0) {
                linea.append(' ');
            }
            linea.append(palabra);
        }
        if (linea.length() > 0) {
            lineas.add(linea.toString());
        }
        for (int i = 0; i < lineas.size(); i++) {
            String contenido = lineas.get(i);
            int ancho = g.getFontMetrics().stringWidth(contenido);
            g.drawString(contenido, centroX - ancho / 2, y + i * 14);
        }
    }
}
