package com.bomerp.ventas;

import com.bomerp.catalogo.producto.entity.*;
import com.bomerp.catalogo.producto.service.ProductoService;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.clientes.cliente.service.ClienteService;
import com.bomerp.config.ReglaNegocioException;
import com.bomerp.config.tipocambio.TipoCambioService;
import com.bomerp.proformas.proforma.service.ProformaService;
import com.bomerp.seguridad.acceso.AccesoUsuario;
import com.bomerp.seguridad.descuento.TopeDescuentoService;
import com.bomerp.ventas.tributos.*;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.venta.repository.VentaRepository;
import com.bomerp.ventas.venta.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import java.math.BigDecimal;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class VentaResumenPrevioTest {
    final ProductoService productos = mock(ProductoService.class);
    final ClienteService clientes = mock(ClienteService.class);
    final VentaRepository repositorio = mock(VentaRepository.class);
    final ApplicationEventPublisher eventos = mock(ApplicationEventPublisher.class);
    final TipoCambioService cambios = mock(TipoCambioService.class);
    final TopeDescuentoService descuentos = mock(TopeDescuentoService.class);
    final AccesoUsuario acceso = mock(AccesoUsuario.class);
    VentaService servicio;
    Cliente cliente;
    Producto producto;

    @BeforeEach void preparar() {
        cliente = new Cliente(); cliente.setTipo(Cliente.TipoCliente.EMPRESA);
        producto = new Producto(); producto.setNombre("Mantenimiento de prueba");
        producto.setTipoProducto(Producto.TipoProducto.SERVICIO); producto.setMoneda(Producto.Moneda.SOLES);
        producto.setCostoBase(new BigDecimal("2500")); producto.setMargenPorcentaje(BigDecimal.ZERO);
        producto.setClasificacionDetraccion(ClasificacionDetraccion.MANTENIMIENTO_REPARACION);
        when(clientes.obtenerPorId(1L)).thenReturn(cliente);
        when(productos.obtenerPorId(2L)).thenReturn(producto);
        when(descuentos.validar(any())).thenAnswer(i -> i.getArgument(0) == null ? BigDecimal.ZERO : i.getArgument(0));
        when(cambios.resolverSiSePuede(any(), any())).thenAnswer(i -> i.getArgument(0));
        when(cambios.resolver(any(), any())).thenAnswer(i -> i.getArgument(0));
        servicio = new VentaService(repositorio, mock(ProformaService.class), clientes, productos, cambios, descuentos,
            new DeduccionTributariaService(new TributosProperties(new BigDecimal("12"),new BigDecimal("3"),new BigDecimal("700"))),
            eventos, acceso, null);
    }
    VentaService.ResumenVentaPrevia consultar() {
        return servicio.resumenDirecta(1L, List.of(new VentaService.ItemVentaDTO(2L,1,BigDecimal.ZERO)),
            Venta.Moneda.SOLES, new BigDecimal("3.5"), null);
    }
    @Test void usaElCalculoRealSinGuardarNiDescontarStockNiEmitirDocumentos() {
        var r = consultar();
        assertThat(r.total()).isEqualByComparingTo("2950");
        assertThat(r.detraccion()).isEqualByComparingTo("354");
        assertThat(r.pagoJD()).isEqualByComparingTo("2596");
        assertThat(r.comprobante()).isEqualTo("Factura");
        verify(productos,never()).descontarStock(any());
        verifyNoInteractions(repositorio,eventos);
    }
    @Test void admiteLaTasaDeConstruccionYLaBoletaSinDetraccion() {
        producto.setClasificacionDetraccion(ClasificacionDetraccion.CONSTRUCCION);
        assertThat(consultar().porcentaje()).isEqualByComparingTo("4");
        assertThat(consultar().depositoSoles()).isEqualByComparingTo("118");
        cliente.setTipo(Cliente.TipoCliente.PERSONA_NATURAL);
        assertThat(consultar().comprobante()).isEqualTo("Boleta");
        assertThat(consultar().detraccion()).isNull();
    }
    @Test void incluyeDescuentosYRedondeoDelDepositoEnSolesConVentaEnDolares() {
        producto.setMoneda(Producto.Moneda.DOLARES); producto.setCostoBase(new BigDecimal("1000"));
        var r = servicio.resumenDirecta(1L,List.of(new VentaService.ItemVentaDTO(2L,1,new BigDecimal("10"))),
            Venta.Moneda.DOLARES,new BigDecimal("3.5"),null);
        assertThat(r.total()).isEqualByComparingTo("1062");
        assertThat(r.depositoSoles()).isEqualByComparingTo("446");
        assertThat(r.detraccion()).isEqualByComparingTo("127.43");
        assertThat(r.pagoJD()).isEqualByComparingTo("934.57");
    }
    @Test void informaClasificacionPendienteSinRegistrarLaVenta() {
        producto.setClasificacionDetraccion(null);
        assertThatThrownBy(this::consultar).isInstanceOf(ReglaNegocioException.class).hasMessageContaining("Clasifique");
        verifyNoInteractions(repositorio,eventos);
    }
    @Test void elResumenGuiadoDeAireAcondicionadoReemplazaLaClasificacionGenericaDelCatalogo() {
        var r=servicio.resumenDirecta(1L,List.of(new VentaService.ItemVentaDTO(2L,1,BigDecimal.ZERO)),
                Venta.Moneda.SOLES,null,null,ClasificacionDetraccion.CONSTRUCCION,TrabajoContratado.MANTENIMIENTO_AIRE_ACONDICIONADO);
        assertThat(r.porcentaje()).isEqualByComparingTo("4");
        assertThat(r.detraccion()).isEqualByComparingTo("118");
        assertThat(r.pagoJD()).isEqualByComparingTo("2832");
        verifyNoInteractions(repositorio,eventos);
    }
    @Test void elResumenDistingueLaVentaConInstalacionAccesoriaDelTrabajoIntegral() {
        var equipo=new Producto();equipo.setTipoProducto(Producto.TipoProducto.EQUIPO);equipo.setMoneda(Producto.Moneda.SOLES);
        equipo.setNombre("Equipo nuevo");equipo.setCostoBase(new BigDecimal("1875"));equipo.setMargenPorcentaje(BigDecimal.ZERO);
        producto.setCostoBase(new BigDecimal("350"));when(productos.obtenerPorId(3L)).thenReturn(equipo);
        var items=List.of(new VentaService.ItemVentaDTO(3L,1,BigDecimal.ZERO),new VentaService.ItemVentaDTO(2L,1,BigDecimal.ZERO));
        var venta=servicio.resumenDirecta(1L,items,Venta.Moneda.SOLES,null,null,ClasificacionDetraccion.NO_SUJETO,TrabajoContratado.VENTA_CON_INSTALACION_ACCESORIA);
        assertThat(venta.total()).isEqualByComparingTo("2625.50");assertThat(venta.detraccion()).isNull();
        assertThat(venta.pagoJD()).isEqualByComparingTo("2625.50");
        var obra=servicio.resumenDirecta(1L,items,Venta.Moneda.SOLES,null,null,ClasificacionDetraccion.CONSTRUCCION,TrabajoContratado.INSTALACION);
        assertThat(obra.detraccion()).isEqualByComparingTo("105.00");assertThat(obra.pagoJD()).isEqualByComparingTo("2520.50");
        verifyNoInteractions(repositorio,eventos);
    }
}
