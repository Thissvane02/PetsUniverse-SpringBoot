package com.example.petsuniverse.service;

import com.example.petsuniverse.repository.UsuarioRepository;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/** Verificación del correo nuevo antes de sustituir el correo de la cuenta. */
@Service
public class CambioCorreoService {
    private static final String SESSION_KEY = "cambioCorreoPendiente";
    private static final long DURACION_SEGUNDOS = 10 * 60;
    private static final long ESPERA_REENVIO_SEGUNDOS = 60;
    private static final int MAX_INTENTOS = 5;
    private static final int MAX_ENVIOS = 3;
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UsuarioRepository usuarios;
    private final JavaMailSender mailSender;
    private final String from;

    public CambioCorreoService(UsuarioRepository usuarios, JavaMailSender mailSender,
            @Value("${SMTP_FROM:no-reply@petsuniverse.local}") String from) {
        this.usuarios = usuarios;
        this.mailSender = mailSender;
        this.from = from;
    }

    public void solicitar(HttpSession session, Integer usuarioId, String correoActual, String correoNuevo) {
        String destino = correoNuevo == null ? "" : correoNuevo.trim();
        if (destino.length() > 45 || !EMAIL.matcher(destino).matches()) {
            throw new IllegalArgumentException("Ingresa un correo válido de máximo 45 caracteres.");
        }
        if (destino.equalsIgnoreCase(correoActual)) {
            throw new IllegalArgumentException("Ese ya es el correo de tu cuenta.");
        }
        if (usuarios.findByEmailIgnoreCase(destino)
                .filter(registrado -> !registrado.getIdUsuario().equals(usuarioId)).isPresent()) {
            throw new IllegalArgumentException("Ese correo ya está asociado a otra cuenta.");
        }

        long ahora = Instant.now().getEpochSecond();
        Pendiente anterior = pendiente(session);
        int envios = 1;
        if (anterior != null && ahora <= anterior.expiraEn) {
            if (ahora - anterior.ultimoEnvio < ESPERA_REENVIO_SEGUNDOS) {
                throw new IllegalArgumentException("Espera un minuto antes de solicitar otro código.");
            }
            if (anterior.envios >= MAX_ENVIOS) {
                throw new IllegalArgumentException("Ya solicitaste varios códigos. Inténtalo de nuevo en 10 minutos.");
            }
            envios = anterior.envios + 1;
        }

        String codigo = String.format("%06d", RANDOM.nextInt(1_000_000));
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        Pendiente nuevo = new Pendiente(usuarioId, destino, Base64.getEncoder().encodeToString(digest(salt, codigo)), Base64.getEncoder().encodeToString(salt),
                ahora + DURACION_SEGUNDOS, ahora, 0, envios);

        SimpleMailMessage mensaje = new SimpleMailMessage();
        mensaje.setFrom(from);
        mensaje.setTo(destino);
        mensaje.setSubject("Confirma tu nuevo correo | Pets Universe");
        mensaje.setText("Hola,\n\nUsa este código para confirmar el cambio de correo de tu cuenta Pets Universe:\n\n"
                + codigo + "\n\nEl código vence en 10 minutos y solo puede usarse una vez. Si no solicitaste este cambio, ignora este mensaje.");
        mailSender.send(mensaje);
        session.setAttribute(SESSION_KEY, nuevo);
    }

    public String confirmar(HttpSession session, Integer usuarioId, String codigoIngresado) {
        Pendiente p = pendiente(session);
        if (p == null) throw new IllegalArgumentException("Solicita primero un código para tu nuevo correo.");
        if (!p.usuarioId.equals(usuarioId)) {
            session.removeAttribute(SESSION_KEY);
            throw new IllegalArgumentException("La solicitud de cambio de correo ya no es válida. Solicita un código nuevo.");
        }
        long ahora = Instant.now().getEpochSecond();
        if (ahora > p.expiraEn) {
            session.removeAttribute(SESSION_KEY);
            throw new IllegalArgumentException("El código venció. Solicita uno nuevo.");
        }
        String codigo = codigoIngresado == null ? "" : codigoIngresado.trim();
        byte[] salt = Base64.getDecoder().decode(p.salt);
        boolean formatoValido = codigo.matches("[0-9]{6}");
        boolean coincide = formatoValido
                && MessageDigest.isEqual(digest(salt, codigo), Base64.getDecoder().decode(p.codigoDigest));
        if (!coincide) {
            int intentos = p.intentos + 1;
            if (intentos >= MAX_INTENTOS) {
                session.removeAttribute(SESSION_KEY);
                throw new IllegalArgumentException("Se agotaron los intentos. Solicita un código nuevo.");
            }
            session.setAttribute(SESSION_KEY, new Pendiente(p.usuarioId, p.correo, p.codigoDigest, p.salt,
                    p.expiraEn, p.ultimoEnvio, intentos, p.envios));
            throw new IllegalArgumentException("El código no coincide. Te quedan " + (MAX_INTENTOS - intentos) + " intentos.");
        }
        if (usuarios.findByEmailIgnoreCase(p.correo)
                .filter(registrado -> !registrado.getIdUsuario().equals(usuarioId)).isPresent()) {
            session.removeAttribute(SESSION_KEY);
            throw new IllegalArgumentException("Ese correo ya está asociado a otra cuenta. Solicita un código para otra dirección.");
        }
        session.removeAttribute(SESSION_KEY);
        return p.correo;
    }

    public boolean tieneSolicitudPendiente(HttpSession session) {
        Pendiente p = pendiente(session);
        if (p == null) return false;
        if (Instant.now().getEpochSecond() > p.expiraEn) {
            session.removeAttribute(SESSION_KEY);
            return false;
        }
        return true;
    }

    public String correoPendiente(HttpSession session) {
        Pendiente p = pendiente(session);
        return p == null ? "" : p.correo;
    }

    public void notificarCambioCompletado(String correoAnterior, String correoNuevo) {
        try {
            SimpleMailMessage mensaje = new SimpleMailMessage();
            mensaje.setFrom(from);
            mensaje.setTo(correoAnterior);
            mensaje.setSubject("Se actualizó el correo de tu cuenta | Pets Universe");
            mensaje.setText("El correo asociado a tu cuenta Pets Universe se cambió a " + correoNuevo
                    + ". Si no reconoces este cambio, comunícate con soporte.");
            mailSender.send(mensaje);
        } catch (RuntimeException ex) {
            org.slf4j.LoggerFactory.getLogger(CambioCorreoService.class)
                    .warn("No se pudo enviar el aviso del cambio de correo a la dirección anterior.", ex);
        }
    }

    private Pendiente pendiente(HttpSession session) {
        Object value = session.getAttribute(SESSION_KEY);
        return value instanceof Pendiente p ? p : null;
    }

    private byte[] digest(byte[] salt, String value) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update(salt);
            return sha.digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("No se pudo validar el código de correo.", ex);
        }
    }

    private record Pendiente(Integer usuarioId, String correo, String codigoDigest, String salt,
                             long expiraEn, long ultimoEnvio, int intentos, int envios)
            implements java.io.Serializable { }
}
