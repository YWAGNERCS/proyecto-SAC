package com.bomerp.catalogo.importacion;

import com.bomerp.catalogo.producto.entity.Producto;
import com.bomerp.catalogo.producto.repository.ProductoRepository;
import com.bomerp.catalogo.categoria.entity.Categoria;
import com.bomerp.catalogo.categoria.repository.CategoriaRepository;
import com.bomerp.catalogo.area.AreaProducto;
import com.bomerp.catalogo.area.AreaProductoRepository;
import com.bomerp.config.ReglaNegocioException;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.util.*;

/** Altas del catálogo. La revisión no escribe; confirmar relee y valida el mismo archivo. */
@Service
public class ImportacionCatalogoService {
    private static final String[] CABECERAS = {"Nombre", "Categoría", "Tipo", "Área", "Moneda", "Precio de venta sin IGV"};
    private final ProductoRepository productos;
    private final CategoriaRepository categorias;
    private final AreaProductoRepository areas;

    public ImportacionCatalogoService(ProductoRepository productos, CategoriaRepository categorias, AreaProductoRepository areas) {
        this.productos = productos; this.categorias = categorias; this.areas = areas;
    }
    public record Fila(int fila, String nombre, String categoria, String tipo, String area, String moneda,
                       BigDecimal precio, BigDecimal costo, List<String> errores) {}
    public record Revision(String huella, List<Fila> filas, List<String> categoriasNuevas,
                           List<String> areasNuevas, int costosPendientes, boolean valida) {}
    public record Resultado(int creados) {}

    static String clave(String texto) {
        return com.bomerp.catalogo.ClaveCatalogo.normalizar(texto);
    }
    private byte[] leer(MultipartFile archivo) {
        if (archivo == null || archivo.isEmpty() || archivo.getSize() > 5 * 1024 * 1024)
            throw new ReglaNegocioException("Seleccione un Excel .xlsx de hasta 5 MB.");
        String nombre = Optional.ofNullable(archivo.getOriginalFilename()).orElse("").toLowerCase(Locale.ROOT);
        if (!nombre.endsWith(".xlsx")) throw new ReglaNegocioException("Guarde el archivo como Excel .xlsx usando la plantilla.");
        try { return archivo.getBytes(); }
        catch (IOException e) { throw new ReglaNegocioException("No se pudo leer el archivo."); }
    }
    @Transactional(readOnly = true)
    public Revision revisar(MultipartFile archivo) { return revisar(leer(archivo)); }

    private Revision revisar(byte[] bytes) {
        Set<String> existentes = new HashSet<>();
        productos.findAll().forEach(p -> existentes.add(clave(p.getNombre())));
        var cats = indiceCategorias(); var ars = indiceAreas();
        Set<String> repetidos = new HashSet<>();
        Map<String,String> nuevasCats = new LinkedHashMap<>(), nuevasAreas = new LinkedHashMap<>();
        List<Fila> filas = new ArrayList<>();
        try (var libro = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            if (libro.isMacroEnabled()) throw new ReglaNegocioException("Use la plantilla .xlsx sin macros.");
            Sheet hoja = libro.getSheet("Catalogo");
            if (hoja == null && (libro.getSheet("1 Ventas")!=null || libro.getSheet("Ventas")!=null))
                throw new ReglaNegocioException("Este Excel contiene ventas. Cárguelo en Comercial > Ventas > Importar ventas anteriores. Para cargar productos, descargue la plantilla del catálogo en esta pantalla.");
            if (hoja == null) throw new ReglaNegocioException("Falta la hoja Catalogo. Descargue la plantilla.");
            if (hoja.getLastRowNum() > 1000) throw new ReglaNegocioException("Importe como máximo 1000 filas por archivo.");
            Row cabecera = hoja.getRow(0);
            for (int c=0; c<CABECERAS.length; c++)
                if (!clave(texto(cabecera, c)).equals(clave(CABECERAS[c])))
                    throw new ReglaNegocioException("La columna " + (c+1) + " debe llamarse «" + CABECERAS[c] + "». Use la plantilla.");
            if (!texto(cabecera,6).isBlank() && !clave(texto(cabecera,6)).equals("COSTO SIN IGV (OPCIONAL)"))
                throw new ReglaNegocioException("No cambie las columnas de la plantilla.");
            for(int c=7;c<cabecera.getLastCellNum();c++)if(!texto(cabecera,c).isBlank())
                throw new ReglaNegocioException("No cambie las columnas de la plantilla.");
            for (int r=1; r<=hoja.getLastRowNum(); r++) {
                Row row=hoja.getRow(r);
                if (row == null || java.util.stream.IntStream.range(0, Math.max(7,row.getLastCellNum()))
                        .allMatch(c -> texto(row,c).isBlank())) continue;
                List<String> errores = new ArrayList<>();
                String nombre=texto(row,0), categoria=texto(row,1), tipo=clave(texto(row,2)), area=texto(row,3), moneda=clave(texto(row,4));
                for (int c=0;c<row.getLastCellNum();c++) {
                    Cell cell=row.getCell(c);
                    if (cell != null && (cell.getCellType()==CellType.FORMULA || cell.getCellType()==CellType.ERROR)) errores.add("Pegue valores, sin fórmulas ni errores de Excel.");
                    if (c>6 && !texto(row,c).isBlank()) errores.add("Hay datos fuera de las columnas de la plantilla.");
                }
                validarTexto(nombre,150,"Nombre",errores); validarTexto(categoria,80,"Categoría",errores); validarTexto(area,80,"Área",errores);
                if (!Set.of("EQUIPO","MATERIAL","SERVICIO").contains(tipo)) errores.add("Tipo: use EQUIPO, MATERIAL o SERVICIO.");
                if (!Set.of("PEN","USD").contains(moneda)) errores.add("Moneda: use PEN o USD.");
                BigDecimal precio=importe(row,5,false,errores), costo=importe(row,6,true,errores);
                if (existentes.contains(clave(nombre))) errores.add("Ya existe un producto con este nombre. No se modificará.");
                if (!repetidos.add(clave(nombre))) errores.add("Nombre repetido dentro del archivo.");
                if (cats.containsKey(clave(categoria)) && cats.get(clave(categoria))==null) errores.add("Hay categorías repetidas con este nombre en el sistema; unifíquelas primero.");
                if (ars.containsKey(clave(area)) && ars.get(clave(area))==null) errores.add("Hay áreas repetidas con este nombre en el sistema; unifíquelas primero.");
                if (!cats.containsKey(clave(categoria)) && !categoria.isBlank()) nuevasCats.putIfAbsent(clave(categoria),categoria);
                if (!ars.containsKey(clave(area)) && !area.isBlank()) nuevasAreas.putIfAbsent(clave(area),area);
                filas.add(new Fila(r+1,nombre,categoria,tipo,area,moneda,precio,costo,List.copyOf(new LinkedHashSet<>(errores))));
            }
            if (filas.isEmpty()) throw new ReglaNegocioException("La hoja Catalogo está vacía. Ingrese sus productos desde la fila 2.");
            return new Revision(huella(bytes),filas,List.copyOf(nuevasCats.values()),List.copyOf(nuevasAreas.values()),
                    (int)filas.stream().filter(f->f.costo()==null).count(),filas.stream().allMatch(f->f.errores().isEmpty()));
        } catch (ReglaNegocioException e) { throw e; }
        catch (Exception e) { throw new ReglaNegocioException("No se pudo leer el Excel. Use una copia de la plantilla, sin contraseña."); }
    }
    @Transactional
    public Resultado confirmar(MultipartFile archivo, String huellaRevisada) {
        byte[] bytes=leer(archivo);
        if (!huella(bytes).equals(huellaRevisada)) throw new ReglaNegocioException("El archivo cambió. Vuelva a revisarlo antes de importar.");
        Revision revision=revisar(bytes);
        if (!revision.valida()) throw new ReglaNegocioException("El archivo tiene errores o productos que ya existen. Vuelva a revisarlo; no se guardó ningún producto.");
        var cats=indiceCategorias(); var ars=indiceAreas();
        for (Fila f:revision.filas()) {
            Categoria categoria=cats.get(clave(f.categoria()));
            if (categoria==null) { categoria=new Categoria(f.categoria(),null); categoria.setClaveImportacion(com.bomerp.catalogo.ClaveCatalogo.hash(f.categoria())); categoria=categorias.save(categoria); cats.put(clave(f.categoria()),categoria); }
            AreaProducto area=ars.get(clave(f.area()));
            if (area==null) { area=new AreaProducto();area.setNombre(f.area());area.setClaveImportacion(com.bomerp.catalogo.ClaveCatalogo.hash(f.area()));area=areas.save(area);ars.put(clave(f.area()),area); }
            Producto p=new Producto();p.setNombre(f.nombre());p.setClaveImportacion(com.bomerp.catalogo.ClaveCatalogo.hash(f.nombre()));p.setCategoria(categoria);p.setArea(area);
            p.setTipoProducto(Producto.TipoProducto.valueOf(f.tipo()));
            p.setSector(switch(p.getTipoProducto()) {case EQUIPO->Producto.Sector.VENTILACION_FORZADA;case MATERIAL->Producto.Sector.MATERIAL_SERVICIO;case SERVICIO->Producto.Sector.SERVICIO;});
            p.setMoneda(f.moneda().equals("USD")?Producto.Moneda.DOLARES:Producto.Moneda.SOLES);
            p.setPrecioVentaFijo(f.precio());p.setCostoBase(f.costo()==null?BigDecimal.ZERO:f.costo());p.setCostoPendiente(f.costo()==null);
            p.setMargenPorcentaje(BigDecimal.ZERO);p.setStockActual(0);p.setStockMinimo(0);p.setMantenimientoPreventivo(false);
            productos.save(p);
        }
        productos.flush();
        com.bomerp.seguridad.acceso.DetalleHistorial.anotar("Importación de catálogo: " + revision.filas().size() + " productos nuevos desde Excel.");
        return new Resultado(revision.filas().size());
    }
    private Map<String,Categoria> indiceCategorias() {
        Map<String,Categoria> mapa=new HashMap<>();categorias.findAll().forEach(c->{String k=clave(c.getNombre());mapa.put(k,mapa.containsKey(k)?null:c);});return mapa;
    }
    private Map<String,AreaProducto> indiceAreas() {
        Map<String,AreaProducto> mapa=new HashMap<>();areas.findAll().forEach(a->{String k=clave(a.getNombre());mapa.put(k,mapa.containsKey(k)?null:a);});return mapa;
    }
    private static String huella(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (Exception e) {throw new IllegalStateException(e);}
    }
    private static String texto(Row row,int c) {
        if(row==null || row.getCell(c)==null) return "";
        return new DataFormatter(Locale.ROOT).formatCellValue(row.getCell(c)).replace('\u00a0', ' ').trim().replaceAll("\\s+"," ");
    }
    private static void validarTexto(String v,int max,String campo,List<String> errores) {
        if(v.isBlank()||v.length()>max) errores.add(campo+": obligatorio, máximo "+max+" caracteres.");
    }
    private static BigDecimal importe(Row row,int c,boolean opcional,List<String> errores) {
        String v=texto(row,c); if(opcional && v.isBlank()) return null;
        try {
            Cell cell=row.getCell(c);
            if (cell != null && cell.getCellType()==CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) throw new IllegalArgumentException();
            BigDecimal n=cell!=null && cell.getCellType()==CellType.NUMERIC
                    ? BigDecimal.valueOf(cell.getNumericCellValue()) : new BigDecimal(v.replace(',','.'));
            if(n.signum()<0 || n.stripTrailingZeros().scale()>2 || n.compareTo(new BigDecimal("9999999999.99"))>0) throw new IllegalArgumentException();
            return n.setScale(2);
        } catch(Exception e) {errores.add((c==5?"Precio":"Costo")+": use un número positivo o cero, con hasta 2 decimales y sin separador de miles.");return null;}
    }

    /** Plantilla con columnas de carga, instrucciones y ejemplos que no se importan. */
    public byte[] plantilla() {
        try(var recurso=getClass().getResourceAsStream("/importacion/plantilla-catalogo.xlsx")) {
            if(recurso==null)throw new IllegalStateException("No está disponible la plantilla del catálogo.");
            return recurso.readAllBytes();
        }catch(IOException e){throw new IllegalStateException("No se pudo abrir la plantilla del catálogo",e);}
    }
}
