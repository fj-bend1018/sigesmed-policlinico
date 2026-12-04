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

            assertEquals(6, result.migrationsExecuted, "Deben ejecutarse exactamente las 6 migraciones V1..V6");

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
        } finally {
            try (Connection cleanup = DriverManager.getConnection(url, username, password);
                 Statement st = cleanup.createStatement()) {
                st.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
            } catch (Exception ignored) { }
        }
    }
}
