package ec.edu.uteq.presus.evaluacion;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/actas")
class ActaController {
    private final Actas actas;

    ActaController(Actas actas) {
        this.actas = actas;
    }

    @PostMapping
    ResponseEntity<Acta> generar(@RequestAttribute("docente") UUID docente,
                                @RequestBody JsonNode cuerpo) throws IOException {
        String solicitud = cuerpo.path("solicitudId").textValue();
        String texto = cuerpo.has("observaciones") ? cuerpo.get("observaciones").textValue() : "";
        if (solicitud == null || solicitud.length() != 36 || texto == null
                || texto.codePointCount(0, texto.length()) > 500) {
            throw new IllegalArgumentException();
        }
        return ResponseEntity.status(201).body(actas.generar(docente, UUID.fromString(solicitud), texto));
    }

    @GetMapping(value = "/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    ResponseEntity<byte[]> descargar(@RequestAttribute("docente") UUID docente, @PathVariable UUID id) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=acta-" + id + ".pdf")
                .header("Cache-Control", "private, no-store")
                .body(actas.descargar(docente, id));
    }
}
