package com.bomerp.seguridad.permisos;

import com.bomerp.config.RecursoNoEncontradoException;
import com.bomerp.seguridad.acceso.DetalleHistorial;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Solo expone metadatos: nunca contraseñas, secretos OTP ni códigos de respaldo. */
@Service
public class AccesosService {
    private final KeycloakAdminClient keycloak;
    public AccesosService(KeycloakAdminClient keycloak) { this.keycloak = keycloak; }

    public record Autenticador(String nombre, String tipo, Long registradoEn) {}
    public record Sesion(String id, String ip, Long iniciadaEn, Long ultimoAcceso,
                         List<String> aplicaciones, boolean actual) {}
    public record Cuenta(String id, String usuario, String nombre, String correo,
                         String rol, boolean habilitada, List<Autenticador> autenticadores,
                         boolean recuperacionConfigurada, List<Sesion> sesiones) {}
    public record Cierre(boolean sesionActual, String mensaje) {}

    public List<Cuenta> listar(String usuarioActualId, String sesionActualId) {
        List<Cuenta> salida = new ArrayList<>();
        for (JsonNode u : keycloak.usuarios()) {
            String id = u.path("id").asString();
            List<String> roles = keycloak.rolesDe(id);
            if (!humana(u, roles)) continue;
            List<Autenticador> factores = new ArrayList<>();
            boolean recuperacion = false;
            for (JsonNode c : keycloak.credencialesDe(id)) {
                String tipo = c.path("type").asString();
                if ("recovery-authn-codes".equals(tipo)) recuperacion = true;
                if ("otp".equals(tipo) || tipo.startsWith("webauthn")) {
                    String nombre = c.path("userLabel").asString("").strip();
                    factores.add(new Autenticador(nombre.isEmpty() ? "Sin nombre" : nombre,
                            "otp".equals(tipo) ? "Aplicación de códigos" : "Llave de acceso",
                            fecha(c, "createdDate")));
                }
            }
            List<Sesion> sesiones = new ArrayList<>();
            for (JsonNode s : keycloak.sesionesDe(id)) {
                List<String> apps = new ArrayList<>();
                JsonNode clientes = s.path("clients");
                if (clientes.isObject()) clientes.properties().forEach(e -> apps.add(switch (e.getValue().asString()) {
                    case "bomerp-frontend" -> "SGE-JD";
                    case "account", "account-console" -> "Cuenta personal";
                    default -> "Otra aplicación";
                }));
                String sid = s.path("id").asString();
                sesiones.add(new Sesion(sid, s.path("ipAddress").asString("No disponible"),
                        fecha(s, "start"), fecha(s, "lastAccess"), apps,
                        id.equals(usuarioActualId) && sid.equals(sesionActualId)));
            }
            sesiones.sort(Comparator.comparing(Sesion::iniciadaEn, Comparator.nullsLast(Comparator.reverseOrder())));
            String nombre = (u.path("firstName").asString("") + " " + u.path("lastName").asString("")).strip();
            salida.add(new Cuenta(id, u.path("username").asString(), nombre.isEmpty() ? u.path("username").asString() : nombre,
                    u.path("email").asString(""), roles.contains("ADMIN") ? "Administrador" : "Asistente",
                    u.path("enabled").asBoolean(false), factores, recuperacion, sesiones));
        }
        salida.sort(Comparator.comparing(Cuenta::usuario));
        return salida;
    }

    public Cierre cerrar(String usuarioId, String sesionId, String usuarioActualId, String sesionActualId) {
        JsonNode u = keycloak.usuarios().stream().filter(x -> usuarioId.equals(x.path("id").asString()))
                .findFirst().orElseThrow(() -> new RecursoNoEncontradoException("No existe esa cuenta."));
        if (!humana(u, keycloak.rolesDe(usuarioId))) {
            throw new RecursoNoEncontradoException("No existe esa cuenta de trabajo.");
        }
        // Comprobar pertenencia: no basta conocer el ID de una sesión de otra cuenta.
        if (keycloak.sesionesDe(usuarioId).stream().noneMatch(s -> sesionId.equals(s.path("id").asString()))) {
            throw new RecursoNoEncontradoException("La sesión no pertenece a esta cuenta o ya terminó. Actualice la lista.");
        }
        keycloak.cerrarSesion(sesionId);
        DetalleHistorial.anotar("Sesión cerrada de la cuenta " + u.path("username").asString());
        return new Cierre(usuarioId.equals(usuarioActualId) && sesionId.equals(sesionActualId),
                "Sesión cerrada. El acceso que ya estaba autorizado puede tardar hasta 5 minutos en dejar de funcionar.");
    }

    private static boolean humana(JsonNode u, List<String> roles) {
        return !u.path("username").asString().startsWith("service-account-")
                && (roles.contains("ADMIN") || roles.contains("ASISTENTE"));
    }
    private static Long fecha(JsonNode n, String campo) {
        long valor = n.path(campo).asLong(0);
        return valor > 0 ? valor : null;
    }
}
