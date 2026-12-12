package ec.edu.uteq.presus.evaluacion;

import io.jsonwebtoken.JwtException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.NoSuchElementException;

@RestControllerAdvice
class ErroresApi {
    record ErrorApi(String codigo, String mensaje) {}

    @ExceptionHandler(JwtException.class)
    ResponseEntity<ErrorApi> sinToken() {
        return ResponseEntity.status(401).header("WWW-Authenticate", "Bearer")
                .body(new ErrorApi("NO_AUTENTICADO", "Se requiere un token válido."));
    }

    @ExceptionHandler({IllegalArgumentException.class, MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class})
    ResponseEntity<ErrorApi> entradaInvalida() {
        return ResponseEntity.badRequest().body(new ErrorApi("SOLICITUD_INVALIDA", "Revisa los datos de entrada."));
    }

    @ExceptionHandler(NoSuchElementException.class)
    ResponseEntity<ErrorApi> sinAcceso() {
        return ResponseEntity.status(404).body(new ErrorApi("RECURSO_NO_ENCONTRADO",
                "El recurso solicitado no está disponible."));
    }

    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<ErrorApi> duplicada() {
        return ResponseEntity.status(409).body(new ErrorApi("EVALUACION_DUPLICADA",
                "El docente ya registró una evaluación para este expediente."));
    }

    @ExceptionHandler(Actas.Incompletas.class)
    ResponseEntity<ErrorApi> incompletas() {
        return ResponseEntity.status(409).body(new ErrorApi("EVALUACIONES_INCOMPLETAS",
                "El acta requiere las tres evaluaciones vigentes del tribunal."));
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class, java.io.IOException.class,
            software.amazon.awssdk.core.exception.SdkException.class})
    ResponseEntity<ErrorApi> falloInterno() {
        return ResponseEntity.internalServerError().body(new ErrorApi("ERROR_INTERNO",
                "No se pudo completar la operación."));
    }
}
