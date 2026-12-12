package com.bomerp.tributacion;

import com.bomerp.catalogo.producto.entity.ClasificacionDetraccion;
import com.bomerp.config.ReglaNegocioException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Service @Transactional(readOnly=true)
public class TasasDetraccionService {
    private final TasaDetraccionRepository repository;
    public TasasDetraccionService(TasaDetraccionRepository repository) { this.repository=repository; }
    public record TasaDTO(ClasificacionDetraccion clasificacion,String codigo,String nombre,BigDecimal porcentaje,
                          Long version,String actualizadoPor,LocalDateTime fechaActualizacion,String regla,String tasaLegal) {}
    public record Cambio(ClasificacionDetraccion clasificacion,BigDecimal porcentaje,Long version) {}
    public BigDecimal porcentaje(ClasificacionDetraccion clase) {
        if(clase==ClasificacionDetraccion.NO_SUJETO) return BigDecimal.ZERO;
        return repository.findById(clase).map(TasaDetraccion::getPorcentaje).orElse(clase.porcentaje());
    }
    public List<TasaDTO> listar() {
        Map<ClasificacionDetraccion,TasaDetraccion> datos=new EnumMap<>(ClasificacionDetraccion.class);
        repository.findAll().forEach(t->datos.put(t.getClasificacion(),t));
        return Arrays.stream(ClasificacionDetraccion.values()).filter(c->c!=ClasificacionDetraccion.NO_SUJETO)
                .map(c->{var t=datos.get(c);var ficha=CatalogoDetracciones.listar().stream().filter(f->c==f.clasificacion()).findFirst().orElseThrow();
                    return new TasaDTO(c,c.codigo(),nombre(c),t!=null?t.getPorcentaje():c.porcentaje(),
                    t!=null?t.getVersion():null,t!=null?t.getActualizadoPor():null,t!=null?t.getFechaActualizacion():null,
                    ficha.regla(),ficha.tasaLegal());}).toList();
    }
    @Transactional
    public List<TasaDTO> guardar(List<Cambio> cambios,String usuario) {
        if(cambios==null||cambios.size()!=ClasificacionDetraccion.values().length-1)
            throw new IllegalArgumentException("Debe enviar todos los tipos de detracción habilitados. Recargue la configuración.");
        Set<ClasificacionDetraccion> vistas=EnumSet.noneOf(ClasificacionDetraccion.class);
        for(var c:cambios) {
            if(c==null||c.clasificacion()==null||c.clasificacion()==ClasificacionDetraccion.NO_SUJETO||!vistas.add(c.clasificacion()))
                throw new IllegalArgumentException("Los tipos de detracción deben ser válidos y no repetirse.");
            validarPorcentaje(c.porcentaje());
            var t=repository.findById(c.clasificacion()).orElseGet(TasaDetraccion::new);
            if(!Objects.equals(t.getVersion(),c.version())) throw new ReglaNegocioException("Las tasas cambiaron desde que abrió la pantalla. Recargue y revise los porcentajes.");
            t.setClasificacion(c.clasificacion());t.setPorcentaje(c.porcentaje());
            t.setActualizadoPor(usuario);t.setFechaActualizacion(LocalDateTime.now());repository.save(t);
        }
        repository.flush();
        com.bomerp.seguridad.acceso.DetalleHistorial.anotar("Actualizó los porcentajes de detracción");
        return listar();
    }
    public static void validarPorcentaje(BigDecimal tasa) {
        if(tasa==null||tasa.signum()<=0||tasa.compareTo(new BigDecimal("100"))>0||tasa.stripTrailingZeros().scale()>2)
            throw new IllegalArgumentException("Cada porcentaje debe ser mayor que 0 y hasta 100, con máximo dos decimales.");
    }
    private static String nombre(ClasificacionDetraccion c) {return switch(c) {
        case MANTENIMIENTO_REPARACION -> "Mantenimiento o reparación";
        case CONSTRUCCION -> "Trabajo de construcción";
        case ARRENDAMIENTO -> "Alquiler de equipos";
        case OTROS_SERVICIOS_EMPRESARIALES -> "Otros servicios empresariales";
        case DEMAS_SERVICIOS -> "Demás servicios gravados con IGV";
        case INTERMEDIACION_LABORAL -> "Intermediación laboral y tercerización";
        case MOVIMIENTO_CARGA -> "Movimiento de carga";
        case COMISION_MERCANTIL -> "Comisión mercantil";
        case FABRICACION_ENCARGO -> "Fabricación de bienes por encargo";
        case TRANSPORTE_PERSONAS -> "Transporte de personas (Anexo 3)";
        case BENEFICIO_MINERALES -> "Beneficio de minerales metálicos";
        default -> "Sin detracción";
    };}
}
