package com.example.petsuniverse.controller;

import com.example.petsuniverse.entity.Cita;
import com.example.petsuniverse.entity.Usuario;
import com.example.petsuniverse.repository.CitaRepository;
import com.example.petsuniverse.repository.VeterinarioHasDisponibilidadRepository;
import com.example.petsuniverse.repository.VeterinarioRepository;
import com.example.petsuniverse.service.TipoDocumentoService;
import com.example.petsuniverse.service.UsuarioService;
import com.example.petsuniverse.service.VeterinarioService;
import com.example.petsuniverse.service.CambioCorreoService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Secciones de solo consulta y perfil propio para el veterinario autenticado. */
@Controller
public class PanelVeterinarioController {
    private static final int MAX_CITAS = 20;
    private static final int DIAS_AGENDA = 30;

    private final UsuarioService usuarios;
    private final VeterinarioRepository veterinarios;
    private final VeterinarioHasDisponibilidadRepository horarios;
    private final CitaRepository citas;
    private final VeterinarioService veterinarioService;
    private final TipoDocumentoService documentos;
    private final CambioCorreoService cambioCorreo;

    public PanelVeterinarioController(UsuarioService usuarios,
            VeterinarioRepository veterinarios,
            VeterinarioHasDisponibilidadRepository horarios,
            CitaRepository citas,
            VeterinarioService veterinarioService,
            TipoDocumentoService documentos,
            CambioCorreoService cambioCorreo) {
        this.usuarios = usuarios;
        this.veterinarios = veterinarios;
        this.horarios = horarios;
        this.citas = citas;
        this.veterinarioService = veterinarioService;
        this.documentos = documentos;
        this.cambioCorreo = cambioCorreo;
    }

    @GetMapping("/panel-veterinario")
    public String inicio() {
        return "redirect:/panel-veterinario/agenda";
    }

    @GetMapping("/panel-veterinario/agenda")
    public String agenda(HttpSession session, Model model) {
        Integer usuarioId = usuarioId(session);
        Usuario usuario = usuarios.buscarPorId(usuarioId).orElseThrow();
        var perfil = veterinarios.findFirstByUsuario_IdUsuarioAndUsuario_EstadoTrue(usuarioId).orElse(null);
        java.time.LocalDateTime ahora = java.time.LocalDateTime.now(java.time.ZoneId.of("America/Bogota"));
        LocalDate hoy = ahora.toLocalDate();
        List<Cita> proximas = perfil == null ? List.of() : citas.findAgendaVeterinario(
                usuarioId, hoy, ahora.toLocalTime(), hoy.plusDays(DIAS_AGENDA), PageRequest.of(0, MAX_CITAS));
        prepararEncabezado(model, usuario);
        model.addAttribute("veterinario", perfil);
        model.addAttribute("agenda", proximas);
        model.addAttribute("fechaHoyTexto", hoy.format(DateTimeFormatter.ofPattern(
                "EEEE d 'de' MMMM 'de' yyyy", new Locale("es", "CO"))));
        model.addAttribute("diasAgenda", DIAS_AGENDA);
        if (perfil == null) model.addAttribute("error", "Tu cuenta no tiene un perfil profesional vinculado. Solicita al administrador que complete el registro.");
        return "Veterinario/agenda";
    }

    @GetMapping("/panel-veterinario/disponibilidad")
    public String disponibilidad(HttpSession session, Model model) {
        Integer usuarioId = usuarioId(session);
        Usuario usuario = usuarios.buscarPorId(usuarioId).orElseThrow();
        prepararEncabezado(model, usuario);
        List<Map<String, String>> turnos = horarios.findHorarioActivoPorUsuario(usuarioId).stream()
                .map(bloque -> Map.of(
                        "dia", nombreDia(bloque.getDisponibilidad().getDiaSemana()),
                        "inicio", com.example.petsuniverse.service.FormatoHora.formato(bloque.getDisponibilidad().getHoraInicio()),
                        "fin", com.example.petsuniverse.service.FormatoHora.formato(bloque.getDisponibilidad().getHoraFin())))
                .toList();
        model.addAttribute("horarios", turnos);
        return "Veterinario/disponibilidad";
    }

    @GetMapping("/panel-veterinario/perfil")
    public String perfil(HttpSession session, Model model) {
        Integer usuarioId = usuarioId(session);
        Usuario usuario = usuarios.buscarPorId(usuarioId).orElseThrow();
        var veterinario = veterinarios.findFirstByUsuario_IdUsuarioAndUsuario_EstadoTrue(usuarioId).orElse(null);
        prepararEncabezado(model, usuario);
        model.addAttribute("veterinario", veterinario);
        model.addAttribute("tiposDocumento", documentos.listar());
        model.addAttribute("firmaDisponible", veterinario != null
                && veterinarioService.buscarFirma(veterinario.getIdVeterinario()).isPresent());
        model.addAttribute("form", crearFormulario(usuario, veterinario));
        agregarCambioCorreo(model, session);
        if (veterinario == null) model.addAttribute("error", "Tu cuenta no tiene un perfil profesional vinculado. Solicita al administrador que complete el registro.");
        return "Veterinario/perfil";
    }

    @PostMapping("/panel-veterinario/perfil/guardar")
    public String guardarPerfil(HttpSession session, @Valid @ModelAttribute("form") PerfilVeterinarioForm form,
            BindingResult result, Model model, RedirectAttributes redirect) {
        Integer usuarioId = usuarioId(session);
        if (result.hasErrors()) {
            cargarPerfil(model, usuarioId, form, session);
            return "Veterinario/perfil";
        }
        try {
            veterinarioService.actualizarPerfilPropio(usuarioId, form);
            redirect.addFlashAttribute("mensaje", "Tu perfil profesional se actualizó correctamente.");
            return "redirect:/panel-veterinario/perfil";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("error", ex.getMessage());
        } catch (DataIntegrityViolationException ex) {
            model.addAttribute("error", "No se pudo guardar. Revisa que el correo, documento y licencia no estén registrados en otra cuenta.");
        }
        cargarPerfil(model, usuarioId, form, session);
        return "Veterinario/perfil";
    }

    @PostMapping("/panel-veterinario/perfil/correo/solicitar")
    public String solicitarCambioCorreo(HttpSession session,
            @org.springframework.web.bind.annotation.RequestParam("correoNuevo") String correoNuevo,
            RedirectAttributes redirect) {
        Integer id = usuarioId(session);
        Usuario usuario = usuarios.buscarPorId(id).orElseThrow();
        try {
            cambioCorreo.solicitar(session, id, usuario.getEmail(), correoNuevo);
            redirect.addFlashAttribute("mensaje", "Enviamos un código de verificación al nuevo correo.");
        } catch (IllegalArgumentException ex) {
            redirect.addFlashAttribute("error", ex.getMessage());
        } catch (org.springframework.mail.MailException ex) {
            org.slf4j.LoggerFactory.getLogger(PanelVeterinarioController.class)
                    .warn("No se pudo enviar el código de cambio de correo del veterinario {}.", id, ex);
            redirect.addFlashAttribute("error", "No se pudo enviar el código: falta una conexión SMTP válida. Configura SMTP_* en IntelliJ o inicia con iniciar-petsuniverse.ps1.");
        }
        return "redirect:/panel-veterinario/perfil";
    }

    @PostMapping("/panel-veterinario/perfil/correo/confirmar")
    public String confirmarCambioCorreo(HttpSession session,
            @org.springframework.web.bind.annotation.RequestParam("codigo") String codigo,
            RedirectAttributes redirect) {
        Integer id = usuarioId(session);
        Usuario usuario = usuarios.buscarPorId(id).orElseThrow();
        try {
            String anterior = usuario.getEmail();
            String nuevo = cambioCorreo.confirmar(session, id, codigo);
            usuario.setEmail(nuevo);
            usuarios.guardar(usuario);
            cambioCorreo.notificarCambioCompletado(anterior, nuevo);
            redirect.addFlashAttribute("mensaje", "Correo actualizado y verificado correctamente.");
        } catch (IllegalArgumentException ex) {
            redirect.addFlashAttribute("error", ex.getMessage());
        } catch (DataIntegrityViolationException ex) {
            redirect.addFlashAttribute("error", "No se pudo guardar ese correo. Comprueba que no esté registrado en otra cuenta.");
        }
        return "redirect:/panel-veterinario/perfil";
    }

    @GetMapping("/panel-veterinario/firma")
    public ResponseEntity<byte[]> verFirmaPropia(HttpSession session) {
        return respuestaFirmaPropia(usuarioId(session), false);
    }

    @GetMapping("/panel-veterinario/firma/descargar")
    public ResponseEntity<byte[]> descargarFirmaPropia(HttpSession session) {
        return respuestaFirmaPropia(usuarioId(session), true);
    }

    private ResponseEntity<byte[]> respuestaFirmaPropia(Integer usuarioId, boolean descargar) {
        var perfil = veterinarios.findFirstByUsuario_IdUsuarioAndUsuario_EstadoTrue(usuarioId).orElse(null);
        if (perfil == null) return ResponseEntity.notFound().build();
        var firma = veterinarioService.buscarFirma(perfil.getIdVeterinario()).orElse(null);
        if (firma == null || firma.contenido() == null || firma.contenido().length == 0) {
            return ResponseEntity.notFound().build();
        }
        String nombre = firma.nombreArchivo() == null ? "" : firma.nombreArchivo().replaceAll("[^A-Za-z0-9._-]", "_");
        if (nombre.isBlank() || !nombre.toLowerCase(Locale.ROOT).endsWith(".pdf")) nombre = "mi-firma-digital.pdf";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition((descargar ? ContentDisposition.attachment() : ContentDisposition.inline()).filename(nombre).build());
        headers.setContentLength(firma.contenido().length);
        headers.set("X-Content-Type-Options", "nosniff");
        headers.setCacheControl("private, no-store, max-age=0");
        return ResponseEntity.ok().headers(headers).body(firma.contenido());
    }

    private void cargarPerfil(Model model, Integer usuarioId, PerfilVeterinarioForm form, HttpSession session) {
        Usuario usuario = usuarios.buscarPorId(usuarioId).orElseThrow();
        var veterinario = veterinarios.findFirstByUsuario_IdUsuarioAndUsuario_EstadoTrue(usuarioId).orElse(null);
        prepararEncabezado(model, usuario);
        model.addAttribute("veterinario", veterinario);
        model.addAttribute("tiposDocumento", documentos.listar());
        model.addAttribute("firmaDisponible", veterinario != null
                && veterinarioService.buscarFirma(veterinario.getIdVeterinario()).isPresent());
        model.addAttribute("form", form);
        agregarCambioCorreo(model, session);
    }

    private void agregarCambioCorreo(Model model, HttpSession session) {
        model.addAttribute("hayCambioCorreoPendiente", cambioCorreo.tieneSolicitudPendiente(session));
        model.addAttribute("correoPendiente", cambioCorreo.correoPendiente(session));
    }

    private PerfilVeterinarioForm crearFormulario(Usuario usuario, com.example.petsuniverse.entity.Veterinario veterinario) {
        PerfilVeterinarioForm form = new PerfilVeterinarioForm();
        form.setNombre(usuario.getNombre());
        form.setApellido(usuario.getApellido());
        form.setEmail(usuario.getEmail());
        form.setTelefono(usuario.getNumTelefono());
        form.setDocumento(usuario.getNumDocumento());
        form.setTipoDocumentoId(usuario.getTipoDocumento() == null ? null : usuario.getTipoDocumento().getIdTipoDocumento());
        form.setLicencia(veterinario == null ? "" : veterinario.getNumLicencia());
        return form;
    }

    private void prepararEncabezado(Model model, Usuario usuario) {
        model.addAttribute("usuarioActual", usuario);
        model.addAttribute("usuarioInicial", inicial(usuario.getNombre()));
    }

    private Integer usuarioId(HttpSession session) {
        return (Integer) session.getAttribute("usuarioId");
    }

    private String inicial(String nombre) {
        return nombre == null || nombre.isBlank() ? "V" : nombre.substring(0, 1).toUpperCase(Locale.ROOT);
    }

    private String nombreDia(Integer dia) {
        if (dia == null || dia < 1 || dia > 7) return "Día sin especificar";
        return List.of("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo").get(dia - 1);
    }
}
