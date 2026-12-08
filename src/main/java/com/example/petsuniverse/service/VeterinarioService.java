package com.example.petsuniverse.service;

import com.example.petsuniverse.entity.Veterinario;
import com.example.petsuniverse.entity.TipoDocumento;
import com.example.petsuniverse.entity.TipoUsuario;
import com.example.petsuniverse.entity.Usuario;
import com.example.petsuniverse.controller.RegistroVeterinarioForm;
import com.example.petsuniverse.repository.TipoDocumentoRepository;
import com.example.petsuniverse.repository.TipoUsuarioRepository;
import com.example.petsuniverse.repository.VeterinarioRepository;
import com.example.petsuniverse.repository.UsuarioRepository;
import java.io.IOException;
import java.util.UUID;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lógica de negocio de {@link Veterinario}.
 */
@Service
public class VeterinarioService extends CrudService<Veterinario, Integer> {

    private final UsuarioService usuarioService;
    private final VeterinarioRepository veterinarios;
    private final TipoDocumentoRepository documentos;
    private final TipoUsuarioRepository tiposUsuario;
    private final JdbcTemplate jdbcTemplate;
    private final UsuarioRepository usuarios;

    public VeterinarioService(VeterinarioRepository repository, UsuarioService usuarioService,
                              TipoDocumentoRepository documentos, TipoUsuarioRepository tiposUsuario,
                              JdbcTemplate jdbcTemplate, UsuarioRepository usuarios) {
        super(repository);
        this.veterinarios = repository;
        this.usuarioService = usuarioService;
        this.documentos = documentos;
        this.tiposUsuario = tiposUsuario;
        this.jdbcTemplate = jdbcTemplate;
        this.usuarios = usuarios;
    }

    @Transactional
    public Veterinario registrarCompleto(RegistroVeterinarioForm form) {
        byte[] pdf = validarPdf(form.getFirmaPdf());
        TipoDocumento tipoDocumento = documentos.findById(form.getTipoDocumentoId())
                .orElseThrow(() -> new IllegalArgumentException("El tipo de documento seleccionado no existe."));
        TipoUsuario rolVeterinario = tiposUsuario.findFirstByNombreTipoIgnoreCase("Veterinario")
                .orElseThrow(() -> new IllegalStateException("Falta el rol Veterinario en el catálogo de tipos de usuario."));

        Usuario usuario = new Usuario();
        usuario.setNombre(form.getNombre().trim());
        usuario.setApellido(form.getApellido().trim());
        usuario.setFechaNacimiento(form.getFechaNacimiento());
        usuario.setNumDocumento(form.getNumDocumento().trim());
        usuario.setNumTelefono(form.getNumTelefono().trim());
        usuario.setEmail(form.getEmail().trim().toLowerCase(java.util.Locale.ROOT));
        usuario.setClave(form.getClave());
        usuario.setFechaVencimientoClave(form.getFechaVencimientoClave());
        usuario.setAutorizacionDatos(Boolean.TRUE);
        usuario.setEstado(Boolean.TRUE);
        usuario.setTipoDocumento(tipoDocumento);
        usuario.setTipoUsuario(rolVeterinario);
        usuario = usuarioService.guardar(usuario);

        String referenciaFirma = UUID.randomUUID() + ".pdf";
        Veterinario veterinario = new Veterinario();
        veterinario.setNumLicencia(form.getNumLicencia().trim());
        veterinario.setFirmaDigital(referenciaFirma);
        veterinario.setUsuario(usuario);
        veterinario = super.guardar(veterinario);

        jdbcTemplate.update("INSERT INTO veterinario_firma "
                        + "(veterinario_id_veterinario,nombre_archivo,tipo_contenido,contenido) VALUES (?,?,?,?)",
                veterinario.getIdVeterinario(), referenciaFirma, "application/pdf", pdf);
        return veterinario;
    }

    @Transactional
    public Veterinario actualizarCompleto(RegistroVeterinarioForm form) {
        Veterinario veterinario = (Veterinario) repository.findById(form.getIdVeterinario())
                .orElseThrow(() -> new IllegalArgumentException("El perfil veterinario no existe."));
        Usuario usuario = veterinario.getUsuario();
        TipoDocumento tipoDocumento = documentos.findById(form.getTipoDocumentoId())
                .orElseThrow(() -> new IllegalArgumentException("El tipo de documento seleccionado no existe."));

        usuario.setNombre(form.getNombre().trim());
        usuario.setApellido(form.getApellido().trim());
        usuario.setFechaNacimiento(form.getFechaNacimiento());
        usuario.setNumDocumento(form.getNumDocumento().trim());
        usuario.setNumTelefono(form.getNumTelefono().trim());
        usuario.setEmail(form.getEmail().trim().toLowerCase(java.util.Locale.ROOT));
        usuario.setFechaVencimientoClave(form.getFechaVencimientoClave());
        usuario.setEstado(Boolean.TRUE.equals(form.getEstado()));
        usuario.setTipoDocumento(tipoDocumento);
        if (form.getClave() != null && !form.getClave().isBlank()) usuario.setClave(form.getClave());
        usuarioService.guardar(usuario);

        veterinario.setNumLicencia(form.getNumLicencia().trim());
        if (form.getFirmaPdf() != null && !form.getFirmaPdf().isEmpty()) {
            byte[] pdf = validarPdf(form.getFirmaPdf());
            String referenciaFirma = UUID.randomUUID() + ".pdf";
            veterinario.setFirmaDigital(referenciaFirma);
            jdbcTemplate.update("UPDATE veterinario_firma SET nombre_archivo=?,tipo_contenido=?,contenido=? "
                            + "WHERE veterinario_id_veterinario=?",
                    referenciaFirma, "application/pdf", pdf, veterinario.getIdVeterinario());
            if (jdbcTemplate.queryForObject("SELECT COUNT(*) FROM veterinario_firma WHERE veterinario_id_veterinario=?",
                    Integer.class, veterinario.getIdVeterinario()) == 0) {
                jdbcTemplate.update("INSERT INTO veterinario_firma "
                                + "(veterinario_id_veterinario,nombre_archivo,tipo_contenido,contenido) VALUES (?,?,?,?)",
                        veterinario.getIdVeterinario(), referenciaFirma, "application/pdf", pdf);
            }
        }
        return super.guardar(veterinario);
    }

    @Transactional
    public void cambiarEstado(Integer idVeterinario, boolean estado) {
        Veterinario veterinario = veterinarios.findById(idVeterinario)
                .orElseThrow(() -> new IllegalArgumentException("El perfil veterinario solicitado no existe."));
        veterinario.getUsuario().setEstado(estado);
        usuarioService.guardar(veterinario.getUsuario());
    }

    public Optional<FirmaDigital> buscarFirma(Integer idVeterinario) {
        try {
            FirmaDigital firma = jdbcTemplate.query(
                    "SELECT nombre_archivo, contenido FROM veterinario_firma WHERE veterinario_id_veterinario=?",
                    rs -> rs.next() ? new FirmaDigital(rs.getString("nombre_archivo"), rs.getBytes("contenido")) : null,
                    idVeterinario);
            return Optional.ofNullable(firma);
        } catch (org.springframework.dao.DataAccessException ex) {
            // Si la tabla veterinario_firma aún no existe, el perfil debe abrir sin firma en lugar de fallar.
            return Optional.empty();
        }
    }

    public record FirmaDigital(String nombreArchivo, byte[] contenido) { }

    @Transactional
    public Veterinario actualizarPerfilPropio(Integer usuarioId, com.example.petsuniverse.controller.PerfilVeterinarioForm form) {
        Veterinario veterinario = veterinarios
                .findFirstByUsuario_IdUsuarioAndUsuario_EstadoTrue(usuarioId)
                .orElseThrow(() -> new IllegalArgumentException("Tu cuenta no tiene un perfil veterinario activo."));
        Usuario usuario = veterinario.getUsuario();
        String email = form.getEmail().trim().toLowerCase(java.util.Locale.ROOT);
        String documento = form.getDocumento().trim();
        String licencia = form.getLicencia().trim();

        if (usuarios.existsByEmailIgnoreCaseAndIdUsuarioNot(email, usuarioId)) {
            throw new IllegalArgumentException("Ese correo ya está asociado a otra cuenta.");
        }
        if (usuarios.existsByNumDocumentoAndIdUsuarioNot(documento, usuarioId)) {
            throw new IllegalArgumentException("Ese documento ya está asociado a otra cuenta.");
        }
        if (veterinarios.existsByNumLicenciaIgnoreCaseAndIdVeterinarioNot(
                licencia, veterinario.getIdVeterinario())) {
            throw new IllegalArgumentException("Esa licencia ya está asociada a otro perfil.");
        }

        TipoDocumento tipoDocumento = documentos.findById(form.getTipoDocumentoId())
                .orElseThrow(() -> new IllegalArgumentException("El tipo de documento seleccionado no existe."));
        usuario.setNombre(form.getNombre().trim());
        usuario.setApellido(form.getApellido().trim());
        usuario.setEmail(email);
        usuario.setNumTelefono(form.getTelefono().trim());
        usuario.setNumDocumento(documento);
        usuario.setTipoDocumento(tipoDocumento);
        usuarioService.guardar(usuario);

        veterinario.setNumLicencia(licencia);
        if (form.getFirmaPdf() != null && !form.getFirmaPdf().isEmpty()) {
            byte[] pdf = validarPdf(form.getFirmaPdf());
            String referenciaFirma = UUID.randomUUID() + ".pdf";
            veterinario.setFirmaDigital(referenciaFirma);
            int actualizadas = jdbcTemplate.update("UPDATE veterinario_firma SET nombre_archivo=?,tipo_contenido=?,contenido=? "
                            + "WHERE veterinario_id_veterinario=?",
                    referenciaFirma, "application/pdf", pdf, veterinario.getIdVeterinario());
            if (actualizadas == 0) {
                jdbcTemplate.update("INSERT INTO veterinario_firma "
                                + "(veterinario_id_veterinario,nombre_archivo,tipo_contenido,contenido) VALUES (?,?,?,?)",
                        veterinario.getIdVeterinario(), referenciaFirma, "application/pdf", pdf);
            }
        }
        return super.guardar(veterinario);
    }

    private byte[] validarPdf(org.springframework.web.multipart.MultipartFile archivo) {
        if (archivo == null || archivo.isEmpty()) throw new IllegalArgumentException("Adjunta el PDF de la firma digital.");
        if (archivo.getSize() > 5L * 1024 * 1024) throw new IllegalArgumentException("El PDF debe pesar máximo 5 MB.");
        if (!"application/pdf".equalsIgnoreCase(archivo.getContentType())
                && (archivo.getOriginalFilename() == null || !archivo.getOriginalFilename().toLowerCase(java.util.Locale.ROOT).endsWith(".pdf"))) {
            throw new IllegalArgumentException("El archivo de la firma debe ser PDF.");
        }
        try {
            byte[] contenido = archivo.getBytes();
            if (contenido.length < 5 || contenido[0] != '%' || contenido[1] != 'P'
                    || contenido[2] != 'D' || contenido[3] != 'F' || contenido[4] != '-') {
                throw new IllegalArgumentException("El archivo seleccionado no contiene una cabecera PDF válida.");
            }
            return contenido;
        } catch (IOException ex) {
            throw new IllegalArgumentException("No se pudo leer el PDF seleccionado.", ex);
        }
    }
}
