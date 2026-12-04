-- Índices de rendimiento para consultas de citas, pagos, recetas y familiares
CREATE INDEX IF NOT EXISTS ix_cita_horario_id ON cita(horario_id);
CREATE INDEX IF NOT EXISTS ix_cita_estado ON cita(estado);
CREATE INDEX IF NOT EXISTS ix_pago_transaccion_cita_id ON pago_transaccion(cita_id);
CREATE INDEX IF NOT EXISTS ix_pago_transaccion_creado_en ON pago_transaccion(creado_en DESC);
CREATE INDEX IF NOT EXISTS ix_receta_paciente_creado ON receta(paciente_id, creado_en DESC);
CREATE INDEX IF NOT EXISTS ix_receta_cita_id ON receta(cita_id);
CREATE INDEX IF NOT EXISTS ix_receta_creado_en ON receta(creado_en DESC);
CREATE INDEX IF NOT EXISTS ix_familiar_paciente_titular ON familiar_paciente(paciente_titular_id);
