package com.sigesmed.api.migration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;

class FlywayMigrationV6Test {

    private Map<String, String> readEnvFallback() {
        Map<String, String> values = new HashMap<>();
        for (Path candidate : new Path[] { Path.of(".env"), Path.of("../.env") }) {
            if (Files.isRegularFile(candidate)) {
                try {
                    for (String line : Files.readAllLines(candidate)) {
                        String trimmed = line.trim();
                        if (trimmed.isEmpty() || trimmed.startsWith("#") || !trimmed.contains("=")) {
                            continue;
                        }
                        int idx = trimmed.indexOf('=');
                        values.putIfAbsent(trimmed.substring(0, idx).trim(), trimmed.substring(idx + 1).trim());
                    }
                } catch (Exception ignored) { }
            }
        }
        return values;
    }

    private String resolveSetting(String key, Map<String, String> envFile, String defaultVal) {
        String env = System.getenv(key);
        if (env != null && !env.isBlank()) return env.trim();
        String fileVal = envFile.get(key);
        return fileVal != null && !fileVal.isBlank() ? fileVal : defaultVal;
    }

    @Test
    void flywayAplicaV1AV6_crea20TablasY5MedicamentosSemilla() throws Exception {
        Map<String, String> envFile = readEnvFallback();
        String url = resolveSetting("SIGESMED_DB_URL", envFile, "jdbc:postgresql://localhost:5432/sigesmed");
        String username = resolveSetting("SIGESMED_DB_USERNAME", envFile, "postgres");
        String password = resolveSetting("SIGESMED_DB_PASSWORD", envFile, "postgres");
        String schema = "sigesmed_v6_verify_" + System.currentTimeMillis();

        try (Connection adminConn = DriverManager.getConnection(url, username, password)) {
            try (Statement st = adminConn.createStatement()) {
                st.execute("CREATE SCHEMA " + schema);
            }

            MigrateResult result = Flyway.configure()
                    .dataSource(url, username, password)
                    .schemas(schema)
                    .defaultSchema(schema)
                    .locations("classpath:db/migration")
                    .load()
                    .migrate();

            assertEquals(7, result.migrationsExecuted, "Deben ejecutarse exactamente las 7 migraciones V1..V7");

            String tableCountSql = """
                    SELECT COUNT(*)
                    FROM information_schema.tables
                    WHERE table_schema = ?
                      AND table_type = 'BASE TABLE'
                      AND table_name <> 'flyway_schema_history'
                    """;
            try (PreparedStatement ps = adminConn.prepareStatement(tableCountSql)) {
                ps.setString(1, schema);
                try (ResultSet rs = ps.executeQuery()) {
                    assertTrue(rs.next());
                    assertEquals(20, rs.getInt(1), "El esquema V1..V6 debe contener exactamente 20 tablas de dominio");
                }
            }

            for (String expectedTable : new String[] {
                    "medicamento", "consulta_clinica", "receta", "receta_item", "familiar_paciente", "pago_transaccion"
            }) {
                String existsSql = """
                        SELECT COUNT(*)
                        FROM information_schema.tables
                        WHERE table_schema = ? AND table_name = ?
                        """;
                try (PreparedStatement ps = adminConn.prepareStatement(existsSql)) {
                    ps.setString(1, schema);
                    ps.setString(2, expectedTable);
                    try (ResultSet rs = ps.executeQuery()) {
                        assertTrue(rs.next());
                        assertEquals(1, rs.getInt(1), "Falta tabla V6: " + expectedTable);
                    }
                }
            }

            Map<String, String> medicamentos = new LinkedHashMap<>();
            try (Statement st = adminConn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT codigo, nombre || '|' || estado FROM " + schema + ".medicamento ORDER BY codigo")) {
                while (rs.next()) {
                    medicamentos.put(rs.getString(1), rs.getString(2));
                }
            }

            assertEquals(5, medicamentos.size(), "V6 debe insertar exactamente 5 medicamentos de ejemplo");
            assertEquals("Amoxicilina 500 mg|DISPONIBLE", medicamentos.get("MED-001"));
            assertEquals("Paracetamol 120 mg/5 mL|STOCK_BAJO", medicamentos.get("MED-002"));
            assertEquals("Ibuprofeno 400 mg|DISPONIBLE", medicamentos.get("MED-003"));
            assertEquals("Loratadina 10 mg|AGOTADO", medicamentos.get("MED-004"));
            assertEquals("Salbutamol 100 mcg|DISPONIBLE", medicamentos.get("MED-005"));

            String idxSql = """
                    SELECT COUNT(*) FROM pg_indexes
                    WHERE schemaname = ? AND indexname IN ('ix_cita_horario_id', 'ix_pago_transaccion_creado_en', 'ix_receta_paciente_creado')
                    """;
            try (PreparedStatement ps = adminConn.prepareStatement(idxSql)) {
                ps.setString(1, schema);
                try (ResultSet rs = ps.executeQuery()) {
                    assertTrue(rs.next());
                    assertEquals(3, rs.getInt(1), "V7 debe crear los índices de rendimiento esperados");
                }
            }
        } finally {
            try (Connection cleanup = DriverManager.getConnection(url, username, password);
                 Statement st = cleanup.createStatement()) {
                st.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
            } catch (Exception ignored) { }
        }
    }

    @Test
    void flywayAplicaV6SobreBaseConDatosPreviosV1aV5_preservaDatosYAgregaModulos() throws Exception {
        Map<String, String> envFile = readEnvFallback();
        String url = resolveSetting("SIGESMED_DB_URL", envFile, "jdbc:postgresql://localhost:5432/sigesmed");
        String username = resolveSetting("SIGESMED_DB_USERNAME", envFile, "postgres");
        String password = resolveSetting("SIGESMED_DB_PASSWORD", envFile, "postgres");
        String schema = "sigesmed_v5_to_v6_" + System.currentTimeMillis();

        try (Connection adminConn = DriverManager.getConnection(url, username, password)) {
            try (Statement st = adminConn.createStatement()) {
                st.execute("CREATE SCHEMA " + schema);
            }

            MigrateResult baseResult = Flyway.configure()
                    .dataSource(url, username, password)
                    .schemas(schema)
                    .defaultSchema(schema)
                    .locations("classpath:db/migration")
                    .target("5")
                    .load()
                    .migrate();
            assertEquals(5, baseResult.migrationsExecuted, "Debe aplicar primero V1..V5");

            try (Statement st = adminConn.createStatement()) {
                st.execute("SET search_path TO " + schema);
                st.execute("""
                        INSERT INTO usuario (id, dni, password_hash, rol) VALUES
                            (101, '71112221', '$2a$10$hashpaciente', 'PACIENTE'),
                            (102, '62223331', '$2a$10$hashdoctor', 'DOCTOR');
                        INSERT INTO especialidad (id, nombre) VALUES (201, 'Cardiología Test');
                        INSERT INTO doctor (id, nombre, cmp, estado, usuario_id, correo)
                            VALUES (301, 'Dr. Previo V5', 'CMP-V5-01', 'ACTIVO', 102, 'docv5@test.pe');
                        INSERT INTO doctor_especialidad (doctor_id, especialidad_id) VALUES (301, 201);
                        INSERT INTO paciente (id, usuario_id, nombre, apellido_paterno, apellido_materno, dni, fecha_nacimiento, correo)
                            VALUES (401, 101, 'Lucia', 'Paredes', 'Quispe', '71112221', DATE '1994-05-10', 'lucia@test.pe');
                        INSERT INTO horario (id, doctor_id, fecha, hora, disponible, estado)
                            VALUES (501, 301, DATE '2026-12-20', TIME '09:30:00', FALSE, 'OCUPADO');
                        INSERT INTO pago (id, metodo, monto, estado, registrado_por_usuario_id)
                            VALUES (601, 'EFECTIVO', 65.00, 'PAGADO', 101);
                        INSERT INTO cita (id, paciente_id, horario_id, pago_id, estado, especialidad_id)
                            VALUES (701, 401, 501, 601, 'CONFIRMADA', 201);
                        """);
            }

            MigrateResult upgradeResult = Flyway.configure()
                    .dataSource(url, username, password)
                    .schemas(schema)
                    .defaultSchema(schema)
                    .locations("classpath:db/migration")
                    .load()
                    .migrate();
            assertEquals(2, upgradeResult.migrationsExecuted, "Al migrar sobre V5 existente deben ejecutarse V6 y V7");

            try (Statement st = adminConn.createStatement()) {
                st.execute("SET search_path TO " + schema);
                try (ResultSet rs = st.executeQuery("""
                        SELECT c.estado, p.dni, pg.monto, d.cmp, e.nombre
                        FROM cita c
                        JOIN paciente p ON p.id = c.paciente_id
                        JOIN pago pg ON pg.id = c.pago_id
                        JOIN especialidad e ON e.id = c.especialidad_id
                        JOIN horario h ON h.id = c.horario_id
                        JOIN doctor d ON d.id = h.doctor_id
                        WHERE c.id = 701
                        """)) {
                    assertTrue(rs.next(), "La cita previa de V5 debe permanecer íntegra tras aplicar V6");
                    assertEquals("CONFIRMADA", rs.getString(1));
                    assertEquals("71112221", rs.getString(2));
                    assertEquals(65.00, rs.getBigDecimal(3).doubleValue());
                    assertEquals("CMP-V5-01", rs.getString(4));
                    assertEquals("Cardiología Test", rs.getString(5));
                }
                try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + schema + ".medicamento")) {
                    assertTrue(rs.next());
                    assertEquals(5, rs.getInt(1), "V6 debe sembrar los 5 medicamentos iniciales tras actualizar V5");
                }
                st.execute("""
                        INSERT INTO consulta_clinica (cita_id, motivo_consulta, notas_clinicas, diagnostico, finalizada)
                            VALUES (701, 'Control cardiológico', 'Signos estables', 'Sin hallazgos agudos', TRUE);
                        INSERT INTO familiar_paciente (paciente_titular_id, dni, nombres, apellidos, parentesco)
                            VALUES (401, '71112229', 'Mateo', 'Paredes', 'Hijo');
                        INSERT INTO pago_transaccion (cita_id, proveedor, external_id, estado, monto, detalle)
                            VALUES (701, 'MERCADOPAGO_SANDBOX', 'MP-V5-701', 'APROBADO', 65.00, 'Migrado desde V5');
                        """);
            }
        } finally {
            try (Connection cleanup = DriverManager.getConnection(url, username, password);
                 Statement st = cleanup.createStatement()) {
                st.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
            } catch (Exception ignored) { }
        }
    }
}
