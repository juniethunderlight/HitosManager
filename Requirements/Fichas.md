# Fichas: funcionamiento en HitosManager

Este documento describe como la aplicacion crea, edita y guarda fichas. Las caracteristicas, habilidades y formulas del sistema se describen en [Hitos.md](./Hitos.md).

## Datos y creacion

Cada ficha incluye un nombre, las caracteristicas y habilidades indicadas en [Hitos.md](./Hitos.md), y los puntos de Drama iniciales del nivel de campana activo.

Al crear una ficha, el codigo reparte por igual los presupuestos de caracteristicas y habilidades del nivel activo. Si quedan puntos sobrantes, asigna uno adicional a los primeros atributos de cada lista hasta repartirlos todos. Los presupuestos se detallan en [NivelPartida.md](./NivelPartida.md).

## Edicion y validacion

Las fichas se pueden renombrar y editar. La API requiere exactamente las caracteristicas y habilidades esperadas y limita sus valores enteros al rango de 0 a 12.

El maximo del nivel de campana y la suma de puntos funcionan como avisos, no como bloqueos para guardar. El unico limite tecnico por valor es de 0 a 12.

## Acciones y persistencia

Desde una ficha se pueden lanzar pruebas de Aguante, Caracteristica y Caracteristica + habilidad. La iniciativa se gestiona desde el turn tracker, descrito en [Turnos.md](./Turnos.md).

Cada ficha se guarda como un archivo JSON independiente en `data/characters`. Crear, editar o eliminar una ficha crea, actualiza o elimina su archivo.

Los puntos de Drama se asignan y muestran, pero su gasto y recuperacion aun no estan implementados.