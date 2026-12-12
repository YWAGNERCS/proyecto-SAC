package com.bomerp.cobranza.recordatorio;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Collection;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RecordatorioCobranzaRepository extends JpaRepository<RecordatorioCobranza,String> {
    List<RecordatorioCobranza> findTop10ByVentaIdOrderByCreadoEnDesc(Long ventaId);
    @Query("""
        select r from RecordatorioCobranza r where r.ventaId in :ids and not exists (
          select otro.id from RecordatorioCobranza otro where otro.ventaId=r.ventaId and otro.canal=r.canal
          and (otro.creadoEn>r.creadoEn or (otro.creadoEn=r.creadoEn and otro.id>r.id)))
        order by r.creadoEn desc
        """)
    List<RecordatorioCobranza> ultimosPorCanal(@Param("ids") Collection<Long> ids);
}
