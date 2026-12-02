# Niveles de campana en HitosManager

Estos niveles son configuraciones disponibles en la aplicacion; no pretenden representar todos los niveles o variantes posibles del sistema Hitos.

| Nivel | Puntos de caracteristicas | Maximo por atributo | Puntos de habilidades | Drama inicial |
|---|---:|---:|---:|---:|
| Titanes | 30 | 12 | 50 | 2 |
| Heroes | 24 | 10 | 40 | 3 |
| Protagonistas | 18 | 9 | 40 | 4 |
| Gente | 16 | 7 | 35 | 5 |

El nivel activo determina los presupuestos usados al crear fichas, el maximo recomendado por atributo y el Drama inicial. El reparto de los presupuestos se explica en [Fichas.md](./Fichas.md).

El maximo del nivel se presenta como aviso, no como bloqueo. Tambien se advierte si la suma de caracteristicas o habilidades no coincide con el presupuesto actual. Estos avisos no impiden guardar. La restriccion tecnica de la API es de 0 a 12 por valor, independientemente del nivel.

Al cambiar de nivel no se redistribuyen los puntos ya asignados a las fichas. El presupuesto mostrado pasa a ser el del nivel activo. La seleccion de nivel se guarda en `data/campaign.json`.