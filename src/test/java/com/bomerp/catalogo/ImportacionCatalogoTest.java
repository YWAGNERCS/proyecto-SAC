package com.bomerp.catalogo;

import com.bomerp.catalogo.importacion.ImportacionCatalogoService;
import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.catalogo.producto.repository.ProductoRepository;
import com.bomerp.catalogo.categoria.repository.CategoriaRepository;
import com.bomerp.catalogo.area.AreaProductoRepository;
import com.bomerp.config.ReglaNegocioException;
import com.bomerp.seguridad.permisos.KeycloakAdminClient;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.detalleventa.entity.DetalleVenta;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import java.io.*;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={
    "spring.datasource.url=jdbc:h2:mem:catalogo-import;MODE=Oracle;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=", "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:1/keys",
    "app.facturacion.modo=simulado", "spring.mail.username=", "app.notificaciones.correo-oficina="
})
class ImportacionCatalogoTest {
    @Autowired ImportacionCatalogoService servicio;
    @Autowired ProductoRepository productos;
    @Autowired com.bomerp.catalogo.producto.service.ProductoService productoService;
    @Autowired CategoriaRepository categorias;
    @Autowired AreaProductoRepository areas;
    @MockitoBean KeycloakAdminClient keycloak;

    String nombre(){return "Importado " + UUID.randomUUID();}
    @Test void plantillaDeVentasIndicaDondeDebeCargarseSinCrearDatos() throws Exception {
        long p=productos.count(),c=categorias.count(),a=areas.count();
        try(var recurso=getClass().getResourceAsStream("/importacion/plantilla-ventas-v2.xlsx")) {
            var archivo=new MockMultipartFile("archivo","cualquier-nombre.xlsx","",recurso.readAllBytes());
            assertThatThrownBy(()->servicio.revisar(archivo)).hasMessageContaining("Este Excel contiene ventas")
                .hasMessageContaining("Comercial > Ventas > Importar ventas anteriores");
        }
        assertThat(productos.count()).isEqualTo(p);assertThat(categorias.count()).isEqualTo(c);assertThat(areas.count()).isEqualTo(a);
    }
    MockMultipartFile archivo(Object[]... filas) throws Exception {
        try(var wb=new XSSFWorkbook(new ByteArrayInputStream(servicio.plantilla()));var out=new ByteArrayOutputStream()) {
            var sheet=wb.getSheet("Catalogo");
            for(int r=0;r<filas.length;r++) {
                var row=sheet.createRow(r+1);
                for(int c=0;c<filas[r].length;c++) {
                    var v=filas[r][c]; if(v==null)continue;
                    var cell=row.createCell(c);if(v instanceof Number n)cell.setCellValue(n.doubleValue());else cell.setCellValue(v.toString());
                }
            }
            wb.write(out);return new MockMultipartFile("archivo","catalogo.xlsx","application/octet-stream",out.toByteArray());
        }
    }
    Object[] fila(String nombre,String tipo,String moneda,Object precio,Object costo) {
        return new Object[]{nombre,"Categoría prueba importación",tipo,"Área prueba importación",moneda,precio,costo};
    }
    @Test void revisionNoGuardaYConservaMonedasPreciosYCostoOpcional() throws Exception {
        long p=productos.count(),c=categorias.count(),a=areas.count();
        var archivo=archivo(fila(nombre(),"EQUIPO","USD",525.49,null),fila(nombre(),"SERVICIO","PEN","135,25",100));
        var revision=servicio.revisar(archivo);
        assertThat(revision.valida()).isTrue();assertThat(revision.costosPendientes()).isEqualTo(1);
        assertThat(revision.filas().getFirst().precio()).isEqualByComparingTo("525.49");
        assertThat(revision.filas().get(1).precio()).isEqualByComparingTo("135.25");
        assertThat(productos.count()).isEqualTo(p);assertThat(categorias.count()).isEqualTo(c);assertThat(areas.count()).isEqualTo(a);
    }
    @Test void confirmaExactamentePreciosYRechazaRepeticionSinCambiarStock() throws Exception {
        String nombre=nombre();var archivo=archivo(fila(nombre,"MATERIAL","USD",12.33,null));
        var revision=servicio.revisar(archivo);assertThat(servicio.confirmar(archivo,revision.huella()).creados()).isEqualTo(1);
        Producto p=productos.findAll().stream().filter(x->x.getNombre().equals(nombre)).findFirst().orElseThrow();
        assertThat(p.calcularPrecioVenta()).isEqualByComparingTo("12.33");assertThat(p.getMoneda()).isEqualTo(Producto.Moneda.DOLARES);
        assertThat(p.getStockActual()).isZero();assertThat(p.costoVigente()).isNull();assertThat(p.getCostoPendiente()).isTrue();
        assertThat(servicio.revisar(archivo).valida()).isFalse();
        assertThatThrownBy(()->servicio.confirmar(archivo,revision.huella())).isInstanceOf(ReglaNegocioException.class);
        assertThat(productos.findById(p.getId()).orElseThrow().getStockActual()).isZero();
    }
    @Test void erroresImpidenTodaLaCargaIncluyendoCategoriasYAreas() throws Exception {
        long p=productos.count(),c=categorias.count(),a=areas.count();
        var archivo=archivo(new Object[]{nombre(),"No crear "+nombre(),"SERVICIO","No crear "+nombre(),"PEN",100,null},
                fila(nombre(),"OTRO","EUR",-5,null));var revision=servicio.revisar(archivo);
        assertThat(revision.valida()).isFalse();assertThat(revision.filas().get(1).errores()).hasSizeGreaterThanOrEqualTo(3);
        assertThatThrownBy(()->servicio.confirmar(archivo,revision.huella())).isInstanceOf(ReglaNegocioException.class);
        assertThat(productos.count()).isEqualTo(p);assertThat(categorias.count()).isEqualTo(c);assertThat(areas.count()).isEqualTo(a);
    }
    @Test void detectaDuplicadosSinTildesMayusculasNiEspacios() throws Exception {
        String nombre="Revisión " + nombre();var archivo=archivo(fila(nombre,"SERVICIO","PEN",100,null),
                fila("  "+nombre.replace("Revisión","REVISION").toUpperCase()+"  ","SERVICIO","USD",12,null));
        assertThat(servicio.revisar(archivo).filas().get(1).errores()).contains("Nombre repetido dentro del archivo.");
    }
    @Test void rechazaArchivoDistintoDelRevisado() throws Exception {
        var a=archivo(fila(nombre(),"EQUIPO","USD",20,null));var b=archivo(fila(nombre(),"EQUIPO","USD",30,null));
        assertThatThrownBy(()->servicio.confirmar(b,servicio.revisar(a).huella())).hasMessageContaining("cambió");
    }
    @Test void validaPlantillaVaciaPrecisionYFormulas() throws Exception {
        assertThatThrownBy(()->servicio.revisar(new MockMultipartFile("archivo","plantilla.xlsx","",servicio.plantilla()))).hasMessageContaining("vacía");
        var a=archivo(fila(nombre(),"SERVICIO","PEN",1.234,null));assertThat(servicio.revisar(a).valida()).isFalse();
        try(var wb=new XSSFWorkbook(new ByteArrayInputStream(a.getBytes()));var out=new ByteArrayOutputStream()){
            wb.getSheet("Catalogo").getRow(1).getCell(5).setCellFormula("1+1");wb.write(out);
            var f=new MockMultipartFile("archivo","formulas.xlsx","",out.toByteArray());
            assertThat(servicio.revisar(f).filas().getFirst().errores()).contains("Pegue valores, sin fórmulas ni errores de Excel.");
        }
    }
    @Test void dosConfirmacionesSimultaneasSoloCreanUnProducto() throws Exception {
        String nombre=nombre();var a=archivo(new Object[]{nombre,"Categoría "+nombre,"SERVICIO","Área "+nombre,"PEN",100,50});String huella=servicio.revisar(a).huella();
        var inicio=new CyclicBarrier(2);
        try(var pool=Executors.newFixedThreadPool(2)){
            Callable<Boolean> intento=()->{inicio.await(10,TimeUnit.SECONDS);try{servicio.confirmar(a,huella);return true;}catch(RuntimeException e){return false;}};
            var x=pool.submit(intento);var y=pool.submit(intento);
            assertThat((x.get(30,TimeUnit.SECONDS)?1:0)+(y.get(30,TimeUnit.SECONDS)?1:0)).isEqualTo(1);
        }
        assertThat(productos.findAll().stream().filter(p->p.getNombre().equals(nombre)).count()).isEqualTo(1);
    }
    @Test void editarProductoImportadoConservaPrecioYPermiteCompletarCosto() throws Exception {
        String nombre=nombre();var a=archivo(fila(nombre,"EQUIPO","USD",123.45,null));
        servicio.confirmar(a,servicio.revisar(a).huella());
        Producto p=productos.findAll().stream().filter(x->x.getNombre().equals(nombre)).findFirst().orElseThrow();
        var dto=com.bomerp.catalogo.producto.dto.ProductoResponseDTO.desdeEntidad(p);
        var pedido=new com.bomerp.catalogo.producto.dto.ProductoRequestDTO(nombre,"Descripción nueva",dto.categoriaId(),p.getSector(),
                null,BigDecimal.ZERO,p.getMoneda(),0,0,true,null,p.getTipoProducto(),dto.areaId(),false,new BigDecimal("123.45"));
        var editado=productoService.actualizar(p.getId(),pedido);
        assertThat(editado.calcularPrecioVenta()).isEqualByComparingTo("123.45");assertThat(editado.costoVigente()).isNull();
        var conCosto=new com.bomerp.catalogo.producto.dto.ProductoRequestDTO(nombre,"",dto.categoriaId(),p.getSector(),
                new BigDecimal("90"),BigDecimal.ZERO,p.getMoneda(),0,0,true,null,p.getTipoProducto(),dto.areaId(),false,new BigDecimal("123.45"));
        editado=productoService.actualizar(p.getId(),conCosto);
        assertThat(editado.calcularPrecioVenta()).isEqualByComparingTo("123.45");assertThat(editado.costoVigente()).isEqualByComparingTo("90");
    }
    @Test void renombrarUnProductoImportadoLiberaElNombreAnterior() throws Exception {
        String nombre=nombre();var a=archivo(fila(nombre,"SERVICIO","PEN",100,60));
        servicio.confirmar(a,servicio.revisar(a).huella());
        Producto p=productos.findAll().stream().filter(x->x.getNombre().equals(nombre)).findFirst().orElseThrow();
        p.setNombre(nombre+" nuevo");productos.saveAndFlush(p);
        assertThat(servicio.revisar(a).valida()).isTrue();
        assertThat(servicio.confirmar(a,servicio.revisar(a).huella()).creados()).isEqualTo(1);
        assertThat(productos.findById(p.getId()).orElseThrow().getNombre()).isEqualTo(nombre+" nuevo");
    }
    @Test void costoPendienteNoSeConvierteEnGananciaFalsaYCompraNoCambiaPrecio() {
        Producto p=new Producto();p.setMoneda(Producto.Moneda.SOLES);p.setCostoBase(BigDecimal.ZERO);p.setCostoPendiente(true);p.setPrecioVentaFijo(new BigDecimal("100"));
        Venta v=new Venta();v.setMoneda(Venta.Moneda.SOLES);
        DetalleVenta d=new DetalleVenta();d.setProducto(p);d.setCantidad(1);d.setPrecioUnitario(new BigDecimal("100"));v.agregarDetalle(d);
        assertThat(d.getCostoUnitario()).isNull();
        p.registrarCostoDeCompra(new BigDecimal("60"),java.time.LocalDate.now());
        assertThat(p.costoVigente()).isEqualByComparingTo("60");assertThat(p.calcularPrecioVenta()).isEqualByComparingTo("100");
    }
}
