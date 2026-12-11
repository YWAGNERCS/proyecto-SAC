package com.bomerp.importacion.ventas;

import com.bomerp.catalogo.ClaveCatalogo;
import com.bomerp.config.ReglaNegocioException;
import org.apache.poi.ss.usermodel.*;
import java.math.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static com.bomerp.importacion.ventas.LectorVentasAnteriores.*;

/** Plantilla por pasos: los datos del cliente se escriben una sola vez por venta. */
final class LectorVentasSeparadas {
    static final String[] VENTAS={"Comprobante","Fecha de venta","RUC o DNI","Cliente","Moneda","Total con IGV","Vence el (si debe)","Cambio a soles (solo USD)"};
    static final String[] PRODUCTOS={"Comprobante","Producto o servicio","Cantidad","Precio por unidad sin IGV","Descuento % (opcional)"};
    static final String[] PAGOS={"Comprobante","Fecha del pago","Importe recibido por JD","Medio de pago"};
    static final String[] DEDUCCIONES={"Comprobante","Tipo","Porcentaje","Importe descontado","Depósito en soles","Código SUNAT"};
    static List<Documento> leer(Workbook wb,String archivo) {
        Map<String,Documento> docs=new LinkedHashMap<>();
        for(Row row:filas(wb,"1 Ventas",VENTAS,true)) {
            try {
                String k=clave(texto(row,0));if(docs.containsKey(k))throw new ReglaNegocioException("Este comprobante ya está en otra fila de 1 Ventas. Sus productos van en 2 Productos.");
                Documento d=new Documento();d.archivo=archivo;d.origen="EXCEL";d.serie=k.substring(0,4);d.numero=k.substring(5);d.tipo=k.startsWith("F")?"FACTURA":"BOLETA";
                d.fecha=fecha(row,1);d.documento=texto(row,2);d.cliente=texto(row,3);d.moneda=switch(ClaveCatalogo.normalizar(texto(row,4))) {case "SOLES","PEN"->"PEN";case "DOLARES","USD"->"USD";default->texto(row,4);};
                d.total=dinero(texto(row,5));d.vencimiento=fecha(row,6);d.cambio=texto(row,7).isBlank()?null:decimal(texto(row,7));d.cobrado=BigDecimal.ZERO;
                docs.put(k,d);
            }catch(RuntimeException e){throw error("1 Ventas",row,e);}
        }
        for(Row row:filas(wb,"2 Productos",PRODUCTOS,true)) {
            try {
                Documento d=venta(docs,row);int q=decimal(texto(row,2)).intValueExact();BigDecimal p=decimal(texto(row,3));BigDecimal desc=porcentaje(row,4);
                if(q<=0||p.signum()<0||p.stripTrailingZeros().scale()>6||desc.signum()<0||desc.compareTo(new BigDecimal("100"))>0)throw new ReglaNegocioException("Revise cantidad, precio sin IGV y descuento (0 a 100).");
                BigDecimal base=p.multiply(BigDecimal.valueOf(q)).multiply(BigDecimal.ONE.subtract(desc.movePointLeft(2))).setScale(2,RoundingMode.HALF_UP);
                d.lineas.add(new Linea(texto(row,1),q,p,desc,base));
            }catch(RuntimeException e){throw error("2 Productos",row,e);}
        }
        for(Row row:filas(wb,"3 Pagos",PAGOS,false)) {
            try {
                Documento d=venta(docs,row);BigDecimal importe=dinero(texto(row,2));if(importe.signum()<=0)throw new ReglaNegocioException("Anote solo pagos mayores que cero. Si no hubo pago, deje la hoja vacía.");
                d.pagos.add(new Pago(fecha(row,1),importe,medio(texto(row,3))));d.cobrado=d.cobrado.add(importe);
            }catch(RuntimeException e){throw error("3 Pagos",row,e);}
        }
        Set<String> deducidas=new HashSet<>();
        for(Row row:filas(wb,"4 Deducciones",DEDUCCIONES,false)) {
            try {
                Documento d=venta(docs,row);if(!deducidas.add(d.clave()))throw new ReglaNegocioException("Anote la deducción una sola vez por comprobante.");
                d.deduccion=ClaveCatalogo.normalizar(texto(row,1));d.porcentaje=porcentaje(row,2);d.montoDeduccion=dinero(texto(row,3));d.deposito=texto(row,4).isBlank()?null:dinero(texto(row,4));
                String c=texto(row,5);d.codigo=c.matches("[0-9]{1,3}")?"%03d".formatted(Integer.parseInt(c)):c;
            }catch(RuntimeException e){throw error("4 Deducciones",row,e);}
        }
        for(Documento d:docs.values()) {
            if(d.pagos.size()==1){d.fechaCobro=d.pagos.getFirst().fecha();d.medio=d.pagos.getFirst().medio();}
            d.base=d.lineas.stream().map(Linea::base).reduce(BigDecimal.ZERO,BigDecimal::add);d.igv=d.base.multiply(new BigDecimal("0.18")).setScale(2,RoundingMode.HALF_UP);
            if(d.lineas.isEmpty())d.errores.add("Agregue los productos de "+d.clave()+" en 2 Productos.");
            if(d.base.add(d.igv).compareTo(d.total)!=0)d.errores.add("El total de 1 Ventas no coincide con los precios sin IGV de 2 Productos más IGV 18 %.");
        }
        if(docs.isEmpty())throw new ReglaNegocioException("La hoja 1 Ventas está vacía. Ingrese sus ventas desde la fila 8. El ejemplo de Inicio no se importa.");
        return List.copyOf(docs.values());
    }
    private static Documento venta(Map<String,Documento> docs,Row row){String k=clave(texto(row,0));Documento d=docs.get(k);if(d==null)throw new ReglaNegocioException("Primero registre "+k+" en 1 Ventas. Use el mismo comprobante en todas las hojas.");return d;}
    private static String clave(String s){String k=s.replaceAll("\\s+","").toUpperCase(Locale.ROOT);if(!k.matches("[FB][A-Z0-9]{3}-[0-9]{1,8}"))throw new ReglaNegocioException("Escriba el comprobante completo, por ejemplo F001-123 o B001-25.");return k.substring(0,4)+"-"+numero(k.substring(5));}
    private static List<Row> filas(Workbook wb,String nombre,String[] headers,boolean obligatoria) {
        Sheet s=wb.getSheet(nombre);if(s==null){if(obligatoria)throw new ReglaNegocioException("Falta la hoja "+nombre+". Descargue la plantilla nueva.");return List.of();}
        for(int c=0;c<headers.length;c++)if(!headers[c].equals(texto(s.getRow(6),c)))throw new ReglaNegocioException("No cambie el encabezado «"+headers[c]+"» de "+nombre+" (fila 7).");
        if(s.getLastRowNum()>1006)throw new ReglaNegocioException(nombre+": use como máximo 1000 filas, empezando en la fila 8.");
        List<Row> result=new ArrayList<>();
        for(int i=7;i<=s.getLastRowNum();i++) {
            Row r=s.getRow(i);if(r==null)continue;boolean datos=false;
            for(int c=0;c<Math.max(r.getLastCellNum(),headers.length+1);c++) {
                Cell cell=r.getCell(c);if(cell==null)continue;
                if(cell.getCellType()==CellType.FORMULA||cell.getCellType()==CellType.ERROR)throw error(nombre,r,new ReglaNegocioException("Pegue valores, sin fórmulas ni errores de Excel."));
                if(!new DataFormatter(Locale.ROOT).formatCellValue(cell).isBlank()){datos=true;if(c<1||c>headers.length)throw error(nombre,r,new ReglaNegocioException("Hay datos fuera de las columnas de la tabla."));}
            }
            if(datos)result.add(r);
        }
        return result;
    }
    private static String texto(Row r,int i){if(r==null||r.getCell(i+1)==null)return "";Cell c=r.getCell(i+1);return c.getCellType()==CellType.NUMERIC?BigDecimal.valueOf(c.getNumericCellValue()).stripTrailingZeros().toPlainString():new DataFormatter(Locale.ROOT).formatCellValue(c).trim();}
    private static BigDecimal porcentaje(Row row,int i) {
        String valor=texto(row,i);if(valor.isBlank())return BigDecimal.ZERO;
        Cell c=row.getCell(i+1);
        if(c!=null&&c.getCellType()==CellType.NUMERIC&&c.getCellStyle().getDataFormatString().contains("%"))return BigDecimal.valueOf(c.getNumericCellValue()).movePointRight(2);
        return decimal(valor.endsWith("%")?valor.substring(0,valor.length()-1):valor);
    }
    private static LocalDate fecha(Row row,int i){Cell c=row.getCell(i+1);if(c!=null&&c.getCellType()==CellType.NUMERIC&&DateUtil.isCellDateFormatted(c))return c.getLocalDateTimeCellValue().toLocalDate();String s=texto(row,i);if(s.isBlank())return null;try{return LocalDate.parse(s);}catch(Exception e){try{return LocalDate.parse(s,DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(java.time.format.ResolverStyle.STRICT));}catch(Exception x){throw new ReglaNegocioException("Fecha inválida. Use día/mes/año, por ejemplo 10/11/2026.");}}}
    private static String medio(String s){return ClaveCatalogo.normalizar(s).replace("/","_").replace(" ","_");}
    private static ReglaNegocioException error(String hoja,Row r,RuntimeException e){return new ReglaNegocioException(hoja+", fila "+(r.getRowNum()+1)+": "+(e instanceof ArithmeticException?"La cantidad debe ser un número entero.":e.getMessage()));}
}
