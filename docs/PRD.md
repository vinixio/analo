# ANALO — Product Requirements Document (PRD)

| Campo | Valor |
| --- | --- |
| Versión | 0.1 |
| Fecha | 2026-12-18 |
| Estado | Propuesta inicial para revisión |
| Producto | ANALO |
| Mercado inicial | Hogares; uso personal y posibilidad de compartir la aplicación |
| Plataforma inicial | Android TV / Google TV (Xiaomi TV Box) |
| Idioma inicial propuesto | Español; preparado para internacionalización |

## 1. Visión y problema

**Toda la tecnología de hoy, con la sencillez de antes.** ANALO es un cliente IPTV que consume fuentes autorizadas aportadas por el usuario. Los reproductores tradicionales suelen mostrar demasiados canales y opciones, perder el punto de reproducción o compartir ajustes audiovisuales entre quienes usan un mismo televisor. ANALO ofrece una experiencia controlable, familiar, persistente y accesible.

### Objetivos

- Permitir ver televisión con un control remoto básico, sin menús permanentes.
- Separar perfiles, preferencias de visualización y permisos.
- Recuperar la reproducción con precisión y minimizar pérdidas de estado.
- Facilitar la organización de catálogos grandes mediante categorías propias.
- Proteger a menores mediante reglas aplicadas al catálogo y la reproducción.
- Funcionar localmente sin una cuenta ANALO obligatoria y preparar extensiones futuras.

### No objetivos iniciales

No vender ni suministrar contenido, suscripciones ni accesos IPTV; no introducir publicidad propia; no evadir restricciones de proveedores, DRM o plataformas. No se garantiza la reproducción de cualquier formato ni el inicio automático universal. No se implementará un backend obligatorio ni versiones Apple/Roku dentro del primer MVP.

## 2. Personas y experiencias

| Persona | Necesidad | Experiencia |
| --- | --- | --- |
| Administrador del hogar | Configurar fuentes, catálogos y seguridad | Completa |
| Persona que prefiere la televisión tradicional | Ver pocos canales y navegar sin menús confusos | Analógica |
| Menor | Acceder solo a contenido autorizado | Cualquier interfaz, con política infantil |
| Invitado | Acceso limitado y fácil | Simplificada o analógica |
| Usuario móvil | Navegación táctil y organización rápida | Adaptada al dispositivo |

Los modos son independientes de los permisos. Un perfil infantil puede utilizar cualquiera de los modos. Cada perfil puede elegir preferencias de interfaz distintas por dispositivo.

## 3. Prioridades

P0 = imprescindible para MVP Android TV; P1 = ampliación próxima Android; P2 = futuro. Los valores de rendimiento son metas propuestas a validar en hardware, no garantías actuales.

| ID | Requisito | Prioridad |
| --- | --- | --- |
| F01 | Alta y gestión de fuentes M3U/M3U8 y Xtream Codes compatibles | P0 |
| F02 | TV en vivo, películas, series y EPG XMLTV | P0 |
| F03 | Tres modos de visualización | P0 |
| F04 | Categorías, favoritos, orden y numeración propios | P0 |
| F05 | Perfiles independientes | P0 |
| F06 | Control parental y protección administrativa | P0 |
| F07 | Preferencias audiovisuales por perfil | P0 |
| F08 | Progreso persistente y Continuar viendo | P0 |
| F09 | Inicio directo, último canal y reconexión | P0 |
| F10 | Inicio automático al encender, condicionado al dispositivo | P0 (validación de viabilidad) |
| F11 | UI táctil Android y administración desde tablet | P1 |
| F12 | Exportación/importación segura de preferencias y recuperación | P1 |
| F13 | Sincronización y vinculación de dispositivos | P2 |
| F14 | iOS, iPadOS, tvOS y Roku | P2 |

## 4. Requisitos y criterios de aceptación

### F01 — Fuentes IPTV

- Agregar, editar, desactivar y eliminar fuentes propias/autorizadas. Importar M3U desde archivo o URL y conectar proveedores mediante su API compatible con Xtream Codes.
- Importar en segundo plano, mostrar progreso/error y permitir cancelar; conservar el catálogo anterior ante un fallo de actualización.
- Asociar EPG XMLTV por identificador de canal, con mapeo manual cuando no coincida.
- No almacenar contraseñas ni URLs con credenciales en registros, informes ni repositorio.
- Aceptación: importar dos fuentes de prueba autorizadas, refrescar una sin perder el orden propio y mostrar errores comprensibles sin bloquear la aplicación.

### F02 — Biblioteca y reproductor

- Secciones TV en vivo, películas, series y guía. Búsqueda, favoritos, recientes y ficha de contenido; respetar siempre permisos.
- EPG con programa actual/siguiente, horario local y estado sin datos.
- Live: cambio rápido de canal, información transitoria, recuperación de errores; VOD: play/pausa, búsqueda temporal cuando el flujo lo permita, audio y subtítulos disponibles.
- Series: temporadas, episodios, progreso por episodio y siguiente episodio opcional.
- Aceptación: reproducir fuentes de prueba válidas, navegar EPG con mando, manejar stream inaccesible de manera recuperable y mantener la UI estable.

### F03 — Modos de visualización

**Analógico:** pantalla completa sin menú permanente, sin grid de canales; una indicación discreta y configurable al cambiar canal/categoría. Navegación en categorías propias visibles:

| Botón | Acción propuesta |
| --- | --- |
| Izquierda / derecha | Categoría anterior / siguiente |
| Arriba / abajo | Canal anterior / siguiente dentro de la categoría |
| OK | Mostrar / ocultar información |
| OK prolongado | Acciones del canal (si el control lo permite) |
| Atrás | Menú simplificado, respetando permisos |
| Números (si existen) | Sintonizar número asignado |

Al cambiar de categoría, recuperar el último canal de esa categoría cuando exista y sea autorizado; si no, seleccionar el primero. Permitir navegación circular configurable y omitir categorías vacías. El Xiaomi TV Box no requiere teclas numéricas ni pulsación prolongada para acceder a ninguna función esencial; ofrecer alternativa visible en menú.

**Simplificado:** categorías y favoritos visibles, recientes, películas, series y EPG con pocas opciones; sin saturación. **Completo:** catálogo, filtros, búsqueda, organización avanzada y configuración autorizada.

Aceptación: recorrer categorías y canales únicamente con pad direccional, reproducir sin pasos innecesarios, volver al canal y al perfil elegido tras reiniciar.

### F04 — Organización de canales

- Crear, editar, ordenar, renombrar y eliminar categorías propias; ocultar categorías de proveedor.
- Agregar un canal a varias categorías; reordenar, numerar, renombrar, editar logotipo local y marcar favoritos.
- Cambios locales no modifican la fuente del proveedor. Ocultar no equivale a eliminar ni a restringir.
- Conciliar IDs persistentes y tratar duplicados y canales desaparecidos sin restaurar canales bloqueados; pedir confirmación cuando identidad sea ambigua.
- Aceptación: refrescar una lista con URL modificada e ID estable y mantener favoritos, nombres, categorías y orden. No eliminar preferencias por una caída temporal de la fuente.

### F05 — Perfiles

- Crear, nombrar, editar y eliminar perfiles; distinguir administrador, estándar, infantil/restringido e invitado.
- Cada perfil mantiene canales visibles, categorías, favoritos, historial, último canal y progreso VOD.
- Modo, interfaz, tamaño de texto, idioma y comportamiento de inicio configurables; opción de perfil predeterminado por dispositivo.
- Cambio de perfil vacía la UI y el reproductor anterior antes de aplicar nuevas reglas. Eliminar perfil exige confirmación y elimina sus datos locales.
- Aceptación: dos perfiles viendo el mismo contenido retienen progreso y configuración independientes; ningún acceso protegido se concede por selección predeterminada.

### F06 — Control parental

- Política infantil de **denegación por defecto**: contenido autorizado explícitamente, bloqueo de adulto, de desconocido según política y de altas nuevas hasta revisión.
- Los padres autorizan canales, categorías, películas y series; reglas de edad cuando exista clasificación fiable. Las categorías del proveedor son señales, no fuente infalible.
- Las denegaciones prevalecen sobre permisos. Un nuevo elemento de una categoría aprobada no queda autorizado por accidente.
- Ocultar contenidos restringidos de catálogo, EPG, historial, miniaturas, sugerencias, búsqueda, recientes, favoritos, enlaces profundos y reproductor. Validar autorización al arrancar y cambiar contenido, no solo en la UI.
- PIN de perfil y acceso administrativo protegido (PIN y/o contraseña); intentos limitados, bloqueo y reautenticación. Proteger altas de fuente, cambios de restricciones, restauración y salida hacia perfiles protegidos.
- Aceptación: crear un canal adulto o sin clasificar en un catálogo de pruebas; actualizar lista; verificar que un perfil infantil no accede aun mediante URL, búsqueda, historial, favorito o restauración. Un PIN incorrecto no permite cambiar permisos. ANALO protege su propio contenido, no sustituye el control parental del sistema operativo.

### F07 — Preferencias audiovisuales

- Audio preferido y alternativo; original o idioma específico cuando la fuente lo permita.
- Subtítulos desactivados, activados o solo forzados; idioma y estilo/tamaño donde los motores lo permitan.
- Relación de aspecto, velocidad VOD, tiempo de overlay, reproducción siguiente episodio y preferencias por dispositivo cuando corresponda.
- Diferenciar cambios temporales de sesión, ajustes guardados para contenido/perfil y valores globales del perfil; prioridad explícita.
- Aceptación: activar subtítulos en perfil A, cambiar a perfil B con subtítulos desactivados y reproducir sin heredarlos. Al volver a A recuperar su preferencia. Los subtítulos incrustados en la imagen no pueden ocultarse.

### F08 — Continuar viendo

- Guardar posición, duración, estado, fecha y selección de audio/subtítulos por perfil y contenido (episodio individual).
- Guardar cada 5 s durante reproducción y en pausa, seek, cambio de contenido, navegación y lifecycle; escritura transaccional local.
- Opción continuar desde punto guardado o comenzar desde cero; no reiniciar implícitamente el progreso al abrir una ficha.
- Fila Continuar viendo ordenada por actividad reciente; una tarjeta por serie con temporada/episodio. El usuario puede marcar visto/no visto o quitar de la fila sin borrar otros perfiles.
- Umbral propuesto: comenzar a mostrar tras 15 s reproducidos; marcar completado desde 95 % o al finalizar; ajustable tras pruebas. Distinguir posición de máximo alcanzado para permitir rebobinado.
- Aceptación: cerrar proceso, reiniciar dispositivo o simular interrupción tras una escritura; recuperar sesión cerca del último punto guardado (objetivo <= 10 s de pérdida normal, sujeto al stream y almacenamiento). Cambiar de URL sin cambiar identidad mantiene progreso; fuente sin seek muestra limitación, conserva progreso y no lo sobrescribe por 0.

### F09/F10 — Inicio y reconexión

- Configuración por dispositivo: último perfil permitido, perfil seguro fijo o selector; último canal, canal fijo, menú, favoritos o Continuar viendo.
- Abrir en pantalla completa según preferencias. Restaurar al reanudar o arrancar la app. Si no hay canal autorizado disponible, mostrar alternativa segura.
- Intentar inicio al encender solo con capacidades y configuración permitidas por el dispositivo. Distinguir despertar desde standby de arranque en frío, y mantener opción desactivable. No alterar launcher ni permisos sin consentimiento.
- Aceptación: probar arranque en frío, standby, cierre y reconexión en Xiaomi TV Box. Si el SO impide autoarranque, la UI indica no compatible y ANALO restaura al abrirse manualmente; nunca omite PIN. Reconexión con límite y cancelación, sin bucles.

### F11–F14 — Evolución

- Android tablet/móvil: layouts táctiles adaptables en vertical/horizontal; explorar organización local (arrastrar y soltar) y luego administración de otros dispositivos vinculados.
- Exportar/importar categorías, perfiles y progreso de forma selectiva, versionada y protegida; credenciales excluidas por defecto.
- Sincronización optativa: vinculación segura con código de un solo uso, control de dispositivos, revocación y funcionamiento offline. Conflictos de progreso no combinan perfiles; los cambios de control parental requieren autorización administrativa.
- Apple/Roku: pruebas de paridad funcional y compatibilidad de codecs, subtítulos, formatos, controles y distribución; adaptar el inicio sin prometer autoarranque universal.

## 5. Requisitos no funcionales

- **Accesibilidad:** texto legible a distancia, foco visible, contraste WCAG AA como objetivo, navegación completa sin pantalla táctil; UI táctil usable en tablet.
- **Rendimiento (metas provisionales):** apertura local a UI utilizable en <= 3 s en condiciones cálidas; cambio de canal p95 <= 3 s en muestra controlada de streaming; medir por separado tiempos de proveedor/red. Catálogo de prueba de 10.000 canales y 50.000 VOD con paginación; sin bloquear UI durante importación.
- **Fiabilidad:** recuperación al perder red, reintento limitado, persistencia atómica, migraciones de datos probadas, fallos de catálogo no borran datos.
- **Privacidad:** local-first, telemetría opcional y sin URLs/credenciales; permitir borrar/exportar datos de perfil según permisos.
- **Compatibilidad:** probar hardware real, al menos Xiaomi TV Box y tablet Android; fuentes HLS, MPEG-TS y VOD representativas, idiomas y subtítulos variados; reportar incompatibilidades.
- **Distribución:** sin fuentes ni material protegido incorporados; verificar requisitos de tienda antes de publicar. No comprometer licencia comercial u open source hasta decidirla.

## 6. Roadmap y validación

1. Spike técnico Android TV: importación de fuentes, reproducción, control direccional, persistencia y viabilidad de arranque automático en Xiaomi.
2. MVP Android TV: F01–F10; test doméstico de uso básico y bloqueo parental con contenidos sintéticos/autorizados.
3. Android tablet/móvil: UI táctil compartiendo dominio; exportación/importación; pruebas de regresión.
4. Sincronización opcional y administración entre dispositivos; revisión de amenazas.
5. iOS/iPadOS/tvOS; Roku en implementación propia tras validar sus capacidades.

### Puertas de salida MVP

- En el perfil analógico es posible ver, cambiar y recuperar canal sin explorar un catálogo.
- Progreso VOD, audio/subtítulos y favoritos sobreviven a cambio de perfil y reinicio.
- Pruebas de denegación parental superadas, incluso al introducir contenido nuevo.
- Sin contraseñas ni datos sensibles en logs, backups no cifrados o control de versiones.
- Errores de fuente no bloquean el uso de catálogo previamente importado.
- Estado y limitaciones de autoarranque documentados por dispositivo real.

## 7. Decisiones abiertas

- Modelo y versión exactos del Xiaomi TV Box y versiones Android soportadas.
- Disponibilidad comercial del nombre ANALO y licencia del repositorio.
- Fuentes autorizadas de prueba, tamaños reales del catálogo y compatibilidad de formatos.
- Diseño visual final, reglas de navegación circular y umbral de completado.
- Definición de edades por región, recuperación segura de PIN y políticas de invitados.
- Alcance de distribución, costos, proveedor de sincronización y orden real de Apple/Roku.

Ver [Arquitectura y stack](ARCHITECTURE.md).
