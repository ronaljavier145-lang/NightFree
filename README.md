# NightFree 🦊

6 plugins gratis y de código abierto, hechos por NightFox. Cada uno funciona por separado.

- Servidor: Paper 26.3 · Java 25 o superior
- No necesitan otros plugins (PlaceholderAPI es opcional en NightCalendar)
- Mensajes, menús, sonidos, animaciones y horarios editables en `config.yml`

| Plugin | Qué hace | Comando |
|---|---|---|
| ☄ **NightMeteor** | Cae un meteorito, todos golpean el núcleo y reciben premio. No rompe bloques. | `/meteor` |
| ✧ **NightMerchant** | Aparece un mercader unos minutos, con ofertas limitadas para todo el servidor. | `/mercader` |
| ⚔ **NightNemesis** | Quien te mata varias veces seguidas es tu némesis; vengarte te da efectos y premios. Con chat entre rivales. | `/nemesis` |
| ☠ **NightRecap** | Guarda todas tus muertes: quién te hizo daño, con qué y cuánto. | `/recap` |
| ✦ **NightTrack** | Armas y herramientas cuentan bajas o bloques solas y suben de rango. | `/track` |
| 📅 **NightCalendar** | Premio diario por mes (diciembre, enero...) en un menú con fondo propio. Incluye el resource pack gratis. Los días que no entras se pierden. | `/calendario` |

## Comandos de administrador (OP)
- `/meteor start` · `aqui` · `stop` · `loot` · `reload`
- `/mercader start` · `aqui` · `stop` · `setspot` · `ofertas` · `reload`
- `/nemesis rewards [on|off]` · `reset <jugador>` · `reload`
- `/recap <jugador>` · `reload`
- `/track rewards weapon|tool <cantidad>` · `reload`
- `/calendario editar` · `reload` · `reset <jugador>`

Los jugadores recogen sus premios de rango con `/track claim`, y el premio por venganza con `/nemesis claim`.
Para hablarle a tu rival: `/nemesis msg <texto>`. Qué bloques cuentan y la ventana del item se cambian en el `config.yml` de NightTrack.

## NightCalendar 📅

Este es el último que sumamos y llevamos un buen tiempo trabajando en él. Queríamos un calendario de premios que no se viera como un cofre más, así que cada mes tiene su propio fondo.

- Un premio por día; si no entras, ese día se pierde
- Premio por racha (3, 7, 14 y 30 días) y extra para VIP (`nightcalendar.vip`)
- `/calendario reclamar` para cobrar sin abrir el menú, o haciendo clic en el aviso al entrar
- `/calendario top` de rachas y de días (`top dias`)
- `/calendario pack` para volver a recibir el resource pack
- Con el inventario lleno no deja reclamar, así no se pierde nada
- Los premios se editan dentro del juego con `/calendario editar`: items, nombre, icono, lore y comandos
- Comandos con `{player}`, `{day}`, `{month}`... y PlaceholderAPI si lo tienes

El fondo viene en un resource pack gratis (`NightCalendar/pack/NightCalendar-pack.zip`). El plugin se lo ofrece al jugador cuando abre el calendario y, si no lo acepta, el menú funciona igual. Si quieres cambiar los dibujos, están en `NightCalendar/pack-tools/GenPack.java`.

## Compilar
Con Maven y Java 25 o superior, en esta carpeta:

```
mvn package
```

Cada `.jar` queda en la carpeta `target` de su plugin. Cópialo a `plugins` y reinicia el servidor.

## Estado
NightCalendar va por la 1.5.1 y los demás por la 1.3.1. Si encuentras un fallo, abre un *issue* con el error de la consola y lo que hiciste antes.

## Licencia
MIT: puedes usarlos y modificarlos.
