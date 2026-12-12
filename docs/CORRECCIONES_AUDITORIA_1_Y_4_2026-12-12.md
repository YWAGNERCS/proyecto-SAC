# Correcciones de los puntos 1 y 4 · 12/12/2026

El usuario solicitó corregir la restauración y las dependencias Java. En el
informe original corresponden a A02 y A01, respectivamente. No se ejecutó una
restauración sobre datos reales ni se enviaron mensajes o comprobantes a SUNAT.

## Restauración

`scripts/restaurar_sgejd.ps1` ahora exige que Data Pump termine con código cero.
Un código 5 se presenta como incidencias pendientes de revisión, nunca como éxito.
El script guarda el registro completo de Data Pump, la salida de consola y la
comprobación SQL en `C:/SGE-JD/respaldos/restauraciones` por defecto.

También rechaza:

- Errores ORA/UDI/LRM/SP2/TNS/PLS en el registro, aunque el proceso devolviera cero.
- Un registro ausente, ilegible o vacío.
- Fallos al copiar el DMP, preparar parámetros o consultar Oracle.
- Un esquema sin tablas, objetos inválidos o restricciones deshabilitadas/sin validar.
- Una comprobación SQL fallida o con resultado inválido.

Se conservan el apagado previo del backend, la confirmación RESTAURAR y el respaldo
antes de sustituir JDREFRIGERACION. El DMP original no se modifica. Solo se eliminan
las copias temporales de esta ejecución. Se validan el nombre del esquema y la ruta
de Data Pump antes de usarlos. El archivo `.bat` conserva el código de salida del
script, incluso después de la pausa.

Al restaurar JDREFRIGERACION se excluye únicamente la definición USER, porque su
cuenta ya existe: así no se genera el aviso de usuario duplicado ni se cambia su
contraseña. Se siguen importando sus objetos. En una copia a otro esquema se permite
crear ese usuario. [Oracle documenta esta distinción de EXCLUDE=USER](https://docs.oracle.com/en/database/oracle/oracle-database/21/sutil/oracle-datapump-import-utility.html).

El éxito informa que no hubo errores reportados y que pasó la comprobación básica
del esquema. No afirma haber comparado todos los saldos o registros con un origen
independiente. La prueba de recuperación completa de Oracle más Keycloak sigue
siendo un pendiente distinto de esta corrección.

Prueba reproducible, con Docker completamente sustituido por un simulador:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/tests/probar_restauracion.ps1
```

Pasaron **11 escenarios**, incluidos códigos 0/1/5, copia fallida, registro ausente,
error en registro con código cero, tabla ausente, objeto inválido, restricciones
pendientes, fallo SQL y resultado no interpretable. Se comprobó que no aparece el
mensaje de éxito ante fallos y que el DMP de origen permanece intacto.

Los scripts usan UTF-8 con BOM para funcionar correctamente con Windows PowerShell
5.1. El workflow añade esta prueba en Windows con Docker simulado.

## Dependencias Java

Se conserva la rama Spring Boot 4.0 y Modulith 2.0; no hay cambio de arquitectura.
Se usa la gestión compatible de versiones de Spring Boot para Spring, Tomcat,
Jackson y Log4j, y se actualiza POI junto con sus dependencias transitivas.

| Componente | Antes | Corregido |
|---|---|---|
| Spring Boot | 4.0.7 | 4.0.10 |
| Spring Modulith | 2.0.7 | 2.0.10 |
| Spring Web y WebMVC | 7.0.8 | 7.0.11 |
| Tomcat embebido | 11.0.22 | 11.0.27 |
| Jackson 3 Core/Databind | 3.1.4 | 3.1.8 |
| Jackson 2 Core/Databind | 2.21.4 | 2.21.8 |
| Apache POI OOXML | 5.2.5 | 5.5.1 |
| Commons Compress | 1.25.0 | 1.28.0 |
| Log4j API | 2.25.4 | 2.25.5 |

El nuevo árbol Maven resuelto se volvió a consultar en OSV: **143 artefactos,
cero coincidencias con avisos publicados**, frente a diez artefactos afectados y
25 avisos únicos en la auditoría original. Es el resultado de esta consulta para
estas versiones; no certifica ausencia de vulnerabilidades futuras ni incluye un
escaneo de imágenes Docker o del servidor Keycloak.
Se conserva [la evidencia de la consulta](DEPENDENCIAS_CORREGIDAS_2026-12-12.json).

Se incorporó un control reproducible al workflow:

```powershell
mvn -q dependency:tree -DoutputType=json -DoutputFile=target/dependencias.json
python scripts/verificar_dependencias_java.py target/dependencias.json --salida target/seguridad-dependencias.json
```

El control termina con error si detecta avisos o no puede completar la consulta.
Se verificó que rechaza el árbol anterior y aprueba el actualizado; el informe de
seguridad queda como artefacto del workflow si falla. No se envían secretos ni
datos de clientes, solo nombres y versiones de paquetes.

## Verificación y alcance

Con las versiones nuevas pasaron **464 pruebas del backend**, con una prueba de
correo real omitida, cero fallos y cero errores. Se incluyen las importaciones,
PDF/XML y el flujo aislado cotización → venta → cobro → mantenimiento. Las
integraciones externas están simuladas.

No se modificó ni activó 4300. Su próximo despliegue debe reconstruir la imagen del
backend con el `pom.xml` actualizado; arrancar una imagen antigua no incorpora la
corrección. Los otros cuatro hallazgos de la auditoría continúan pendientes.

El backend de 4200 ya se reinició con Spring Boot 4.0.10 y Spring 7.0.11; su estado
de salud respondió HTTP 200 después del arranque.
