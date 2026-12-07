package com.bomerp.proformas.proformarequest.entity;

import com.bomerp.proformas.proforma.entity.Proforma;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public class ProformaRequest {

    public record CrearProformaDTO(
            @NotNull Long clienteId,
            @NotNull Proforma.Moneda moneda,
            Integer diasVigencia,
            // @Valid en cada ítem: sin él, el @Min(1) de la cantidad nunca se revisaba
            @NotEmpty(message = "La cotización debe tener al menos un producto") List<@Valid ItemDTO> items,
            java.math.BigDecimal tipoCambio,          // opcional: soles por dólar (null = SUNAT del día)
            @jakarta.validation.constraints.Size(max = 1000, message = "Las condiciones de pago admiten hasta 1000 caracteres")
            String condicionesPago,
            @Valid com.bomerp.proformas.proforma.dto.DatosCotizacionDTO cotizacion
    ) {
        public CrearProformaDTO(Long clienteId, Proforma.Moneda moneda, Integer diasVigencia,
                                List<ItemDTO> items, java.math.BigDecimal tipoCambio, String condicionesPago) {
            this(clienteId, moneda, diasVigencia, items, tipoCambio, condicionesPago, null);
        }
        public CrearProformaDTO(Long clienteId, Proforma.Moneda moneda, Integer diasVigencia,
                                List<ItemDTO> items, java.math.BigDecimal tipoCambio) {
            this(clienteId, moneda, diasVigencia, items, tipoCambio, null);
        }
    }

    public record ItemDTO(
            @NotNull Long productoId,
            @NotNull @Min(value = 1, message = "La cantidad debe ser al menos 1") Integer cantidad,
            java.math.BigDecimal descuentoPorcentaje,   // opcional: % negociado (0 a tope del rol)
            // opcional: precio editado en la moneda de la proforma (null = catálogo); solo sube, con motivo y permiso
            @jakarta.validation.constraints.Positive(message = "El precio debe ser mayor que cero.") java.math.BigDecimal precioUnitario,
            String motivoPrecio,
            @jakarta.validation.constraints.Size(max=80) String ambiente,
            @jakarta.validation.constraints.Size(max=30) String unidadMedida,
            @jakarta.validation.constraints.Size(max=2000) String descripcionAmpliada
    ) {
        public ItemDTO(Long productoId,Integer cantidad,java.math.BigDecimal descuentoPorcentaje,
                       java.math.BigDecimal precioUnitario,String motivoPrecio) {
            this(productoId,cantidad,descuentoPorcentaje,precioUnitario,motivoPrecio,null,null,null);
        }
        public ItemDTO(Long productoId, Integer cantidad, java.math.BigDecimal descuentoPorcentaje) {
            this(productoId, cantidad, descuentoPorcentaje, null, null);
        }
    }
}
