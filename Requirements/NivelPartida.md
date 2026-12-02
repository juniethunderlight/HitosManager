# Niveles de campana en HitosManager

Se sigue la tabla del nivel de la campaña del sistema hitos.

El maximo del nivel se presenta como aviso, no como bloqueo. Tambien se advierte si la suma de caracteristicas o habilidades no coincide con el presupuesto actual. Estos avisos no impiden guardar. La restriccion tecnica de la API es de 0 a 12 por valor, independientemente del nivel.

Al cambiar de nivel no se redistribuyen los puntos ya asignados a las fichas. El presupuesto mostrado pasa a ser el del nivel activo. La seleccion de nivel se guarda en `data/campaign.json`.