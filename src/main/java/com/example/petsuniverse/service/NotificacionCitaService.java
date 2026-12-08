package com.example.petsuniverse.service;

import com.example.petsuniverse.entity.Cita;
import com.example.petsuniverse.entity.Usuario;
import java.net.URI;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

/** Sends appointment confirmations only through providers explicitly configured by the operator. */
@Service
public class NotificacionCitaService {
    private static final Logger log = LoggerFactory.getLogger(NotificacionCitaService.class);
    private final JavaMailSender mailSender;
    private final PreferenciaNotificacionService preferencias;
    private final boolean correoHabilitado;
    private final String remitenteCorreo;
    private final String sid;
    private final String token;
    private final String origenWhatsapp;

    public NotificacionCitaService(JavaMailSender mailSender, PreferenciaNotificacionService preferencias,
            @Value("${app.notifications.email-enabled:false}") boolean correoHabilitado,
            @Value("${SMTP_FROM:}") String remitenteCorreo,
            @Value("${app.notifications.twilio.account-sid:}") String sid,
            @Value("${app.notifications.twilio.auth-token:}") String token,
            @Value("${app.notifications.twilio.whatsapp-from:}") String origenWhatsapp) {
        this.mailSender = mailSender;
        this.preferencias = preferencias;
        this.correoHabilitado = correoHabilitado;
        this.remitenteCorreo = remitenteCorreo;
        this.sid = sid;
        this.token = token;
        this.origenWhatsapp = origenWhatsapp;
    }

    public Entrega enviarConfirmacion(Usuario usuario, Cita cita) {
        return enviarAvisoUsuario(usuario, cita, "Confirmación de cita");
    }

    public Entrega enviarAvisoUsuario(Usuario usuario, Cita cita, String asunto) {
        if (usuario == null || cita == null) return new Entrega(false, false, "No se encontraron los datos del destinatario o de la cita.");
        var preferencia = preferencias.consultar(usuario.getIdUsuario());
        String estado = cita.getEstadoCita() == null ? "" : cita.getEstadoCita().getNombreEstado();
        String detalle = asunto + ". Mascota: " + cita.getMascota().getNombre() + ". Fecha y hora: "
                + cita.getFecha().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + " a las "
                + cita.getHora().format(DateTimeFormatter.ofPattern("h:mm a", Locale.forLanguageTag("es-CO")))
                + ". Servicio: " + cita.getServicio().getDescripcion()
                + (estado.isBlank() ? "." : ". Estado: " + estado + ".")
                + " Puedes consultar más detalles en Mis Citas de Pets Universe.";
        boolean correo = false, whatsapp = false;
        if (preferencia.recibeCorreo() && usuario.getEmail() != null && !usuario.getEmail().isBlank()) {
            correo = enviarCorreo(usuario.getEmail(), asunto + " · Pets Universe", detalle);
        }
        if (preferencia.recibeWhatsapp() && usuario.getNumTelefono() != null && !usuario.getNumTelefono().isBlank()) {
            whatsapp = enviarWhatsapp(usuario.getNumTelefono(), "Hola " + usuario.getNombre() + ". " + detalle);
        }
        return new Entrega(correo, whatsapp,
                (preferencia.recibeCorreo() && !correo ? "Correo sin proveedor configurado o entrega fallida. " : "")
                + (preferencia.recibeWhatsapp() && !whatsapp ? "WhatsApp requiere credenciales Twilio válidas. " : ""));
    }

    /** Envía al profesional el aviso de asignación, cambio o cancelación de una cita. */
    public boolean enviarAvisoVeterinario(Cita cita, String tipoAviso) {
        if (!correoHabilitado) {
            log.warn("Aviso de cita al veterinario no enviado: SMTP está deshabilitado.");
            return false;
        }
        if (cita == null || cita.getVeterinario() == null || cita.getVeterinario().getUsuario() == null) return false;
        Usuario veterinario = cita.getVeterinario().getUsuario();
        String destino = veterinario.getEmail();
        if (destino == null || destino.isBlank()) return false;

        String mascota = cita.getMascota() == null ? "mascota" : cita.getMascota().getNombre();
        String titular = cita.getMascota() == null || cita.getMascota().getUsuario() == null ? ""
                : " Titular: " + cita.getMascota().getUsuario().getNombre() + " "
                        + cita.getMascota().getUsuario().getApellido() + ".";
        String servicio = cita.getServicio() == null ? "" : " Servicio: " + cita.getServicio().getDescripcion() + ".";
        String fechaHora = cita.getFecha() == null || cita.getHora() == null ? ""
                : " Fecha y hora: " + cita.getFecha().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + " "
                        + cita.getHora().format(DateTimeFormatter.ofPattern("h:mm a", Locale.forLanguageTag("es-CO"))) + ".";
        boolean cancelada = tipoAviso.toLowerCase(Locale.ROOT).contains("cancel")
                || tipoAviso.toLowerCase(Locale.ROOT).contains("anul");
        String estado = cancelada ? " Estado: Cancelada."
                : cita.getEstadoCita() == null ? "" : " Estado: " + cita.getEstadoCita().getNombreEstado() + ".";
        String asunto = tipoAviso + " · Pets Universe";
        String mensaje = "Hola " + veterinario.getNombre() + ".\n\n"
                + "Hay una actualización en tu agenda: " + tipoAviso + ".\n"
                + "Mascota: " + mascota + "." + servicio + fechaHora + estado + titular
                + "\n\nConsulta el detalle desde Mi agenda en Pets Universe.";
        try {
            SimpleMailMessage mail = new SimpleMailMessage();
            mail.setTo(destino.trim());
            mail.setSubject(asunto);
            mail.setText(mensaje);
            mailSender.send(mail);
            return true;
        } catch (RuntimeException ex) {
            log.warn("No se pudo enviar el aviso de cita al veterinario.");
            return false;
        }
    }

    private boolean enviarCorreo(String destino, String asunto, String detalle) {
        if (!correoHabilitado) return false;
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            if (remitenteCorreo != null && !remitenteCorreo.isBlank()) message.setFrom(remitenteCorreo.trim());
            message.setTo(destino);
            message.setSubject(asunto);
            message.setText(detalle);
            mailSender.send(message);
            return true;
        } catch (RuntimeException ex) {
            log.warn("No se pudo enviar la notificación de cita por correo.");
            return false;
        }
    }

    private boolean enviarWhatsapp(String telefono, String mensaje) {
        if (sid.isBlank() || token.isBlank() || origenWhatsapp.isBlank()) return false;
        String digitos = telefono.replaceAll("\\D", "");
        if (digitos.length() < 10 || digitos.length() > 15) return false;
        String destino = digitos.startsWith("57") ? "+" + digitos : "+57" + digitos;
        String from = origenWhatsapp.startsWith("whatsapp:") ? origenWhatsapp : "whatsapp:" + origenWhatsapp;
        try {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(Duration.ofSeconds(5));
            factory.setReadTimeout(Duration.ofSeconds(8));
            RestTemplate client = new RestTemplate(factory);
            HttpHeaders headers = new HttpHeaders();
            headers.setBasicAuth(sid, token);
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
            body.add("From", from);
            body.add("To", "whatsapp:" + destino);
            body.add("Body", mensaje);
            var respuesta = client.postForEntity(URI.create("https://api.twilio.com/2010-04-01/Accounts/" + sid + "/Messages.json"),
                    new HttpEntity<>(body, headers), String.class);
            return respuesta.getStatusCode().is2xxSuccessful();
        } catch (RestClientException | IllegalArgumentException ex) {
            log.warn("No se pudo enviar la notificación de cita por WhatsApp.");
            return false;
        }
    }

    public record Entrega(boolean correoEnviado, boolean whatsappEnviado, String detalle) { }
}
