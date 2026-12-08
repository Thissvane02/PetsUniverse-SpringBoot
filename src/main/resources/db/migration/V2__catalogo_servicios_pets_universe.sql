

-- Si falta alguna fila base, ejecuta el INSERT equivalente para esa fila después de comprobar el tipo
-- exacto que ya usa Servicios del Administrador. Este catálogo es configurado por el administrador.
-- La migración de aplicación solo muestra registros activos de la tabla servicio; no crea precios
-- ni servicios automáticamente para evitar introducir datos de negocio sin confirmación.

-- Verificación de catálogo existente:
SELECT s.id_servicio, s.descripcion, s.precio, s.duracion_estimada, s.estado,
       ts.descripcion AS categoria
FROM servicio s
LEFT JOIN tipo_servicio ts ON ts.id_tipo_servicio = s.tipo_servicio_id_tipo_servicio
ORDER BY categoria, s.descripcion;
