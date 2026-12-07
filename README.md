# 🌦️ BOT Pronóstico Nogoyá En Vivo

Genera cada 3 horas un pronóstico de **Nogoyá, Entre Ríos** con datos de [Open-Meteo](https://open-meteo.com/), en un texto con formato WhatsApp listo para **copiar y publicar manualmente**.

> ## 🚫 WhatsApp: nada automático
> **El motor Python nunca entra a WhatsApp**: solo escribe un archivo de texto. No hay Baileys, whatsapp-web.js, Selenium, Playwright, WhatsApp Web, QR, clientes no oficiales ni publicación automática de Estados, y una prueba automática (`tests/test_sin_whatsapp.py`) lo vigila.
>
> **La app Android**, solo si tú lo dejas activado (interruptor ⚙️ → "Abrir WhatsApp después de copiar"), abre WhatsApp con el mecanismo normal de Android cuando tocas **Copiar**. **Solo abre la aplicación**: no escribe, no pega ni publica nada. El Estado lo pegas y publicas **tú, a mano**.

## Qué incluye el mensaje

Temperatura actual, sensación térmica, máxima y mínima, humedad, punto de rocío, presión, UV, visibilidad, viento, ráfagas, probabilidad y cantidad de lluvia, chaparrones y tormentas (solo cuando hay datos), amanecer, atardecer y las próximas 24 horas en filas horizontales de 3 horas.

## Cómo usar el resultado

1. Abre `latest.txt` en GitHub (en el celular: repositorio → `latest.txt` → botón de copiar).
2. **Revisa la última línea**: `vigente hasta HH:MM`. Pasada esa hora, no lo publiques.
3. Si el archivo empieza con **⚠️ PRONÓSTICO NO DISPONIBLE**, no hay datos confiables: no lo publiques.
4. Pega el texto en WhatsApp y publícalo manualmente.

## Cómo evita mostrar información vieja como actual

- Si Open-Meteo falla (red, HTTP, JSON inválido) o los datos no son confiables, **`latest.txt` se reemplaza por un aviso "NO PUBLICAR"**; nunca queda el pronóstico anterior pasando por actual. El aviso indica el motivo y cuándo fue el último pronóstico válido (sin copiar su contenido).
- Los datos "actuales" se rechazan si tienen más de **90 minutos** de antigüedad o si figuran en el futuro (posible error de zona horaria).
- Cada mensaje muestra la hora de los datos y hasta cuándo es válido (3 horas).
- La ejecución de GitHub Actions se marca como **fallida** (❌) cuando se genera un aviso.
- Reintentos: 3 intentos con espera creciente (2 s, 4 s) ante fallos de red, HTTP 429/5xx o JSON inválido.

## Validación de unidades y datos faltantes

- Las unidades se piden explícitamente (°C, km/h, mm) y se **verifican** en la respuesta; si alguna no coincide (por ejemplo °F o mph), se rechaza todo en lugar de mostrar números mal interpretados.
- Se verifican la zona horaria (`America/Argentina/Cordoba`), la presencia de secciones y la consistencia de las series.
- Valores fuera de rango físico (humedad 140 %, presión 12 hPa, etc.), `NaN`, textos o booleanos se **descartan** como "sin dato" y se registran como advertencia.
- Un dato faltante es `None`, **nunca cero**: en el mensaje se omite esa parte. Solo es obligatoria la temperatura actual.
- La visibilidad se convierte de metros a km; el viento de grados a punto cardinal.
- Lluvia, chaparrones y tormentas aparecen solo si hay datos. Open-Meteo no ofrece "probabilidad de tormenta": se detectan por los códigos WMO 95, 96 y 99; los chaparrones, por `showers` y los códigos 80 a 82.

## Historial

Cada pronóstico **válido** se guarda en `historial/AAAA-MM-DD_HHMM.txt` (hora de Córdoba). Se conservan los últimos **240** (unos 30 días a 8 por día) y se borran los más antiguos. Los avisos de error **no** se guardan en el historial.

## 📱 App Android

App nativa (Kotlin + Jetpack Compose) en `android/`. **No genera el pronóstico: lo lee de `latest.txt`** del repositorio, así que el repositorio debe ser **público** y el workflow del pronóstico debe haberse ejecutado al menos una vez.

- Muestra temperatura, sensación térmica, máxima y mínima, humedad, punto de rocío, presión, UV, visibilidad, viento, ráfagas, lluvia, chaparrones, tormentas, amanecer, atardecer y las próximas 24 horas (franja horizontal deslizable). En el teléfono acostado pasa a dos columnas.
- Botones: **Actualizar**, **Copiar** y **Compartir**. Copiar y Compartir solo funcionan con un informe **vigente**; si está vencido o es un aviso "NO PUBLICAR", se bloquean.
- Compartir usa el menú oficial de Android y no apunta a ninguna app (tampoco a WhatsApp). **Tú eliges el destino y publicas a mano.**
- Sin conexión muestra la última copia guardada, marcada con su antigüedad; nunca la presenta como actual si está vencida.
- Si cambias el nombre del repo o la rama, edita `urlLatest` en `android/app/build.gradle.kts`.

### 🔄 Respaldo si el bot se atrasa (v1.5)

GitHub Actions a veces retrasa o salta las ejecuciones programadas, y `latest.txt` puede quedar viejo. Si el informe de GitHub está **vencido**, la app consulta **Open-Meteo directamente** y arma el mismo texto en el teléfono (con las mismas validaciones de frescura). Así **Actualizar** siempre trae datos nuevos. Si tampoco hay conexión con Open-Meteo, se muestra el informe vencido marcado como tal; nunca se presenta como actual.

### 🎞️ Animaciones (v1.5)

Lluvia que cae (con rayos en tormenta), nubes que pasan, sol que respira, estrellas que titilan, iconos del clima con movimiento, temperatura que sube al abrir y tarjetas que entran escalonadas. En ⚙️ → **Animaciones** se apagan todas, o se elige una por una: lluvia, fondo, iconos y números, entrada de tarjetas.

### ✂️ Versión corta para el Estado

El texto completo mide unos 1.500 caracteres y, según creo, el Estado de texto de WhatsApp admite unos 700 (compruébalo en tu teléfono). El botón **Copiar corto** genera una versión de unos 400 caracteres con lo esencial: clima actual, viento, lluvia, tormentas y una hora cada tres. Si no entrara, la app quita detalle (chaparrones y horas intermedias), nunca inventa datos. **Copiar completo** sigue copiando todo el texto.

### ⛈️ Alertas de lluvia y tormenta

Además del aviso de pronóstico nuevo, la app envía una **alerta aparte** (canal propio, para poder silenciarla por separado) cuando en las **próximas 6 horas** el pronóstico trae tormenta o probabilidad de lluvia de 60 % o más. Se avisa una sola vez por evento. De 23:00 a 06:00 llega en silencio. Se activa junto con los avisos (⚙️ → "Avisos y alertas de lluvia").

### 📈 Gráfico de 24 horas

Línea de temperatura, barras con la probabilidad de lluvia de cada hora y una raya vertical donde cambia el día.

### 🧩 Widget

Mantén presionada la pantalla de inicio → **Widgets** → **Pronóstico Nogoyá**. Muestra temperatura, clima, lluvia y hasta cuándo vale el pronóstico. Si el informe está vencido, lo dice en rojo ("VENCIDO") y no lo presenta como actual. Se actualiza solo en segundo plano.

### 📅 Hoy y mañana

Las 24 horas cruzan la medianoche, así que el texto las separa por día (`*Hoy · Lun 09/11*` y `*Mañana · Mar 10/11*`) y los horarios de lluvia y tormentas llevan el día (`mañana 20h–21h`). En la app, cada tarjeta de hora indica "Hoy" o "Mañana". El texto termina con la fuente de los datos: Open-Meteo.com.

### ¿Por qué mi app del clima muestra otros porcentajes?

Cada servicio usa modelos y fuentes distintos, y la **probabilidad de lluvia** es el dato que más cambia de uno a otro. Esta app muestra tal cual lo que entrega Open-Meteo; no lo corrige ni lo mezcla. No hay una fuente "correcta": conviene comparar varios días contra lo que realmente ocurre.

### 🧪 Comparación de modelos y próximos días

- El pronóstico principal sale de Open-Meteo con su modelo automático. Aparte, el motor consulta por separado **cuatro modelos** (ECMWF, GFS, ICON y GEM) solo para la **lluvia**. Para cada uno calcula en qué horas llovería (desde 0,3 mm por hora) y cuántos mm, y muestra dónde coinciden **más de la mitad**. Si no coinciden, lo dice (`⚠️ Sin acuerdo entre modelos`). La app lo muestra en la tarjeta "Comparación de modelos".
- Esta consulta es **información de apoyo**: si falla, o si hay menos de 2 modelos con datos, el bloque simplemente no aparece y el pronóstico sale igual. En el registro de GitHub Actions se ve qué modelos respondieron.
- **No hace "más correcto" el pronóstico**: muestra cuánta incertidumbre hay. Cuando los modelos coinciden en el horario, hay más confianza; cuando no, conviene tomar el horario con cautela.
- **Próximos días:** las siguientes seis jornadas con máxima, mínima, probabilidad y milímetros de lluvia.
- No se usan datos de la app de clima del teléfono (no hay forma legítima de leerlos). Si en el futuro se quiere contrastar con otra fuente, se puede sumar una con clave gratuita guardada como secreto de GitHub.

### 🔔 Avisos con notificación

- La primera vez que abres la app activa los avisos y pide permiso de notificaciones (Android 13 o superior). Hay un interruptor en la pantalla para activarlos o desactivarlos.
- En segundo plano la app revisa `latest.txt` cada 15 minutos (WorkManager). Cuando aparece un pronóstico **nuevo y vigente**, publica una notificación con el resumen (temperatura, sensación, viento, lluvia, tormentas y hasta cuándo vale). Al tocarla se abre la app y se actualiza. Nunca avisa dos veces el mismo pronóstico ni uno vencido.
- De **23:00 a 06:00** la notificación llega en silencio, para que los pronósticos de la madrugada no te despierten.
- **El aviso no es exacto a la hora**: llega cuando el motor ya publicó el texto (GitHub puede demorar unos minutos) más el intervalo de revisión, y Android puede retrasarlo para ahorrar batería. Si no llega, quita la restricción de batería de la app (en Samsung: Ajustes → Batería → Límites de uso en segundo plano → la app no debe estar en "apps en suspensión").
- Al activar los avisos recibirás enseguida el pronóstico vigente actual: sirve de prueba.

### Descargar el APK

1. Abre **Actions** → **Android APK** → **Run workflow** (o espera a que se ejecute solo al cambiar algo en `android/`).
2. Cuando termine en verde ✅, entra a esa ejecución y baja hasta **Artifacts**.
3. Descarga **Pronostico-Nogoya-APK** (un `.zip` que contiene `Pronostico-Nogoya.apk`) y descomprímelo.
4. En el celular, ábrelo e instala. Android pedirá permitir instalar desde el origen (tu navegador o gestor de archivos).

El APK es de depuración, firmado con una clave fija incluida en el repositorio (`android/app/debug.keystore`, clave pública estándar). Sirve para uso personal: cada versión nueva se instala encima de la anterior. No es adecuado para publicar en Play Store.

### Pruebas de la app

Se ejecutan automáticamente antes de compilar (`gradle testDebugUnitTest`): lectura del formato de `latest.txt`, vigencia, errores y respaldo sin conexión. El archivo `android/app/src/test/resources/ejemplo_latest.txt` es idéntico a `tests/fixtures/latest_ejemplo.txt` del motor; una prueba de Python falla si el formato del motor cambia, para que la app no quede desincronizada.

## Estructura

```
.github/workflows/pronostico.yml   Cron cada 3 h + ejecución manual
src/pronostico_nogoya/
  config.py            Coordenadas, zona horaria, URL, límites
  errores.py           ErrorAPI, ErrorDatos, ErrorDatosDesactualizados
  cliente_api.py       Única parte que usa la red (reintentos y timeout)
  validacion.py        Unidades, rangos, estructura y frescura
  modelos.py           Dataclasses tipadas (dato faltante = None)
  procesamiento.py     JSON → modelos; próximas 24 h; cardinales
  emojis.py            Códigos WMO, UV → emojis y etiquetas en español
  formato_whatsapp.py  Texto final y aviso de error (funciones puras)
  historial.py         Snapshots, retención y escritura atómica
  __main__.py          Punto de entrada
tests/                 Pruebas con pytest y una respuesta simulada (sin red)
android/               App Android (Kotlin + Compose) y sus pruebas
.github/workflows/     pronostico.yml · android-apk.yml
latest.txt             Último resultado (pronóstico o aviso)
historial/             Pronósticos válidos anteriores
```

## Instalación y ejecución local

Requiere Python 3.12.

```bash
python -m venv .venv
source .venv/bin/activate          # Windows: .venv\Scripts\activate
pip install -r requirements-dev.txt
python -m pronostico_nogoya        # genera latest.txt e historial/
```

Código de salida: `0` correcto, `1` error controlado (API o datos), `2` error inesperado. En los errores también se escribe el aviso en `latest.txt`.

## Pruebas

```bash
python -m pytest
ruff check .
```

Cubren: cliente (reintentos, 4xx/5xx, JSON inválido), validación de unidades y rangos, datos faltantes, datos desactualizados o del futuro, formato del texto (largo de línea, sin `None`/`nan`), historial y retención, aviso de error, flujo completo y la ausencia de automatización de WhatsApp.

## GitHub Actions

- **Automático:** cron `0 */3 * * *` (UTC). Argentina es UTC-3, así que corre a las 21, 0, 3, 6, 9, 12, 15 y 18 h locales. GitHub puede demorar unos minutos.
- **Manual:** pestaña **Actions** → *Pronóstico Nogoyá En Vivo* → **Run workflow**.
- **Permisos mínimos:** solo `contents: write`, con el `GITHUB_TOKEN` integrado (no hay secretos que configurar).
- **Commit:** solo si `latest.txt` o `historial/` cambiaron. `concurrency` evita ejecuciones solapadas.
- En repositorios con rama protegida, habilita que `github-actions[bot]` pueda hacer push, o el último paso fallará.
- En repositorios públicos, GitHub puede desactivar los workflows programados tras 60 días sin actividad. Si el bot deja de correr, reactívalo desde la pestaña *Actions*.

## Solución de problemas

| Síntoma | Qué revisar |
|---|---|
| `latest.txt` dice "NO DISPONIBLE" | Lee la línea *Motivo*; suele ser un corte temporal de red o de Open-Meteo. Se reintenta solo. |
| "Unidad inesperada" | Open-Meteo cambió unidades; revisa `config.parametros()` y `validacion.py`. |
| "Los datos son de las HH:MM" | Datos con más de 90 min de antigüedad; espera la próxima ejecución. |
| El workflow falla en *push* | Permisos del repositorio: Settings → Actions → General → *Read and write permissions*. |
| No corre cada 3 h | Demoras normales del cron, o workflow desactivado por inactividad. |

## Datos y licencia

Datos meteorológicos: [Open-Meteo](https://open-meteo.com/) (uso no comercial gratuito, con atribución, bajo CC BY 4.0). Para uso comercial, revisa sus términos.
