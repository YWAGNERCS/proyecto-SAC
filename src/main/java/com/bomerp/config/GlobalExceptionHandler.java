package com.bomerp.config;

import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Traduce excepciones a respuestas HTTP coherentes:
 * 400 datos inválidos, 404 no existe, 405 método no permitido,
 * 409 regla de negocio / integridad, 500 error interno (sin filtrar detalles).
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    // ---------- 400 ----------
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidacion(MethodArgumentNotValidException ex) {
        Map<String, String> errores = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(fe -> errores.putIfAbsent(fe.getField(), fe.getDefaultMessage()));
        log.warn("Validacion fallida: {}", errores);
        Map<String, Object> cuerpo = cuerpo(HttpStatus.BAD_REQUEST, "Datos inválidos");
        cuerpo.put("errores", errores);
        return new ResponseEntity<>(cuerpo, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Map<String, Object>> handleConstraint(ConstraintViolationException ex) {
        log.warn("Restriccion violada: {}", ex.getMessage());
        return respuesta(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class})
    public ResponseEntity<Map<String, Object>> handleSolicitudMalformada(Exception ex) {
        log.warn("Solicitud malformada: {}", ex.getMessage());
        return respuesta(HttpStatus.BAD_REQUEST, "Solicitud malformada o con parámetros inválidos");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException ex) {
        log.warn("Argumento invalido: {}", ex.getMessage());
        return respuesta(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    // ---------- 404 / 405 ----------
    @ExceptionHandler({RecursoNoEncontradoException.class, NoResourceFoundException.class})
    public ResponseEntity<Map<String, Object>> handleNoEncontrado(Exception ex) {
        log.warn("Recurso no encontrado: {}", ex.getMessage());
        return respuesta(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> handleMetodoNoPermitido(HttpRequestMethodNotSupportedException ex) {
        return respuesta(HttpStatus.METHOD_NOT_ALLOWED, ex.getMessage());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleResponseStatus(ResponseStatusException ex) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        return respuesta(status, ex.getReason() != null ? ex.getReason() : status.getReasonPhrase());
    }

    // ---------- 409 ----------
    @ExceptionHandler({org.springframework.dao.OptimisticLockingFailureException.class,
            jakarta.persistence.OptimisticLockException.class})
    public ResponseEntity<Map<String,Object>> handleRevisionConcurrente(RuntimeException ex) {
        return respuesta(HttpStatus.CONFLICT,"Otro usuario actualizó la revisión. Vuelva a cargar los datos antes de guardar.");
    }

    @ExceptionHandler({ReglaNegocioException.class, IllegalStateException.class})
    public ResponseEntity<Map<String, Object>> handleReglaNegocio(RuntimeException ex) {
        log.warn("Regla de negocio: {}", ex.getMessage());
        return respuesta(HttpStatus.CONFLICT, ex.getMessage());
    }

    /** Otra operación tiene bloqueado el mismo producto, venta, compra o proforma más de 10 s. */
    @ExceptionHandler({org.springframework.dao.PessimisticLockingFailureException.class,
            jakarta.persistence.PessimisticLockException.class, jakarta.persistence.LockTimeoutException.class})
    public ResponseEntity<Map<String, Object>> handleBloqueo(RuntimeException ex) {
        return respuesta(HttpStatus.CONFLICT,
                "Otro usuario está registrando una operación con los mismos productos o documentos. Intente de nuevo en unos segundos.");
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> archivoDemasiadoGrande(Exception ex) {
        return respuesta(HttpStatus.PAYLOAD_TOO_LARGE, "El archivo supera el tamaño permitido (máximo 5 MB).");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> handleIntegridad(DataIntegrityViolationException ex) {
        String causa = String.valueOf(ex.getMostSpecificCause().getMessage());
        log.warn("Violacion de integridad: {}", causa);
        if (causa.toUpperCase().contains("UK_COMPROBANTE_SERIE_NUMERO")) {
            return respuesta(HttpStatus.CONFLICT, "Ese comprobante ya está registrado. Vuelva a revisar los archivos; no se importó ninguna venta.");
        }
        if (causa.toUpperCase().contains("IMPORT")) {
            return respuesta(HttpStatus.CONFLICT, "Otra importación guardó estos datos. Vuelva a revisar el archivo; esta carga no se guardó.");
        }
        // Índices únicos que protegen operaciones simultáneas: mensaje en palabras del negocio
        if (causa.toUpperCase().contains("UX_COMPRAS_PROVEEDOR_FACTURA")) {
            return respuesta(HttpStatus.CONFLICT, "Esa factura del proveedor ya está registrada en otra compra.");
        }
        if (causa.toUpperCase().contains("UX_VENTAS_PROFORMA")) {
            return respuesta(HttpStatus.CONFLICT, "Esa cotización ya se convirtió en venta.");
        }
        // migracion_bd2/04 (ADS S9): dos cobros con el mismo voucher que llegan a la vez; la consulta previa de
        // CobranzaService no los ve porque ninguno se ha guardado todavía
        if (causa.toUpperCase().contains("UX_COBRO_VOUCHER_VIGENTE")) {
            return respuesta(HttpStatus.CONFLICT,
                    "Ese N° de operación ya está registrado en otro cobro vigente con el mismo método de pago.");
        }
        return respuesta(HttpStatus.CONFLICT, "La operación viola una restricción de integridad de datos");
    }

    // ---------- 500 (sin filtrar detalles internos) ----------
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGeneral(Exception ex) {
        log.error("Error no controlado: ", ex);
        return respuesta(HttpStatus.INTERNAL_SERVER_ERROR, "Error interno del servidor");
    }

    private ResponseEntity<Map<String, Object>> respuesta(HttpStatus status, String mensaje) {
        return new ResponseEntity<>(cuerpo(status, mensaje), status);
    }

    private Map<String, Object> cuerpo(HttpStatus status, String mensaje) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("timestamp", LocalDateTime.now());
        response.put("status", status.value());
        response.put("error", status.getReasonPhrase());
        response.put("message", mensaje);
        return response;
    }
}
