# Pets Universe — Spring Boot

Migración del sistema Java web a **Spring Boot 3.5.16**, Java 17, Maven, Spring MVC, Thymeleaf, Spring Data JPA y MySQL. La estructura mantiene `controller`, `controller/api`, `entity`, `repository`, `service` y `resources/templates`, como en el proyecto de IntelliJ de referencia.

## Requisitos y puesta en marcha

1. Java 17 y MySQL.
2. Crear/usar el esquema `PetsUniverse` ejecutando el SQL original del proyecto. La aplicación usa los nombres de tablas y columnas de ese esquema y `ddl-auto=validate`; Flyway baselínea el esquema existente en V2 y aplica las migraciones nuevas antes de validar JPA.
3. En desarrollo local se usa el perfil `local`, que conserva la conexión habitual a `localhost:3307/PetsUniverse` con `root` y contraseña vacía; puedes sobrescribirla con `DB_URL`, `DB_USER` y `DB_PASSWORD`. En producción activa `SPRING_PROFILES_ACTIVE=prod` y define esas tres variables obligatoriamente.
4. En bases ya existentes, Flyway toma V2 como línea base y ejecuta automáticamente V3, que agrega el estado de lectura de las notificaciones. La migración comprueba si la columna ya existe para admitir instalaciones donde se aplicó manualmente. En instalaciones nuevas, importar primero el esquema SQL original.
5. Abrir `pom.xml` como proyecto Maven en IntelliJ y ejecutar `com.example.petsuniverse.PetsUniverseApplication`, o compilar con `mvn -DskipTests package`. La aplicación queda en <http://localhost:8081/>.

### Configurar y usar recuperación de contraseña

La vista está en `/recuperar-clave` y el enlace también aparece en Login. Para enviar correos, define estas variables en la misma terminal desde la que inicias Spring Boot; usa las credenciales SMTP de una cuenta habilitada para enviar correo:

```powershell
$env:SMTP_HOST = "smtp.tu-proveedor.com"
$env:SMTP_PORT = "587"
$env:SMTP_USER = "tu-cuenta@dominio.com"
$env:SMTP_PASSWORD = "tu-clave-smtp"
$env:SMTP_AUTH = "true"
$env:SMTP_STARTTLS = "true"
$env:SMTP_FROM = $env:SMTP_USER
$env:APP_BASE_URL = "http://localhost:8081"
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$bytes = New-Object byte[] 32
$rng.GetBytes($bytes)
$env:RECOVERY_SECRET = [Convert]::ToBase64String($bytes)
$rng.Dispose()
```

Mantén la misma `RECOVERY_SECRET` mientras haya enlaces activos. Después inicia o reinicia la aplicación desde esa terminal. El usuario abre **¿Olvidaste tu contraseña?**, escribe su correo registrado y recibe un enlace firmado, de un solo uso, válido durante 30 minutos. El formulario verifica la política de contraseña y la confirmación; al guardar, almacena la clave con BCrypt y vuelve inválido el enlace. La respuesta de solicitud no revela si un correo está registrado. Para producción, `APP_BASE_URL` debe ser la URL HTTPS pública de la aplicación.

El catálogo inicial de servicios **no se inventa ni se duplica**. `V2__catalogo_servicios_pets_universe.sql` sirve para revisar los servicios y categorías presentes; los administradores deben gestionar nombres, precios, duración, categoría y estado en el sistema. El Landing Page solo muestra los servicios activos que corresponden al catálogo de cinco servicios.

## Módulos y rutas

- Público: `/`, `/login`, `/registro`, `/recuperar-clave`.
- Cuenta de cliente: `/cuenta`, `/cuenta/perfil`, `/cuenta/mascotas`, `/cuenta/citas`.
- Panel administrativo: CRUD Thymeleaf por entidad (por ejemplo `/usuario`, `/mascota`, `/servicio`, `/veterinario`, `/cita`) y API REST bajo `/api/...`.
- Cerrar sesión: `POST /logout`.

## Reglas de negocio y seguridad

- `Usuario` no tiene atributo ni columna `username`; el inicio de sesión usa correo electrónico.
- No hay credenciales de acceso codificadas ni una cuenta demo por defecto: Registro crea una cuenta en la base configurada y Login valida las cuentas existentes por correo.
- Contraseñas nuevas se guardan con BCrypt. Al iniciar sesión, se admiten hashes heredados SHA-256 o texto plano del sistema anterior y se actualizan a BCrypt después de autenticar correctamente.
- Las rutas de cuenta requieren usuario autenticado y activo. Las rutas administrativas requieren rol/tipo administrador; la autorización se vuelve a comprobar contra MySQL por solicitud.
- Cada mascota se crea ligada al usuario de sesión. Las consultas de mascotas y citas se filtran por ese propietario. Si el usuario se deshabilita, sus mascotas dejan de estar disponibles para el cliente; los registros se conservan.
- Las citas se guardan en MySQL al confirmar y se consultan en el historial del propietario. Solo se ofrecen servicios y veterinarios activos.
- No se implementa caja ni facturación. Las columnas antiguas de tesorería, si existen en el esquema, permanecen únicamente por compatibilidad y no se leen ni se usan en la aplicación.
- Las claves CSRF permanecen habilitadas por Spring Security para solicitudes POST.
- La recuperación usa un enlace firmado de un solo uso (30 minutos) y envía el enlace por SMTP. Configura `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_AUTH`, `SMTP_STARTTLS`, `SMTP_FROM`, `APP_BASE_URL` y `RECOVERY_SECRET` (mínimo 32 caracteres aleatorios). Sin secreto válido, la recuperación informa que no está configurada y no emite enlaces inseguros.

## Organización

`controller` contiene vistas, `controller.api` expone los endpoints REST existentes, `service` concentra validaciones y reglas de negocio, `repository` define consultas JPA, `entity` mapea el esquema MySQL y `resources/templates` contiene las vistas Thymeleaf. Los recursos estáticos están bajo `resources/static`.

La compilación se verificó con `mvn -DskipTests package`. No se ejecutó la suite de pruebas.
