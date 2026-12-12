package com.bomerp.importacion.ventas;

import com.bomerp.catalogo.ClaveCatalogo;
import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.catalogo.producto.service.ProductoService;
import com.bomerp.clientes.cliente.service.ClienteService;
import com.bomerp.clientes.general.integration.Cliente;
import com.bomerp.cobranza.cobro.entity.Cobro;
import com.bomerp.cobranza.cobro.service.CobranzaService;
import com.bomerp.config.ReglaNegocioException;
import com.bomerp.config.empresa.EmpresaProperties;
import com.bomerp.facturacion.comprobante.entity.Comprobante;
import com.bomerp.facturacion.facturacion.service.FacturacionService;
import com.bomerp.ventas.detalleventa.entity.DetalleVenta;
import com.bomerp.ventas.venta.entity.Venta;
import com.bomerp.ventas.venta.service.VentaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.ObjectMapper;
import java.math.*;
import java.time.LocalDate;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import static com.bomerp.importacion.ventas.LectorVentasAnteriores.*;

@Service
public class ImportacionVentasService {
    public record Ajuste(String clave,List<Long> productos,BigDecimal tipoCambio,BigDecimal cobradoJD,
                         LocalDate fechaCobro,String medioPago,LocalDate vencimiento) {}
    public record LineaRevision(String nombre,int cantidad,BigDecimal precio,BigDecimal base,Long productoId,String productoAsociado) {}
    public record DocumentoRevision(String clave,String archivo,String origen,String tipo,LocalDate fecha,String documentoCliente,
        String cliente,boolean clienteNuevo,String moneda,BigDecimal tipoCambio,BigDecimal base,BigDecimal igv,BigDecimal total,
        String tipoDeduccion,BigDecimal deduccion,BigDecimal depositoPEN,BigDecimal cobradoJD,LocalDate fechaCobro,String medioPago,
        LocalDate vencimiento,BigDecimal pendienteJD,List<LineaRevision> lineas,List<com.bomerp.ventas.venta.entity.CuotaCredito> cuotas,List<PagoRevision> pagos,List<String> errores) {}
    public record PagoRevision(LocalDate fecha,BigDecimal importe,String medio) {}
    public record Revision(String huella,List<DocumentoRevision> documentos,boolean valida) {}
    public record Resultado(int ventas,List<Long> ids) {}
    private record Carga(List<Documento> documentos,Revision revision) {}
    private final ProductoService productos;private final ClienteService clienteService;
    private final VentaService ventas;private final FacturacionService comprobantes;private final CobranzaService cobros;
    private final EmpresaProperties empresa;private final ObjectMapper mapper;
    public ImportacionVentasService(ProductoService productos,ClienteService clienteService,VentaService ventas,
        FacturacionService comprobantes,CobranzaService cobros,EmpresaProperties empresa,ObjectMapper mapper) {
        this.productos=productos;this.clienteService=clienteService;this.ventas=ventas;this.comprobantes=comprobantes;this.cobros=cobros;this.empresa=empresa;this.mapper=mapper;
    }
    public List<Ajuste> opciones(String json) {
        if(json==null||json.length()>200_000)throw new ReglaNegocioException("Opciones de revisión inválidas.");
        try {return Arrays.asList(mapper.readValue(json,Ajuste[].class));}catch(Exception e){throw new ReglaNegocioException("No se pudieron leer los datos de revisión.");}
    }
    @Transactional(readOnly=true)
    public Revision revisar(MultipartFile[] archivos,List<Ajuste> ajustes){return cargar(archivos,ajustes).revision();}
    private Carga cargar(MultipartFile[] archivos,List<Ajuste> ajustes) {
        if(archivos==null||archivos.length==0||archivos.length>100)throw new ReglaNegocioException("Seleccione un Excel o hasta 100 XML. Máximo 5 MB en total.");
        long tamano=0;List<Documento> docs=new ArrayList<>();StringBuilder firma=new StringBuilder();
        for(var archivo:archivos) {
            tamano+=archivo.getSize();if(archivo.isEmpty()||tamano>5*1024*1024)throw new ReglaNegocioException("La carga admite hasta 5 MB en total, sin archivos vacíos.");
            String nombre=Optional.ofNullable(archivo.getOriginalFilename()).orElse("archivo");String extension=nombre.toLowerCase(Locale.ROOT);
            try {
                byte[] bytes=archivo.getBytes();firma.append(hash(bytes)).append('|');
                if(extension.endsWith(".xlsx")&&archivos.length==1)docs.addAll(excel(bytes,nombre));
                else if(extension.endsWith(".xml"))docs.add(xml(bytes,nombre,empresa.ruc()));
                else throw new ReglaNegocioException("Cargue un Excel .xlsx o archivos XML originales. No mezcle los formatos.");
            }catch(java.io.IOException e){throw new ReglaNegocioException("No se pudo leer "+nombre);}
        }
        if(docs.isEmpty()||docs.size()>100||docs.stream().mapToInt(d->d.lineas.size()).sum()>1000)throw new ReglaNegocioException("La carga debe contener de 1 a 100 comprobantes y como máximo 1000 líneas.");
        Map<String,Ajuste> opciones=new HashMap<>();for(var a:ajustes)if(a==null||a.clave()==null||opciones.put(a.clave(),a)!=null)throw new ReglaNegocioException("Hay opciones repetidas o inválidas.");
        if(opciones.keySet().stream().anyMatch(k->docs.stream().noneMatch(d->d.clave().equals(k))))throw new ReglaNegocioException("La revisión no corresponde a estos comprobantes. Suba nuevamente los archivos.");
        try{firma.append(mapper.writeValueAsString(ajustes));}catch(Exception e){throw new IllegalStateException(e);}
        Map<Long,Producto> porId=new HashMap<>();Map<String,List<Producto>> porNombre=new HashMap<>();
        productos.listarTodos().forEach(p->{porId.put(p.getId(),p);porNombre.computeIfAbsent(ClaveCatalogo.normalizar(p.getNombre()),k->new ArrayList<>()).add(p);});
        Set<String> vistos=new HashSet<>();Map<String,String> nombresNuevos=new HashMap<>();List<DocumentoRevision> revision=new ArrayList<>();
        for(Documento d:docs) {
            Ajuste a=opciones.get(d.clave());if(a!=null){d.cambio=a.tipoCambio();d.cobrado=a.cobradoJD();d.fechaCobro=a.fechaCobro();d.medio=a.medioPago();d.vencimiento=a.vencimiento();}
            if(d.pagos.size()==1 && a!=null) {if(d.cobrado!=null&&d.cobrado.signum()==0)d.pagos.clear();else d.pagos.set(0,new Pago(d.fechaCobro,d.cobrado,d.medio));}
            if(d.pagos.size()>1 && (d.cobrado==null || d.pagos.stream().map(Pago::importe).reduce(BigDecimal.ZERO,BigDecimal::add).compareTo(d.cobrado)!=0))
                d.errores.add("Esta venta tiene varios pagos. Corríjalos en 3 Pagos y vuelva a subir el Excel.");
            if(!vistos.add(d.clave()))d.errores.add("Comprobante repetido dentro de la carga.");
            if(comprobantes.existeSerieNumero(d.serie,d.numero))d.errores.add("Este comprobante ya existe. No se duplicará ni modificará.");
            if(!Set.of("FACTURA","BOLETA").contains(d.tipo)||d.serie==null||!d.serie.matches("[A-Z0-9]{4}")
                ||(d.tipo.equals("FACTURA")&&!d.serie.startsWith("F"))||(d.tipo.equals("BOLETA")&&!d.serie.startsWith("B")))d.errores.add("Use FACTURA con serie F de 4 caracteres, o BOLETA con serie B de 4 caracteres.");
            if(d.fecha==null||d.fecha.isAfter(LocalDate.now()))d.errores.add("La fecha de emisión es obligatoria y no puede ser futura.");
            if(!d.documento.matches("[0-9]{8}|[0-9]{11}")||(d.tipo.equals("FACTURA")&&d.documento.length()!=11))d.errores.add("La factura requiere RUC de 11 dígitos; la boleta requiere DNI de 8 o RUC de 11.");
            if(d.cliente.isBlank()||d.cliente.length()>150)d.errores.add("El nombre del cliente es obligatorio (hasta 150 caracteres).");
            var cliente=buscarCliente(d.documento);boolean nuevo=cliente.isEmpty();
            if(nuevo&&nombresNuevos.containsKey(d.documento)&&!ClaveCatalogo.normalizar(nombresNuevos.get(d.documento)).equals(ClaveCatalogo.normalizar(d.cliente)))d.errores.add("El mismo documento tiene nombres distintos en esta carga.");
            if(nuevo)nombresNuevos.putIfAbsent(d.documento,d.cliente);
            if(!Set.of("PEN","USD").contains(d.moneda))d.errores.add("Solo se admite PEN o USD.");
            if(d.moneda.equals("USD")&&(d.cambio==null||d.cambio.signum()<=0||d.cambio.stripTrailingZeros().scale()>4||d.cambio.compareTo(new BigDecimal("999999"))>0))d.errores.add("Indique el tipo de cambio original: soles por dólar, hasta 4 decimales.");
            if(d.moneda.equals("PEN"))d.cambio=BigDecimal.ONE;
            if(!importeValido(d.total)||d.total.signum()<=0||!importeValido(d.base)||!importeValido(d.igv)||d.lineas.isEmpty())d.errores.add("Los importes deben ser positivos o cero, de hasta 10 enteros y 2 decimales; el total debe ser mayor a cero.");
            if(!Set.of("NINGUNA","DETRACCION","RETENCION").contains(d.deduccion))d.errores.add("Tipo de deducción inválido.");
            if(d.deduccion.equals("DETRACCION")&&d.origen.equals("XML")&&d.deposito!=null&&d.cambio!=null&&d.cambio.signum()>0)d.montoDeduccion=d.creditoXml!=null?d.total.subtract(d.creditoXml):d.deposito.divide(d.cambio,2,RoundingMode.HALF_UP);
            if(d.deduccion.equals("NINGUNA")&&(d.montoDeduccion.signum()!=0||d.porcentaje.signum()!=0||(d.deposito!=null&&d.deposito.signum()!=0)))d.errores.add("Sin deducción: los importes y porcentaje deben ser cero.");
            if(!d.deduccion.equals("NINGUNA")&&(!importeValido(d.montoDeduccion)||d.montoDeduccion.signum()<=0||d.montoDeduccion.compareTo(d.total)>=0||d.porcentaje.signum()<=0||d.porcentaje.compareTo(new BigDecimal("100"))>=0||d.porcentaje.stripTrailingZeros().scale()>2))d.errores.add("Revise el porcentaje e importe originales de la deducción.");
            if(d.deduccion.equals("DETRACCION")&&(!importeValido(d.deposito)||d.deposito.signum()<=0||
                java.util.Arrays.stream(com.bomerp.catalogo.producto.entity.ClasificacionDetraccion.values()).noneMatch(c->Objects.equals(d.codigo,c.codigo())&&c.codigo()!=null)))
                d.errores.add("Indique depósito de detracción en PEN y un código de servicio habilitado. Los regímenes especiales del catálogo de consulta todavía no se pueden importar.");
            if(d.deduccion.equals("DETRACCION") && d.deposito!=null && d.cambio!=null && d.cambio.signum()>0
                && d.montoDeduccion.multiply(d.cambio).subtract(d.deposito).abs().compareTo(new BigDecimal("0.02"))>0)
                d.errores.add("El depósito PEN no coincide con la deducción y el tipo de cambio originales. Revise esos importes antes de cargar.");
            if(d.cobrado==null||!importeValido(d.cobrado)||d.cobrado.compareTo(d.total.subtract(d.montoDeduccion))>0)d.errores.add("Indique cuánto recibió JD (0 si está pendiente), sin incluir constancias. No debe superar el pago directo.");
            if(d.cobrado!=null&&d.cobrado.signum()>0 && d.pagos.size()<=1) {
                if(d.fechaCobro==null||d.fechaCobro.isAfter(LocalDate.now())||(d.fecha!=null&&d.fechaCobro.isBefore(d.fecha)))d.errores.add("Indique la fecha real del pago recibido, entre emisión y hoy.");
                try{if(Cobro.MetodoPago.valueOf(d.medio).esDeduccion())throw new IllegalArgumentException();}catch(Exception e){d.errores.add("Medio del pago a JD: EFECTIVO, TRANSFERENCIA, DEPOSITO, YAPE_PLIN o CHEQUE.");}
            }
            if(d.pagos.size()>1)for(Pago pago:d.pagos) {
                if(!importeValido(pago.importe())||pago.importe().signum()<=0 || pago.fecha()==null || pago.fecha().isAfter(LocalDate.now()) || (d.fecha!=null&&pago.fecha().isBefore(d.fecha)))d.errores.add("Revise las fechas e importes reales de los pagos en 3 Pagos.");
                try{if(Cobro.MetodoPago.valueOf(pago.medio()).esDeduccion())throw new IllegalArgumentException();}catch(Exception e){d.errores.add("Revise el medio de pago en 3 Pagos. La detracción se acredita aparte en Cobranza.");}
            }
            if(d.cobrado!=null&&d.total.subtract(d.cobrado).signum()>0&&(d.vencimiento==null||(d.fecha!=null&&d.vencimiento.isBefore(d.fecha))))d.errores.add("Indique un vencimiento igual o posterior a la emisión para el saldo pendiente.");
            if(!d.cuotas.isEmpty()) {
                LocalDate anterior=d.fecha;BigDecimal suma=BigDecimal.ZERO;
                for(var cuota:d.cuotas) {
                    if(cuota.getVencimiento()==null || anterior==null || !cuota.getVencimiento().isAfter(anterior) || !importeValido(cuota.getMonto()) || cuota.getMonto().signum()<=0)d.errores.add("Revise fechas e importes de las cuotas del XML.");
                    anterior=cuota.getVencimiento();suma=suma.add(cuota.getMonto());
                }
                if(d.cuotas.size()>36 || suma.compareTo(d.total.subtract(d.montoDeduccion))!=0 || !Objects.equals(anterior,d.vencimiento))d.errores.add("Las cuotas deben sumar el pago directo y conservar sus vencimientos originales (máximo 36).");
            }
            List<LineaRevision> lineas=new ArrayList<>();
            if(a!=null&&a.productos()!=null&&a.productos().size()!=d.lineas.size())d.errores.add("La asociación de productos no coincide con las líneas del comprobante.");
            for(int i=0;i<d.lineas.size();i++) {
                var l=d.lineas.get(i);Producto producto=null;
                if(a!=null&&a.productos()!=null&&i<a.productos().size()&&a.productos().get(i)!=null)producto=porId.get(a.productos().get(i));
                else {var posibles=porNombre.getOrDefault(ClaveCatalogo.normalizar(l.nombre()),List.of());if(posibles.size()==1)producto=posibles.getFirst();}
                if(producto==null)d.errores.add("Línea "+(i+1)+": asocie «"+l.nombre()+"» a un producto del catálogo.");
                if(l.nombre().isBlank()||l.nombre().length()>150||l.cantidad()<=0||!importeValido(l.base())||l.precio().compareTo(new BigDecimal("999999999999.999999"))>0)d.errores.add("Línea "+(i+1)+": revise descripción (hasta 150 caracteres), cantidad e importes.");
                lineas.add(new LineaRevision(l.nombre(),l.cantidad(),l.precio(),l.base(),producto==null?null:producto.getId(),producto==null?null:producto.getNombre()));
            }
            revision.add(new DocumentoRevision(d.clave(),d.archivo,d.origen,d.tipo,d.fecha,d.documento,d.cliente,nuevo,d.moneda,d.cambio,d.base,d.igv,d.total,d.deduccion,d.montoDeduccion,d.deposito,d.cobrado,d.fechaCobro,d.medio,d.vencimiento,
                d.cobrado==null?null:d.total.subtract(d.montoDeduccion).subtract(d.cobrado),lineas,List.copyOf(d.cuotas),d.pagos.stream().map(p->new PagoRevision(p.fecha(),p.importe(),p.medio())).toList(),List.copyOf(new LinkedHashSet<>(d.errores))));
        }
        return new Carga(docs,new Revision(hash(firma.toString().getBytes(StandardCharsets.UTF_8)),revision,revision.stream().allMatch(d->d.errores().isEmpty())));
    }
    private static boolean importeValido(BigDecimal n){return n!=null&&n.signum()>=0&&n.stripTrailingZeros().scale()<=2&&n.compareTo(new BigDecimal("9999999999.99"))<=0;}
    private Optional<Cliente> buscarCliente(String doc){return clienteService.buscarExistentePorDocumento(doc);}
    private static String hash(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(Exception e){throw new IllegalStateException(e);}}
    @Transactional
    public Resultado confirmar(MultipartFile[] archivos,List<Ajuste> ajustes,String huella,String usuario,String usuarioId) {
        Carga carga=cargar(archivos,ajustes);
        if(!Objects.equals(carga.revision().huella(),huella))throw new ReglaNegocioException("Los archivos o los datos cambiaron. Revise nuevamente antes de importar.");
        if(!carga.revision().valida())throw new ReglaNegocioException("La carga tiene errores o comprobantes ya registrados. Revise nuevamente; no se guardó ninguna venta.");
        List<Long> ids=new ArrayList<>();
        for(int i=0;i<carga.documentos().size();i++) {
            Documento d=carga.documentos().get(i);var revisado=carga.revision().documentos().get(i);
            Cliente cliente=buscarCliente(d.documento).orElseGet(()->{Cliente c=new Cliente();c.setNombreORazonSocial(d.cliente);c.setTipo(d.documento.length()==11?(d.documento.startsWith("20")?Cliente.TipoCliente.EMPRESA:Cliente.TipoCliente.PERSONA_CON_NEGOCIO):Cliente.TipoCliente.PERSONA_NATURAL);if(d.documento.length()==11)c.setRuc(d.documento);else c.setDni(d.documento);Cliente guardado=clienteService.guardar(c);guardado.setClaveImportacion(d.documento);return guardado;});
            Venta v=new Venta();v.setCliente(cliente);v.setOrigenImportacion(d.origen);v.setFechaVenta(d.fecha);v.setMoneda(d.moneda.equals("USD")?Venta.Moneda.DOLARES:Venta.Moneda.SOLES);v.setTipoCambio(d.cambio);
            v.setBaseImportada(d.base);v.setIgvImportado(d.igv);v.setTotalImportado(d.total);v.setTipoPago(Venta.TipoPago.CREDITO);
            v.setFechaLimitePago(d.vencimiento==null?d.fecha:d.vencimiento);v.setDiasCredito(Math.toIntExact(java.time.temporal.ChronoUnit.DAYS.between(d.fecha,v.getFechaLimitePago())));
            v.getCuotas().addAll(d.cuotas);
            v.setEstadoPago(d.cobrado.compareTo(d.total)==0?Venta.EstadoPago.PAGADO:Venta.EstadoPago.PENDIENTE);v.setVendedorId(usuarioId);v.setVendedorNombre(usuario);
            v.setTipoDeduccion(Venta.TipoDeduccion.valueOf(d.deduccion));v.setMontoDeduccion(d.montoDeduccion);v.setPorcentajeDeduccion(d.porcentaje);v.setMontoDetraccionSoles(d.deposito);v.setCodigoDetraccion(d.codigo==null||d.codigo.isBlank()?null:d.codigo);
            for(int l=0;l<d.lineas.size();l++){var linea=d.lineas.get(l);var detalle=new DetalleVenta(productos.obtenerPorId(revisado.lineas().get(l).productoId()),linea.cantidad(),linea.precio(),linea.descuento());detalle.setDescripcion(linea.nombre());detalle.setSubtotalImportado(linea.base());detalle.setVenta(v);v.getDetalles().add(detalle);}
            // No usa registrarVentaDirecta ni publica VentaRegistradaEvent: no mueve stock ni emite documentos.
            v=ventas.guardarImportada(v);
            Comprobante c=new Comprobante();c.setVenta(v);c.setSerie(d.serie);c.setNumero(d.numero);c.setTipo(Comprobante.TipoComprobante.valueOf(d.tipo));c.setFechaEmision(d.fecha);c.setTotal(d.total);c.setImportado(true);c.fijarReceptor(cliente);c.setReceptorNombre(d.cliente);c.setReceptorNumDoc(d.documento);
            c.getEnvio().setXmlFirmado(d.xml);c.getEnvio().setMensaje("Comprobante anterior importado desde "+d.origen+". Aceptación SUNAT sin verificar. No se envía desde SGE-JD.");
            c=comprobantes.guardarImportado(c);v.setComprobanteId(c.getId());
            var movimientos=d.pagos.isEmpty()?(d.cobrado.signum()>0?List.of(new Pago(d.fechaCobro,d.cobrado,d.medio)):List.<Pago>of()):d.pagos;
            for(Pago pago:movimientos){Cobro cobro=new Cobro();cobro.setCliente(cliente);cobro.setFecha(pago.fecha());cobro.setMoneda(v.getMoneda());cobro.setMetodoPago(Cobro.MetodoPago.valueOf(pago.medio()));cobro.setRegistradoPor(usuario);cobro.setNotas("Pago anterior declarado al importar "+d.clave()+". Fecha e importe informados por el usuario.");cobro.abonar(v,pago.importe());cobros.guardarImportado(cobro);}
            ids.add(v.getId());
        }
        com.bomerp.seguridad.acceso.DetalleHistorial.anotar("Importación de "+ids.size()+" ventas anteriores. Sin emisión a SUNAT ni movimiento de stock.");
        return new Resultado(ids.size(),ids);
    }
    public byte[] plantilla(){return LectorVentasAnteriores.plantilla();}
}
