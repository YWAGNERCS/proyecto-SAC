package com.bomerp.clientes.consultaruc.integration;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConsultaRucRespaldoTest {
    private final ConsultaRucClientMigo migo=mock(ConsultaRucClientMigo.class);
    private final ConsultaRucClientApisNetPe gratis=mock(ConsultaRucClientApisNetPe.class);
    private final ConsultaRucClientDecolecta respaldo=mock(ConsultaRucClientDecolecta.class);
    private final ConsultaRucClientConRespaldo cliente=new ConsultaRucClientConRespaldo(
        migo,gratis,respaldo,mock(ConsultaRucClientSimulado.class),false);
    private final String dni="00000001";

    @Test void falloDelPrioritarioNoSeConfundeConDocumentoInexistente() {
        when(migo.estaConfigurado()).thenReturn(true);
        when(migo.consultarDni(dni)).thenThrow(new ProveedorDocumentosNoDisponibleException("401"));
        assertEquals(503,assertThrows(ResponseStatusException.class,()->cliente.consultarDni(dni)).getStatusCode().value());
    }
    @Test void datosDelRespaldoSeConservanAunqueFallePrioritario() {
        when(migo.estaConfigurado()).thenReturn(true);
        when(migo.consultarDni(dni)).thenThrow(new ProveedorDocumentosNoDisponibleException("401"));
        var datos=new ConsultaRucClient.DatosDni(dni,"Demo","Prueba","");
        when(gratis.consultarDni(dni)).thenReturn(datos);
        assertEquals(datos,cliente.consultarDni(dni));
    }
    @Test void ausenciaSinFallasPermiteResponderNoEncontrado() {
        when(migo.estaConfigurado()).thenReturn(true);
        assertNull(cliente.consultarDni(dni));
    }
    @Test void falloDeDecolectaTambienRespondeServicioNoDisponible() {
        when(respaldo.estaConfigurado()).thenReturn(true);
        when(respaldo.consultarDni(dni)).thenThrow(new ProveedorDocumentosNoDisponibleException("429"));
        assertEquals(503,assertThrows(ResponseStatusException.class,()->cliente.consultarDni(dni)).getStatusCode().value());
    }
    @Test void falloGratisSinPrioritarioRespondeServicioNoDisponible() {
        when(gratis.consultarDni(dni)).thenThrow(new ProveedorDocumentosNoDisponibleException("timeout"));
        assertEquals(503,assertThrows(ResponseStatusException.class,()->cliente.consultarDni(dni)).getStatusCode().value());
    }
}
