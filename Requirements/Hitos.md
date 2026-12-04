# Reglas de [Hitos](https://www.nosolorol.com/hitos) contempladas en el codigo

Este documento describe los elementos y calculos del sistema [Hitos](https://www.nosolorol.com/hitos) (Nosolorol) que utiliza el proyecto. No pretende ser una descripcion completa del sistema ni sustituir sus reglas oficiales.

La gestion de fichas, niveles de campana y turnos se describe en [Fichas.md](./Fichas.md), [NivelPartida.md](./NivelPartida.md) y [Turnos.md](./Turnos.md).

## Caracteristicas y habilidades

Las caracteristicas que utiliza el codigo son Fortaleza, Voluntad, Reflejos e Intelecto.

Las habilidades que utiliza son Forma Fisica, Combate, Interaccion, Percepcion, Subterfugio, Cultura y Profesion.

Tanto las características como las habilidades van acompañadas de una frase denominada "aspecto" que la describe.

## Dados y resultados especiales

Las tiradas utilizan tres dados de diez caras, con resultados del 1 al 10. El codigo los ordena de menor a mayor y los identifica como minimo (m), central (C) y maximo (M). En las pruebas de personaje se suma el dado central a la base de la prueba.

Estos resultados son especiales:

- **Pifia doble:** los dos dados menores muestran 1.
- **Pifia triple:** los tres dados muestran 1.
- **Critico doble:** los dos dados mayores muestran 10.
- **Critico triple:** los tres dados muestran 10.

## Valores derivados

El redondeo es siempre hacia abajo.

| Valor | Formula implementada |
|---|---|
| Iniciativa base | Reflejos + Intelecto / 2 |
| Aguante | Fortaleza + Voluntad / 2 |
| Resistencia total | Aguante x 3 |
| Defensa | maximo entre Forma Fisica y Combate, + 5 |
| Defensa desprevenido | Defensa - 2 |
| CAC | (Fortaleza + Combate) / 4 |
| DIS | Combate / 4 |

## Nivel de la campaña

El nivel activo determina los presupuestos usados al crear fichas, el maximo recomendado por atributo y el Drama inicial.

| Nivel | Puntos de caracteristicas | Maximo por atributo | Puntos de habilidades | Drama inicial |
|---|---:|---:|---:|---:|
| Titanes | 30 | 12 | 50 | 2 |
| Heroes | 24 | 10 | 40 | 3 |
| Protagonistas | 18 | 9 | 40 | 4 |
| Gente | 16 | 7 | 35 | 5 |

## Tiradas

- **Iniciativa:** iniciativa base + dado central.
- **Aguante:** Aguante + dado central.
- **Caracteristica:** valor de la caracteristica elegida + una cuarta parte entera del presupuesto de habilidades del nivel de campana activo + dado central. Es una adaptacion implementada por el proyecto; consulta los presupuestos en [NivelPartida.md](./NivelPartida.md). El calculo usa el presupuesto y no el promedio de habilidades de la ficha.
- **Caracteristica + habilidad:** valor de la caracteristica elegida + valor de la habilidad elegida + dado central.