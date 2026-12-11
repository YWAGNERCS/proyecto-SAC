package com.bomerp.ventas.tributos;
import com.bomerp.tributacion.TasasDetraccionService;

import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.catalogo.producto.entity.ClasificacionDetraccion;
import com.bomerp.config.ReglaNegocioException;
import com.bomerp.ventas.venta.entity.Venta;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** Nuevas ventas: solo detraccion. Las retenciones previas se conservan para su cobranza historica. */
@Service
public class DeduccionTributariaService {
    private final TributosProperties tributos;
    private final TasasDetraccionService tasas;
    public DeduccionTributariaService(TributosProperties tributos) { this(tributos,null); }
    @org.springframework.beans.factory.annotation.Autowired
    public DeduccionTributariaService(TributosProperties tributos,TasasDetraccionService tasas) { this.tributos = tributos; this.tasas=tasas; }
    private BigDecimal porcentaje(ClasificacionDetraccion clase) { return tasas!=null?tasas.porcentaje(clase):clase.porcentaje(); }

    public void aplicar(Venta venta) {
        if (venta.getId() != null) throw new ReglaNegocioException("No se recalculan deducciones de ventas historicas.");
        venta.setTipoDeduccion(Venta.TipoDeduccion.NINGUNA);
        venta.setPorcentajeDeduccion(null);
        venta.setMontoDeduccion(null);
        venta.setCodigoDetraccion(null);
        venta.setMontoDetraccionSoles(null);
        // Incluye a personas naturales con negocio y RUC; no solo a sociedades.
        if (!venta.getCliente().usaRuc()) return;
        BigDecimal total = venta.calcularTotal();
        if (enSoles(venta, total).compareTo(tributos.umbralSoles()) <= 0) return;
        var servicios = venta.getDetalles().stream().filter(d -> d.getProducto().esServicio()).toList();
        if (servicios.stream().anyMatch(d -> d.getProducto().getClasificacionDetraccion() == null)) {
            throw new ReglaNegocioException("Clasifique la detracción de los servicios en Catálogo antes de facturar: "
                    + servicios.stream().filter(d -> d.getProducto().getClasificacionDetraccion() == null)
                    .map(d -> String.valueOf(d.getProducto().getNombre())).toList());
        }
        var clases = servicios.stream().map(d -> d.getProducto().getClasificacionDetraccion())
                .distinct().toList();
        if (clases.size() > 1) {
            throw new ReglaNegocioException("La operación contiene servicios con distintos códigos de detracción. "
                    + "Separe las operaciones según su clasificación tributaria antes de emitir el comprobante.");
        }
        if (!clases.isEmpty() && clases.getFirst() != ClasificacionDetraccion.NO_SUJETO) {
            var clase = clases.getFirst();
            var tasa = porcentaje(clase);
            venta.setCodigoDetraccion(clase.codigo());
            // Politica de JD acreditada en su factura modelo E001-1901: deposito en soles enteros.
            BigDecimal depositoSoles = enSoles(venta, total).multiply(tasa).movePointLeft(2)
                    .setScale(0, RoundingMode.HALF_UP).setScale(2);
            venta.setTipoDeduccion(Venta.TipoDeduccion.DETRACCION);
            venta.setPorcentajeDeduccion(tasa);
            venta.setMontoDetraccionSoles(depositoSoles);
            venta.setMontoDeduccion(venta.getMoneda() == Venta.Moneda.SOLES ? depositoSoles
                    : depositoSoles.divide(venta.getTipoCambio(), 2, RoundingMode.HALF_UP));
        }
    }

    public boolean admiteRetencion(Venta venta) {
        return venta.getTipoDeduccion() == Venta.TipoDeduccion.RETENCION; // Solo documentos historicos.
    }
    public void aplicarGuiada(Venta venta, ClasificacionDetraccion clase, BigDecimal pactado, TrabajoContratado trabajo) {
        if(trabajo == null) { aplicar(venta,clase,pactado); return; }
        TrabajoContratado.validar(trabajo,clase);
        boolean hayServicio=venta.getDetalles().stream().anyMatch(d -> d.getProducto().esServicio());
        if(trabajo == TrabajoContratado.SOLO_BIENES && hayServicio)
            throw new ReglaNegocioException("La venta contiene un servicio. Indique si es instalación, mantenimiento, alquiler u otro trabajo.");
        if(trabajo != TrabajoContratado.SOLO_BIENES && !hayServicio)
            throw new ReglaNegocioException("El trabajo declarado no está en el detalle. Agregue el servicio realmente contratado; si solo vende el equipo, elija Solo equipo o materiales.");
        if(trabajo == TrabajoContratado.VENTA_CON_INSTALACION_ACCESORIA
                && venta.getDetalles().stream().noneMatch(d -> d.getProducto().esEquipo()))
            throw new ReglaNegocioException("La venta con instalación complementaria requiere un equipo y su instalación en el detalle. Si solo se contrata la instalación, revise la opción de instalación integral.");
        // Las excepciones se resuelven con el cliente y el importe real calculado en el servidor.
        if(!venta.getCliente().usaRuc() || enSoles(venta,venta.calcularTotal()).compareTo(tributos.umbralSoles()) <= 0) {
            aplicar(venta,ClasificacionDetraccion.NO_SUJETO,null); return;
        }
        aplicar(venta,clase,pactado);
    }
    /** Clasificación elegida para esta operación, independiente del catálogo. */
    public void aplicar(Venta venta, ClasificacionDetraccion clase) {
        aplicar(venta,clase,null);
    }
    public void aplicar(Venta venta, ClasificacionDetraccion clase,BigDecimal pactado) {
        if (clase == null) { aplicar(venta); return; } // Integraciones anteriores.
        if (venta.getId() != null) throw new ReglaNegocioException("No se recalculan deducciones de ventas historicas.");
        venta.setTipoDeduccion(Venta.TipoDeduccion.NINGUNA);
        venta.setPorcentajeDeduccion(null); venta.setMontoDeduccion(null);
        venta.setCodigoDetraccion(null); venta.setMontoDetraccionSoles(null);
        if (clase == ClasificacionDetraccion.NO_SUJETO) return;
        if (!venta.getCliente().usaRuc()) throw new ReglaNegocioException("La detracción seleccionada requiere un cliente con RUC y factura. Revise el cliente o seleccione Sin detracción.");
        if (enSoles(venta, venta.calcularTotal()).compareTo(tributos.umbralSoles()) <= 0)
            throw new ReglaNegocioException("El total no supera S/ " + tributos.umbralSoles().toPlainString() + ". Revise la selección de detracción.");
        if (venta.getDetalles().stream().noneMatch(d -> d.getProducto().esServicio()))
            throw new ReglaNegocioException("La categoría elegida es para servicios. Agregue el servicio que se está contratando o seleccione Sin detracción.");
        BigDecimal tasa = pactado!=null?pactado:porcentaje(clase);
        TasasDetraccionService.validarPorcentaje(tasa);
        BigDecimal deposito = enSoles(venta, venta.calcularTotal()).multiply(tasa).movePointLeft(2)
                .setScale(0, RoundingMode.HALF_UP).setScale(2);
        venta.setTipoDeduccion(Venta.TipoDeduccion.DETRACCION); venta.setCodigoDetraccion(clase.codigo());
        venta.setPorcentajeDeduccion(tasa); venta.setMontoDetraccionSoles(deposito);
        venta.setMontoDeduccion(venta.getMoneda() == Venta.Moneda.SOLES ? deposito
                : deposito.divide(venta.getTipoCambio(),2,RoundingMode.HALF_UP));
    }
    public String motivo(Venta venta) {
        if (venta.getTipoDeduccion() == Venta.TipoDeduccion.DETRACCION) {
            return "El servicio está sujeto a detracción del "
                    + venta.getPorcentajeDeduccion().stripTrailingZeros().toPlainString() + " %.";
        }
        if (venta.getDetalles().stream().noneMatch(d -> d.getProducto().esServicio())) {
            return "Solo incluye equipos o materiales; no incluye servicios sujetos a detracción.";
        }
        if (!venta.getCliente().usaRuc()) {
            return "El cliente está registrado con DNI; esta operación se emite con boleta.";
        }
        if (enSoles(venta, venta.calcularTotal()).compareTo(tributos.umbralSoles()) <= 0) {
            return "El total de la operación no supera S/ " + tributos.umbralSoles().setScale(2).toPlainString() + ".";
        }
        return "La operación se ha declarado no sujeta a detracción.";
    }

    public void validarEleccion(Venta venta, Boolean conDetraccion) {
        if (conDetraccion == null) return; // Compatibilidad con clientes anteriores.
        boolean corresponde = venta.getTipoDeduccion() == Venta.TipoDeduccion.DETRACCION;
        if (conDetraccion != corresponde) {
            throw new ReglaNegocioException(motivo(venta) + (corresponde
                    ? " Seleccione Con detracción para continuar."
                    : " Seleccione Sin detracción para continuar."));
        }
    }
    public BigDecimal porcentajeRetencion() { return tributos.retencionPorcentaje(); }
    public BigDecimal umbralSoles() { return tributos.umbralSoles(); }
    public static BigDecimal enSoles(Venta venta, BigDecimal total) {
        if (venta.getMoneda() == Venta.Moneda.SOLES) return total;
        if (venta.getTipoCambio() == null || venta.getTipoCambio().signum() <= 0) {
            throw new ReglaNegocioException("Se requiere un tipo de cambio válido para calcular las deducciones en dólares.");
        }
        return total.multiply(venta.getTipoCambio());
    }
}
