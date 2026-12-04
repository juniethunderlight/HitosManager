# HitosManager

Aplicacion web para gestionar una mesa de rol del sistema Hitos, con una API REST en Spring Boot y una interfaz React con TypeScript.

Este proyecto parte de una aplicación de escritorio desarrollada en Java con JavaFX. Con ayuda de GitHub Copilot, la he migrado a una aplicación web con una interfaz en React y TypeScript y una API REST en Spring Boot. La migración toma como referencia el prototipo y los requisitos funcionales originales.

<img width="1612" height="922" alt="image" src="https://github.com/user-attachments/assets/a5a80594-5b03-4882-aceb-ae71b2bf0f01" />


## Requisitos tecnicos

- JDK 25
- Apache Maven 3.9 o posterior
- Node.js 24 y npm 11

## Documentacion

- [Reglas del sistema Hitos](./Requirements/Hitos.md)
- [Críticos y pifias](./Requirements/ResultadosEspeciales.md)
- [Funcionamiento de las fichas](./Requirements/Fichas.md)
- [Niveles de campana](./Requirements/NivelPartida.md)
- [Turnos y turn tracker](./Requirements/Turnos.md)

## Puesta en marcha

Necesitas JDK 25, Apache Maven 3.9 o posterior y Node.js 24 con npm 11. Comprueba que esten instalados y disponibles en `PATH`:

```powershell
java -version
mvn -version
node --version
npm --version
```

### Primera vez (o cuando cambien las dependencias)

Maven descarga las dependencias de la API al compilarla o iniciarla. Para instalar las dependencias de la interfaz, abre una terminal PowerShell en la raiz del proyecto y ejecuta:

```powershell
Set-Location frontend
npm install
```

### Cada vez que abras el proyecto

Abre la carpeta `HitosManager` en VS Code y abre dos terminales PowerShell en la raiz del proyecto. Deja cada servidor ejecutandose en su propia terminal.

En la primera terminal, inicia la API:

```powershell
mvn spring-boot:run
```

La API queda disponible en `http://localhost:8080`.

En la segunda terminal, inicia la interfaz:

```powershell
Set-Location frontend
npm run dev
```

Abre `http://localhost:5173` en el navegador. Vite reenvia las peticiones `/api` a la API de Spring Boot. Para apagar los servidores, pulsa `Ctrl+C` en cada terminal.

Si Vite indica `Found another Vite dev process`, significa que el frontend ya se encuentra ejecutandose. En ese caso no debes iniciar otro servidor:

1. Abre `http://localhost:5173`.
2. Si quieres reiniciar el servidor, pulsa `Ctrl+C` en la terminal donde estaba ejecutandose Vite y vuelve a ejecutar `npm run dev`.

No necesitas activar un entorno virtual de Python para ejecutar HitosManager. El entorno anterior corresponde a otro proyecto y no afecta a Maven ni a Vite.

Las fichas y el nivel de campana se conservan al cerrar la aplicacion. El combate y el registro de actividad se guardan en memoria, asi que se reinician al apagar la API; para seguir una partida, inicia un combate nuevo al volver a abrir el proyecto.

## Funcionalidad disponible

- Consulta los niveles de campana y sus puntos: `GET /api/campaigns`.
- Permite seleccionar el nivel de campana y plegar su panel de reglas; solo muestra los datos del nivel activo.
- Muestra avisos amarillos cuando una ficha supera el maximo por atributo o no coincide con el presupuesto de puntos del nivel seleccionado; permite guardar la ficha y corregirla despues.
- Guarda las fichas como archivos JSON y permite crear, eliminar y editar personajes, atributos y sus aspectos.
- Presenta las fichas en pestañas y permite crear, eliminar y cambiar el nombre de personajes.
- Calcula iniciativa, aguante, resistencia, defensa, defensa desprevenido, CAC y DIS.
- Permite lanzar aguante, una caracteristica o una caracteristica con habilidad desde cada ficha; las tiradas muestran los aspectos asociados.
- Lanza tres dados de diez caras ordenados de menor a mayor: `GET /api/dice/roll`. Tambien informa de pifias y criticos.
- El turn tracker permite elegir participantes, introducir iniciativas con tres dados o un total, y lanza automaticamente las iniciativas que falten al empezar el combate.
- Muestra el total y los dados de cada participante; permite repetir o introducir su iniciativa y ajustar manualmente la de cualquier participante antes de avanzar al siguiente turno.
- Al avanzar, se pueden incorporar personajes que no estaban seleccionados al inicio; los nuevos reciben una tirada automatica.
- Incluye controles para avanzar y reiniciar el orden de turnos.
- La consola web conserva las ultimas 100 tiradas y acciones de la sesion.

Cada ficha se guarda como un fichero JSON independiente en `data/characters`. Crear, editar o borrar desde la interfaz crea, actualiza o elimina ese fichero; los cambios sobreviven al reinicio de la API. El nivel seleccionado tambien se guarda en `data/campaign.json`. Los turnos y el registro de actividad se guardan en memoria y se reinician al apagarla.

Las acciones conjuntas y la curacion siguen pendientes de implementacion.

### Endpoints principales

- `GET /api/campaigns`: lista los niveles disponibles e indica cual esta seleccionado.
- `PUT /api/campaign`: selecciona el nivel con `{"level":"PEOPLE"}` (tambien `TITANS`, `HEROES` o `PROTAGONISTS`).
- `GET /api/characters`: lista de fichas.
- `POST /api/characters`: crea una ficha con nombre.
- `PUT /api/characters/{id}`: actualiza nombre, caracteristicas, habilidades y sus aspectos (`characteristicAspects` y `skillAspects`).
- `DELETE /api/characters/{id}`: borra la ficha y su fichero JSON.
- `POST /api/characters/{id}/rolls`: realiza una tirada de aguante, caracteristica o caracteristica con habilidad.
- `GET /api/turns`: consulta el orden y las iniciativas del combate.
- `POST /api/turns/start`: inicia el combate con `participantIds` e iniciativas manuales opcionales; las restantes se tiran automaticamente.
- `POST /api/turns/next`: acepta `addParticipantIds` para incorporar personajes y una iniciativa manual opcional antes de avanzar.
- `POST /api/turns/participants/{id}/initiative/roll` y `PUT /api/turns/participants/{id}/initiative`: repite o introduce la iniciativa de un participante.
- `DELETE /api/turns`: reinicia el orden de turnos.
- `GET /api/events`, `DELETE /api/events`: consulta o limpia la consola de actividad.

## Pruebas y compilacion

Desde la raiz, ejecuta las pruebas de la API:

```powershell
mvn test
```

Para comprobar la compilacion del frontend:

```powershell
cd frontend
npm run build
```

## Estructura

- `src/main/java`: API Spring Boot.
- `src/main/resources`: configuracion de Spring.
- `src/test/java`: pruebas de la API.
- `frontend/src`: interfaz React y TypeScript.


## Futuras implementaciones

### Acciones conjuntas

Una ficha podra elegir, entre sus acciones, realizar una accion conjunta donde podra elegir a otros personajes para que la ayuden a realizar la tirada.

### Curar personajes

Las fichas implementarán una barra de salud.
El master podrá curar a un personaje con un click.
Aparecerá un emergente que preguntara si quiere curar toda su salud o una cifra determinada (introducida en un campo de texto). El personaje se curará dependiendo de lo elegido.

### Puntos de drama

La ficha llevará un registro de los puntos de drama que un personaje posee y del máximo obtenible según el nivel de la campaña.

### Persistencia y despliegue

Se plantea sustituir el almacenamiento actual en archivos JSON por PostgreSQL, usando Spring Data JPA y Flyway para gestionar el acceso a datos y las migraciones del esquema. También se añadirá Docker Compose para facilitar el arranque del entorno. La migración deberá importar las fichas y la configuración de campaña existentes sin perder los datos.
