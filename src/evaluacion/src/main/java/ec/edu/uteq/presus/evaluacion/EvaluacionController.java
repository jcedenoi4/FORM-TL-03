package ec.edu.uteq.presus.evaluacion;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/evaluaciones")
class EvaluacionController {
    private final Evaluaciones evaluaciones;

    EvaluacionController(Evaluaciones evaluaciones) {
        this.evaluaciones = evaluaciones;
    }

    @GetMapping
    Evaluaciones.Pagina listar(@RequestAttribute("docente") UUID docente,
                               @RequestParam(defaultValue = "1") int pagina,
                               @RequestParam(defaultValue = "20") int tamano,
                               @RequestParam(required = false) String solicitudId) {
        if (pagina < 1 || tamano < 1 || tamano > 100) {
            throw new IllegalArgumentException();
        }
        return evaluaciones.listar(docente, solicitudId == null ? null : identificador(solicitudId), pagina, tamano);
    }

    @GetMapping("/{evaluacionId}")
    Evaluacion consultar(@RequestAttribute("docente") UUID docente, @PathVariable String evaluacionId) {
        return evaluaciones.consultar(docente, identificador(evaluacionId));
    }

    @PostMapping
    ResponseEntity<Evaluacion> registrar(@RequestAttribute("docente") UUID docente, @RequestBody JsonNode cuerpo) {
        UUID solicitud = identificador(cuerpo.path("solicitudId").textValue());
        BigDecimal nota = calificacion(cuerpo.get("calificacion"));
        String texto = cuerpo.has("observaciones") ? observaciones(cuerpo.get("observaciones")) : "";
        Evaluacion creada = evaluaciones.registrar(docente, solicitud, nota, texto);
        return ResponseEntity.created(URI.create("/api/v1/evaluaciones/" + creada.id())).body(creada);
    }

    @PatchMapping("/{evaluacionId}")
    Evaluacion corregir(@RequestAttribute("docente") UUID docente, @PathVariable String evaluacionId,
                        @RequestBody JsonNode cuerpo) {
        BigDecimal nota = cuerpo.has("calificacion") ? calificacion(cuerpo.get("calificacion")) : null;
        String texto = cuerpo.has("observaciones") ? observaciones(cuerpo.get("observaciones")) : null;
        if (nota == null && texto == null) {
            throw new IllegalArgumentException();
        }
        return evaluaciones.corregir(docente, identificador(evaluacionId), nota, texto);
    }

    private static UUID identificador(String valor) {
        if (valor == null || valor.length() != 36) {
            throw new IllegalArgumentException();
        }
        return UUID.fromString(valor);
    }

    private static BigDecimal calificacion(JsonNode campo) {
        if (campo == null || !campo.isNumber()) {
            throw new IllegalArgumentException();
        }
        BigDecimal nota = campo.decimalValue();
        if (nota.signum() < 0 || nota.compareTo(BigDecimal.TEN) > 0) {
            throw new IllegalArgumentException();
        }
        return nota;
    }

    private static String observaciones(JsonNode campo) {
        if (!campo.isTextual() || campo.textValue().codePointCount(0, campo.textValue().length()) > 1000) {
            throw new IllegalArgumentException();
        }
        return campo.textValue();
    }
}
