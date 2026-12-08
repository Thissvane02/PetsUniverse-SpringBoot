package com.example.petsuniverse.controller;

import com.example.petsuniverse.service.TipoDocumentoService;
import com.example.petsuniverse.service.VeterinarioService;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.util.regex.Pattern;

@Controller
@RequestMapping("/veterinario")
public class VeterinarioController {
    private static final String VISTA_LISTA = "Veterinario/Veterinario";
    private static final String VISTA_FORMULARIO = "Veterinario/NuevoVeterinario";
    private static final String REDIRECCION = "redirect:/veterinario";

    private final VeterinarioService service;
    private final TipoDocumentoService tipoDocumentoService;

    public VeterinarioController(VeterinarioService service, TipoDocumentoService tipoDocumentoService) {
        this.service = service;
        this.tipoDocumentoService = tipoDocumentoService;
    }

    @GetMapping
    public String listar(Model model) {
        model.addAttribute("lista", service.listar());
        return VISTA_LISTA;
    }

    @GetMapping("/nuevo")
    public String nuevo(Model model) {
        model.addAttribute("form", new RegistroVeterinarioForm());
        cargarListas(model);
        return VISTA_FORMULARIO;
    }

    @GetMapping("/editar/{id}")
    public String editar(@PathVariable Integer id, Model model, RedirectAttributes redirect) {
        return service.buscarPorId(id).map(veterinario -> {
            var usuario = veterinario.getUsuario();
            RegistroVeterinarioForm form = new RegistroVeterinarioForm();
            form.setIdVeterinario(veterinario.getIdVeterinario());
            form.setNombre(usuario.getNombre());
            form.setApellido(usuario.getApellido());
            form.setFechaNacimiento(usuario.getFechaNacimiento());
            form.setNumDocumento(usuario.getNumDocumento());
            form.setNumTelefono(usuario.getNumTelefono());
            form.setEmail(usuario.getEmail());
            form.setFechaVencimientoClave(usuario.getFechaVencimientoClave());
            form.setEstado(usuario.getEstado());
            form.setTipoDocumentoId(usuario.getTipoDocumento().getIdTipoDocumento());
            form.setNumLicencia(veterinario.getNumLicencia());
            model.addAttribute("form", form);
            model.addAttribute("firmaActual", veterinario.getFirmaDigital());
            cargarListas(model);
            return VISTA_FORMULARIO;
        }).orElseGet(() -> {
            redirect.addFlashAttribute("error", "El perfil veterinario solicitado no existe.");
            return REDIRECCION;
        });
    }

    @PostMapping("/guardar")
    public String guardar(@Valid @ModelAttribute("form") RegistroVeterinarioForm form,
                          BindingResult result, Model model, RedirectAttributes redirect) {
        boolean nuevo = form.getIdVeterinario() == null;
        if (nuevo && (form.getClave() == null || !claveValida(form.getClave()))) {
            result.rejectValue("clave", "Pattern", com.example.petsuniverse.service.PoliticaClave.mensaje());
        } else if (!nuevo && form.getClave() != null && !form.getClave().isBlank() && !claveValida(form.getClave())) {
            result.rejectValue("clave", "Pattern", com.example.petsuniverse.service.PoliticaClave.mensaje());
        }
        if (nuevo && (form.getFirmaPdf() == null || form.getFirmaPdf().isEmpty())) {
            result.rejectValue("firmaPdf", "NotEmpty", "Adjunta el PDF de la firma digital.");
        } else if (form.getFirmaPdf() != null && !form.getFirmaPdf().isEmpty() && form.getFirmaPdf().getSize() > 5L * 1024 * 1024) {
            result.rejectValue("firmaPdf", "Size", "El PDF debe pesar máximo 5 MB.");
        }
        if (result.hasErrors()) {
            if (!nuevo) {
                service.buscarPorId(form.getIdVeterinario())
                        .ifPresent(veterinario -> model.addAttribute("firmaActual", veterinario.getFirmaDigital()));
            }
            cargarListas(model);
            return VISTA_FORMULARIO;
        }
        try {
            if (nuevo) service.registrarCompleto(form);
            else service.actualizarCompleto(form);
            redirect.addFlashAttribute("mensaje", nuevo
                    ? "Cuenta y perfil veterinario creados correctamente."
                    : "Información del veterinario actualizada correctamente.");
            return REDIRECCION;
        } catch (DataIntegrityViolationException ex) {
            model.addAttribute("error", "No se pudo crear la cuenta. Revisa que correo, documento y licencia no estén repetidos.");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            model.addAttribute("error", ex.getMessage());
        }
        cargarListas(model);
        return VISTA_FORMULARIO;
    }

    @GetMapping("/{id}/firma")
    public ResponseEntity<byte[]> verFirma(@PathVariable Integer id) {
        return respuestaFirma(id, false);
    }

    @GetMapping("/{id}/firma/descargar")
    public ResponseEntity<byte[]> descargarFirma(@PathVariable Integer id) {
        return respuestaFirma(id, true);
    }

    private ResponseEntity<byte[]> respuestaFirma(Integer id, boolean descargar) {
        var firma = service.buscarFirma(id).orElse(null);
        if (firma == null || firma.contenido() == null || firma.contenido().length == 0) {
            return ResponseEntity.notFound().build();
        }
        String nombre = firma.nombreArchivo() == null ? "" : firma.nombreArchivo().replaceAll("[^A-Za-z0-9._-]", "_");
        if (nombre.isBlank() || !nombre.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")) {
            nombre = "firma-veterinario-" + id + ".pdf";
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition((descargar ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(nombre).build());
        headers.setContentLength(firma.contenido().length);
        headers.set("X-Content-Type-Options", "nosniff");
        headers.setCacheControl("private, no-store, max-age=0");
        return ResponseEntity.ok().headers(headers).body(firma.contenido());
    }

    @PostMapping("/eliminar/{id}")
    public String eliminar(@PathVariable Integer id, RedirectAttributes redirect) {
        try {
            service.eliminar(id);
            redirect.addFlashAttribute("mensaje", "Perfil veterinario eliminado correctamente.");
        } catch (DataIntegrityViolationException ex) {
            redirect.addFlashAttribute("error", "No se puede eliminar: el perfil tiene citas relacionadas.");
        }
        return REDIRECCION;
    }

    @PostMapping("/estado/{id}")
    public String cambiarEstado(@PathVariable Integer id,
                                @org.springframework.web.bind.annotation.RequestParam(defaultValue = "false") boolean estado,
                                RedirectAttributes redirect) {
        try {
            service.cambiarEstado(id, estado);
            redirect.addFlashAttribute("mensaje", estado
                    ? "El usuario veterinario ha sido activado correctamente."
                    : "El usuario veterinario ha sido inactivado correctamente.");
        } catch (IllegalArgumentException ex) {
            redirect.addFlashAttribute("error", ex.getMessage());
        }
        return REDIRECCION;
    }

    private void cargarListas(Model model) {
        model.addAttribute("tiposDocumento", tipoDocumentoService.listar());
        model.addAttribute("fechaMaximaAdulto", java.time.LocalDate.now().minusYears(18));
    }

    private boolean claveValida(String clave) {
        return com.example.petsuniverse.service.PoliticaClave.esValida(clave);
    }
}
