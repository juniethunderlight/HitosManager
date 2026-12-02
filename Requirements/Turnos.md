# Turnos: funcionamiento del turn tracker

Este documento describe el flujo de combate implementado por HitosManager. Las formulas de iniciativa se documentan en [Hitos.md](./Hitos.md).

## Inicio del combate

El dialogo de inicio muestra las fichas de la mesa. Solo los personajes marcados se incorporan al turn tracker; los demas quedan fuera. Actualmente el dialogo abre con todas las fichas marcadas y permite desmarcar las que no participen.

Para cada participante se puede introducir manualmente una tirada de tres dados o un total de iniciativa. Si no se introduce un resultado, la aplicacion tira la iniciativa automaticamente. Las tiradas manuales de dados deben contener tres valores del 1 al 10; el total manual debe ser un entero no negativo.

## Orden e iniciativa

Los participantes se ordenan de mayor a menor iniciativa. El tracker muestra el total y, si se introdujeron o tiraron dados, su desglose ordenado. Desde cada participante se puede repetir la tirada o introducir una iniciativa manual.

Cuando una iniciativa cambia, el orden se recalcula y se conserva el personaje cuyo turno estaba activo. Antes de avanzar se puede ajustar manualmente la iniciativa de un participante.

Al avanzar tambien se pueden marcar personajes que no estaban en el combate. Solo los marcados se incorporan; reciben una tirada automatica de iniciativa y luego pueden ajustarse desde el tracker.

Al llegar al final del orden, el turno vuelve al primer participante y aumenta la ronda. Reiniciar el tracker borra el orden, las iniciativas y la ronda. Este estado se conserva en memoria y se pierde al reiniciar la API.
