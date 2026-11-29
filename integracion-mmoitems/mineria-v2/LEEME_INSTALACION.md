# Hydev — Minería | Integraciones corregidas

La instalación consiste en **tres configuraciones distintas**. No reemplaces todos
los catálogos de MMOItems por fragmentos. Guarda respaldo antes de aplicar.

## 1. AuraSkills — recompensas y mensajes

Archivo preparado: `AuraSkills/rewards/mining.yml`. Reemplaza únicamente el
`rewards/mining.yml` instalado (después de guardar una copia). Mantiene
Toughness +1 por nivel, Luck +1 cada 2 niveles y concede por LuckPerms
estos permisos:

| Nivel | Permiso | Desbloquea |
| ---: | --- | --- |
| 1 | `hydev.mineria.inicial` | Minería inicial, contrato Novato |
| 3 | `hydev.mineria.hechizados` | Taller del Minero |
| 6 | `hydev.mineria.paladio` | Paladio, Taladro, segundo contrato |
| 10 | — | Recompensa: 1 Cénit (`CONSUMABLE:MEJORA_ARMA1`) |
| 12 | `hydev.mineria.duendes` | Duendes, Taladro Reforzado |
| 15 | `hydev.mineria.resonancia` | Prospectores, Pico Perdido, tercer contrato y Taladro Calibrado |
| 18 | `hydev.mineria.mitrilo` | Mitrilo, picos y Prospector de Mitrilo |
| 22 | `hydev.mineria.arcana` | Pico de Amatista |
| 25 | `hydev.mineria.ingenieria` | Linterna y Barrena |

Cada recompensa trae `menu_message` y `chat_message` coloreados,
con título en versalitas y descripción. **No se crea otro menú** ni un mensaje
duplicado en SpectreCore. El permiso obsoleto `tesoromineria1` del nivel 30
desaparece. Para nuevos niveles requiere que AuraSkills y LuckPerms funcionen
juntos; los permisos antiguos de contratos pagados siguen siendo independientes.

## 2. MythicMobs Free — mobs con mecánicas

Instala los **DOS** archivos:

- `MythicMobs/Mobs/HYDEV_MINERIA.yml`
- `MythicMobs/Skills/HYDEV_MINERIA_SKILLS.yml`

El Duende persigue, salta, retrocede y se acelera cuando recibe daño.
También puede ralentizar levemente en su ataque; no roba inventarios.

El Prospector persigue, utiliza una guardia corta y anuncia con partículas
un pisotón de radio corto con 25 ticks de anticipación. Alejarse esquiva el
ataque. Su botín lo entrega exclusivamente SpectreCore.

El Prospector de Mitrilo (nivel 18 y contrato Experimentado o superior)
aparece al romper lapislázuli o redstone naturales, con 3 % base y recarga
personal de 120 s. Es un minero acorazado que anuncia una embestida durante
un segundo. Entrega 2–4 Mitrilos garantizados y puede entregar un Cénit (12 %
base). La Suerte aumenta la frecuencia y la posibilidad de Cénit. Utiliza
los IDs existentes MATERIAL:MITRILO y CONSUMABLE:MEJORA_ARMA1; deben estar
registrados. No se necesitan nuevas plantillas MMOItems. El botín se entrega
al dueño del encuentro, con sobrantes protegidos en el suelo.

SpectreCore coloca estas criaturas en espacio respirable, les asigna objetivo,
limita los enemigos vivos y conserva los cooldowns. En dificultad Pacífica
no aparecen.

**Validar dentro del servidor:** la compilación de SpectreCore no confirma
que el parser de MythicMobs reconozca todos los skills. Comprueba consola
al recargar, IA y comportamiento en cuevas con jugadores de prueba.

## 3. MMOItems y SpectreCore

Instala el JAR de esta entrega. Con el servidor detenido, descomprime la integración
y abre una terminal en `MMOItems/mineria-v2/`. El primer comando simula y el segundo
guarda los cambios con respaldo bajo `.hydev-backups/`.

```bash
python3 -m pip install pyyaml
python3 instalar_mineria.py /ruta/servidor/plugins/MMOItems
python3 instalar_mineria.py /ruta/servidor/plugins/MMOItems --aplicar
```

El instalador requiere Python 3 con PyYAML (usa un entorno virtual si tu sistema lo exige).
Rechaza claves duplicadas, incluso si una está entre comillas, antes de escribir.

El tipo personalizado RELIQUIA debe estar registrado como en la instalación del Relicario.
El instalador fusiona las cinco reliquias, actualiza las herramientas y el lore de
Rubí, Ónice y Amatista I–III, e instala sus formatos. Para una instalación manual,
fusiona las entradas por ID en sus tipos, copia los tres formatos en
`MMOItems/language/lore-formats/` y las dos estaciones en `MMOItems/crafting-stations/`.
Las herramientas usan ranuras reales de MMOItems con color de texto `'1'`.
El formato se escribe como lista YAML de bloque, incluso en la instalación
automática:

```yaml
    gem-sockets:
    - '1'
```

Cantidad de ranuras por herramienta:
una en el Pico Perdido, Pico de Mitrilo, Pico de Amatista, Guante Minero,
Linterna y Barrena; dos en el Pico de Mitrilo Templado y Taladro Reforzado;
tres en el Taladro Calibrado. El instalador conserva las ranuras originales y
añade solo las necesarias. El formato `herramienta-minera.yml` muestra las
ranuras y los atributos nativos sin modificar el formato global. El lore
describe las estadísticas de las habilidades con los valores predeterminados;
si cambias el balance en minería, actualiza también esas descripciones.
La revisión 8 utiliza versalitas, gradientes propios y separación visual
entre títulos, estadísticas, habilidad y espacios de mejora.

Las plantillas revisadas tienen revisión 8 como mínimo. Para actualizar los
objetos existentes, comprueba que el mecanismo de revisión de MMOItems esté
activo y que `item-revision.keep-data.gems` y `item-revision.drop-extra-gems`
estén habilitados en su configuración; conserva las gemas y respaldos del
servidor. Prueba un pico existente con una gema instalada y uno recién generado
antes de actualizar en producción. No se cambian los atributos ni el balance.

La estación `forja-minera` incluye las herramientas, el Compactador,
la Llave Resonante, la Carga Resonante y las cinco reliquias (17 recetas en total). Si la forja anterior
contiene recetas propias del Guante Minero o el Compactador, el instalador usa esas
recetas. Puedes señalarla con `--forja /ruta/forja.yml`.

Tras arrancar, abre `/forjaminera` con Minería inicial, o usa desde consola
`mi stations open forja-minera JUGADOR`. Las mejoras del Guante Minero, del Taladro Reforzado y del Pico de Mitrilo
son instantáneas. Instala juntos este JAR y las recetas. La Forja conserva las gemas
de la herramienta consumida y añade una ranura vacía. Prueba primero con un ejemplar
de prueba y comprueba también el bono de una gema de dungeons tras la mejora.

### Forja de Gemas independiente

La estación `forja-gemas.yml` contiene **17 recetas** por defecto:

| Familia | Mejora | Ingredientes |
| --- | --- | --- |
| Rubí de Filo, Ónice de Vigor y Amatista de combate | II / III | 2 del grado anterior + 4 / 8 Paladio |
| Veta, Magnetita, Fluorita | II / III | 2 del grado anterior + 8 / 12 Mitrilo |
| Diamante Loco | I / II / III | costo original: 8 diamantes + 4 Amatista Resonante; luego 2 del grado anterior + 8 / 12 Amatista Resonante |
| Amatistas cristalizadas del Pico de Amatista | Refinada / Arcana | 2 de la calidad anterior + 2 / 4 Amatista Resonante |

Las gemas de combate no exigen un nivel minero para refinarlas. Las ramas mantienen
sus permisos (Minería 18; Diamante Loco y amatistas cristalizadas, 22).
Los grados I proceden de su fuente original (excepto Diamante Loco I, fabricable).
**Volcanita y las cuatro gemas IV no se fabrican**: se conservan sus hallazgos
y geodas. No se modifican atributos, colores de ranura ni IDs.

Si ya tienes el JAR y la integración minera instalados, recoge las creaciones
pendientes en las estaciones viejas, apaga el servidor y ejecuta:

```bash
python3 instalar_mineria.py /ruta/servidor/plugins/MMOItems --solo-gemas
python3 instalar_mineria.py /ruta/servidor/plugins/MMOItems --solo-gemas --aplicar
```

La opción instala las plantillas de gemas que falten, conserva las existentes
y traslada las recetas de fabricación con salida GEM_STONE desde las estaciones
instaladas a `forja-gemas.yml`. Conserva sus ingredientes, tiempos y requisitos,
sin duplicar recetas idénticas ni sustituir una receta personalizada por el
default. Las recetas ajenas permanecen en sus estaciones. La instalación completa
también incluye el traslado. Si deseas hacerlo manualmente, copia
`forja-gemas.yml` y actualiza `forja-minera.yml`, retirando las recetas de gemas
de otras estaciones si existen; fusiona las definiciones de las gemas faltantes,
incluido `GEM_STONE_AMATISTA.yml`, no sobrescribas el catálogo entero.

Para el NPC, configura la acción ejecutada **por consola** con el nombre del
jugador real:

```text
mi stations open forja-gemas JUGADOR
```

No requiere un JAR nuevo ni permisos de administración para el jugador. Reinicia
el servidor y verifica la carga y las recetas. El Pico Perdido conserva su botín
de dungeons; el Pico de Mitrilo y el Templado tienen 1 % base de hallar Veta I,
Magnetita I, Fluorita I o Volcanita en menas naturales; Maestría aumenta esa
probabilidad.

### Medidor de geodas

Desde Minería 22, cada mena natural de diamante, esmeralda o redstone suma
0,5 % de avance; no se requiere un pico específico. La Lupa de Espato aumenta
el avance un 30 %. El medidor permanece visible 12 segundos después de minar
y el progreso pertenece al jugador, no a la herramienta. Al alcanzar 100 %
se revela un modelo 3D de geoda si hay aire visible cerca del jugador en una zona
permitida y las cuatro gemas IV y la llave están registradas. Si no es posible,
el medidor queda completo; vuelve a minar o agáchate y usa la llave en aire libre. La ubicación se reserva por diez minutos.
Usa una Llave Resonante, agáchate y haz clic derecho para alternar Veta,
Magnetita, Fluorita y Diamante Loco IV; clic de pie para abrir. Diamante Loco
también consume un III.

El JAR migra `geodas.probabilidad-porcentaje` a `geodas.avance-por-mena`
con respaldo, conservando el valor antiguo como porcentaje de progreso por
mena. Ajusta `modules/tesoros/mineria.yml` para cambiar el avance; los efectos
están en `modules/resonancia/ajustes.yml`. Para una prueba rápida de desarrollo,
establece el avance en 100, pica una mena natural en una región permitida y
vuelve al valor de balance. Comprueba relog, el bono de Lupa de Espato, selección
y pago de cada núcleo, y que los efectos sean visibles para el descubridor.

Las habilidades leen las gemas instaladas en la herramienta de la mano principal.
Si hay varias de la misma rama cuenta el grado mayor. Para comprobar la instalación,
genera una gema con /mi give GEM_STONE GEMA_MAGNETITA_I, arrástrala sobre una
herramienta nueva con una ranura libre y pica una mena natural en supervivencia.

Si una Forja Minera anterior muestra un aviso al cargar la vista de recetas, actualiza el YAML o ejecuta el instalador corregido. Este incorpora la sección de presentación `gui-layout.items.recipe.upgrade` que MMOItems requiere incluso al usar solo recetas de fabricación, conservando la configuración personalizada.


### Linterna de Mitrilo — actualización dev09
El objeto conserva el ID `TOOL:FAROL_MITRILO` (revisión 8); actualizar la plantilla y las recetas mediante el instalador. Se retiran las ofertas antiguas de brújula y farol, no los objetos poseídos. Las brújulas ya existentes quedan sin habilidad; comprueba las recetas personalizadas que hagan referencia a ellas. La receta `linterna-mitrilo` conserva el costo del farol. Actualiza también `rewards/mining.yml`, reinicia y verifica la revisión de los ítems en Minecraft. El JAR agrega automáticamente los nuevos ajustes y migra la bonificación de Bobina de Cobre con respaldo.

Al alcanzar Minería 10, AuraSkills ejecuta la entrega de un Cénit existente (`CONSUMABLE:MEJORA_ARMA1`). Verifica que el ID exista en el servidor antes de instalar las recompensas. No es retroactivo para niveles alcanzados antes de la instalación.
