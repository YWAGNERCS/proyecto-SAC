package com.bomerp.tributacion;

import com.bomerp.catalogo.producto.entity.ClasificacionDetraccion;
import java.util.*;

/** Referencia revisada el 12/12/2026. No implica soporte de emisión de los regímenes especiales. */
public final class CatalogoDetracciones {
    private CatalogoDetracciones() {}
    public static final String ANEXOS = "https://orientacion.sunat.gob.pe/apendices-del-sistema-de-detracciones";
    private static final String MINERIA = "https://www.sunat.gob.pe/legislacion/superin/2025/000086-2025.pdf";
    private static final String BIENES = "Venta de las subpartidas y condiciones del Anexo 2. Regla general: total mayor a S/ 700; revisar exclusiones y tratamiento del IGV. ";
    private static final String ANEXO1 = "Anexo 1: revisar el límite de media UIT por unidad de transporte y el depósito previo al traslado. No se usa el límite de S/ 700. ";
    private static final String SERVICIOS = "Anexo 3: operación gravada con IGV, total mayor a S/ 700 y comprobante con derecho a crédito fiscal o gasto. Revisar exclusiones, sector público y no domiciliados. Base: importe total con IGV. ";
    public record Ficha(String codigo, String nombre, String tasaLegal, String grupo, String regla,
                        String fuente, ClasificacionDetraccion clasificacion, boolean habilitado, boolean habitualJD,
                        String pendiente) {}

    private static Ficha ficha(String codigo,String nombre,String tasa,String grupo,String regla,String fuente) {
        var clase=Arrays.stream(ClasificacionDetraccion.values()).filter(c->codigo.equals(c.codigo())).findFirst().orElse(null);
        return new Ficha(codigo,nombre,tasa,grupo,regla,fuente,clase,clase!=null,
                Set.of("019","020","022","030","037").contains(codigo),
                clase!=null?"":"Solo consulta: faltan los datos y la emisión propios de este régimen. No se puede aplicar en una venta común de SGE-JD.");
    }
    private static Ficha bien(String codigo,String nombre,String tasa,String regla) {
        return ficha(codigo,nombre,tasa,"Bienes · Anexo 2",BIENES+regla,ANEXOS);
    }
    private static Ficha servicio(String codigo,String nombre,String tasa,String regla) {
        return ficha(codigo,nombre,tasa,"Servicios · Anexo 3",SERVICIOS+regla,"044".equals(codigo)?MINERIA:ANEXOS);
    }
    public static List<Ficha> listar() { return DATOS; }
    private static final List<Ficha> DATOS = java.util.stream.Stream.of(
        ficha("001","Azúcar y melaza de caña","10 %","Bienes · Anexo 1",ANEXO1+"Confirmar subpartida y operación (venta, retiro o traslado).",ANEXOS),
        ficha("002","Arroz pilado","3.85 %","IVAP","Primera venta gravada con IVAP mayor a S/ 700. Depósito antes del retiro del molino o almacén. No corresponde tratarlo como venta con IGV 18 %.","https://www.sunat.gob.pe/legislacion/superin/2004/266.htm"),
        ficha("003","Alcohol etílico","10 %","Bienes · Anexo 1",ANEXO1+"Solo las subpartidas comprendidas en la norma.",ANEXOS),
        bien("004","Recursos hidrobiológicos","4 % o 10 %","El porcentaje depende del proveedor, embarcación y listado de SUNAT. No asumir una tasa única."),
        bien("005","Maíz amarillo duro","4 %","Confirmar subpartida del bien."),
        bien("007","Caña de azúcar","10 %","Caña comprendida en la subpartida 1212.93.00.00."),
        bien("008","Madera","4 %","Solo las subpartidas incluidas en la definición."),
        bien("009","Arena y piedra","10 %","Solo las subpartidas incluidas en la definición; no todos los materiales de construcción."),
        ficha("010","Residuos, subproductos, desechos y desperdicios","15 %","Bienes · Anexo 2","Excepción al mínimo general: se aplica sin límite de S/ 700 a los bienes comprendidos en la definición. Revisar subpartidas, comprobante y exclusiones.",ANEXOS),
        bien("011","Bienes gravados por renuncia a la exoneración","10 %","Confirmar renuncia y que el bien no pertenezca a otra definición específica."),
        servicio("012","Intermediación laboral y tercerización","12 %","Dotación de personal y demás supuestos de la definición; no todo trabajo subcontratado."),
        bien("014","Carnes y despojos comestibles","4 %","Solo productos comprendidos en la definición legal."),
        bien("016","Aceite de pescado","10 %","Confirmar subpartida y venta gravada."),
        bien("017","Harina, polvo y pellets de pescado y otros acuáticos","4 %","Confirmar composición y subpartida."),
        servicio("019","Arrendamiento de bienes","10 %","Uso temporal de bienes. Revisar exclusiones, por ejemplo arrendamiento financiero."),
        servicio("020","Mantenimiento y reparación de bienes muebles","12 %","Otros equipos muebles. El mantenimiento de sistemas de climatización que califica como construcción se revisa en 030."),
        servicio("021","Movimiento de carga","10 %","Carga, descarga y actividades comprendidas. Si va junto al transporte terrestre en el mismo comprobante se revisa como 027; no aplicar 021 automáticamente."),
        servicio("022","Otros servicios empresariales","12 %","Solo actividades incluidas en la definición, por ejemplo ingeniería o asesoría. No equivale a cualquier servicio."),
        bien("023","Leche cruda entera","4 %","Confirmar subpartida y renuncia a la exoneración."),
        servicio("024","Comisión mercantil","10 %","Intermediación mercantil comprendida en la norma; revisar operaciones excluidas."),
        servicio("025","Fabricación de bienes por encargo","10 %","Revisar si el cliente entrega materias primas u otros bienes y las exclusiones; no toda fabricación a pedido está incluida."),
        servicio("026","Transporte de personas (Anexo 3)","10 %","No confundir con transporte público de pasajeros por carretera, código 028."),
        ficha("027","Transporte de bienes por vía terrestre","4 %","Transporte de carga","Importe o valor referencial, según corresponda, mayor a S/ 400. Base: el mayor entre ambos, salvo las excepciones sin valor referencial. Requiere rutas, vehículos y datos especiales del comprobante.","https://orientacion.sunat.gob.pe/detracciones-en-el-transporte-de-bienes-por-via-terrestre"),
        ficha("028","Transporte público de pasajeros por vía terrestre","Monto fijo por ejes y peaje","Transporte público","El transportista deposita mediante las administradoras de peaje. Depende de los ejes y sentidos de cobro; no es un porcentaje general de una factura.","https://orientacion.sunat.gob.pe/detracciones-servicio-publico-de-transporte-de-pasajeros-via-terrestre"),
        servicio("030","Contratos de construcción","4 %","Confirmar trabajo comprendido en construcción. Una venta de aire acondicionado no se convierte en construcción solo por añadir una instalación accesoria."),
        ficha("031","Oro gravado con IGV","10 %","Bienes · Anexo 2","Revisar las formas de oro comprendidas. No tiene el límite general de S/ 700. Los minerales de oro y concentrados de la subpartida 2616.90.10.00 corresponden al código 045 desde abril de 2025.",MINERIA),
        bien("032","Páprika, capsicum o pimienta","10 %","Solo las subpartidas incluidas por R.S. 130-2019/SUNAT."),
        ficha("034","Minerales metálicos no auríferos","10 %","Bienes · Anexo 1",ANEXO1+"Reubicados en abril de 2025. Revisar también R.S. 175-2025/SUNAT para traslados excluidos.",MINERIA),
        bien("035","Bienes exonerados del IGV","1.5 %","Requiere una operación exonerada y subpartida incluida; no se agrega IGV 18 %. Excluir otras definiciones específicas."),
        ficha("036","Oro y demás minerales metálicos exonerados del IGV","1.5 %","Bienes · Anexo 2","Sin el límite general de S/ 700. Verificar exoneración y subpartida. No corresponde agregar IGV 18 %.",ANEXOS),
        servicio("037","Demás servicios gravados con IGV","12 %","Categoría residual: primero descartar otros códigos y las exclusiones expresas del numeral 10."),
        bien("039","Minerales no metálicos","10 %","Solo subpartidas incluidas. No corresponde a cualquier producto que contenga un mineral."),
        ficha("040","Bien inmueble gravado con IGV","4 %","Inmuebles","Venta gravada del inmueble: revisar reglas específicas, pagos parciales y sujeto obligado. No es un contrato de construcción ni un equipo del catálogo.","https://www.sunat.gob.pe/legislacion/superin/2013/022-2013.pdf"),
        ficha("041","Plomo","15 %","Bienes · Anexo 2",BIENES+"Solo subpartidas 7801.10.00.00, 7801.91.00.00 y 7801.99.00.00; no todo producto con plomo.","https://www.sunat.gob.pe/legislacion/superin/2019/130-2019.pdf"),
        servicio("044","Beneficio de minerales metálicos gravado con IGV","12 %","Procesamiento de minerales definido por la norma. Código propio desde abril de 2025; no corresponde a una venta de mineral."),
        ficha("045","Minerales de oro y concentrados gravados con IGV","10 %","Bienes · Anexo 1",ANEXO1+"Subpartida 2616.90.10.00. Código propio desde abril de 2025. Revisar R.S. 175-2025/SUNAT para traslados excluidos.",MINERIA)
    ).sorted(Comparator.comparing(Ficha::habitualJD).reversed().thenComparing(Ficha::codigo)).toList();
}
