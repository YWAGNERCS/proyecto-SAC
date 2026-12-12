package com.bomerp.ventas.tributos;

import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.catalogo.producto.entity.ClasificacionDetraccion;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.ventas.detalleventa.entity.DetalleVenta;
import com.bomerp.ventas.venta.entity.Venta;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** RF-24: detracción (12 % en servicios) y retención (3 % si el cliente es agente), sobre S/ 700. */
class DeduccionTributariaServiceTest {

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value=ClasificacionDetraccion.class,names={"INTERMEDIACION_LABORAL","MOVIMIENTO_CARGA","COMISION_MERCANTIL","FABRICACION_ENCARGO","TRANSPORTE_PERSONAS","BENEFICIO_MINERALES"})
    void nuevasCategoriasRespetanUmbralYMoneda(ClasificacionDetraccion clase) {
        var limite=venta(Venta.Moneda.SOLES,false,Producto.Sector.SERVICIO,"593.22");
        service.aplicarGuiada(limite,clase,null,TrabajoContratado.OTRO_SERVICIO);
        assertThat(limite.calcularTotal()).isEqualByComparingTo("700");
        assertThat(limite.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.NINGUNA);
        var sobre=venta(Venta.Moneda.SOLES,false,Producto.Sector.SERVICIO,"593.23");
        service.aplicarGuiada(sobre,clase,null,TrabajoContratado.OTRO_SERVICIO);
        assertThat(sobre.getCodigoDetraccion()).isEqualTo(clase.codigo());
        var usd=venta(Venta.Moneda.DOLARES,false,Producto.Sector.SERVICIO,"1000");usd.setTipoCambio(new BigDecimal("3.75"));
        service.aplicarGuiada(usd,clase,null,TrabajoContratado.OTRO_SERVICIO);
        assertThat(usd.getPorcentajeDeduccion()).isEqualByComparingTo(clase.porcentaje());
        assertThat(usd.getMontoDetraccionSoles()).isEqualByComparingTo(clase.porcentaje().compareTo(new BigDecimal("12"))==0?"531":"443");
    }

    private final DeduccionTributariaService service = new DeduccionTributariaService(
            new TributosProperties(new BigDecimal("12"), new BigDecimal("3"), new BigDecimal("700")));

    @Test void elAsistenteExigeTrabajoYClasificacionCoherentes() {
        var v=venta(Venta.Moneda.SOLES,false,Producto.Sector.SERVICIO,"1000");
        assertThatThrownBy(()->TrabajoContratado.validar(null,ClasificacionDetraccion.CONSTRUCCION)).hasMessageContaining("qué incluye");
        assertThatThrownBy(()->service.aplicarGuiada(v,ClasificacionDetraccion.CONSTRUCCION,null,TrabajoContratado.MANTENIMIENTO)).hasMessageContaining("no coincide");
        assertThatThrownBy(()->service.aplicarGuiada(v,null,null,TrabajoContratado.INSTALACION)).hasMessageContaining("Falta confirmar");
        assertThatThrownBy(()->service.aplicarGuiada(v,ClasificacionDetraccion.NO_SUJETO,null,TrabajoContratado.SOLO_BIENES)).hasMessageContaining("contiene un servicio");
        service.aplicarGuiada(v,ClasificacionDetraccion.MANTENIMIENTO_REPARACION,null,TrabajoContratado.MANTENIMIENTO);
        assertThat(v.getPorcentajeDeduccion()).isEqualByComparingTo("12");
    }
    @Test void elAsistenteResuelveExcepcionesSinObligarAForzarUnaTasa() {
        var bajo=venta(Venta.Moneda.SOLES,false,Producto.Sector.SERVICIO,"50");
        service.aplicarGuiada(bajo,ClasificacionDetraccion.MANTENIMIENTO_REPARACION,null,TrabajoContratado.MANTENIMIENTO);
        assertThat(bajo.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.NINGUNA);
        var particular=venta(Venta.Moneda.SOLES,false,Producto.Sector.SERVICIO,"1000");
        particular.getCliente().setTipo(Cliente.TipoCliente.PERSONA_NATURAL);
        service.aplicarGuiada(particular,ClasificacionDetraccion.MANTENIMIENTO_REPARACION,null,TrabajoContratado.MANTENIMIENTO);
        assertThat(particular.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.NINGUNA);
    }
    @Test void soloEquipoNoRequiereServicioYUnaInstalacionDeclaradaDebeExistir() {
        var equipo=venta(Venta.Moneda.SOLES,false,Producto.Sector.CLIMATIZACION,"1875");
        service.aplicarGuiada(equipo,ClasificacionDetraccion.NO_SUJETO,null,TrabajoContratado.SOLO_BIENES);
        assertThat(equipo.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.NINGUNA);
        assertThatThrownBy(()->service.aplicarGuiada(equipo,ClasificacionDetraccion.CONSTRUCCION,null,TrabajoContratado.INSTALACION)).hasMessageContaining("no está en el detalle");
    }

    private static Venta venta(Venta.Moneda moneda, boolean agenteRetencion, Producto.Sector sector, String precioSinIgv) {
        Cliente cliente = new Cliente();
        cliente.setAgenteRetencion(agenteRetencion);
        cliente.setTipo(Cliente.TipoCliente.EMPRESA);
        Venta v = new Venta();
        v.setCliente(cliente);
        v.setMoneda(moneda);
        Producto p = new Producto();
        p.setSector(sector);
        p.setClasificacionDetraccion(ClasificacionDetraccion.MANTENIMIENTO_REPARACION);
        p.setMoneda(Producto.Moneda.SOLES);
        v.agregarDetalle(new DetalleVenta(p, 1, new BigDecimal(precioSinIgv)));
        return v;
    }

    @Test void mantenimientoDeAireAcondicionadoUsaConstruccionAunqueElCatalogoAntesDijeraDoce() {
        var v=venta(Venta.Moneda.SOLES,false,Producto.Sector.SERVICIO,"1560");
        service.aplicarGuiada(v,ClasificacionDetraccion.CONSTRUCCION,null,TrabajoContratado.MANTENIMIENTO_AIRE_ACONDICIONADO);
        assertThat(v.calcularTotal()).isEqualByComparingTo("1840.80");
        assertThat(v.getCodigoDetraccion()).isEqualTo("030");
        assertThat(v.getPorcentajeDeduccion()).isEqualByComparingTo("4");
        assertThat(v.getMontoDeduccion()).isEqualByComparingTo("74.00");
        assertThat(v.calcularNetoACobrar()).isEqualByComparingTo("1766.80");
        assertThat(v.getDetalles().getFirst().getProducto().getClasificacionDetraccion()).isEqualTo(ClasificacionDetraccion.MANTENIMIENTO_REPARACION);
        assertThatThrownBy(()->service.aplicarGuiada(v,ClasificacionDetraccion.MANTENIMIENTO_REPARACION,null,TrabajoContratado.MANTENIMIENTO_AIRE_ACONDICIONADO))
                .hasMessageContaining("no coincide");
    }

    @Test void ventaConInstalacionAccesoriaExigeBienYServicioYNoDetraeElTotal() {
        var v=venta(Venta.Moneda.SOLES,false,Producto.Sector.CLIMATIZACION,"1875");
        assertThatThrownBy(()->service.aplicarGuiada(v,ClasificacionDetraccion.NO_SUJETO,null,TrabajoContratado.VENTA_CON_INSTALACION_ACCESORIA))
                .hasMessageContaining("no está en el detalle");
        Producto s=new Producto();s.setSector(Producto.Sector.SERVICIO);
        v.agregarDetalle(new DetalleVenta(s,1,new BigDecimal("350")));
        service.aplicarGuiada(v,ClasificacionDetraccion.NO_SUJETO,null,TrabajoContratado.VENTA_CON_INSTALACION_ACCESORIA);
        assertThat(v.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.NINGUNA);
        assertThat(v.getMontoDeduccion()).isNull();
        assertThat(v.calcularNetoACobrar()).isEqualByComparingTo("2625.50");
        assertThat(service.motivo(v)).doesNotContain("catálogo");
        service.aplicarGuiada(v,ClasificacionDetraccion.CONSTRUCCION,null,TrabajoContratado.INSTALACION);
        assertThat(v.getCodigoDetraccion()).isEqualTo("030");assertThat(v.getMontoDeduccion()).isEqualByComparingTo("105.00");
        assertThatThrownBy(()->TrabajoContratado.validar(TrabajoContratado.INSTALACION,ClasificacionDetraccion.DEMAS_SERVICIOS)).hasMessageContaining("Falta confirmar");
        assertThatThrownBy(()->TrabajoContratado.validar(TrabajoContratado.VENTA_CON_INSTALACION_ACCESORIA,ClasificacionDetraccion.CONSTRUCCION)).hasMessageContaining("no coincide");
    }

    @Test void soloInstalacionYMaterialesNoSePuedenHacerPasarPorVentaDeEquipo() {
        var v=venta(Venta.Moneda.SOLES,false,Producto.Sector.SERVICIO,"1000");
        assertThatThrownBy(()->service.aplicarGuiada(v,ClasificacionDetraccion.NO_SUJETO,null,TrabajoContratado.VENTA_CON_INSTALACION_ACCESORIA)).hasMessageContaining("requiere un equipo");
        Producto material=new Producto();material.setTipoProducto(Producto.TipoProducto.MATERIAL);
        v.agregarDetalle(new DetalleVenta(material,1,new BigDecimal("20")));
        assertThatThrownBy(()->service.aplicarGuiada(v,ClasificacionDetraccion.NO_SUJETO,null,TrabajoContratado.VENTA_CON_INSTALACION_ACCESORIA)).hasMessageContaining("requiere un equipo");
    }

    @Test void aireAcondicionadoRespetaElLimiteExactoYLaBoletaDeConsumidor() {
        var limite=venta(Venta.Moneda.SOLES,false,Producto.Sector.SERVICIO,"593.22");
        assertThat(limite.calcularTotal()).isEqualByComparingTo("700.00");
        service.aplicarGuiada(limite,ClasificacionDetraccion.CONSTRUCCION,null,TrabajoContratado.MANTENIMIENTO_AIRE_ACONDICIONADO);
        assertThat(limite.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.NINGUNA);
        var supera=venta(Venta.Moneda.SOLES,false,Producto.Sector.SERVICIO,"593.23");
        assertThat(supera.calcularTotal()).isEqualByComparingTo("700.01");
        service.aplicarGuiada(supera,ClasificacionDetraccion.CONSTRUCCION,null,TrabajoContratado.MANTENIMIENTO_AIRE_ACONDICIONADO);
        assertThat(supera.getPorcentajeDeduccion()).isEqualByComparingTo("4");
        supera.getCliente().setTipo(Cliente.TipoCliente.PERSONA_NATURAL);
        service.aplicarGuiada(supera,ClasificacionDetraccion.CONSTRUCCION,null,TrabajoContratado.MANTENIMIENTO_AIRE_ACONDICIONADO);
        assertThat(supera.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.NINGUNA);
    }

    @Test
    void validaLaEleccionContraLosDatosRecalculadosSinCambiarLosImportes() {
        Venta v = venta(Venta.Moneda.SOLES, false, Producto.Sector.SERVICIO, "1000");
        service.aplicar(v);
        service.validarEleccion(v, true);
        assertThatThrownBy(() -> service.validarEleccion(v, false))
                .hasMessageContaining("Seleccione Con detracción");
        assertThat(v.getMontoDeduccion()).isEqualByComparingTo("142.00");
        service.validarEleccion(v, null);
    }

    @Test
    void noPermiteForzarDetraccionAUnaOperacionSinDetraccion() {
        Venta v = venta(Venta.Moneda.SOLES, false, Producto.Sector.SERVICIO, "50");
        service.aplicar(v);
        service.validarEleccion(v, false);
        assertThatThrownBy(() -> service.validarEleccion(v, true))
                .hasMessageContaining("no supera S/ 700.00");
        assertThat(v.getMontoDeduccion()).isNull();
    }

    @Test
    void laClasificacionDeLaOperacionNoDependeDelProductoNiLoModifica() {
        Venta v = venta(Venta.Moneda.SOLES, false, Producto.Sector.SERVICIO, "2500");
        var producto=v.getDetalles().getFirst().getProducto();
        producto.setClasificacionDetraccion(null);
        service.aplicar(v,ClasificacionDetraccion.MANTENIMIENTO_REPARACION);
        assertThat(v.getPorcentajeDeduccion()).isEqualByComparingTo("12");
        assertThat(v.getMontoDeduccion()).isEqualByComparingTo("354.00");
        assertThat(producto.getClasificacionDetraccion()).isNull();
        service.aplicar(v,ClasificacionDetraccion.CONSTRUCCION);
        assertThat(v.getPorcentajeDeduccion()).isEqualByComparingTo("4");
        assertThat(v.getMontoDeduccion()).isEqualByComparingTo("118.00");
        service.aplicar(v,ClasificacionDetraccion.NO_SUJETO);
        assertThat(v.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.NINGUNA);
        assertThat(v.getMontoDeduccion()).isNull();
    }

    @Test
    void validaRucImporteYServiciosDeLaOperacionElegida() {
        Venta v = venta(Venta.Moneda.SOLES, false, Producto.Sector.SERVICIO, "2500");
        v.getCliente().setTipo(Cliente.TipoCliente.PERSONA_NATURAL);
        assertThatThrownBy(() -> service.aplicar(v,ClasificacionDetraccion.CONSTRUCCION)).hasMessageContaining("RUC");
        var bajo=venta(Venta.Moneda.SOLES,false,Producto.Sector.SERVICIO,"50");
        assertThatThrownBy(() -> service.aplicar(bajo,ClasificacionDetraccion.CONSTRUCCION)).hasMessageContaining("no supera");
        var equipo=venta(Venta.Moneda.SOLES,false,Producto.Sector.CLIMATIZACION,"2500");
        assertThatThrownBy(() -> service.aplicar(equipo,ClasificacionDetraccion.CONSTRUCCION)).hasMessageContaining("Agregue el servicio");
    }

    @Test
    void explicaQueUnaEmpresaSinServiciosNoTieneDetraccion() {
        Venta v = venta(Venta.Moneda.SOLES, false, Producto.Sector.CLIMATIZACION, "2750");
        service.aplicar(v);
        assertThat(service.motivo(v)).contains("Solo incluye equipos o materiales")
                .doesNotContain("RUC", "configuración");
    }

    @Test
    void personaConNegocioTieneDetraccionIgualQueEmpresa() {
        Venta v = venta(Venta.Moneda.SOLES, false, Producto.Sector.SERVICIO, "1000");
        v.getCliente().setTipo(Cliente.TipoCliente.PERSONA_CON_NEGOCIO);
        v.getCliente().setRuc("10737095821");
        service.aplicar(v);
        assertThat(v.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.DETRACCION);
        assertThat(v.getPorcentajeDeduccion()).isEqualByComparingTo("12");
        assertThat(v.getMontoDeduccion()).isEqualByComparingTo("142.00");
        var comprobante = new com.bomerp.facturacion.comprobante.entity.Comprobante();
        comprobante.setTipo(com.bomerp.facturacion.comprobante.entity.Comprobante.TipoComprobante.FACTURA);
        assertThat(comprobante.tipoNoCorrespondeA(v.getCliente())).isFalse();
    }

    @Test
    void consumidorConDniNoTieneDetraccionAunqueElServicioSupereElUmbral() {
        Venta v = venta(Venta.Moneda.SOLES, false, Producto.Sector.SERVICIO, "1000");
        v.getCliente().setTipo(Cliente.TipoCliente.PERSONA_NATURAL);
        v.getCliente().setDni("73709582");
        service.aplicar(v);
        assertThat(v.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.NINGUNA);
    }

    @Test
    void unServicioSobreElUmbralRedondeaElDepositoSegunElModeloJD() {
        // Politica JD: 1 000 + IGV = 1 180; 12 % = 141.60; deposito redondeado = 142.00.
        Venta v = venta(Venta.Moneda.SOLES, false, Producto.Sector.SERVICIO, "1000");
        service.aplicar(v);

        assertThat(v.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.DETRACCION);
        assertThat(v.getMontoDeduccion()).isEqualByComparingTo("142.00");
    }

    @Test
    void unClienteHistoricoAgenteNoActivaRetencionEnVentasNuevas() {
        Venta v = venta(Venta.Moneda.SOLES, true, Producto.Sector.CLIMATIZACION, "1000");
        service.aplicar(v);

        assertThat(v.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.NINGUNA);
        assertThat(v.getMontoDeduccion()).isNull();
    }

    @Test
    void laDetraccionGanaALaRetencion() {
        Venta v = venta(Venta.Moneda.SOLES, true, Producto.Sector.SERVICIO, "1000");
        service.aplicar(v);

        assertThat(v.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.DETRACCION);
    }

    @Test
    void bajoElUmbralNoHayDeduccion() {
        // 590 + IGV = 696.20: no supera S/ 700
        Venta v = venta(Venta.Moneda.SOLES, true, Producto.Sector.SERVICIO, "590");
        service.aplicar(v);

        assertThat(v.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.NINGUNA);
        assertThat(v.getMontoDeduccion()).isNull();
    }

    @Test
    void enDolaresElUmbralSeMideEnSolesConElTipoDeCambio() {
        // US$ 200 + IGV = 236 → × 3.75 = S/ 885: supera el umbral; la detracción queda en dólares con centavos
        Venta v = venta(Venta.Moneda.DOLARES, false, Producto.Sector.SERVICIO, "200");
        v.setTipoCambio(new BigDecimal("3.75"));
        service.aplicar(v);

        assertThat(v.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.DETRACCION);
        assertThat(v.getMontoDeduccion()).isEqualByComparingTo("28.27");
    }

    @Test
    void unaBoletaNoLlevaDeducciones() {
        Venta v = venta(Venta.Moneda.SOLES, true, Producto.Sector.SERVICIO, "1000");
        v.getCliente().setTipo(Cliente.TipoCliente.PERSONA_NATURAL);
        service.aplicar(v);
        assertThat(v.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.NINGUNA);
    }
    @Test
    void construccionTieneSuCodigoYPorcentaje() {
        Venta v = venta(Venta.Moneda.SOLES, false, Producto.Sector.SERVICIO, "1000");
        v.getDetalles().getFirst().getProducto().setClasificacionDetraccion(ClasificacionDetraccion.CONSTRUCCION);
        service.aplicar(v);
        assertThat(v.getCodigoDetraccion()).isEqualTo("030");
        assertThat(v.getPorcentajeDeduccion()).isEqualByComparingTo("4");
        assertThat(v.getMontoDeduccion()).isEqualByComparingTo("47.00");
    }
    @Test
    void noInfiereMantenimientoParaUnServicioSinClasificar() {
        Venta v = venta(Venta.Moneda.SOLES, false, Producto.Sector.SERVICIO, "1000");
        v.getDetalles().getFirst().getProducto().setClasificacionDetraccion(null);
        assertThatThrownBy(() -> service.aplicar(v)).hasMessageContaining("Cat");
    }
    @Test
    void noEstimaUnTipoDeCambioFicticio() {
        Venta v = venta(Venta.Moneda.DOLARES, true, Producto.Sector.CLIMATIZACION, "200");
        assertThatThrownBy(() -> service.aplicar(v)).hasMessageContaining("tipo de cambio");
    }
    @Test
    void unServicioNoSujetoNoGeneraRetencionNueva() {
        Venta v = venta(Venta.Moneda.SOLES, true, Producto.Sector.SERVICIO, "1000");
        v.getDetalles().getFirst().getProducto().setClasificacionDetraccion(ClasificacionDetraccion.NO_SUJETO);
        service.aplicar(v);
        assertThat(v.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.NINGUNA);
        assertThat(v.getCodigoDetraccion()).isNull();
    }
    @Test
    void noAplicaDetraccionAUnServicioExcluidoPorMezclarOperaciones() {
        Venta v = venta(Venta.Moneda.SOLES, false, Producto.Sector.SERVICIO, "1000");
        Producto excluido = new Producto(); excluido.setSector(Producto.Sector.SERVICIO);
        excluido.setClasificacionDetraccion(ClasificacionDetraccion.NO_SUJETO);
        v.agregarDetalle(new DetalleVenta(excluido, 1, new BigDecimal("1000")));
        assertThatThrownBy(() -> service.aplicar(v)).hasMessageContaining("distintos");
    }

    @Test
    void rechazaRecalcularUnaVentaHistoricaSinModificarSusImportes() {
        Venta v = venta(Venta.Moneda.SOLES, true, Producto.Sector.CLIMATIZACION, "1000");
        v.setId(99L); v.setTipoDeduccion(Venta.TipoDeduccion.RETENCION);
        v.setPorcentajeDeduccion(new BigDecimal("3")); v.setMontoDeduccion(new BigDecimal("35.40"));
        assertThatThrownBy(() -> service.aplicar(v)).hasMessageContaining("historicas");
        assertThat(v.getTipoDeduccion()).isEqualTo(Venta.TipoDeduccion.RETENCION);
        assertThat(v.getMontoDeduccion()).isEqualByComparingTo("35.40");
    }
}
