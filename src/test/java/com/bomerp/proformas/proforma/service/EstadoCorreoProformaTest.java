package com.bomerp.proformas.proforma.service;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.notificaciones.notificacion.service.*;
import com.bomerp.proformas.pdf.service.GeneradorPdfService;
import com.bomerp.proformas.proforma.entity.Proforma;
import com.bomerp.proformas.proforma.repository.ProformaRepository;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;
class EstadoCorreoProformaTest {
 @ParameterizedTest @ValueSource(strings={"ENVIADO","FALLO","ENVIADO_SIN_PDF","SIN_CORREO","REENVIO_FALLIDO"})
 void conservaElResultadoYElDestinatarioSinInventarEntregas(String caso) throws Exception {
  var repo=mock(ProformaRepository.class);var correo=mock(NotificadorCorreo.class);var pdf=mock(GeneradorPdfService.class);
  var tx=mock(PlatformTransactionManager.class);when(tx.getTransaction(any())).thenAnswer(i->new SimpleTransactionStatus());
  var servicio=new ProformaService(repo,null,null,mock(NotificadorWhatsApp.class),correo,pdf,null,null,null,tx,null);
  var cliente=new Cliente();cliente.setNombreORazonSocial("Cliente de prueba");cliente.setCorreo(caso.equals("SIN_CORREO")?null:"compras@example.com");
  var p=new Proforma();p.setId(1L);p.setCliente(cliente);p.setMoneda(Proforma.Moneda.SOLES);
  p.setEnviadoCorreo(caso.equals("REENVIO_FALLIDO"));when(repo.findById(1L)).thenReturn(Optional.of(p));
  when(pdf.generarProformaPdf(p)).thenReturn(new byte[]{1});
  if(caso.equals("FALLO") || caso.equals("REENVIO_FALLIDO")) when(correo.enviarConAdjuntos(any())).thenThrow(new NotificadorCorreo.CorreoNoEnviadoException("Fallo simulado"));
  if(caso.equals("ENVIADO_SIN_PDF")) {when(pdf.generarProformaPdf(p)).thenThrow(new IllegalStateException("PDF de prueba roto"));when(correo.enviarCorreo(any(),any(),any())).thenReturn(true);}
  var r=servicio.enviar(1L,false,true);
  assertThat(p.getUltimoEstadoCorreo()).isEqualTo(caso.equals("REENVIO_FALLIDO")?"FALLO":caso);
  assertThat(p.getUltimoIntentoCorreo()).isNotNull();assertThat(p.getUltimoDestinatarioCorreo()).isEqualTo(cliente.getCorreo());
  assertThat(p.isEnviadoCorreo()).isEqualTo(caso.startsWith("ENVIADO") || caso.equals("REENVIO_FALLIDO"));
  assertThat(r.correo()).isEqualTo(p.getUltimoEstadoCorreo());verify(repo).save(p);
 }
}
