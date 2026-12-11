package com.bomerp.importacion.ventas;

import com.bomerp.config.ReglaNegocioException;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.w3c.dom.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.*;
import java.math.*;
import java.time.LocalDate;
import java.util.*;

/** Lee valores; nunca ejecuta fórmulas, entidades externas, consultas ni firmas del archivo. */
final class LectorVentasAnteriores {
    static final String[] COLUMNAS={"Tipo","Serie","Numero","Fecha","Documento cliente","Cliente","Moneda","Tipo cambio",
        "Producto","Cantidad","Precio sin IGV","Descuento %","Total comprobante","Vencimiento","Cobrado a JD","Fecha cobro","Medio pago",
        "Tipo deduccion","Porcentaje deduccion","Monto deduccion","Detraccion PEN","Codigo detraccion"};
    static final String CBC="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2";
    static final String CAC="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2";
    static final String INV="urn:oasis:names:specification:ubl:schema:xsd:Invoice-2";
    static class Documento {
        String archivo,origen,tipo,serie,numero,documento,cliente,moneda,deduccion="NINGUNA",codigo;
        LocalDate fecha,vencimiento,fechaCobro;
        BigDecimal cambio,cobrado,porcentaje=BigDecimal.ZERO,montoDeduccion=BigDecimal.ZERO,deposito,base,igv,total;
        String medio; byte[] xml;
        final List<Pago> pagos=new ArrayList<>();
        final List<com.bomerp.ventas.venta.entity.CuotaCredito> cuotas=new ArrayList<>();
        BigDecimal creditoXml;
        final List<Linea> lineas=new ArrayList<>(); final List<String> errores=new ArrayList<>();
        String clave(){return serie+"-"+numero;}
    }
    record Pago(LocalDate fecha,BigDecimal importe,String medio) {}
    record Linea(String nombre,int cantidad,BigDecimal precio,BigDecimal descuento,BigDecimal base) {}
    static BigDecimal decimal(String s) {
        try {return new BigDecimal(s.trim().replace(',','.'));}
        catch(Exception e){throw new ReglaNegocioException("Número inválido: «"+s+"». Use valores sin separador de miles.");}
    }
    static BigDecimal dinero(String s){BigDecimal n=decimal(s);if(n.stripTrailingZeros().scale()>2)throw new ReglaNegocioException("Los importes deben tener hasta 2 decimales.");return n.setScale(2);}
    static String numero(String s){if(!s.matches("[0-9]{1,8}")||Long.parseLong(s)==0)throw new ReglaNegocioException("Número de comprobante inválido.");return "%08d".formatted(Long.parseLong(s));}
    static List<Documento> excel(byte[] bytes,String archivo) {
        try(var wb=new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            if(wb.isMacroEnabled())throw new ReglaNegocioException("Use un .xlsx sin macros.");
            normalizarFechasIso(wb);
            if(wb.getSheet("1 Ventas")!=null)return LectorVentasSeparadas.leer(wb,archivo);
            if(wb.getSheet("Catalogo")!=null && wb.getSheet("Ventas")==null)
                throw new ReglaNegocioException("Este Excel es del catálogo de productos. Cárguelo en Inventario > Productos > Importar desde Excel. Para cargar ventas, use «Descargar Excel por pasos» en esta pantalla.");
            var sheet=wb.getSheet("Ventas");if(sheet==null)throw new ReglaNegocioException("Falta la hoja Ventas. Use la plantilla.");
            if(sheet.getLastRowNum()>1000)throw new ReglaNegocioException("Máximo 1000 líneas por carga.");
            for(int c=0;c<COLUMNAS.length;c++)if(!COLUMNAS[c].equals(texto(sheet.getRow(0),c)))throw new ReglaNegocioException("Columna "+(c+1)+": debe llamarse «"+COLUMNAS[c]+"».");
            Map<String,Documento> docs=new LinkedHashMap<>();Map<String,List<String>> cabeceras=new HashMap<>();
            for(int r=1;r<=sheet.getLastRowNum();r++) {
                Row row=sheet.getRow(r);if(row==null)continue;
                var valores=new ArrayList<String>();for(int c=0;c<Math.max(COLUMNAS.length,row.getLastCellNum());c++)valores.add(texto(row,c));
                if(valores.stream().allMatch(String::isBlank))continue;
                try {
                    for(int c=0;c<row.getLastCellNum();c++) {
                        var cell=row.getCell(c);if(cell!=null&&(cell.getCellType()==CellType.FORMULA||cell.getCellType()==CellType.ERROR))throw new ReglaNegocioException("Pegue valores, sin fórmulas ni errores de Excel.");
                        if(c>=COLUMNAS.length&&!texto(row,c).isBlank())throw new ReglaNegocioException("Hay datos fuera de las columnas de la plantilla.");
                    }
                    String serie=valores.get(1).toUpperCase(Locale.ROOT), num=numero(valores.get(2));String clave=serie+"-"+num;
                    List<String> cabecera=new ArrayList<>(valores.subList(0,COLUMNAS.length));for(int c=8;c<=11;c++)cabecera.set(c,"");
                    if(cabeceras.containsKey(clave)&&!cabeceras.get(clave).equals(cabecera))throw new ReglaNegocioException("Repita los mismos datos de cabecera y pago en todas las líneas de "+clave+".");
                    Documento d=docs.get(clave);
                    if(d==null) {
                        d=new Documento();d.archivo=archivo;d.origen="EXCEL";d.tipo=valores.get(0).toUpperCase(Locale.ROOT);d.serie=serie;d.numero=num;
                        d.fecha=fecha(row,3);d.documento=valores.get(4);d.cliente=valores.get(5);d.moneda=valores.get(6).toUpperCase(Locale.ROOT);
                        d.cambio=opcional(valores.get(7));d.total=dinero(valores.get(12));d.vencimiento=fecha(row,13);
                        d.cobrado=valores.get(14).isBlank()?null:dinero(valores.get(14));d.fechaCobro=fecha(row,15);d.medio=valores.get(16).toUpperCase(Locale.ROOT);
                        d.deduccion=valores.get(17).isBlank()?"NINGUNA":valores.get(17).toUpperCase(Locale.ROOT);
                        d.porcentaje=valores.get(18).isBlank()?BigDecimal.ZERO:decimal(valores.get(18));
                        d.montoDeduccion=valores.get(19).isBlank()?BigDecimal.ZERO:dinero(valores.get(19));d.deposito=valores.get(20).isBlank()?null:dinero(valores.get(20));d.codigo=valores.get(21).matches("[0-9]{1,3}")?"%03d".formatted(Integer.parseInt(valores.get(21))):valores.get(21);
                        docs.put(clave,d);cabeceras.put(clave,cabecera);
                    }
                    int cantidad=decimal(valores.get(9)).intValueExact();BigDecimal precio=decimal(valores.get(10));BigDecimal descuento=valores.get(11).isBlank()?BigDecimal.ZERO:decimal(valores.get(11));
                    if(cantidad<=0||precio.signum()<0||precio.stripTrailingZeros().scale()>6||descuento.signum()<0||descuento.compareTo(new BigDecimal("100"))>0)throw new ReglaNegocioException("Revise cantidad, precio (hasta 6 decimales) y descuento (0 a 100).");
                    d.lineas.add(new Linea(valores.get(8),cantidad,precio,descuento,precio.multiply(BigDecimal.valueOf(cantidad)).multiply(BigDecimal.ONE.subtract(descuento.movePointLeft(2))).setScale(2,RoundingMode.HALF_UP)));
                }catch(Exception e){throw new ReglaNegocioException("Fila "+(r+1)+": "+e.getMessage());}
            }
            for(var d:docs.values()){d.base=d.lineas.stream().map(Linea::base).reduce(BigDecimal.ZERO,BigDecimal::add);d.igv=d.base.multiply(new BigDecimal("0.18")).setScale(2,RoundingMode.HALF_UP);if(d.base.add(d.igv).compareTo(d.total)!=0)d.errores.add("El total no coincide con las líneas más IGV 18 %. Revise precios y descuentos.");}
            return List.copyOf(docs.values());
        }catch(ReglaNegocioException e){throw e;}catch(Exception e){throw new ReglaNegocioException("No se pudo leer el Excel. Use la plantilla sin contraseña.");}
    }
    /** OOXML admite fechas ISO (t="d"); POI solo expone las fechas como números Excel. */
    private static void normalizarFechasIso(XSSFWorkbook wb) {
        CellStyle estiloFecha=null;
        for(var sheet:wb)for(var row:sheet)for(var cell:row) {
            var celda=(org.apache.poi.xssf.usermodel.XSSFCell)cell;
            var tipo=celda.getCTCell().getDomNode().getAttributes().getNamedItem("t");
            if(tipo==null||!"d".equals(tipo.getNodeValue()))continue;
            java.time.LocalDateTime fecha;
            try {
                String valor=celda.getCTCell().getV();
                fecha=valor.contains("T")?java.time.LocalDateTime.parse(valor,java.time.format.DateTimeFormatter.ISO_DATE_TIME):LocalDate.parse(valor).atStartOfDay();
                if(fecha.getYear()<1900||fecha.getYear()>9999)throw new IllegalArgumentException();
            }catch(RuntimeException e){throw new ReglaNegocioException(sheet.getSheetName()+", celda "+celda.getAddress()+": fecha ISO inválida. Use día/mes/año.");}
            tipo.setNodeValue("n");
            celda.setCellValue(fecha);
            if(!DateUtil.isCellDateFormatted(celda)) {
                if(estiloFecha==null){estiloFecha=wb.createCellStyle();estiloFecha.setDataFormat(wb.createDataFormat().getFormat("dd/mm/yyyy"));}
                celda.setCellStyle(estiloFecha);
            }
        }
    }
    private static BigDecimal opcional(String s){return s.isBlank()?null:decimal(s);}
    private static String texto(Row row,int c){if(row==null||row.getCell(c)==null)return "";var cell=row.getCell(c);if(cell.getCellType()==CellType.NUMERIC)return BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();return new DataFormatter(Locale.ROOT).formatCellValue(cell).trim();}
    private static LocalDate fecha(Row row,int c){var cell=row.getCell(c);if(cell!=null&&cell.getCellType()==CellType.NUMERIC&&DateUtil.isCellDateFormatted(cell))return cell.getLocalDateTimeCellValue().toLocalDate();String s=texto(row,c);return s.isBlank()?null:LocalDate.parse(s);}

    static Documento xml(byte[] bytes,String archivo,String ruc) {
        try {
            var f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);f.setXIncludeAware(false);f.setExpandEntityReferences(false);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);f.setFeature("http://xml.org/sax/features/external-general-entities",false);f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,"");f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
            Element root=f.newDocumentBuilder().parse(new ByteArrayInputStream(bytes)).getDocumentElement();
            if(!"Invoice".equals(root.getLocalName())||!INV.equals(root.getNamespaceURI())||!"2.1".equals(text(root,"b:UBLVersionID")))throw new ReglaNegocioException("Se admiten facturas y boletas UBL 2.1 (Invoice), no notas de crédito ni respuestas CDR.");
            String emisor=text(root,"a:AccountingSupplierParty/a:Party/a:PartyIdentification/b:ID");
            if(ruc==null||!ruc.equals(emisor))throw new ReglaNegocioException("El RUC emisor del XML no corresponde a JD configurado en el sistema.");
            Documento d=new Documento();d.archivo=archivo;d.origen="XML";d.xml=bytes;
            String tipo=text(root,"b:InvoiceTypeCode");d.tipo=switch(tipo){case "01"->"FACTURA";case "03"->"BOLETA";default->throw new ReglaNegocioException("Solo se admiten factura 01 y boleta 03.");};
            String[] id=text(root,"b:ID").split("-");if(id.length!=2)throw new ReglaNegocioException("Serie y número inválidos en el XML.");d.serie=id[0].toUpperCase(Locale.ROOT);d.numero=numero(id[1]);d.fecha=LocalDate.parse(text(root,"b:IssueDate"));d.moneda=text(root,"b:DocumentCurrencyCode");
            d.documento=text(root,"a:AccountingCustomerParty/a:Party/a:PartyIdentification/b:ID");d.cliente=text(root,"a:AccountingCustomerParty/a:Party/a:PartyLegalEntity/b:RegistrationName");
            d.base=dinero(text(root,"a:LegalMonetaryTotal/b:LineExtensionAmount"));d.total=dinero(text(root,"a:LegalMonetaryTotal/b:PayableAmount"));d.igv=BigDecimal.ZERO;
            if(!text(root,"a:LegalMonetaryTotal/b:PrepaidAmount").isBlank()&&decimal(text(root,"a:LegalMonetaryTotal/b:PrepaidAmount")).signum()!=0)throw new ReglaNegocioException("Este XML contiene anticipos. Requiere revisión antes de cargarlo.");
            validarMoneda(root,"a:LegalMonetaryTotal/b:LineExtensionAmount",d.moneda);validarMoneda(root,"a:LegalMonetaryTotal/b:PayableAmount",d.moneda);
            for(Element impuesto:children(root,"a:TaxTotal")) {
                validarMoneda(impuesto,"b:TaxAmount",d.moneda);
                d.igv=d.igv.add(dinero(text(impuesto,"b:TaxAmount")));
                for(Element st:children(impuesto,"a:TaxSubtotal"))if(!"1000".equals(text(st,"a:TaxCategory/a:TaxScheme/b:ID")))throw new ReglaNegocioException("Este XML contiene impuestos distintos del IGV; requiere revisión.");
            }
            for(Element linea:children(root,"a:InvoiceLine")) {
                validarMoneda(linea,"b:LineExtensionAmount",d.moneda);validarMoneda(linea,"a:Price/b:PriceAmount",d.moneda);
                if(children(linea,"a:TaxTotal").isEmpty())throw new ReglaNegocioException("Falta la información de IGV de una línea del XML.");
                int cantidad=decimal(text(linea,"b:InvoicedQuantity")).intValueExact();BigDecimal precio=decimal(text(linea,"a:Price/b:PriceAmount"));BigDecimal base=dinero(text(linea,"b:LineExtensionAmount"));
                if(cantidad<=0||precio.signum()<0||precio.stripTrailingZeros().scale()>6)throw new ReglaNegocioException("La cantidad debe ser entera positiva y el precio admitir hasta 6 decimales.");
                for(Element tax:children(linea,"a:TaxTotal"))for(Element st:children(tax,"a:TaxSubtotal")) {
                    if(!"10".equals(text(st,"a:TaxCategory/b:TaxExemptionReasonCode"))||decimal(text(st,"a:TaxCategory/b:Percent")).compareTo(new BigDecimal("18"))!=0)throw new ReglaNegocioException("Por ahora se importan operaciones gravadas con IGV 18 %, sin operaciones gratuitas ni exoneradas.");
                }
                BigDecimal bruto=precio.multiply(BigDecimal.valueOf(cantidad));
                BigDecimal descuento=bruto.signum()>0 && bruto.compareTo(base)>0 ? bruto.subtract(base).multiply(new BigDecimal("100")).divide(bruto,2,RoundingMode.HALF_UP) : BigDecimal.ZERO;
                d.lineas.add(new Linea(text(linea,"a:Item/b:Description"),cantidad,precio,descuento,base));
            }
            for(Element terms:children(root,"a:PaymentTerms")) {
                if("Detraccion".equals(text(terms,"b:ID"))) {
                    d.deduccion="DETRACCION";d.codigo=text(terms,"b:PaymentMeansID");d.porcentaje=decimal(text(terms,"b:PaymentPercent"));d.deposito=dinero(text(terms,"b:Amount"));
                    Element amount=child(terms,"b:Amount");if(amount==null||!"PEN".equals(amount.getAttribute("currencyID")))throw new ReglaNegocioException("El depósito de detracción del XML debe estar expresado en PEN.");
                }
                if("FormaPago".equals(text(terms,"b:ID")) && "Credito".equalsIgnoreCase(text(terms,"b:PaymentMeansID")) && !text(terms,"b:Amount").isBlank()) {
                    validarMoneda(terms,"b:Amount",d.moneda);d.creditoXml=dinero(text(terms,"b:Amount"));
                }
                if(text(terms,"b:PaymentMeansID").startsWith("Cuota")) {
                    validarMoneda(terms,"b:Amount",d.moneda);
                    d.cuotas.add(new com.bomerp.ventas.venta.entity.CuotaCredito(LocalDate.parse(text(terms,"b:PaymentDueDate")),dinero(text(terms,"b:Amount"))));
                }
                String fecha=text(terms,"b:PaymentDueDate");if(!fecha.isBlank()){LocalDate v=LocalDate.parse(fecha);if(d.vencimiento==null||v.isAfter(d.vencimiento))d.vencimiento=v;}
            }
            BigDecimal igvGlobal=d.base.multiply(new BigDecimal("0.18")).setScale(2,RoundingMode.HALF_UP);
            BigDecimal igvLineas=d.lineas.stream().map(l->l.base().multiply(new BigDecimal("0.18")).setScale(2,RoundingMode.HALF_UP)).reduce(BigDecimal.ZERO,BigDecimal::add);
            if(d.igv.compareTo(igvGlobal)!=0 && d.igv.compareTo(igvLineas)!=0)d.errores.add("El IGV del XML no coincide con una operación gravada al 18 %.");
            if(d.lineas.stream().map(Linea::base).reduce(BigDecimal.ZERO,BigDecimal::add).compareTo(d.base)!=0||d.base.add(d.igv).compareTo(d.total)!=0)d.errores.add("Los totales del XML no concuerdan con sus líneas e IGV. No se modificarán para forzar la carga.");
            return d;
        }catch(ReglaNegocioException e){throw e;}catch(Exception e){throw new ReglaNegocioException("XML no compatible o inválido (fechas, cantidades, estructura o seguridad). Use el archivo XML original del comprobante.");}
    }
    private static void validarMoneda(Element padre,String path,String moneda) {
        Element n=padre;for(String parte:path.split("/")){n=child(n,parte);if(n==null)throw new ReglaNegocioException("Falta un importe requerido en el XML: "+path);}
        if(!moneda.equals(n.getAttribute("currencyID")))throw new ReglaNegocioException("La moneda de un importe no coincide con la del comprobante.");
    }
    private static Element child(Element padre,String nombre){var lista=children(padre,nombre);if(lista.size()>1)throw new ReglaNegocioException("Campo ambiguo o repetido en el XML: "+nombre);return lista.isEmpty()?null:lista.getFirst();}
    private static List<Element> children(Element padre,String nombre){String[] p=nombre.split(":");String ns=p[0].equals("a")?CAC:CBC;List<Element> out=new ArrayList<>();for(Node n=padre.getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element e&&ns.equals(e.getNamespaceURI())&&p[1].equals(e.getLocalName()))out.add(e);return out;}
    static String text(Element padre,String path){Element node=padre;for(String parte:path.split("/")){node=child(node,parte);if(node==null)return "";}return node.getTextContent().trim();}
    static byte[] plantilla() {
        try(var recurso=LectorVentasAnteriores.class.getResourceAsStream("/importacion/plantilla-ventas-v2.xlsx")) {
            if(recurso==null)throw new IllegalStateException("No está disponible la plantilla de ventas.");
            return recurso.readAllBytes();
        }catch(IOException e){throw new IllegalStateException("No se pudo abrir la plantilla de ventas",e);}
    }
}
