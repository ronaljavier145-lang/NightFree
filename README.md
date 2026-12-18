# NightFree 🦊

5 plugins gratis y de código abierto, hechos por NightFox. Cada uno funciona por separado.

- Servidor: Paper 26.3 · Java 25 o superior
- Sin dependencias y sin internet
- Mensajes, menús, sonidos, animaciones y horarios editables en `config.yml`

| Plugin | Qué hace | Comando |
|---|---|---|
| ☄ **NightMeteor** | Cae un meteorito, todos golpean el núcleo y reciben premio. No rompe bloques. | `/meteor` |
| ✧ **NightMerchant** | Aparece un mercader unos minutos, con ofertas limitadas para todo el servidor. | `/mercader` |
| ⚔ **NightNemesis** | Quien te mata varias veces seguidas es tu némesis; vengarte te da efectos y premios. Con chat entre rivales. | `/nemesis` |
| ☠ **NightRecap** | Guarda todas tus muertes: quién te hizo daño, con qué y cuánto. | `/recap` |
| ✦ **NightTrack** | Armas y herramientas cuentan bajas o bloques solas y suben de rango. | `/track` |

## Comandos de administrador (OP)
- `/meteor start` · `aqui` · `stop` · `loot` · `reload`
- `/mercader start` · `aqui` · `stop` · `setspot` · `ofertas` · `reload`
- `/nemesis rewards [on|off]` · `reset <jugador>` · `reload`
- `/recap <jugador>` · `reload`
- `/track rewards weapon|tool <cantidad>` · `reload`

Los jugadores recogen sus premios de rango con `/track claim`, y el premio por venganza con `/nemesis claim`.
Para hablarle a tu rival: `/nemesis msg <texto>`. Qué bloques cuentan y la ventana del item se cambian en el `config.yml` de NightTrack.

## Compilar
Con Maven y Java 25 o superior, en esta carpeta:

```
mvn package
```

Cada `.jar` queda en la carpeta `target` de su plugin. Cópialo a `plugins` y reinicia el servidor.

## Estado
Versión 1.3.1. Si encuentras un fallo, abre un *issue* con el error de la consola y lo que hiciste antes.

## Licencia
MIT: puedes usarlos y modificarlos.
