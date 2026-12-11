package com.bomerp.reportes;
import com.bomerp.reportes.mensual.*;
import com.bomerp.compras.compra.entity.Compra;
import com.bomerp.compras.compra.service.CompraService;
import com.bomerp.proveedores.proveedor.entity.Proveedor;
import com.bomerp.ventas.venta.service.VentaService;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.detalleventa.entity.DetalleVenta;
import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.facturacion.facturacion.service.FacturacionService;
import com.bomerp.facturacion.comprobante.entity.Comprobante;
import com.bomerp.facturacion.notacredito.entity.NotaCredito;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

class CierreMensualTest {
    @Test void separaConstanciaDeDineroRecibidoYPendienteSinMarcarPagadaLaVenta() throws Exception {
        var ventas=mock(VentaService.class);var compras=mock(CompraService.class);var facturacion=mock(FacturacionService.class);
        var cobros=mock(com.bomerp.cobranza.cobro.repository.CobroRepository.class);
        var cobranza=mock(com.bomerp.cobranza.cobro.service.CobranzaService.class);
        var devoluciones=mock(com.bomerp.cobranza.devolucion.repository.DevolucionRepository.class);
        var economia=new com.bomerp.cobranza.resumen.ResumenEconomicoService(ventas,cobranza,cobros,devoluciones);
        var cierre=new CierreMensualService(ventas,compras,facturacion,null,economia);
        var cliente=new Cliente();cliente.setId(9L);cliente.setNombreORazonSocial("Cliente de prueba");
        var producto=new Producto();producto.setNombre("Equipo e instalación");producto.setTipoProducto(Producto.TipoProducto.SERVICIO);
        var venta=new Venta();venta.setId(22L);venta.setCliente(cliente);venta.setFechaVenta(LocalDate.of(2026,12,9));
        venta.setMoneda(Venta.Moneda.SOLES);venta.setTipoPago(Venta.TipoPago.CREDITO);
        venta.setTipoDeduccion(Venta.TipoDeduccion.DETRACCION);venta.setMontoDeduccion(new BigDecimal("106"));
        var linea=new DetalleVenta(producto,1,new BigDecimal("2244.50"));linea.setId(1L);venta.agregarDetalle(linea);
        when(ventas.buscar(any(),any(),any(),any())).thenReturn(List.of(venta));when(ventas.obtenerPorIdPublico(22L)).thenReturn(venta);
        when(cobros.totalCobradoDeVenta(22L)).thenReturn(new BigDecimal("106"));
        when(cobros.deduccionesRegistradasPorVenta(any())).thenReturn(java.util.Collections.singletonList(new Object[]{22L,new BigDecimal("106")}));
        when(cobranza.pagosDeVentas(any())).thenReturn(java.util.Map.of(22L,new BigDecimal("106")));
        var reporte=cierre.obtener(2026,12);var total=reporte.cobranza().totales().getFirst();
        assertThat(total.ventas()).isEqualByComparingTo("2648.51");assertThat(total.constancias()).isEqualByComparingTo("106");
        assertThat(total.recibidoJD()).isZero();assertThat(total.pendienteJD()).isEqualByComparingTo("2542.51");
        assertThat(total.saldoPendiente()).isEqualByComparingTo("2542.51");assertThat(total.constanciasPendientes()).isZero();
        assertThat(reporte.resumen().getFirst().ventasVigentes()).isEqualByComparingTo("2648.51");
        var bytes=new CierreMensualController(cierre).exportar(2026,12).getBody();
        try(var wb=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))) {
            var hoja=wb.getSheet("Cobros y pendientes");assertThat(hoja).isNotNull();
            var fila=hoja.getRow(com.bomerp.config.exportacion.ExcelBuilder.FILA_ENCABEZADO+1);
            assertThat(fila.getCell(5).getNumericCellValue()).isEqualTo(106);
            assertThat(fila.getCell(6).getNumericCellValue()).isZero();
            assertThat(fila.getCell(7).getNumericCellValue()).isEqualTo(2542.51);
            assertThat(wb.getSheet("Plantilla manual")).isNotNull();
        }
        java.nio.file.Files.write(java.nio.file.Path.of("target/cierre_con_cobranza_demo.xlsx"),bytes);
        assertThat(cierre.seleccionar(reporte,List.of("VENTA:22:1")).cobranza()).isNull();
        // Es estado actual: al recibir posteriormente el dinero, cambia la cobranza, no la venta original.
        when(cobros.totalCobradoDeVenta(22L)).thenReturn(new BigDecimal("2648.51"));
        when(cobranza.pagosDeVentas(any())).thenReturn(java.util.Map.of(22L,new BigDecimal("2648.51")));
        var pagado=cierre.obtener(2026,12).cobranza().totales().getFirst();
        assertThat(pagado.recibidoJD()).isEqualByComparingTo("2542.51");assertThat(pagado.pendienteJD()).isZero();
        assertThat(venta.calcularTotal()).isEqualByComparingTo("2648.51");
    }
    @Test void noDuplicaAnulacionYSeparaMonedasYAmbientes() throws Exception {
        var vs=mock(VentaService.class);var cs=mock(CompraService.class);var fs=mock(FacturacionService.class);
        var servicio=new CierreMensualService(vs,cs,fs);
        var cliente=new Cliente();cliente.setNombreORazonSocial("Cliente demo");
        var p=new Producto();p.setNombre("Servicio");
        var v=new Venta();v.setId(1L);v.setCliente(cliente);v.setFechaVenta(LocalDate.of(2026,11,1));v.setMoneda(Venta.Moneda.SOLES);v.setEstado(Venta.EstadoVenta.ANULADA);v.getDetalles().add(new DetalleVenta(p,1,new BigDecimal("1000")));
        var original=new Comprobante();original.setId(1L);original.setVenta(v);original.setSerie("F001");original.setNumero("00000001");original.setFechaEmision(v.getFechaVenta());original.setTotal(v.calcularTotal());original.setEstadoSunat(Comprobante.EstadoSunat.ACEPTADO);original.registrarAmbiente(Comprobante.AmbienteEmision.PRODUCCION);
        var beta=new Comprobante();beta.setId(2L);beta.setVenta(v);beta.setSerie("F001");beta.setNumero("00000002");beta.setFechaEmision(v.getFechaVenta());beta.setTotal(v.calcularTotal());beta.setEstadoSunat(Comprobante.EstadoSunat.ACEPTADO);beta.registrarAmbiente(Comprobante.AmbienteEmision.BETA);
        var nota=new NotaCredito();nota.setId(1L);nota.setComprobanteReferencia(original);nota.setSerie("FC01");nota.setNumero("00000001");nota.setFechaEmision(LocalDate.of(2026,11,20));nota.setTotal(v.calcularTotal());nota.setEstadoSunat(Comprobante.EstadoSunat.ACEPTADO);nota.setAmbienteEmision(Comprobante.AmbienteEmision.PRODUCCION);
        var compra=new Compra();compra.setId(1L);compra.setProveedor(new Proveedor());compra.setFechaCompra(LocalDate.of(2026,11,3));compra.setMoneda(Producto.Moneda.DOLARES);compra.fijarTotalConIgv(new BigDecimal("118"));
        when(vs.buscar(any(),any(),any(),any())).thenReturn(List.of(v));when(cs.buscar(any(),any(),any())).thenReturn(List.of(compra));
        when(fs.comprobantesEntre(any(),any())).thenReturn(List.of(original,beta));when(fs.notasEntre(any(),any())).thenReturn(List.of(nota));
        var r=servicio.obtener(2026,11);var pen=r.resumen().getFirst();var usd=r.resumen().getLast();
        assertThat(pen.ventasVigentes()).isZero();assertThat(pen.documentosValidos()).isEqualByComparingTo("1180");assertThat(pen.notasValidas()).isEqualByComparingTo("-1180");assertThat(pen.igvDocumentosNeto()).isZero();assertThat(pen.compras()).isZero();assertThat(usd.compras()).isEqualByComparingTo("118");
        assertThat(r.movimientos().stream().filter(x->"BETA".equals(x.ambiente())).findFirst().orElseThrow().incluido()).isFalse();
        // Nota de este mes sobre venta anterior: se descuenta en el mes de emisión.
        original.setFechaEmision(LocalDate.of(2026,10,15));when(fs.comprobantesEntre(any(),any())).thenReturn(List.of());when(vs.buscar(any(),any(),any(),any())).thenReturn(List.of());
        assertThat(servicio.obtener(2026,11).resumen().getFirst().igvDocumentosNeto()).isEqualByComparingTo("-180");
        var bytes=new CierreMensualController(servicio).exportar(2026,11).getBody();
        try(var wb=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))){assertThat(wb.getSheet("Operaciones").getCTWorksheet().getAutoFilter().getRef()).isEqualTo("A7:L9");assertThat(wb.getSheet("Resumen mensual")).isNotNull();}
        java.nio.file.Files.write(java.nio.file.Path.of("target/cierre_mensual_demo.xlsx"),bytes);
        assertThatThrownBy(()->servicio.obtener(2026,13)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void exportaSoloLaManoDeObraElegidaSinModificarLaVentaNiElCierreCompleto() throws Exception {
        var vs=mock(VentaService.class); var cs=mock(CompraService.class); var fs=mock(FacturacionService.class);
        var servicio=new CierreMensualService(vs,cs,fs);
        var cliente=new Cliente(); cliente.setNombreORazonSocial("Cliente selección");
        var equipo=new Producto(); equipo.setNombre("Equipo no seleccionado"); equipo.setTipoProducto(Producto.TipoProducto.EQUIPO);
        var mano=new Producto(); mano.setNombre("Mano de obra seleccionada"); mano.setTipoProducto(Producto.TipoProducto.SERVICIO);
        var v=new Venta();v.setId(1L);v.setCliente(cliente);v.setFechaVenta(LocalDate.of(2026,11,1));v.setMoneda(Venta.Moneda.SOLES);
        var a=new DetalleVenta(equipo,1,new BigDecimal("900"));a.setId(11L);v.getDetalles().add(a);
        var b=new DetalleVenta(mano,1,new BigDecimal("100"));b.setId(12L);v.getDetalles().add(b);
        when(vs.buscar(any(),any(),any(),any())).thenReturn(List.of(v));
        when(cs.buscar(any(),any(),any())).thenReturn(List.of());
        when(fs.comprobantesEntre(any(),any())).thenReturn(List.of());when(fs.notasEntre(any(),any())).thenReturn(List.of());
        var completo=servicio.obtener(2026,11);
        var seleccionado=servicio.seleccionar(completo,List.of("VENTA:1:12","VENTA:1:12"));
        assertThat(seleccionado.movimientos()).hasSize(1);
        assertThat(seleccionado.movimientos().getFirst().detalles()).extracting(CierreMensualService.Linea::descripcion)
                .containsExactly("Mano de obra seleccionada");
        assertThat(seleccionado.resumen().getFirst().ventasVigentes()).isEqualByComparingTo("118.00");
        assertThat(seleccionado.resumen().getFirst().igvVentasVigentes()).isEqualByComparingTo("18.00");
        assertThat(completo.resumen().getFirst().ventasVigentes()).isEqualByComparingTo("1180.00");
        assertThat(v.calcularTotal()).isEqualByComparingTo("1180.00");
        assertThat(seleccionado.cuadros().getFirst().rentaEstimada()).isEqualByComparingTo("1");
        var tasaPersonalizada=servicio.seleccionar(servicio.obtener(2026,11,new BigDecimal("1.5")),List.of("VENTA:1:12"));
        assertThat(tasaPersonalizada.tasaRentaPorcentaje()).isEqualByComparingTo("1.5");
        assertThat(tasaPersonalizada.cuadros().getFirst().rentaEstimada()).isEqualByComparingTo("2");
        assertThatThrownBy(()->servicio.seleccionar(completo,List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->servicio.seleccionar(completo,List.of("VENTA:999:12"))).isInstanceOf(IllegalArgumentException.class);
        var todo=servicio.seleccionar(completo,completo.movimientos().getFirst().detalles().stream().map(CierreMensualService.Linea::clave).toList());
        assertThat(todo.resumen()).isEqualTo(completo.resumen());
        byte[] bytes=new CierreMensualController(servicio).exportarSeleccion(2026,11,
                new CierreMensualController.Seleccion(List.of("VENTA:1:12"))).getBody();
        java.nio.file.Files.write(java.nio.file.Path.of("target/panel_mensual_video_demo.xlsx"),bytes);
        try(var wb=new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))) {
            var hoja=wb.getSheet("Productos y servicios");
            assertThat(hoja.getCTWorksheet().getAutoFilter().getRef()).isEqualTo("A7:J8");
            assertThat(hoja.getRow(com.bomerp.config.exportacion.ExcelBuilder.FILA_ENCABEZADO+1).getCell(4).getStringCellValue())
                    .isEqualTo("Mano de obra seleccionada");
            assertThat(hoja.getRow(com.bomerp.config.exportacion.ExcelBuilder.FILA_ENCABEZADO+1).getCell(9).getNumericCellValue()).isEqualTo(118.0);
            assertThat(wb.getSheet("Resumen mensual").getRow(3).getCell(0).getStringCellValue()).contains("Resumen de la selección");
            assertThat(wb.getSheetAt(0).getSheetName()).isEqualTo("Resumen mensual");
            var panel=wb.getSheet("Resumen mensual");
            assertThat(panel.getRow(10).getCell(6).getNumericCellValue()).isEqualTo(118.0);
            assertThat(panel.getRow(12).getCell(15).getNumericCellValue()).isEqualTo(19.0);
            // Los totales al pie coinciden con el resumen y no se suman por segunda vez.
            assertThat(panel.getRow(24).getCell(0).getStringCellValue()).isEqualTo("TOTAL COMPRAS");
            assertThat(panel.getRow(24).getCell(7).getNumericCellValue()).isZero();
            assertThat(panel.getRow(24).getCell(14).getNumericCellValue()).isEqualTo(100.0);
            assertThat(panel.getRow(24).getCell(15).getNumericCellValue()).isEqualTo(18.0);
            assertThat(panel.getRow(24).getCell(16).getNumericCellValue()).isEqualTo(118.0);
            assertThat(panel.getRow(18).getCell(12).getStringCellValue()).isEqualTo("Mano de obra seleccionada");
            var manual=wb.getSheet("Plantilla manual");
            assertThat(manual.getProtect()).isTrue();
            assertThat(manual.getRow(18).getCell(0,org.apache.poi.ss.usermodel.Row.MissingCellPolicy.RETURN_NULL_AND_BLANK).getCellStyle().getLocked()).isFalse();
            assertThat(manual.getRow(18).getCell(5).getCellStyle().getLocked()).isTrue();
            assertThat(manual.getDataValidations()).hasSize(10);
            assertThat(manual.getRow(18).getCell(5).getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.FORMULA);
            // Dos registros manuales: compra de 50 sin IGV y venta de 100 sin IGV.
            for(int inicio:new int[]{0,9}) {
                manual.getRow(18).getCell(inicio,org.apache.poi.ss.usermodel.Row.MissingCellPolicy.CREATE_NULL_AS_BLANK).setCellValue(LocalDate.of(2026,11,10));
                manual.getRow(18).getCell(inicio+1,org.apache.poi.ss.usermodel.Row.MissingCellPolicy.CREATE_NULL_AS_BLANK).setCellValue("Registro manual de prueba");
                manual.getRow(18).getCell(inicio+3,org.apache.poi.ss.usermodel.Row.MissingCellPolicy.CREATE_NULL_AS_BLANK).setCellValue(1);
                manual.getRow(18).getCell(inicio+4,org.apache.poi.ss.usermodel.Row.MissingCellPolicy.CREATE_NULL_AS_BLANK).setCellValue(inicio==0?50:100);
            }
            wb.getCreationHelper().createFormulaEvaluator().evaluateAll();
            assertThat(manual.getRow(10).getCell(6).getNumericCellValue()).isCloseTo(59.0,org.assertj.core.data.Offset.offset(.000001));
            assertThat(manual.getRow(12).getCell(15).getNumericCellValue()).isCloseTo(10.0,org.assertj.core.data.Offset.offset(.000001));
            assertThat(panel.getRow(12).getCell(15).getNumericCellValue()).isEqualTo(19.0);
            assertThat(wb.getNumberOfSheets()).isEqualTo(4);
            assertThat(java.util.stream.IntStream.range(0,4).mapToObj(wb::getSheetName).toList())
                .containsExactly("Resumen mensual","Operaciones","Productos y servicios","Plantilla manual");
            assertThat(panel.getRow(11).getCell(15).getCellFormula()).contains("ROUND");
            assertThat(panel.getRow(11).getCell(15).getNumericCellValue()).isEqualTo(1.0);
            assertThat(panel.getProtect()).isTrue();
            try(var salida=java.nio.file.Files.newOutputStream(java.nio.file.Path.of("target/panel_mensual_video_demo.xlsx"))) { wb.write(salida); }
        }
    }

}
