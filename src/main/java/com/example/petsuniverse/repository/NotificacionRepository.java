package com.example.petsuniverse.repository;

import com.example.petsuniverse.entity.Notificacion;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Acceso a datos de {@link Notificacion}.
 */
public interface NotificacionRepository extends JpaRepository<Notificacion, Integer> {
    @org.springframework.data.jpa.repository.Query("select n from Notificacion n where n.cita.mascota.usuario.idUsuario = :idUsuario and n.cita.mascota.usuario.estado = true order by n.cita.fecha desc, n.cita.hora desc")
    java.util.List<Notificacion> findByUsuario(@org.springframework.data.repository.query.Param("idUsuario") Integer idUsuario,
                                               org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.Query("select count(n) from Notificacion n where n.cita.mascota.usuario.idUsuario = :idUsuario and n.cita.mascota.usuario.estado = true and n.leida = false")
    long contarNoLeidasDeUsuario(@org.springframework.data.repository.query.Param("idUsuario") Integer idUsuario);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.transaction.annotation.Transactional
    @org.springframework.data.jpa.repository.Query("update Notificacion n set n.leida = true where n.idNotificacion = :idNotificacion and n.cita.mascota.usuario.idUsuario = :idUsuario")
    int marcarLeidaDeUsuario(@org.springframework.data.repository.query.Param("idNotificacion") Integer idNotificacion,
                             @org.springframework.data.repository.query.Param("idUsuario") Integer idUsuario);
}
