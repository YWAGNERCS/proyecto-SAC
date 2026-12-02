-- SOLO DESARROLLO: reemplazo integral sin respaldo, solicitado por el usuario.
-- @datos_demo_60_meses.sql ROLLBACK|COMMIT
-- 2022-2026: una venta y una compra por mes. Documentos exclusivamente SIMULADOS.
whenever sqlerror exit failure rollback
set serveroutput on feedback off verify off linesize 220
alter session set current_schema=JDREFRIGERACION;
declare
  fin constant varchar2(10):=upper('&1');
  type ids is table of number index by binary_integer;
  cli ids; prod ids; cat ids; area ids; prov number; sede number; cliente_actual number;
  v number; comp number; pf number; detalle number; nc number; compra number; pago number;
  eq number; mant number; orden number; base number; total number; descuento number;
  precio number; cantidad number; producto number; devuelto number; deduccion number;
  cuota number; n number; fecha date; fcompra date; moneda varchar2(10); tipo varchar2(20);
  caso varchar2(150); serie varchar2(4); serie_nc varchar2(4); codigo varchar2(3);
  tipo_deduccion varchar2(12); tasa number; estado_pago varchar2(20); fpago varchar2(20);
  contador_f number:=0; contador_b number:=0; contador_fc number:=0; contador_bc number:=0;
  nombres sys.odcivarchar2list:=sys.odcivarchar2list('Equipo','Material','Servicio');
  productos sys.odcivarchar2list:=sys.odcivarchar2list(
    '[Demo] Aire acondicionado inverter 12000 BTU', '[Demo] Tuberia de cobre por metro',
    '[Demo] Instalacion y mano de obra', '[Demo] Mantenimiento preventivo',
    '[Demo] Obra de climatizacion - escenario construccion 4 %');
  procedure exigir(condicion boolean,mensaje varchar2) is
  begin if not condicion then raise_application_error(-20901,mensaje); end if; end;
  procedure cobrar(importe number,metodo varchar2,base_ret number default null) is
  begin
    insert into cobros(fecha_cobro,metodo_pago,moneda,monto_total,referencia,cliente_id,estado,registrado_por,notas)
      values(fecha,metodo,moneda,importe,'DEMO-'||to_char(fecha,'YYYYMM')||'-'||metodo,cliente_actual,
        'VIGENTE','demo','Carga historica ficticia; no representa pagos reales') returning id into pago;
    insert into detalle_cobro(monto,cobro_id,venta_id,base_retencion) values(importe,pago,v,base_ret);
  end;
begin
  exigir(fin in ('ROLLBACK','COMMIT'),'Indique ROLLBACK o COMMIT');
  exigir(sys_context('USERENV','CON_NAME')='FREEPDB1','Solo FREEPDB1 de desarrollo');
  exigir(sys_context('USERENV','CURRENT_SCHEMA')='JDREFRIGERACION','Esquema incorrecto');
  -- Se mantienen activas todas las restricciones y los triggers. Sin TRUNCATE ni DDL.
  update mantenimientos set orden_trabajo_id=null;
  update equipos_instalados set orden_trabajo_id=null,venta_id=null;
  update ordenes_trabajo set equipo_id=null,mantenimiento_id=null,venta_id=null,venta_facturada_id=null;
  update proformas set venta_id=null;
  update ventas set proforma_id=null,comprobante_id=null;
  update comprobantes set reemplaza_a_id=null;
  for t in (select column_value tabla from table(sys.odcivarchar2list(
    'RECORDATORIOS_SERVICIO','DEVOLUCIONES','ENVIOS_SUNAT','INTENTOS_CORREO','ENVIOS_CORREO',
    'LINEAS_NOTA_CREDITO','NOTAS_CREDITO','COMPROBANTES','CUOTAS_VENTA','DETALLE_COBRO','COBROS',
    'RESERVAS_AGENDA','MANTENIMIENTOS','MATERIALES_ORDEN','ORDENES_TRABAJO','EQUIPOS_INSTALADOS',
    'CONTRATOS_MANTENIMIENTO','DETALLE_VENTA','VENTAS','ITEMS_PROFORMA','PROFORMAS','PAGOS_PROVEEDOR',
    'DETALLE_COMPRA','COMPRAS','AJUSTES_INVENTARIO','SEDES_CLIENTE','PRODUCTOS','CATEGORIAS',
    'AREAS_PRODUCTO','CLIENTES','PROVEEDORES','HISTORIAL_CAMBIOS','VENTA_AUDITORIA','LOG_ERRORES',
    'SERIES_COMPROBANTE','CONFIGURACION_EMPRESA','TOPES_DESCUENTO'))) loop
    execute immediate 'DELETE FROM '||t.tabla;
  end loop;
  for i in 1..3 loop
    insert into categorias(nombre,descripcion) values('[Demo] '||nombres(i),'Catalogo ficticio de pruebas') returning id into cat(i);
    insert into areas_producto(nombre) values(case i when 1 then 'Climatizacion' when 2 then 'Refrigeracion' else 'Ventilacion' end) returning id into area(i);
  end loop;
  for i in 1..12 loop
    insert into clientes(tipo,nombreorazon_social,direccion,agente_retencion)
      values(case when i in (1,9,12) then 'PERSONA_NATURAL' else 'EMPRESA' end,
      '[Demo] Cliente escenario '||to_char(i,'FM00'),'Direccion ficticia - Lima',case when i=8 then true else false end)
      returning id into cli(i);
  end loop;
  insert into proveedores(tipo,nombre_o_razon_social,direccion)
    values('EMPRESA','[Demo] Proveedor historico','Direccion ficticia - Lima') returning id into prov;
  for i in 1..5 loop
    insert into productos(nombre,descripcion,sector,tipo_producto,area_id,categoria_id,costo_base,margen_porcentaje,
      moneda,stock_actual,stock_minimo,visible_en_catalogo,mantenimiento_preventivo,clasificacion_detraccion)
    values(productos(i),'Datos ficticios para escenarios de venta historicos',
      case i when 1 then 'CLIMATIZACION' when 2 then 'MATERIAL_SERVICIO' else 'SERVICIO' end,
      case i when 1 then 'EQUIPO' when 2 then 'MATERIAL' else 'SERVICIO' end,area(1),
      cat(case i when 1 then 1 when 2 then 2 else 3 end),
      case i when 1 then 1500 when 2 then 25 when 3 then 300 when 4 then 200 else 1500 end,20,
      'SOLES',case i when 2 then 0 else null end,case i when 2 then 5 else null end,true,
      case i when 1 then true else false end,
      case i when 3 then 'DEMAS_SERVICIOS' when 4 then 'MANTENIMIENTO_REPARACION' when 5 then 'CONSTRUCCION' else 'NO_SUJETO' end)
    returning id into prod(i);
  end loop;
  for anio in 2022..2026 loop
    for mes in 1..12 loop
      cliente_actual:=cli(mes);
      fecha:=add_months(date '2022-01-01',(anio-2022)*12+mes-1);
      -- Todas las fechas son historicas o del primer dia de diciembre de 2026.
      fcompra:=fecha; moneda:=case when mes=4 then 'DOLARES' else 'SOLES' end;
      producto:=case mes when 3 then 3 when 6 then 4 when 7 then 5 when 9 then 2 when 12 then 3 else 1 end;
      cantidad:=case when mes=9 then 4 else 1 end;
      precio:=case producto when 1 then 1800+(anio-2022)*125 when 2 then 40+(anio-2022)*5
        when 3 then 600+(anio-2022)*60 when 4 then 1000+(anio-2022)*100 else 2500+(anio-2022)*200 end;
      if mes=4 then precio:=500+(anio-2022)*35; end if;
      descuento:=case when mes=5 then 10 else 0 end;
      tipo:=case when mes in (2,3,6,7,8,11) then 'CREDITO' else 'CONTADO' end;
      caso:=case mes when 1 then 'Contado - equipo y cuatro mantenimientos incluidos'
        when 2 then 'Credito 30 dias - sin abonos' when 3 then 'Credito en tres cuotas - primera abonada'
        when 4 then 'Contado en dolares' when 5 then 'Equipo con descuento del 10 %'
        when 6 then 'Mantenimiento con detraccion del 12 % - neto pagado'
        when 7 then 'Construccion con detraccion del 4 % - pendiente'
        when 8 then 'Retencion del 3 % - pago y constancia simulados'
        when 9 then 'Devolucion parcial de un material'
        when 10 then 'Anulacion total y reembolso realizado'
        when 11 then 'Proforma convertida - credito con abono parcial'
        else 'Servicio de mano de obra al contado' end;
      tipo_deduccion:=case when mes in (6,7) then 'DETRACCION' when mes=8 then 'RETENCION' else 'NINGUNA' end;
      tasa:=case mes when 6 then 12 when 7 then 4 when 8 then 3 else 0 end;
      codigo:=case mes when 6 then '020' when 7 then '030' end;
      base:=round(cantidad*precio*(1-descuento/100),2); total:=base+round(base*.18,2);
      deduccion:=round(total*tasa/100,2); devuelto:=0; pf:=null;
      if mes=11 then
        insert into proformas(estado,fecha_emision,fecha_vencimiento,moneda,cliente_id,tipo_cambio,enviado_correo,enviado_whatsapp,condiciones_pago)
          values('CONVERTIDA',fecha-5,fecha+10,moneda,cli(mes),3.75,false,false,'Credito a 30 dias con abono parcial. DEMO') returning id into pf;
        insert into items_proforma(cantidad,precio_unitario,proforma_id,producto_id,descuento_porcentaje,precio_catalogo)
          values(cantidad,precio,pf,prod(producto),descuento,precio);
      end if;
      estado_pago:=case when tipo='CONTADO' or mes=8 then 'PAGADO' else 'PENDIENTE' end;
      insert into ventas(fecha_venta,moneda,tipo_cambio,tipo_pago,dias_credito,fecha_limite_pago,estado_pago,estado,
        cliente_id,proforma_id,vendedor_nombre,tipo_deduccion,porcentaje_deduccion,monto_deduccion,
        codigo_detraccion,monto_detraccion_soles,credito_devoluciones,devuelta_totalmente)
      values(fecha,moneda,3.75,tipo,case when tipo='CREDITO' then case when mes=3 then 90 else 30 end end,
        case when tipo='CREDITO' then fecha+case when mes=3 then 90 else 30 end end,estado_pago,'REGISTRADA',
        cli(mes),pf,'demo',tipo_deduccion,tasa,deduccion,codigo,case when mes in (6,7) then deduccion end,0,false) returning id into v;
      insert into detalle_venta(cantidad,precio_unitario,producto_id,venta_id,descuento_porcentaje,costo_unitario,descripcion,precio_catalogo)
        values(cantidad,precio,prod(producto),v,descuento,round(precio*.7,2),productos(producto),precio) returning id into detalle;
      if pf is not null then update proformas set venta_id=v where id=pf; end if;
      -- Una compra mensual de material permite comparar compras/ventas en cada cierre.
      insert into compras(fecha_compra,moneda,numero_factura,total,proveedor_id,tipo_pago,estado_pago,registrado_por,subtotal,igv)
        values(fcompra,'SOLES','DEMO-'||to_char(fecha,'YYYYMM'),295,prov,'CONTADO','PAGADA','demo',250,45) returning id into compra;
      insert into detalle_compra(cantidad,precio_unitario_compra,compra_id,producto_id) values(10,29.5,compra,prod(2));
      insert into pagos_proveedor(compra_id,fecha_pago,monto,metodo,numero_operacion,observacion,estado,registrado_por,fecha_registro)
        values(compra,fcompra,295,'TRANSFERENCIA','DEMO-'||to_char(fecha,'YYYYMM'),'Pago ficticio','VIGENTE','demo',cast(fcompra as timestamp));
      update productos set stock_actual=stock_actual+10,ultimo_costo_compra=25,fecha_ultima_compra=fcompra where id=prod(2);
      if producto=2 then update productos set stock_actual=stock_actual-cantidad where id=prod(2); end if;
      if tipo='CONTADO' then cobrar(total,'TRANSFERENCIA');
      elsif mes=3 then
        cuota:=round(total/3,2);
        for q in 0..2 loop
          insert into cuotas_venta(venta_id,numero,vencimiento,monto) values(v,q,fecha+(q+1)*30,case when q=2 then total-2*cuota else cuota end);
        end loop;
        cobrar(cuota,'TRANSFERENCIA');
      elsif mes=6 then cobrar(total-deduccion,'TRANSFERENCIA');
      elsif mes=8 then cobrar(total-deduccion,'TRANSFERENCIA'); cobrar(deduccion,'RETENCION',total);
      elsif mes=11 then cobrar(round(total*.4,2),'TRANSFERENCIA'); end if;
      serie:=case when mes in (1,9,12) then 'B001' else 'F001' end;
      if serie='B001' then contador_b:=contador_b+1;n:=contador_b; else contador_f:=contador_f+1;n:=contador_f;end if;
      insert into comprobantes(estado_sunat,fecha_emision,numero,serie,tipo,total,venta_id,sunat_codigo,sunat_mensaje,
        sunat_intentos,receptor_tipo_doc,receptor_nombre,receptor_direccion,reemplazado,ambiente_emision,
        cuenta_detracciones_emision,medio_pago_detraccion)
      values('ACEPTADO',fecha,lpad(n,8,'0'),serie,case serie when 'B001' then 'BOLETA' else 'FACTURA' end,total,v,
        0,'SIMULADO: '||caso||'. Sin envio ni validez tributaria.',0,
        case serie when 'B001' then '1' else '6' end,'[Demo] Cliente escenario '||to_char(mes,'FM00'),
        'Direccion ficticia - Lima',false,'SIMULADO',case when mes in (6,7) then 'DEMO-NO-USAR' end,
        case when mes in (6,7) then '001' end) returning id into comp;
      update ventas set comprobante_id=comp where id=v;
      if mes in (9,10) then
        serie_nc:=case mes when 9 then 'BC01' else 'FC01' end;
        if mes=9 then contador_bc:=contador_bc+1;n:=contador_bc;devuelto:=precio+round(precio*.18,2);
        else contador_fc:=contador_fc+1;n:=contador_fc;devuelto:=total; end if;
        insert into notas_credito(estado_sunat,fecha_emision,motivo,numero,serie,total,comprobante_id,sunat_codigo,
          sunat_mensaje,sunat_intentos,ambiente_emision,codigo_motivo,registrado_por)
          values('ACEPTADO',fecha+1,'DEMO: '||caso,lpad(n,8,'0'),serie_nc,devuelto,comp,0,
            'SIMULADO: sin envio ni validez tributaria',0,'SIMULADO',case mes when 9 then '07' else '01' end,'demo') returning id into nc;
        if mes=9 then
          insert into lineas_nota_credito(nota_id,orden,detalle_venta_id,descripcion,unidad_medida,cantidad,base,reingresar_stock)
            values(nc,0,detalle,productos(2),'NIU',1,precio,true);
          update productos set stock_actual=stock_actual+1 where id=prod(2);
          update ventas set credito_devoluciones=devuelto where id=v;
        else
          update ventas set estado='ANULADA',fecha_anulacion=fecha+1,anulado_por='demo',motivo_anulacion='DEMO: cancelacion total solicitada por cliente' where id=v;
        end if;
        insert into devoluciones(venta_id,cliente_id,moneda,monto,estado,fecha_anulacion,fecha_devolucion,metodo_pago,referencia,notas)
          values(v,cli(mes),moneda,devuelto,case when mes=10 or mod(anio,2)=0 then 'DEVUELTA' else 'PENDIENTE' end,
            fecha+1,case when mes=10 or mod(anio,2)=0 then fecha+2 end,
            case when mes=10 or mod(anio,2)=0 then 'TRANSFERENCIA' end,'DEMO-REEMBOLSO-'||anio||'-'||mes,'Reembolso ficticio de prueba');
      end if;
      if mes=1 then
        insert into sedes_cliente(cliente_id,nombre,direccion) values(cli(mes),'Sede demostracion '||anio,'Direccion ficticia - Lima') returning id into sede;
        insert into equipos_instalados(cliente_id,sede_id,producto_id,numero_serie,ubicacion,fecha_instalacion,meses_garantia,estado,venta_id,notas)
          values(cli(mes),sede,prod(1),'DEMO-'||anio,'Sala de pruebas',fecha,12,'ACTIVO',v,'DEMO: cuatro mantenimientos incluidos') returning id into eq;
        for visita in 1..4 loop
          insert into mantenimientos(cliente_id,venta_id,equipo_id,fecha_programada,fecha_realizada,estado,alerta_enviada,tecnico,notas)
            values(cli(mes),v,eq,add_months(fecha,visita*3),
              case when add_months(fecha,visita*3)<=date '2026-12-01' then add_months(fecha,visita*3) end,
              case when add_months(fecha,visita*3)<=date '2026-12-01' then 'REALIZADO' else 'PENDIENTE' end,
              true,'Tecnico Demo','DEMO: visita incluida sin cobro adicional; avisos omitidos') returning id into mant;
          insert into ordenes_trabajo(tipo,estado,cliente_id,sede_id,venta_id,equipo_id,mantenimiento_id,fecha_programada,
            tecnico,descripcion,fecha_realizada,trabajo_realizado,recibido_por,registrado_por,cerrado_por,condicion_cobro,motivo_cobertura)
          values('MANTENIMIENTO',case when add_months(fecha,visita*3)<=date '2026-12-01' then 'REALIZADA' else 'PROGRAMADA' end,
            cli(mes),sede,v,eq,mant,add_months(fecha,visita*3),'Tecnico Demo','DEMO: mantenimiento incluido de equipo',
            case when add_months(fecha,visita*3)<=date '2026-12-01' then add_months(fecha,visita*3) end,
            case when add_months(fecha,visita*3)<=date '2026-12-01' then 'DEMO: limpieza y revision' end,
            case when add_months(fecha,visita*3)<=date '2026-12-01' then 'Responsable Demo' end,'demo',
            case when add_months(fecha,visita*3)<=date '2026-12-01' then 'demo' end,'INCLUIDO','DEMO: incluido en venta original') returning id into orden;
          update mantenimientos set orden_trabajo_id=orden where id=mant;
        end loop;
      end if;
      dbms_output.put_line(to_char(fecha,'YYYY-MM')||' | Venta #'||v||' | '||moneda||' '||total||' | '||caso);
    end loop;
  end loop;
  insert into series_comprobante(serie,ultimo_numero) values('F001',contador_f);
  insert into series_comprobante(serie,ultimo_numero) values('B001',contador_b);
  insert into series_comprobante(serie,ultimo_numero) values('FC01',contador_fc);
  insert into series_comprobante(serie,ultimo_numero) values('BC01',contador_bc);
  -- Los rastros anteriores se eliminaron; la auditoria nueva corresponde solo a esta carga.
  select count(*) into n from ventas; exigir(n=60,'Se requieren exactamente 60 ventas');
  select count(*) into n from (select trunc(fecha_venta,'MM') mes from ventas group by trunc(fecha_venta,'MM') having count(*)=1);
  exigir(n=60,'Debe existir exactamente una venta en cada uno de los 60 meses');
  select count(*) into n from comprobantes where ambiente_emision<>'SIMULADO' or sunat_intentos<>0;
  exigir(n=0,'Ningun comprobante debe haberse enviado');
  select count(*) into n from envios_correo; exigir(n=0,'No se deben generar correos');
  select count(*) into n from productos where stock_actual<0; exigir(n=0,'Stock negativo');
  select stock_actual into n from productos where id=prod(2); exigir(n=585,'Stock esperado de material: 585');
  select count(*) into n from mantenimientos m join ordenes_trabajo o on o.id=m.orden_trabajo_id
    where o.mantenimiento_id<>m.id or o.fecha_programada<>m.fecha_programada or o.venta_id<>m.venta_id;
  exigir(n=0,'Fechas o vinculos de mantenimiento incoherentes');
  select count(*) into n from cuotas_venta; exigir(n=15,'Se requieren 5 planes de 3 cuotas');
  select count(*) into n from compras; exigir(n=60,'Se requieren 60 compras de contraste');
  select count(*) into n from compras where estado_pago not in ('PAGADA','PENDIENTE');
  exigir(n=0,'Estado de pago de compra no compatible con Compra.EstadoPago');
  dbms_output.put_line('VALIDADO: 60 meses, 60 ventas, 60 compras, 10 notas, 20 visitas; sin envios externos.');
  if fin='COMMIT' then commit; else rollback; end if;
  dbms_output.put_line('CARGA 60 MESES: '||fin||' FINALIZADO');
exception when others then rollback; raise;
end;
/
exit
