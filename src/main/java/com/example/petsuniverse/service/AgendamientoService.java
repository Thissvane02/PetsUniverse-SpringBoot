package com.example.petsuniverse.service;

import com.example.petsuniverse.entity.Cita;
import com.example.petsuniverse.entity.EstadoCita;
import com.example.petsuniverse.entity.Mascota;
import com.example.petsuniverse.entity.Servicio;
import com.example.petsuniverse.entity.Usuario;
import com.example.petsuniverse.entity.Veterinario;
import com.example.petsuniverse.repository.CitaRepository;
import com.example.petsuniverse.repository.EstadoCitaRepository;
import com.example.petsuniverse.repository.MascotaRepository;
import com.example.petsuniverse.repository.ServicioRepository;
import com.example.petsuniverse.repository.UsuarioRepository;
import com.example.petsuniverse.repository.VeterinarioRepository;
import java.time.LocalDate;
import java.time.LocalTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataAccessException;

@Service
public class AgendamientoService {
    private static final java.time.ZoneId ZONA_HORARIA = java.time.ZoneId.of("America/Bogota");
    private static final LocalTime INICIO_JORNADA = LocalTime.of(8, 0);
    private static final LocalTime FIN_JORNADA = LocalTime.of(17, 0);

    private final CitaRepository citas;
    private final MascotaRepository mascotas;
    private final ServicioRepository servicios;
    private final VeterinarioRepository veterinarios;
    private final EstadoCitaRepository estados;
    private final UsuarioRepository usuarios;
    private final JdbcTemplate jdbc;

    public AgendamientoService(CitaRepository citas, MascotaRepository mascotas, ServicioRepository servicios,
                               VeterinarioRepository veterinarios, EstadoCitaRepository estados, UsuarioRepository usuarios,
                               JdbcTemplate jdbc) {
        this.citas = citas;
        this.mascotas = mascotas;
        this.servicios = servicios;
        this.veterinarios = veterinarios;
        this.estados = estados;
        this.usuarios = usuarios;
        this.jdbc = jdbc;
    }

    @Transactional
    public Cita agendar(Integer userId, Integer petId, Integer serviceId, Integer vetId, LocalDate date, LocalTime time) {
        Usuario owner = usuarios.findById(userId).filter(u -> Boolean.TRUE.equals(u.getEstado()))
                .orElseThrow(() -> new IllegalArgumentException("La sesión ya no corresponde a una cuenta activa."));
        Mascota pet = mascotas.findActivasDeUsuario(userId).stream().filter(m -> m.getIdMascota().equals(petId))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("La mascota no pertenece a tu cuenta."));
        try {
            Boolean activa = jdbc.queryForObject("SELECT activo = 1 FROM mascota_extra WHERE mascota_id_mascota = ?", Boolean.class, petId);
            if (Boolean.FALSE.equals(activa)) throw new IllegalArgumentException("La mascota está desactivada y no se puede agendar una cita.");
        } catch (DataAccessException ignored) {
            // Las cuentas antiguas sin la tabla adicional mantienen el comportamiento anterior.
        }
        Servicio service = servicios.findById(serviceId).filter(s -> Boolean.TRUE.equals(s.getEstado()))
                .orElseThrow(() -> new IllegalArgumentException("El servicio ya no está disponible."));
        // Serializa las reservas del mismo veterinario para evitar que dos solicitudes
        // simultáneas ocupen el mismo espacio antes de que alguna llegue a guardarse.
        Veterinario vet = veterinarios.findByIdForUpdate(vetId)
                .filter(v -> v.getUsuario() != null && Boolean.TRUE.equals(v.getUsuario().getEstado()))
                .orElseThrow(() -> new IllegalArgumentException("El veterinario seleccionado no está activo."));
        if (!cumpleAnticipacionMinima(date, time)) {
            throw new IllegalArgumentException("Las citas deben agendarse con al menos 24 horas de anticipación.");
        }
        validarHorario(service, date, time);
        if (citas.existeCitaActivaEnHorario(vetId, date, time)) {
            throw new IllegalArgumentException("Ese horario ya está ocupado para el veterinario seleccionado. Elige otra hora.");
        }
        EstadoCita pending = estados.findAllByOrderByIdEstadoCitaAsc().stream()
                .filter(e -> e.getNombreEstado() != null && e.getNombreEstado().toLowerCase().contains("pend"))
                .findFirst().orElseGet(() -> estados.findAllByOrderByIdEstadoCitaAsc().stream().findFirst()
                        .orElseThrow(() -> new IllegalStateException("No hay estados de cita configurados.")));

        Cita cita = new Cita();
        cita.setMascota(pet);
        cita.setServicio(service);
        cita.setVeterinario(vet);
        cita.setEstadoCita(pending);
        cita.setFecha(date);
        cita.setHora(time);
        return citas.save(cita);
    }

    @Transactional
    public Cita cancelar(Integer userId, Integer citaId) {
        Cita cita = buscarCitaPropiaActiva(userId, citaId);
        validarCitaFutura(cita);
        EstadoCita cancelada = estados.findAllByOrderByIdEstadoCitaAsc().stream()
                .filter(e -> e.getNombreEstado() != null
                        && (e.getNombreEstado().toLowerCase().contains("cancel")
                        || e.getNombreEstado().toLowerCase().contains("anul")))
                .findFirst().orElseThrow(() -> new IllegalStateException("No hay un estado de cita cancelada configurado."));
        cita.setEstadoCita(cancelada);
        return citas.save(cita);
    }

    @Transactional
    public Cita reprogramar(Integer userId, Integer citaId, LocalDate nuevaFecha, LocalTime nuevaHora) {
        Cita cita = buscarCitaPropiaActiva(userId, citaId);
        validarCitaFutura(cita);
        if (cita.getServicio() == null || cita.getVeterinario() == null) {
            throw new IllegalStateException("No se pudieron cargar los datos de esta cita.");
        }
        if (!cumpleAnticipacionMinima(nuevaFecha, nuevaHora)) {
            throw new IllegalArgumentException("Las citas deben reprogramarse con al menos 24 horas de anticipación.");
        }
        Veterinario vet = veterinarios.findByIdForUpdate(cita.getVeterinario().getIdVeterinario())
                .filter(v -> v.getUsuario() != null && Boolean.TRUE.equals(v.getUsuario().getEstado()))
                .orElseThrow(() -> new IllegalArgumentException("El veterinario de esta cita ya no está activo."));
        validarHorario(cita.getServicio(), nuevaFecha, nuevaHora);
        if (citas.existeOtraCitaActivaEnHorario(vet.getIdVeterinario(), nuevaFecha, nuevaHora, citaId)) {
            throw new IllegalArgumentException("Ese horario ya está ocupado para tu veterinario. Elige otra hora.");
        }
        cita.setFecha(nuevaFecha);
        cita.setHora(nuevaHora);
        return citas.save(cita);
    }

    private Cita buscarCitaPropiaActiva(Integer userId, Integer citaId) {
        Cita cita = citas.findPropiaPorIdParaActualizar(citaId, userId)
                .orElseThrow(() -> new IllegalArgumentException("No encontramos esa cita en tu cuenta."));
        if (!esCitaActiva(cita)) {
            throw new IllegalArgumentException("Solo puedes modificar citas pendientes o confirmadas.");
        }
        return cita;
    }

    public boolean esCitaActiva(Cita cita) {
        String estado = cita.getEstadoCita() == null || cita.getEstadoCita().getNombreEstado() == null
                ? "" : cita.getEstadoCita().getNombreEstado().toLowerCase(java.util.Locale.ROOT);
        return !(estado.contains("cancel") || estado.contains("anul") || estado.contains("complet")
                || estado.contains("finaliz") || estado.contains("realiz") || estado.contains("atendid"));
    }

    private void validarCitaFutura(Cita cita) {
        java.time.LocalDateTime actual = java.time.LocalDateTime.now(ZONA_HORARIA);
        if (java.time.LocalDateTime.of(cita.getFecha(), cita.getHora()).isBefore(actual)) {
            throw new IllegalArgumentException("Solo puedes modificar una cita que aún no haya comenzado.");
        }
    }

    private boolean cumpleAnticipacionMinima(LocalDate fecha, LocalTime hora) {
        if (fecha == null || hora == null) return false;
        java.time.LocalDateTime seleccionada = java.time.LocalDateTime.of(fecha, hora);
        return !seleccionada.isBefore(java.time.LocalDateTime.now(ZONA_HORARIA).plusHours(24));
    }

    private void validarHorario(Servicio service, LocalDate date, LocalTime time) {
        java.time.LocalDateTime finCita = java.time.LocalDateTime.of(date, time)
                .plusMinutes(service.getDuracionEstimada());
        if (time.isBefore(INICIO_JORNADA) || !time.isBefore(FIN_JORNADA)
                || finCita.isAfter(java.time.LocalDateTime.of(date, FIN_JORNADA))) {
            throw new IllegalArgumentException("El horario de atención es de 8:00 a. m. a 5:00 p. m.; la cita debe finalizar a más tardar a las 5:00 p. m.");
        }
    }
}
