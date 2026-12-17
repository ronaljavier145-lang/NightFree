# NightFree 🦊

5 plugins gratis y de código abierto, hechos por NightFox. Cada uno funciona por separado.

- Servidor: Paper 26.3 · Java 25 o superior
- Sin dependencias y sin internet
- Mensajes en español con colores, editables en `config.yml`

| Plugin | Qué hace | Comando |
|---|---|---|
| ☄ **NightMeteor** | Cae un meteorito, todos golpean el núcleo y reciben premio. No rompe bloques. | `/meteor` |
| ✧ **NightMerchant** | Aparece un mercader unos minutos, con ofertas limitadas para todo el servidor. | `/mercader` |
| ⚔ **NightNemesis** | Quien te mata varias veces seguidas es tu némesis; vengarte te da efectos. | `/nemesis` |
| ☠ **NightRecap** | Al morir muestra quién te hizo daño, con qué y cuánto. | `/recap` |
| ✦ **NightTrack** | El arma cuenta sus bajas y sube de rango. | `/track` |

## Comandos de administrador (OP)
- `/meteor start` · `aqui` · `stop` · `reload`
- `/mercader start` · `aqui` · `stop` · `setspot` · `reload`
- `/nemesis reset <jugador>` · `reload`
- `/recap <jugador>` · `reload`
- `/track reload`

## Compilar
Con Maven y Java 25 o superior, en esta carpeta:

```
mvn package
```

Cada `.jar` queda en la carpeta `target` de su plugin. Cópialo a `plugins` y reinicia el servidor.

## Estado
Versión 1.0.0, primera versión. Si encuentras un fallo, abre un *issue* con el error de la consola y lo que hiciste antes.

## Licencia
MIT: puedes usarlos y modificarlos.
