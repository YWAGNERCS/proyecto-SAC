package com.bomerp.proformas;

import com.bomerp.proformas.proforma.dto.DatosCotizacionDTO;
import com.bomerp.proformas.proformarequest.entity.ProformaRequest;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class ProformaFirmaJsonTest {
    private final JsonMapper json = JsonMapper.builder().build();

    private ProformaRequest.CrearProformaDTO leer(String cotizacion) throws Exception {
        return json.readValue("""
                {"clienteId":1,"moneda":"SOLES","diasVigencia":15,"tipoCambio":3.472,
                 "items":[{"productoId":6,"cantidad":2,"descuentoPorcentaje":0}],
                 "cotizacion":%s}
                """.formatted(cotizacion), ProformaRequest.CrearProformaDTO.class);
    }

    @Test void aceptaElFormularioSinImagenNiIndicadorDeFirma() throws Exception {
        var datos = leer("{\"firmante\":null,\"firmaImagen\":null}").cotizacion();
        var respuesta = DatosCotizacionDTO.desdeEntidad(datos.aEntidad());
        assertThat(respuesta.tieneFirma()).isFalse();
        assertThat(json.readTree(json.writeValueAsString(respuesta)).get("tieneFirma").asBoolean()).isFalse();
    }

    @Test void aceptaFirmaSinIndicadorYLoCalculaDesdeLaImagenGuardada() throws Exception {
        var imagen = new java.awt.image.BufferedImage(20, 10, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var salida = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(imagen, "png", salida);
        String firma = "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(salida.toByteArray());
        var datos = leer("{\"firmante\":\"Responsable\",\"firmaImagen\":\"" + firma + "\"}").cotizacion();
        var entidad = datos.aEntidad();
        assertThat(entidad.getFirmaImagen()).isEqualTo(firma);
        var respuesta = DatosCotizacionDTO.desdeEntidad(entidad);
        assertThat(respuesta.tieneFirma()).isTrue();
        assertThat(respuesta.firmaImagen()).isNull();
        assertThat(json.readTree(json.writeValueAsString(respuesta)).get("tieneFirma").asBoolean()).isTrue();
    }

    @Test void ignoraIndicadoresDelClienteInclusoNulos() throws Exception {
        for (String valor : new String[]{"null", "true", "false"}) {
            var datos = leer("{\"tieneFirma\":" + valor + "}").cotizacion();
            assertThat(DatosCotizacionDTO.desdeEntidad(datos.aEntidad()).tieneFirma()).isFalse();
        }
    }
}
