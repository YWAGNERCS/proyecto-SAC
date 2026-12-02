package com.bomerp.postventa;
import com.bomerp.postventa.mantenimiento.repository.MantenimientoRepository;
import com.bomerp.postventa.mantenimiento.service.MantenimientoService;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
class CalendarioRangoTest {
 @Test void consultaSoloLosDiasVisiblesYRechazaRangosAbiertos() {
  var repo=mock(MantenimientoRepository.class);
  var service=new MantenimientoService(repo,mock(org.springframework.context.ApplicationEventPublisher.class));
  var desde=LocalDate.of(2026,11,30);var hasta=LocalDate.of(2027,1,3);
  assertThat(service.agendaRango(desde,hasta,5L)).isEmpty();
  verify(repo).buscar(null,desde,hasta,5L);
  assertThatThrownBy(()->service.agendaRango(desde,desde.plusDays(63),null)).isInstanceOf(IllegalArgumentException.class);
  assertThatThrownBy(()->service.agendaRango(hasta,desde,null)).isInstanceOf(IllegalArgumentException.class);
 }
 @Test void resumenCuentaSinCargarEntidades() {
  var repo=mock(MantenimientoRepository.class);
  new MantenimientoService(repo,mock(org.springframework.context.ApplicationEventPublisher.class)).resumen();
  verify(repo,never()).buscar(any(),any(),any(),any());
 }
}
