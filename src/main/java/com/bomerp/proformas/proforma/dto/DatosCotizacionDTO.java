package com.bomerp.proformas.proforma.dto;

import com.bomerp.proformas.proforma.entity.DatosCotizacion;
import jakarta.validation.constraints.Size;
import java.io.ByteArrayInputStream;
import java.util.Base64;
import javax.imageio.ImageIO;

public record DatosCotizacionDTO(
        @Size(max=150) String atencion, @Size(max=250) String referencia,
        @Size(max=2000) String alcance, @Size(max=2000) String exclusiones,
        @Size(max=250) String plazoEntrega, @Size(max=250) String plazoEjecucion,
        @Size(max=1000) String garantia, @Size(max=150) String firmante,
        @Size(max=100) String cargo, @Size(max=350000) String firmaImagen,
        @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
        Boolean tieneFirma,
        com.bomerp.catalogo.producto.entity.ClasificacionDetraccion clasificacionDetraccion,
        @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
        java.math.BigDecimal porcentajeDetraccion) {
    public DatosCotizacionDTO(String atencion, String referencia, String alcance, String exclusiones,
            String plazoEntrega, String plazoEjecucion, String garantia, String firmante, String cargo,
            String firmaImagen, Boolean tieneFirma, com.bomerp.catalogo.producto.entity.ClasificacionDetraccion clase) {
        this(atencion,referencia,alcance,exclusiones,plazoEntrega,plazoEjecucion,garantia,firmante,cargo,firmaImagen,tieneFirma,clase,null);
    }
    public DatosCotizacionDTO(String atencion, String referencia, String alcance, String exclusiones,
            String plazoEntrega, String plazoEjecucion, String garantia, String firmante, String cargo,
            String firmaImagen, Boolean tieneFirma) {
        this(atencion,referencia,alcance,exclusiones,plazoEntrega,plazoEjecucion,garantia,firmante,cargo,firmaImagen,tieneFirma,null);
    }
    public DatosCotizacion aEntidad() {
        var d=new DatosCotizacion();
        d.setClasificacionDetraccion(clasificacionDetraccion);
        d.setAtencion(limpiar(atencion));d.setReferencia(limpiar(referencia));d.setAlcance(limpiar(alcance));
        d.setExclusiones(limpiar(exclusiones));d.setPlazoEntrega(limpiar(plazoEntrega));d.setPlazoEjecucion(limpiar(plazoEjecucion));
        d.setGarantia(limpiar(garantia));d.setFirmante(limpiar(firmante));d.setCargo(limpiar(cargo));
        String imagen=limpiar(firmaImagen);
        if(imagen!=null) {
            if(d.getFirmante()==null)throw new IllegalArgumentException("Indique el nombre del responsable de la firma.");
            validarFirma(imagen);d.setFirmaImagen(imagen);
        }
        return d;
    }
    /** La imagen no viaja en el listado; se utiliza únicamente al generar el PDF. */
    public static DatosCotizacionDTO desdeEntidad(DatosCotizacion d) {
        return d==null?null:new DatosCotizacionDTO(d.getAtencion(),d.getReferencia(),d.getAlcance(),d.getExclusiones(),
                d.getPlazoEntrega(),d.getPlazoEjecucion(),d.getGarantia(),d.getFirmante(),d.getCargo(),null,d.getFirmaImagen()!=null,d.getClasificacionDetraccion(),d.getPorcentajeDetraccion());
    }
    private static String limpiar(String v) { return v==null||v.isBlank()?null:v.strip(); }
    static void validarFirma(String imagen) {
        if(imagen.length()>350000||!(imagen.startsWith("data:image/png;base64,")||imagen.startsWith("data:image/jpeg;base64,")))
            throw new IllegalArgumentException("La firma debe ser una imagen PNG o JPG de hasta 250 KB.");
        try {
            byte[] bytes=Base64.getDecoder().decode(imagen.substring(imagen.indexOf(',')+1));
            if(bytes.length>250*1024)throw new IllegalArgumentException();
            try(var in=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
                var lectores=ImageIO.getImageReaders(in);
                if(!lectores.hasNext())throw new IllegalArgumentException();
                var lector=lectores.next();
                try {
                    lector.setInput(in);
                    String formato=lector.getFormatName();
                    if(!formato.equalsIgnoreCase("png")&&!formato.equalsIgnoreCase("jpeg"))throw new IllegalArgumentException();
                    int ancho=lector.getWidth(0),alto=lector.getHeight(0);
                    if(ancho<1||alto<1||ancho>2500||alto>2500||(long)ancho*alto>4_000_000)throw new IllegalArgumentException();
                    if(lector.read(0)==null)throw new IllegalArgumentException();
                } finally { lector.dispose(); }
            }
        } catch(Exception e) { throw new IllegalArgumentException("La firma no es una imagen PNG/JPG válida de hasta 250 KB y 2500 píxeles por lado."); }
    }
}
