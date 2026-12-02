package com.bomerp.ventas;
import com.bomerp.ventas.venta.entity.*;
import com.bomerp.ventas.detalleventa.entity.DetalleVenta;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import static org.assertj.core.api.Assertions.*;
class CuotasCreditoTest {
 Venta venta() { var v=new Venta();v.setFechaVenta(LocalDate.now());v.setTipoPago(Venta.TipoPago.CREDITO);
 v.getDetalles().add(new DetalleVenta(null,1,new BigDecimal("100")));return v; }
 List<CuotaCredito> plan(){return List.of(new CuotaCredito(LocalDate.now().plusDays(30),new BigDecimal("59")),new CuotaCredito(LocalDate.now().plusDays(60),new BigDecimal("59")));}
 @Test void validaSumaOrdenYUltimoVencimiento(){var v=venta();v.pactarCuotas(plan());assertThat(v.getCuotas()).hasSize(2);assertThat(v.getFechaLimitePago()).isEqualTo(LocalDate.now().plusDays(60));}
 @Test void rechazaSumaIncorrecta(){assertThatThrownBy(()->venta().pactarCuotas(List.of(plan().get(0)))).hasMessageContaining("sumar");}
 @Test void rechazaFechasRepetidas(){assertThatThrownBy(()->venta().pactarCuotas(List.of(plan().get(0),plan().get(0)))).hasMessageContaining("orden");}
 @Test void contadoNoAceptaCuotas(){var v=venta();v.setTipoPago(Venta.TipoPago.CONTADO);assertThatThrownBy(()->v.pactarCuotas(plan())).hasMessageContaining("crédito");}
 @Test void abonoSeAplicaPrimeroALaCuotaMasAntigua(){var v=venta();v.pactarCuotas(plan());var q=v.saldoCuotas(new BigDecimal("70"),LocalDate.now().plusDays(61));assertThat(q.get(0).estado()).isEqualTo("PAGADA");assertThat(q.get(1).pendiente()).isEqualByComparingTo("48");assertThat(q.get(1).estado()).isEqualTo("VENCIDA");}
 @Test void detraccionSeExcluyeDelCronograma(){var v=venta();v.setMontoDeduccion(new BigDecimal("18"));v.pactarCuotas(List.of(new CuotaCredito(LocalDate.now().plusDays(30),new BigDecimal("100"))));assertThat(v.cuotasPactadas().get(0).getMonto()).isEqualByComparingTo("100");}
 @Test void devolucionAjustaUltimasCuotasSinCambiarPactoOriginal(){var v=venta();v.pactarCuotas(plan());v.setCreditoDevoluciones(new BigDecimal("30"));var q=v.saldoCuotas(new BigDecimal("59"),LocalDate.now());assertThat(q.get(1).pendiente()).isEqualByComparingTo("29");assertThat(v.getCuotas().get(1).getMonto()).isEqualByComparingTo("59");}
}
