# Turnos: funcionamiento del turn tracker

Este documento describe el flujo de combate implementado por HitosManager en el componente del turn tracker. Las formulas de iniciativa se documentan en [Hitos.md](./Hitos.md).

Java usará una estructura de stack o alguna más óptima.

## Inicio del combate

El flujo de combate comenzará con el botón "Empezar combate", el cual presentará un modal con las fichas de la mesa. Solo los personajes marcados se incorporan al turn tracker; los demas quedan fuera y no aparecerán en el stack de turnos.

Para cada participante se puede introducir manualmente una tirada de tres dados o un total de iniciativa. Si no se introduce un resultado, la aplicacion tira la iniciativa automaticamente. Las tiradas manuales de dados deben contener tres valores del 1 al 10; el total manual debe ser un entero no negativo.

Una vez se han seleccionado todos los personajes, se pulsará Iniciar. El diálogo desaparecerá y podremos ver en el turn tracker a los personajes elegidos.

- Cada participante tendrá, a la derecha del nombre, botones con iconos para retirarlo del turn tracker, repetir su tirada o introducir una iniciativa manual. Retirarlo del tracker no elimina su ficha de la mesa.

A la derecha de los botones se mostrará la iniciativa total y, si procede, el desglose de la tirada (X, X, X).

Al pulsar **Siguiente turno**, el cursor avanza sin abrir un diálogo. Al terminar la cola se abre el diálogo de la siguiente ronda, con todas las fichas de la mesa: los participantes actuales aparecen marcados y el resto desmarcados. Se puede marcar o desmarcar cualquier personaje para definir quién participa en la ronda siguiente.

Para cada personaje seleccionado se puede introducir una tirada manual, igual que al iniciar el combate. Si se deja la iniciativa automática, el sistema realiza una nueva tirada. Los personajes retirados dejan el turn tracker, pero sus fichas permanecen en la mesa.

## Orden e iniciativa

Los participantes se ordenan de mayor a menor iniciativa. El tracker muestra el total y, si se introdujeron o tiraron dados, su desglose ordenado. Desde cada participante se puede repetir la tirada o introducir una iniciativa manual.

Cuando una iniciativa cambia, el orden se recalcula y se conserva el personaje cuyo turno estaba activo. Antes de avanzar se puede ajustar manualmente la iniciativa de un participante.

Al llegar al final del orden, el turno vuelve al primer participante y aumenta la ronda. Reiniciar el tracker borra el orden, las iniciativas y la ronda. Este estado se conserva en memoria y se pierde al reiniciar la API.
