package com.example.petsuniverse.controller;

import com.example.petsuniverse.entity.Cita;
import com.example.petsuniverse.entity.Mascota;
import com.example.petsuniverse.entity.Raza;
import com.example.petsuniverse.entity.Servicio;
import com.example.petsuniverse.entity.Usuario;
import com.example.petsuniverse.repository.CitaRepository;
import com.example.petsuniverse.repository.MascotaRepository;
import com.example.petsuniverse.repository.NotificacionRepository;
import com.example.petsuniverse.repository.RazaRepository;
import com.example.petsuniverse.repository.VeterinarioRepository;
import com.example.petsuniverse.service.AgendamientoService;
import com.example.petsuniverse.service.NotificacionCitaService;
import com.example.petsuniverse.service.ServicioService;
import com.example.petsuniverse.service.CatalogoServicios;
import com.example.petsuniverse.service.PreferenciaNotificacionService;
import com.example.petsuniverse.service.UsuarioService;
import com.example.petsuniverse.service.CambioCorreoService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;
import java.util.ArrayList;
import java.util.List;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Period;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.text.NumberFormat;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/cuenta")
public class CuentaController {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(CuentaController.class);
    private final UsuarioService usuarios;
    private final MascotaRepository mascotas;
    private final RazaRepository razas;
    private final CitaRepository citas;
    private final ServicioService servicios;
    private final VeterinarioRepository veterinarios;
    private final NotificacionRepository notificaciones;
    private final PreferenciaNotificacionService preferencias;
    private final AgendamientoService agendamiento;
    private final JdbcTemplate jdbc;
    private final NotificacionCitaService notificacionCita;
    private final CambioCorreoService cambioCorreo;

    public CuentaController(UsuarioService usuarios, MascotaRepository mascotas, RazaRepository razas,
                            CitaRepository citas, ServicioService servicios, VeterinarioRepository veterinarios,
                            NotificacionRepository notificaciones,
                            PreferenciaNotificacionService preferencias, AgendamientoService agendamiento, JdbcTemplate jdbc,
                            NotificacionCitaService notificacionCita, CambioCorreoService cambioCorreo) {
        this.usuarios = usuarios; this.mascotas = mascotas; this.razas = razas; this.citas = citas;
        this.servicios = servicios; this.veterinarios = veterinarios;
        this.notificaciones = notificaciones; this.preferencias = preferencias; this.agendamiento = agendamiento;
        this.jdbc = jdbc;
        this.notificacionCita = notificacionCita;
        this.cambioCorreo = cambioCorreo;
    }

    /** Datos del encabezado (avatar, nombre, notificaciones) para todas las vistas de /cuenta. */
    @ModelAttribute
    public void datosNavegacion(HttpSession session, Model model) {
        Integer id = userId(session);
        if (id == null) return;
        usuarios.buscarPorId(id).ifPresent(usuario -> {
            String nombre = usuario.getNombre() == null ? "" : usuario.getNombre().trim();
            String apellido = usuario.getApellido() == null ? "" : usuario.getApellido().trim();
            model.addAttribute("usuarioActual", usuario);
            model.addAttribute("usuarioInicial", nombre.isEmpty() ? "U" : nombre.substring(0, 1).toUpperCase(Locale.ROOT));
            model.addAttribute("usuarioIniciales", iniciales(nombre, apellido));
            model.addAttribute("usuarioNombreSeguro", nombre.isEmpty() ? "Usuario" : nombre);
            model.addAttribute("usuarioApellidoSeguro", apellido);
            var recientes = notificaciones.findByUsuario(id, org.springframework.data.domain.PageRequest.of(0, 5));
            model.addAttribute("notificacionesUsuario", recientes);
            model.addAttribute("notificacionesNoLeidas", contarNotificacionesNoLeidas(id));
            model.addAttribute("tieneFotoPerfil", tieneFotoPerfil(id));
        });
    }

    @GetMapping
    public String inicio(HttpSession session, Model model) {
        Integer id = userId(session);
        Usuario usuario = usuarios.buscarPorId(id).orElseThrow();
        model.addAttribute("usuarioActual", usuario);
        String nombre = usuario.getNombre() == null ? "" : usuario.getNombre().trim();
        String apellido = usuario.getApellido() == null ? "" : usuario.getApellido().trim();
        model.addAttribute("usuarioInicial", nombre.isEmpty() ? "U" : nombre.substring(0, 1).toUpperCase(Locale.ROOT));
        model.addAttribute("usuarioIniciales", iniciales(nombre, apellido));
        model.addAttribute("usuarioNombreSeguro", nombre.isEmpty() ? "Usuario" : nombre);
        model.addAttribute("usuarioApellidoSeguro", apellido);
        var recientes = notificaciones.findByUsuario(id, org.springframework.data.domain.PageRequest.of(0, 5));
        model.addAttribute("notificacionesUsuario", recientes);
        model.addAttribute("notificacionesNoLeidas", contarNotificacionesNoLeidas(id));
        List<CategoriaLanding> categoriasLanding = new ArrayList<>();
        categoriasLanding.add(new CategoriaLanding(0, "Medicina General"));
        categoriasLanding.add(new CategoriaLanding(1, "Prevención & Estética"));
        categoriasLanding.add(new CategoriaLanding(2, "Cirugía & Especialidades"));
        for (Servicio servicio : servicios.serviciosPublicos()) {
            int indice = CatalogoServicios.indice(servicio.getDescripcion());
            int categoria = CatalogoServicios.categoria(servicio);
            if (categoria < 0) continue;
            String descripcion = indice >= 0 ? CatalogoServicios.descripcion(indice) : servicio.getDescripcion();
            ServicioLanding tarjeta = new ServicioLanding(servicio.getIdServicio(),
                    nombreServicio(servicio), descripcion,
                    CatalogoServicios.imagen(indice), formatoPrecio(servicio.getPrecio()),
                    tieneFotoServicio(servicio.getIdServicio()));
            categoriasLanding.get(categoria).getServicios().add(tarjeta);
        }
        model.addAttribute("categoriasLanding", categoriasLanding);
        return "cuenta/inicio";
    }

    @GetMapping("/perfil")
    public String perfil(HttpSession session, Model model) {
        Usuario usuario = usuarios.buscarPorId(userId(session)).orElse(null);
        if (usuario == null || !Boolean.TRUE.equals(usuario.getEstado())) {
            session.invalidate();
            return "redirect:/login";
        }
        model.addAttribute("usuario", usuario);
        model.addAttribute("hayCambioCorreoPendiente", cambioCorreo.tieneSolicitudPendiente(session));
        model.addAttribute("correoPendiente", cambioCorreo.correoPendiente(session));
        model.addAttribute("fechaRegistroTexto", usuario.getFechaRegistro() == null ? null
                : usuario.getFechaRegistro().format(DateTimeFormatter.ofPattern("MMMM 'de' yyyy", new Locale("es", "CO"))));
        model.addAttribute("fechaNacimientoTexto", usuario.getFechaNacimiento() == null ? ""
                : usuario.getFechaNacimiento().format(DateTimeFormatter.ofPattern("dd/MM/yyyy", new Locale("es", "CO"))));
        return "cuenta/perfil";
    }

    @PostMapping("/perfil")
    public String guardarPerfil(HttpSession session, @Valid @ModelAttribute("form") PerfilForm form,
                                BindingResult result, RedirectAttributes redirect) {
        if (result.hasErrors() || form.nombre == null || form.apellido == null || form.telefono == null) {
            redirect.addFlashAttribute("error", "Revisa que nombre, apellido y teléfono estén completos.");
            return "redirect:/cuenta/perfil";
        }
        Usuario current = usuarios.buscarPorId(userId(session)).orElseThrow();
        current.setNombre(form.nombre.trim());
        current.setApellido(form.apellido.trim());
        current.setNumTelefono(form.telefono.trim());
        usuarios.guardar(current);
        session.setAttribute("usuarioNombre", current.getNombre());
        redirect.addFlashAttribute("mensaje", "Perfil actualizado.");
        return "redirect:/cuenta/perfil";
    }

    @PostMapping("/perfil/correo/solicitar")
    public String solicitarCambioCorreo(HttpSession session,
            @org.springframework.web.bind.annotation.RequestParam("correoNuevo") String correoNuevo,
            RedirectAttributes redirect) {
        Usuario usuario = usuarios.buscarPorId(userId(session)).orElseThrow();
        try {
            cambioCorreo.solicitar(session, usuario.getIdUsuario(), usuario.getEmail(), correoNuevo);
            redirect.addFlashAttribute("mensaje", "Enviamos un código de verificación al nuevo correo. Revisa también el correo no deseado.");
        } catch (IllegalArgumentException ex) {
            redirect.addFlashAttribute("error", ex.getMessage());
        } catch (org.springframework.mail.MailException ex) {
            log.warn("No se pudo enviar el código para cambiar el correo del usuario {}.", usuario.getIdUsuario(), ex);
            redirect.addFlashAttribute("error", "No se pudo enviar el código: falta una conexión SMTP válida. Configura SMTP_* en IntelliJ o inicia con iniciar-petsuniverse.ps1.");
        }
        return "redirect:/cuenta/perfil";
    }

    @PostMapping("/perfil/correo/confirmar")
    public String confirmarCambioCorreo(HttpSession session,
            @org.springframework.web.bind.annotation.RequestParam("codigo") String codigo,
            RedirectAttributes redirect) {
        Usuario usuario = usuarios.buscarPorId(userId(session)).orElseThrow();
        try {
            String nuevoCorreo = cambioCorreo.confirmar(session, usuario.getIdUsuario(), codigo);
            String correoAnterior = usuario.getEmail();
            usuario.setEmail(nuevoCorreo);
            usuarios.guardar(usuario);
            cambioCorreo.notificarCambioCompletado(correoAnterior, nuevoCorreo);
            redirect.addFlashAttribute("mensaje", "Correo actualizado y verificado correctamente.");
        } catch (IllegalArgumentException ex) {
            redirect.addFlashAttribute("error", ex.getMessage());
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            redirect.addFlashAttribute("error", "No se pudo guardar ese correo. Comprueba que no esté registrado en otra cuenta.");
        }
        return "redirect:/cuenta/perfil";
    }

    @GetMapping("/perfil/foto")
    public ResponseEntity<byte[]> fotoPerfil(HttpSession session) {
        Integer id = userId(session);
        if (id == null) return ResponseEntity.notFound().build();
        try {
            return jdbc.query("SELECT contenido, tipo_contenido FROM usuario_foto_perfil WHERE usuario_id_usuario = ?", rs -> {
                if (!rs.next()) return ResponseEntity.notFound().<byte[]>build();
                MediaType tipo = MediaType.parseMediaType(rs.getString("tipo_contenido"));
                return ResponseEntity.ok().contentType(tipo).cacheControl(CacheControl.noCache()).body(rs.getBytes("contenido"));
            }, id);
        } catch (DataAccessException | IllegalArgumentException ex) {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/perfil/foto")
    public String guardarFotoPerfil(HttpSession session, @org.springframework.web.bind.annotation.RequestParam("foto") MultipartFile foto,
                                    RedirectAttributes redirect) {
        Integer id = userId(session);
        if (foto == null || foto.isEmpty() || foto.getSize() > 3 * 1024 * 1024) {
            redirect.addFlashAttribute("error", "Selecciona una imagen de hasta 3 MB.");
            return "redirect:/cuenta/perfil";
        }
        try {
            byte[] bytes = foto.getBytes();
            var image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null || image.getWidth() > 5000 || image.getHeight() > 5000) throw new IllegalArgumentException();
            String tipo = switch (foto.getContentType() == null ? "" : foto.getContentType().toLowerCase(Locale.ROOT)) {
                case "image/jpeg" -> "image/jpeg";
                case "image/png" -> "image/png";
                case "image/webp" -> "image/webp";
                default -> throw new IllegalArgumentException();
            };
            jdbc.update("INSERT INTO usuario_foto_perfil (usuario_id_usuario, contenido, tipo_contenido) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE contenido = VALUES(contenido), tipo_contenido = VALUES(tipo_contenido)", id, bytes, tipo);
            redirect.addFlashAttribute("mensaje", "Foto de perfil actualizada.");
        } catch (IOException | DataAccessException | IllegalArgumentException ex) {
            redirect.addFlashAttribute("error", "No se pudo guardar la imagen. Verifica el formato o ejecuta la migración del perfil.");
        }
        return "redirect:/cuenta/perfil";
    }

    private boolean tieneFotoPerfil(Integer id) {
        try { return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM usuario_foto_perfil WHERE usuario_id_usuario = ?)", Boolean.class, id)); }
        catch (DataAccessException ex) { return false; }
    }

    private long contarNotificacionesNoLeidas(Integer usuarioId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notificacion n "
                + "JOIN cita c ON c.id_cita = n.cita_id_cita "
                + "JOIN Mascota m ON m.id_Mascota = c.Mascota_id_Mascota "
                + "JOIN usuario u ON u.id_usuario = m.usuario_id_usuario "
                + "WHERE u.id_usuario = ? AND u.estado = 1 AND n.leida = 0", Long.class, usuarioId);
    }

    @GetMapping("/mascotas")
    public String misMascotas(HttpSession session, Model model) {
        model.addAttribute("mascotas", mascotasUsuario(userId(session)));
        model.addAttribute("razas", razas.findAll());
        model.addAttribute("form", new MascotaForm());
        model.addAttribute("hoy", LocalDate.now(java.time.ZoneId.of("America/Bogota")));
        return "cuenta/mascotas";
    }

    @PostMapping("/mascotas")
    @org.springframework.transaction.annotation.Transactional
    public String guardarMascota(HttpSession session, @Valid @ModelAttribute("form") MascotaForm form,
                                 BindingResult errors,
                                 @org.springframework.web.bind.annotation.RequestParam(name = "foto", required = false) MultipartFile foto,
                                 Model model, RedirectAttributes redirect) {
        if (errors.hasErrors()) {
            model.addAttribute("mascotas", mascotasUsuario(userId(session)));
            model.addAttribute("razas", razas.findAll());
            model.addAttribute("hoy", LocalDate.now(java.time.ZoneId.of("America/Bogota")));
            return "cuenta/mascotas";
        }
        try {
            validarFotoMascota(foto);
            Raza raza = razas.findById(form.getRazaId()).orElseThrow(() -> new IllegalArgumentException("Selecciona una raza válida."));
            Mascota mascota = new Mascota();
            mascota.setNombre(form.getNombre().trim()); mascota.setPeso(form.getPeso());
            mascota.setRaza(raza); mascota.setUsuario(usuarios.buscarPorId(userId(session)).orElseThrow());
            mascotas.save(mascota);
            guardarDatosMascota(mascota.getIdMascota(), form, foto);
            redirect.addFlashAttribute("mensaje", "Mascota registrada en tu cuenta.");
        } catch (IOException | DataAccessException | IllegalArgumentException ex) {
            org.springframework.transaction.interceptor.TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            redirect.addFlashAttribute("error", mensajeErrorMascota(ex));
        }
        return "redirect:/cuenta/mascotas";
    }

    @PostMapping("/mascotas/{id}/editar")
    @org.springframework.transaction.annotation.Transactional
    public String actualizarMascota(HttpSession session, @org.springframework.web.bind.annotation.PathVariable Integer id,
            @Valid @ModelAttribute("form") MascotaForm form, BindingResult errors,
            @org.springframework.web.bind.annotation.RequestParam(name = "foto", required = false) MultipartFile foto,
            RedirectAttributes redirect) {
        Mascota mascota = mascotas.findById(id).orElse(null);
        if (mascota == null || !mascota.getUsuario().getIdUsuario().equals(userId(session))) {
            redirect.addFlashAttribute("error", "No se encontró esa mascota en tu cuenta.");
            return "redirect:/cuenta/mascotas";
        }
        if (errors.hasErrors()) {
            redirect.addFlashAttribute("error", "Revisa los campos de la ficha de tu mascota.");
            return "redirect:/cuenta/mascotas";
        }
        try {
            validarFotoMascota(foto);
            Raza raza = razas.findById(form.getRazaId()).orElseThrow(() -> new IllegalArgumentException("Selecciona una raza válida."));
            mascota.setNombre(form.getNombre().trim()); mascota.setPeso(form.getPeso()); mascota.setRaza(raza);
            mascotas.save(mascota);
            guardarDatosMascota(id, form, foto);
            redirect.addFlashAttribute("mensaje", "La información de tu mascota se actualizó.");
        } catch (IOException | DataAccessException | IllegalArgumentException ex) {
            org.springframework.transaction.interceptor.TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            redirect.addFlashAttribute("error", mensajeErrorMascota(ex));
        }
        return "redirect:/cuenta/mascotas";
    }

    @PostMapping("/mascotas/{id}/desactivar")
    public String desactivarMascota(HttpSession session, @org.springframework.web.bind.annotation.PathVariable Integer id,
                                    RedirectAttributes redirect) {
        Mascota mascota = mascotas.findById(id).orElse(null);
        if (mascota == null || !mascota.getUsuario().getIdUsuario().equals(userId(session))) {
            redirect.addFlashAttribute("error", "No se encontró esa mascota en tu cuenta.");
            return "redirect:/cuenta/mascotas";
        }
        try {
            jdbc.update("UPDATE mascota_extra SET activo = 0 WHERE mascota_id_mascota = ?", id);
            redirect.addFlashAttribute("mensaje", "Mascota desactivada. Conservamos sus datos para proteger el historial de citas.");
        } catch (DataAccessException ex) {
            redirect.addFlashAttribute("error", "No se pudo desactivar. Ejecuta primero la migración de datos de mascotas.");
        }
        return "redirect:/cuenta/mascotas";
    }

    @GetMapping("/mascotas/{id}/foto")
    public ResponseEntity<byte[]> fotoMascota(HttpSession session, @org.springframework.web.bind.annotation.PathVariable Integer id) {
        Mascota mascota = mascotas.findById(id).orElse(null);
        if (mascota == null || !mascota.getUsuario().getIdUsuario().equals(userId(session))) return ResponseEntity.notFound().build();
        try {
            return jdbc.query("SELECT contenido, tipo_contenido FROM mascota_extra WHERE mascota_id_mascota = ? AND contenido IS NOT NULL", rs -> {
                if (!rs.next()) return ResponseEntity.notFound().<byte[]>build();
                return ResponseEntity.ok().contentType(MediaType.parseMediaType(rs.getString("tipo_contenido")))
                        .cacheControl(CacheControl.noCache()).body(rs.getBytes("contenido"));
            }, id);
        } catch (DataAccessException | IllegalArgumentException ex) { return ResponseEntity.notFound().build(); }
    }

    private List<Mascota> mascotasUsuario(Integer idUsuario) {
        List<Mascota> propias = mascotas.findActivasDeUsuario(idUsuario);
        for (Mascota mascota : propias) {
            mascota.setActiva(true);
            try {
                jdbc.query("SELECT fecha_nacimiento, descripcion, activo, contenido IS NOT NULL AS tiene_foto FROM mascota_extra WHERE mascota_id_mascota = ?", rs -> {
                    if (!rs.next()) return null;
                    java.sql.Date nacimiento = rs.getDate("fecha_nacimiento");
                    mascota.setFechaNacimiento(nacimiento == null ? null : nacimiento.toLocalDate());
                    mascota.setDescripcion(rs.getString("descripcion"));
                    mascota.setActiva(rs.getBoolean("activo"));
                    mascota.setTieneFoto(rs.getBoolean("tiene_foto"));
                    if (mascota.getFechaNacimiento() != null) mascota.setEdadTexto(edadMascota(mascota.getFechaNacimiento()));
                    return null;
                }, mascota.getIdMascota());
            } catch (DataAccessException ignored) {
                mascota.setTieneFoto(false);
            }
        }
        return propias.stream().filter(m -> Boolean.TRUE.equals(m.getActiva())).toList();
    }

    private void guardarDatosMascota(Integer id, MascotaForm form, MultipartFile foto) throws IOException {
        jdbc.update("INSERT INTO mascota_extra (mascota_id_mascota, fecha_nacimiento, descripcion, activo) VALUES (?, ?, ?, 1) "
                + "ON DUPLICATE KEY UPDATE fecha_nacimiento = VALUES(fecha_nacimiento), descripcion = VALUES(descripcion), activo = 1",
                id, form.getFechaNacimiento(), form.getDescripcion() == null ? "" : form.getDescripcion().trim());
        if (foto != null && !foto.isEmpty()) {
            String tipo = foto.getContentType().toLowerCase(Locale.ROOT);
            jdbc.update("UPDATE mascota_extra SET contenido = ?, tipo_contenido = ? WHERE mascota_id_mascota = ?", foto.getBytes(), tipo, id);
        }
    }

    private void validarFotoMascota(MultipartFile foto) throws IOException {
        if (foto == null || foto.isEmpty()) return;
        if (foto.getSize() > 4 * 1024 * 1024 || foto.getContentType() == null
                || !(foto.getContentType().equalsIgnoreCase("image/jpeg") || foto.getContentType().equalsIgnoreCase("image/png")))
            throw new IllegalArgumentException("La foto debe ser JPG o PNG y pesar máximo 4 MB.");
        var image = ImageIO.read(new ByteArrayInputStream(foto.getBytes()));
        if (image == null || image.getWidth() > 5000 || image.getHeight() > 5000)
            throw new IllegalArgumentException("El archivo seleccionado no es una imagen válida.");
    }

    private String edadMascota(LocalDate nacimiento) {
        Period edad = Period.between(nacimiento, LocalDate.now(java.time.ZoneId.of("America/Bogota")));
        if (edad.getYears() > 0) return edad.getYears() + (edad.getYears() == 1 ? " año" : " años");
        if (edad.getMonths() > 0) return edad.getMonths() + (edad.getMonths() == 1 ? " mes" : " meses");
        return Math.max(0, edad.getDays()) + (edad.getDays() == 1 ? " día" : " días");
    }

    private String mensajeErrorMascota(Exception ex) {
        return ex instanceof DataAccessException ? "No se guardó la ficha. Ejecuta la migración de datos de mascotas e inténtalo de nuevo."
                : (ex.getMessage() == null ? "Revisa los datos y el archivo de imagen." : ex.getMessage());
    }

    @GetMapping("/citas")
    public String misCitas(HttpSession session, Model model,
                           @org.springframework.web.bind.annotation.RequestParam(name = "servicioId", required = false) Integer servicioId) {
        prepararCitas(session, model, servicioId);
        BookingForm form = new BookingForm();
        form.servicioId = servicioId;
        form.fecha = java.time.ZonedDateTime.now(java.time.ZoneId.of("America/Bogota")).plusHours(24).toLocalDate();
        model.addAttribute("bookingForm", form);
        return "cuenta/citas";
    }

    private void prepararCitas(HttpSession session, Model model, Integer servicioId) {
        model.addAttribute("minFecha", java.time.ZonedDateTime.now(java.time.ZoneId.of("America/Bogota")).plusHours(24).toLocalDate());
        var historial = citas.findHistorialDeUsuario(userId(session));
        historial.forEach(cita -> cita.getServicio().setNombre(nombreServicio(cita.getServicio())));
        model.addAttribute("citas", historial);
        model.addAttribute("citasGestionables", historial.stream().filter(this::citaGestionable)
                .map(Cita::getIdCita).collect(java.util.stream.Collectors.toSet()));
        model.addAttribute("mascotas", mascotas.findActivasDeUsuario(userId(session)));
        var serviciosActivos = servicios.serviciosPublicos();
        serviciosActivos.forEach(servicio -> servicio.setNombre(nombreServicio(servicio)));
        model.addAttribute("servicios", serviciosActivos);
        model.addAttribute("servicioSeleccionado", servicioId);
        model.addAttribute("veterinarios", veterinarios.findByUsuarioEstadoTrueOrderByUsuarioApellidoAsc());
    }

    private boolean citaGestionable(Cita cita) {
        return cita.getFecha() != null && cita.getHora() != null && agendamiento.esCitaActiva(cita)
                && (cita.getFecha().isAfter(LocalDate.now(java.time.ZoneId.of("America/Bogota")))
                || (cita.getFecha().equals(LocalDate.now(java.time.ZoneId.of("America/Bogota")))
                && cita.getHora().isAfter(LocalTime.now(java.time.ZoneId.of("America/Bogota")))));
    }

    @PostMapping("/notificaciones/{id}/leida")
    public ResponseEntity<Void> marcarNotificacionLeida(HttpSession session,
            @org.springframework.web.bind.annotation.PathVariable("id") Integer id) {
        Integer usuarioId = userId(session);
        if (usuarioId == null) return ResponseEntity.notFound().build();
        jdbc.update("UPDATE notificacion n "
                + "JOIN cita c ON c.id_cita = n.cita_id_cita "
                + "JOIN Mascota m ON m.id_Mascota = c.Mascota_id_Mascota "
                + "SET n.leida = 1 WHERE n.id_notificacion = ? AND m.usuario_id_usuario = ?", id, usuarioId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/citas/{id}/cancelar")
    public String cancelarCita(HttpSession session, @org.springframework.web.bind.annotation.PathVariable("id") Integer id,
                               RedirectAttributes redirect) {
        try {
            Cita cancelada = agendamiento.cancelar(userId(session), id);
            log.info("El usuario {} canceló la cita {}", userId(session), id);
            notificacionCita.enviarAvisoVeterinario(cancelada, "Cita cancelada por el cliente");
            var entrega = notificacionCita.enviarAvisoUsuario(cancelada.getMascota().getUsuario(), cancelada, "Cita cancelada");
            if (!entrega.detalle().isBlank()) redirect.addFlashAttribute("avisoNotificacion", entrega.detalle());
            redirect.addFlashAttribute("mensaje", "La cita se canceló correctamente.");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", ex.getMessage());
        } catch (RuntimeException ex) {
            log.error("No se pudo cancelar la cita {} del usuario {}", id, userId(session), ex);
            redirect.addFlashAttribute("error", "No se pudo cancelar la cita. Inténtalo de nuevo.");
        }
        return "redirect:/cuenta/citas#historial";
    }

    @PostMapping("/citas/{id}/reprogramar")
    public String reprogramarCita(HttpSession session, @org.springframework.web.bind.annotation.PathVariable("id") Integer id,
                                  @org.springframework.web.bind.annotation.RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
                                  @org.springframework.web.bind.annotation.RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime hora,
                                  RedirectAttributes redirect) {
        try {
            Cita reprogramada = agendamiento.reprogramar(userId(session), id, fecha, hora);
            notificacionCita.enviarAvisoVeterinario(reprogramada, "Cita reprogramada por el cliente");
            var entrega = notificacionCita.enviarAvisoUsuario(reprogramada.getMascota().getUsuario(), reprogramada, "Cita reprogramada");
            if (!entrega.detalle().isBlank()) redirect.addFlashAttribute("avisoNotificacion", entrega.detalle());
            redirect.addFlashAttribute("mensaje", "La cita se reprogramó correctamente.");
        } catch (IllegalArgumentException | IllegalStateException | java.time.DateTimeException ex) {
            redirect.addFlashAttribute("error", ex.getMessage());
        } catch (RuntimeException ex) {
            log.error("No se pudo reprogramar la cita {} del usuario {}", id, userId(session), ex);
            redirect.addFlashAttribute("error", "No se pudo reprogramar la cita. Inténtalo de nuevo.");
        }
        return "redirect:/cuenta/citas#historial";
    }

    @GetMapping("/configuracion")
    public String configuracion(HttpSession session, Model model) {
        Integer id = userId(session);
        model.addAttribute("preferencia", preferencias.consultar(id));
        return "cuenta/configuracion";
    }

    @PostMapping("/configuracion/preferencias")
    public String guardarPreferencias(HttpSession session, PreferenciasForm form, RedirectAttributes redirect) {
        Integer id = userId(session);
        if (preferencias.guardar(id, form.recibeCorreo, form.recibeWhatsapp)) {
            redirect.addFlashAttribute("mensaje", "Tus preferencias se guardaron correctamente.");
        } else {
            redirect.addFlashAttribute("error", "No se guardaron las preferencias. Ejecuta la migración de preferencias de notificación y vuelve a intentarlo.");
        }
        return "redirect:/cuenta/configuracion#preferencias";
    }

    @PostMapping("/configuracion/clave")
    public String cambiarClave(HttpSession session, CambioClaveForm form, RedirectAttributes redirect) {
        if (!com.example.petsuniverse.service.PoliticaClave.esValida(form.claveNueva)
                || !form.claveNueva.equals(form.confirmarClave)
                || !usuarios.cambiarClave(userId(session), form.claveActual, form.claveNueva)) {
            redirect.addFlashAttribute("error", "No se actualizó la contraseña. Revisa la clave actual, los requisitos y la confirmación.");
            return "redirect:/cuenta/configuracion#seguridad";
        }
        redirect.addFlashAttribute("mensaje", "Tu contraseña se actualizó correctamente.");
        return "redirect:/cuenta/configuracion#seguridad";
    }

    @PostMapping("/citas/agendar")
    public String agendar(HttpSession session, @Valid @ModelAttribute("bookingForm") BookingForm form, BindingResult errors, Model model, RedirectAttributes redirect) {
        if (errors.hasErrors()) {
            List<String> invalidos = errors.getFieldErrors().stream().map(error -> switch (error.getField()) {
                case "mascotaId" -> "mascota";
                case "servicioId" -> "servicio";
                case "veterinarioId" -> "veterinario";
                case "fecha" -> "fecha";
                case "hora" -> "hora (elige hora, minutos y a. m./p. m.)";
                default -> error.getField();
            }).distinct().toList();
            model.addAttribute("error", "Revisa estos datos para continuar: " + String.join(", ", invalidos) + ".");
            prepararCitas(session, model, form.servicioId);
            return "cuenta/citas";
        }
        Cita cita;
        try {
            cita = agendamiento.agendar(userId(session), form.mascotaId, form.servicioId, form.veterinarioId, form.fecha, form.hora);
        } catch (IllegalArgumentException | IllegalStateException | java.time.DateTimeException ex) {
            model.addAttribute("error", ex.getMessage());
            prepararCitas(session, model, form.servicioId);
            return "cuenta/citas";
        } catch (DataAccessException ex) {
            log.error("No se pudo guardar la cita solicitada por el usuario {}", userId(session), ex);
            model.addAttribute("error", "No pudimos registrar la cita por un problema al guardar los datos. Revisa que la mascota, el servicio y el veterinario sigan activos e inténtalo de nuevo.");
            prepararCitas(session, model, form.servicioId);
            return "cuenta/citas";
        } catch (RuntimeException ex) {
            log.error("Error inesperado al confirmar una cita para el usuario {}", userId(session), ex);
            model.addAttribute("error", "Ocurrió un problema al confirmar la cita. Conservamos tus selecciones; vuelve a intentarlo y, si persiste, contacta al administrador.");
            prepararCitas(session, model, form.servicioId);
            return "cuenta/citas";
        }

        redirect.addFlashAttribute("mensaje", "Cita registrada. Ya aparece en tu historial.");
        try {
            notificacionCita.enviarAvisoVeterinario(cita, "Nueva cita asignada");
            var entrega = notificacionCita.enviarConfirmacion(cita.getMascota().getUsuario(), cita);
            if (!entrega.detalle().isBlank()) redirect.addFlashAttribute("avisoNotificacion", entrega.detalle());
            else if (entrega.correoEnviado() || entrega.whatsappEnviado()) redirect.addFlashAttribute("avisoNotificacion", "Te enviamos la confirmación por tus canales habilitados.");
        } catch (RuntimeException ex) {
            log.warn("La cita {} se guardó, pero no se pudieron procesar sus notificaciones", cita.getIdCita(), ex);
            redirect.addFlashAttribute("avisoNotificacion", "La cita se registró, pero no pudimos procesar las notificaciones.");
        }
        return "redirect:/cuenta/citas";
    }

    private Integer userId(HttpSession session) { return (Integer) session.getAttribute("usuarioId"); }

    private String nombreServicio(Servicio servicio) {
        try { return jdbc.queryForObject("SELECT nombre FROM servicio_extra WHERE servicio_id_servicio = ?", String.class, servicio.getIdServicio()); }
        catch (org.springframework.dao.DataAccessException ex) {
            int indice = CatalogoServicios.indice(servicio.getDescripcion());
            return indice < 0 ? servicio.getDescripcion() : CatalogoServicios.nombre(indice);
        }
    }

    private boolean tieneFotoServicio(Integer id) {
        try { return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM servicio_extra WHERE servicio_id_servicio = ? AND contenido IS NOT NULL)", Boolean.class, id)); }
        catch (org.springframework.dao.DataAccessException ex) { return false; }
    }

    private int categoriaServicio(Servicio servicio) {
        String tipo = CatalogoServicios.normalizar(servicio.getTipoServicio() == null ? "" : servicio.getTipoServicio().getDescripcion());
        if (tipo.contains("cirugia") || tipo.contains("quirurg") || tipo.contains("especial")) return 2;
        if (tipo.contains("prevencion") || tipo.contains("estetica") || tipo.contains("vacun")) return 1;
        if (tipo.contains("general") || tipo.contains("consulta") || tipo.contains("medicina")) return 0;
        return -1;
    }

    private static String iniciales(String nombre, String apellido) {
        String primera = nombre.isEmpty() ? "U" : nombre.substring(0, 1);
        String segunda = apellido.isEmpty() ? "" : apellido.substring(0, 1);
        return (primera + segunda).toUpperCase(Locale.ROOT);
    }

    private static String formatoPrecio(BigDecimal precio) {
        if (precio == null) return "Precio por consultar";
        NumberFormat formato = NumberFormat.getIntegerInstance(new Locale("es", "CO"));
        return "Desde $" + formato.format(precio) + " COP";
    }

    public static class ServicioLanding {
        private final Integer id;
        private final String nombre;
        private final String descripcion;
        private final String imagen;
        private final String precioTexto;
        private final boolean fotoPropia;

        public ServicioLanding(Integer id, String nombre, String descripcion, String imagen, String precioTexto, boolean fotoPropia) {
            this.id = id; this.nombre = nombre; this.descripcion = descripcion;
            this.imagen = imagen; this.precioTexto = precioTexto; this.fotoPropia = fotoPropia;
        }
        public Integer getId() { return id; }
        public String getNombre() { return nombre; }
        public String getDescripcion() { return descripcion; }
        public String getImagen() { return imagen; }
        public String getPrecioTexto() { return precioTexto; }
        public boolean isFotoPropia() { return fotoPropia; }
    }

    public static class CategoriaLanding {
        private final Integer indice;
        private final String nombre;
        private final List<ServicioLanding> servicios = new ArrayList<>();

        public CategoriaLanding(Integer indice, String nombre) {
            this.indice = indice; this.nombre = nombre;
        }
        public Integer getIndice() { return indice; }
        public String getNombre() { return nombre; }
        public List<ServicioLanding> getServicios() { return servicios; }
    }

    @Getter @Setter
    public static class PerfilForm {
        @NotBlank @Size(max = 45)
        public String nombre;
        @NotBlank @Size(max = 45)
        public String apellido;
        @NotBlank @Size(max = 10)
        public String telefono;
    }
    @Getter @Setter
    public static class MascotaForm {
        @NotBlank @Size(max = 20)
        private String nombre;
        @NotNull @Positive
        private BigDecimal peso;
        @NotNull private Integer razaId;
        @NotNull @jakarta.validation.constraints.PastOrPresent
        private LocalDate fechaNacimiento;
        @Size(max = 200)
        private String descripcion;
    }
    @Getter @Setter
    public static class BookingForm {
        @NotNull
        public Integer mascotaId;
        @NotNull
        public Integer servicioId;
        @NotNull
        public Integer veterinarioId;
        @NotNull
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        public LocalDate fecha;
        @NotNull
        @DateTimeFormat(iso = DateTimeFormat.ISO.TIME)
        public LocalTime hora;
    }
    public static class PreferenciasForm {
        public boolean recibeCorreo;
        public boolean recibeWhatsapp;
    }
    public static class CambioClaveForm {
        public String claveActual;
        public String claveNueva;
        public String confirmarClave;
    }
}
