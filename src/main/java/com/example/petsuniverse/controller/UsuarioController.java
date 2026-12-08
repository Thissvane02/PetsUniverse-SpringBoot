package com.example.petsuniverse.controller;

import com.example.petsuniverse.entity.Usuario;
import com.example.petsuniverse.service.TipoDocumentoService;
import com.example.petsuniverse.service.TipoUsuarioService;
import com.example.petsuniverse.service.UsuarioService;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Controlador de vistas (Thymeleaf) de {@link Usuario}: {@code /usuario}.
 */
@Controller
@RequestMapping("/usuario")
public class UsuarioController {

    private static final String VISTA_LISTA = "Usuario/Usuario";
    private static final String VISTA_FORMULARIO = "Usuario/NuevoUsuario";
    private static final String REDIRECCION = "redirect:/usuario";

    private final UsuarioService service;
    private final TipoDocumentoService tipoDocumentoService;
    private final TipoUsuarioService tipoUsuarioService;

    public UsuarioController(UsuarioService service, TipoDocumentoService tipoDocumentoService, TipoUsuarioService tipoUsuarioService) {
        this.service = service;
        this.tipoDocumentoService = tipoDocumentoService;
        this.tipoUsuarioService = tipoUsuarioService;
    }

    @GetMapping
    public String listar(@RequestParam(required = false) String q,
                         @RequestParam(required = false) String estado,
                         @RequestParam(required = false) Integer tipoUsuario,
                         @RequestParam(required = false) Integer tipoDocumento,
                         Model model) {
        String busqueda = normalizar(q);
        String estadoNormalizado = normalizar(estado);
        var lista = service.listar().stream()
                .filter(usuario -> !esVeterinario(usuario))
                .filter(usuario -> busqueda.isEmpty()
                        || normalizar(usuario.getNombre()).contains(busqueda)
                        || normalizar(usuario.getApellido()).contains(busqueda)
                        || normalizar(usuario.getEmail()).contains(busqueda)
                        || normalizar(usuario.getNumDocumento()).contains(busqueda)
                        || normalizar(usuario.getNumTelefono()).contains(busqueda))
                .filter(usuario -> !"activo".equals(estadoNormalizado) || Boolean.TRUE.equals(usuario.getEstado()))
                .filter(usuario -> !"inactivo".equals(estadoNormalizado) || !Boolean.TRUE.equals(usuario.getEstado()))
                .filter(usuario -> tipoUsuario == null || (usuario.getTipoUsuario() != null
                        && tipoUsuario.equals(usuario.getTipoUsuario().getIdTipoUsuario())))
                .filter(usuario -> tipoDocumento == null || (usuario.getTipoDocumento() != null
                        && tipoDocumento.equals(usuario.getTipoDocumento().getIdTipoDocumento())))
                .sorted(java.util.Comparator.comparing(Usuario::getIdUsuario).reversed())
                .toList();
        model.addAttribute("lista", lista);
        model.addAttribute("tiposUsuarioFiltro", tipoUsuarioService.listar().stream()
                .filter(tipo -> !esVeterinario(tipo)).toList());
        model.addAttribute("tiposDocumentoFiltro", tipoDocumentoService.listar());
        model.addAttribute("filtroQ", q == null ? "" : q.trim());
        model.addAttribute("filtroEstado", estadoNormalizado);
        model.addAttribute("filtroTipoUsuario", tipoUsuario);
        model.addAttribute("filtroTipoDocumento", tipoDocumento);
        model.addAttribute("totalUsuarios", lista.size());
        model.addAttribute("hayFiltrosUsuarios", !busqueda.isEmpty() || !estadoNormalizado.isEmpty()
                || tipoUsuario != null || tipoDocumento != null);
        return VISTA_LISTA;
    }

    private static String normalizar(String valor) {
        if (valor == null) return "";
        return java.text.Normalizer.normalize(valor, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .trim()
                .toLowerCase(java.util.Locale.ROOT);
    }

    @GetMapping("/nuevo")
    public String nuevo(Model model) {
        Usuario nuevo = new Usuario();
        nuevo.setEstado(Boolean.TRUE);
        model.addAttribute("objeto", nuevo);
        cargarListas(model);
        return VISTA_FORMULARIO;
    }

    @GetMapping("/editar/{id}")
    public String editar(@PathVariable("id") Integer id, Model model, RedirectAttributes redirect) {
        return service.buscarPorId(id).map(objeto -> {
            if (esVeterinario(objeto)) {
                redirect.addFlashAttribute("error", "Las cuentas veterinarias se administran desde la sección Veterinarios.");
                return REDIRECCION;
            }
            model.addAttribute("objeto", objeto);
            cargarListas(model);
            return VISTA_FORMULARIO;
        }).orElseGet(() -> {
            redirect.addFlashAttribute("error", "El registro solicitado no existe.");
            return REDIRECCION;
        });
    }

    @PostMapping("/guardar")
    public String guardar(@Valid @ModelAttribute("objeto") Usuario objeto, BindingResult result,
                          Model model, RedirectAttributes redirect) {
        if (objeto.getIdUsuario() == null
                && (objeto.getClave() == null || objeto.getClave().isBlank())) {
            result.rejectValue("clave", "NotBlank", "La clave es obligatoria.");
        } else if (objeto.getClave() != null && !objeto.getClave().isBlank()
                && !com.example.petsuniverse.service.PoliticaClave.esValida(objeto.getClave())) {
            result.rejectValue("clave", "Pattern", com.example.petsuniverse.service.PoliticaClave.mensaje());
        }
        if (objeto.getTipoDocumento() == null || objeto.getTipoDocumento().getIdTipoDocumento() == null) {
            result.rejectValue("tipoDocumento.idTipoDocumento", "NotNull", "Seleccione una opción.");
        }
        if (objeto.getTipoUsuario() == null || objeto.getTipoUsuario().getIdTipoUsuario() == null) {
            result.rejectValue("tipoUsuario.idTipoUsuario", "NotNull", "Seleccione una opción.");
        } else if (esTipoUsuarioVeterinario(objeto.getTipoUsuario().getIdTipoUsuario())) {
            result.rejectValue("tipoUsuario.idTipoUsuario", "Forbidden", "El rol Veterinario se asigna desde la sección Veterinarios.");
        }
        if (objeto.getIdUsuario() != null && service.buscarPorId(objeto.getIdUsuario()).map(this::esVeterinario).orElse(false)) {
            model.addAttribute("error", "Las cuentas veterinarias se administran desde la sección Veterinarios.");
            cargarListas(model);
            return VISTA_FORMULARIO;
        }
        if (result.hasErrors()) {
            cargarListas(model);
            return VISTA_FORMULARIO;
        }
        if (objeto.getIdUsuario() == null) objeto.setEstado(Boolean.TRUE);
        try {
            service.guardar(objeto);
        } catch (DataIntegrityViolationException ex) {
            model.addAttribute("error", "No fue posible guardar: hay un dato duplicado o inválido.");
            cargarListas(model);
            return VISTA_FORMULARIO;
        }
        redirect.addFlashAttribute("mensaje", "Registro guardado correctamente.");
        return REDIRECCION;
    }

    @PostMapping("/eliminar/{id}")
    public String eliminar(@PathVariable("id") Integer id, RedirectAttributes redirect) {
        if (service.buscarPorId(id).map(this::esVeterinario).orElse(false)) {
            redirect.addFlashAttribute("error", "Las cuentas veterinarias se administran desde la sección Veterinarios.");
            return REDIRECCION;
        }
        try {
            service.deshabilitar(id);
            redirect.addFlashAttribute("mensaje", "Usuario deshabilitado. Sus mascotas quedan fuera de servicio.");
        } catch (DataIntegrityViolationException ex) {
            redirect.addFlashAttribute("error", "No se puede eliminar: el registro está relacionado con otros datos.");
        }
        return REDIRECCION;
    }

    private void cargarListas(Model model) {
        model.addAttribute("tiposDocumento", tipoDocumentoService.listar());
        model.addAttribute("fechaMaximaAdulto", java.time.LocalDate.now().minusYears(18));
        model.addAttribute("tiposUsuario", tipoUsuarioService.listar().stream()
                .filter(tipo -> tipo.getNombreTipo() == null
                        || !tipo.getNombreTipo().toLowerCase(java.util.Locale.ROOT).contains("veterin"))
                .toList());
    }

    private boolean esVeterinario(Usuario usuario) {
        return usuario != null && esVeterinario(usuario.getTipoUsuario());
    }

    private boolean esVeterinario(com.example.petsuniverse.entity.TipoUsuario tipo) {
        return tipo != null && tipo.getNombreTipo() != null
                && tipo.getNombreTipo().toLowerCase(java.util.Locale.ROOT).contains("veterin");
    }

    private boolean esTipoUsuarioVeterinario(Integer idTipoUsuario) {
        if (idTipoUsuario == null) return false;
        return tipoUsuarioService.listar().stream()
                .anyMatch(tipo -> idTipoUsuario.equals(tipo.getIdTipoUsuario()) && esVeterinario(tipo));
    }
}
