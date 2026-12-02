package com.bomerp.catalogo;

import com.bomerp.catalogo.area.*;
import com.bomerp.catalogo.categoria.entity.Categoria;
import com.bomerp.catalogo.categoria.service.CategoriaService;
import com.bomerp.catalogo.producto.dto.*;
import com.bomerp.catalogo.producto.entity.*;
import com.bomerp.catalogo.producto.repository.ProductoRepository;
import com.bomerp.catalogo.producto.service.ProductoService;
import com.bomerp.config.ReglaNegocioException;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class TipoAreaProductoTest {
    final ProductoRepository repo = mock(ProductoRepository.class);
    final CategoriaService categorias = mock(CategoriaService.class);
    final EntityManager em = mock(EntityManager.class);
    final ProductoService service = new ProductoService(repo, categorias, em);

    ProductoRequestDTO request(Producto.TipoProducto tipo, Long area, boolean mantenimiento) {
        return new ProductoRequestDTO("Producto", "", 1L, null, BigDecimal.TEN, BigDecimal.TEN,
                Producto.Moneda.SOLES, 7, 2, true, ClasificacionDetraccion.MANTENIMIENTO_REPARACION,
                tipo, area, mantenimiento);
    }
    void prepararArea() {
        AreaProducto area = new AreaProducto(); area.setId(42L); area.setNombre("Electricidad");
        when(em.find(AreaProducto.class, 42L)).thenReturn(area);
        when(categorias.obtenerPorId(1L)).thenReturn(new Categoria());
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }
    @Test void conservaReglasDeLosCincoSectoresAnteriores() {
        for (Producto.Sector sector : Producto.Sector.values()) {
            Producto p = new Producto(); p.setSector(sector);
            assertThat(p.controlaStock()).isEqualTo(sector == Producto.Sector.MATERIAL_SERVICIO);
            assertThat(p.esServicio()).isEqualTo(sector == Producto.Sector.SERVICIO);
            assertThat(p.esEquipo()).isEqualTo(sector != Producto.Sector.MATERIAL_SERVICIO && sector != Producto.Sector.SERVICIO);
            assertThat(p.requiereMantenimiento()).isEqualTo(sector == Producto.Sector.CLIMATIZACION || sector == Producto.Sector.REFRIGERACION);
        }
    }
    @Test void nuevaAreaNoConvierteMaterialEnEquipoNiServicio() {
        prepararArea();
        Producto p = service.crear(request(Producto.TipoProducto.MATERIAL, 42L, true));
        assertThat(p.controlaStock()).isTrue(); assertThat(p.esEquipo()).isFalse();
        assertThat(p.requiereMantenimiento()).isFalse(); assertThat(p.getStockActual()).isEqualTo(7);
        assertThat(p.getClasificacionDetraccion()).isNull();
        var dto = ProductoResponseDTO.desdeEntidad(p);
        assertThat(dto.areaNombre()).isEqualTo("Electricidad");
        assertThat(dto.tipoProducto()).isEqualTo(Producto.TipoProducto.MATERIAL);
    }
    @Test void equipoDeCualquierAreaPuedeTenerRutinaSinStock() {
        prepararArea();
        Producto p = service.crear(request(Producto.TipoProducto.EQUIPO,42L,true));
        assertThat(p.esEquipo()).isTrue(); assertThat(p.controlaStock()).isFalse();
        assertThat(p.requiereMantenimiento()).isTrue();
        Producto sinRutina = service.crear(request(Producto.TipoProducto.EQUIPO,42L,false));
        assertThat(sinRutina.esEquipo()).isTrue(); assertThat(sinRutina.requiereMantenimiento()).isFalse();
    }
    @Test void cambiarSoloElAreaConservaTipoStockYRutina() {
        prepararArea();
        Producto p = service.crear(request(Producto.TipoProducto.MATERIAL,42L,false));
        p.setId(10L);
        var otraArea = new AreaProducto(); otraArea.setId(43L); otraArea.setNombre("Otra área");
        when(em.find(AreaProducto.class,43L)).thenReturn(otraArea);
        when(em.find(Producto.class,10L)).thenReturn(p);
        service.actualizar(10L,request(Producto.TipoProducto.MATERIAL,43L,false));
        assertThat(p.getArea().getNombre()).isEqualTo("Otra área");
        assertThat(p.getTipoProducto()).isEqualTo(Producto.TipoProducto.MATERIAL);
        assertThat(p.getStockActual()).isEqualTo(7); assertThat(p.requiereMantenimiento()).isFalse();
    }
    @Test void servicioMantieneClasificacionTributariaSinStockNiRutina() {
        prepararArea(); Producto p = service.crear(request(Producto.TipoProducto.SERVICIO,42L,true));
        assertThat(p.esServicio()).isTrue(); assertThat(p.controlaStock()).isFalse();
        assertThat(p.requiereMantenimiento()).isFalse();
        assertThat(p.getClasificacionDetraccion()).isEqualTo(ClasificacionDetraccion.MANTENIMIENTO_REPARACION);
    }
    @Test void exigeAreaParaFormatoNuevoYNoGuardaIdsInexistentes() {
        assertThatThrownBy(() -> service.crear(request(Producto.TipoProducto.EQUIPO,null,true)))
                .isInstanceOf(ReglaNegocioException.class).hasMessageContaining("área");
        assertThatThrownBy(() -> service.crear(request(Producto.TipoProducto.EQUIPO,999L,true)))
                .hasMessageContaining("Área no encontrada");
        verify(repo, never()).save(any());
    }
    @Test void sigueAceptandoSolicitudesDelFormatoAnterior() {
        when(categorias.obtenerPorId(1L)).thenReturn(new Categoria());
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        Producto p = service.crear(new ProductoRequestDTO("Anterior", "", 1L, Producto.Sector.REFRIGERACION,
                BigDecimal.TEN, BigDecimal.TEN, Producto.Moneda.SOLES,0,0,true));
        assertThat(p.esEquipo()).isTrue(); assertThat(p.requiereMantenimiento()).isTrue();
        assertThat(p.getSector()).isEqualTo(Producto.Sector.REFRIGERACION);
    }
    @Test void crearAreaNormalizaYRechazaDuplicadosOVacios() {
        var repository = mock(AreaProductoRepository.class);
        var areas = new AreaProductoService(repository);
        when(repository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        assertThat(areas.crear("  Instalaciones   eléctricas  ").getNombre()).isEqualTo("Instalaciones eléctricas");
        when(repository.existsByNombreIgnoreCase("Electricidad")).thenReturn(true);
        assertThatThrownBy(() -> areas.crear(" Electricidad ")).hasMessageContaining("Ya existe");
        assertThatThrownBy(() -> areas.crear("  ")).isInstanceOf(ReglaNegocioException.class);
    }
}
