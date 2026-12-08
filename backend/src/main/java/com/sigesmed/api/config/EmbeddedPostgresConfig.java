package com.sigesmed.api.config;

import java.io.File;
import java.io.IOException;

import com.zaxxer.hikari.HikariDataSource;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * PostgreSQL embebido para ejecutar el sistema en local sin instalar Docker ni PostgreSQL.
 *
 * <p>Solo se activa con {@code mvn spring-boot:run} (perfil Maven {@code local}) y cuando NO se define
 * {@code SIGESMED_DB_URL}. En Render/Supabase o con una base propia configurada por variables de entorno
 * esta clase no se carga. Los datos persisten en {@code .sigesmed-local-db/} (ignorada por Git).
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "io.zonky.test.db.postgres.embedded.EmbeddedPostgres")
@ConditionalOnExpression("'${sigesmed.db.embedded:false}' == 'true' and '${SIGESMED_DB_URL:}'.isEmpty()")
class EmbeddedPostgresConfig {

    @Bean(destroyMethod = "close")
    EmbeddedPostgres embeddedPostgres(
            @Value("${sigesmed.db.embedded-dir:.sigesmed-local-db}") String directory) throws IOException {
        File dataDirectory = new File(directory).getAbsoluteFile();
        return EmbeddedPostgres.builder()
                .setDataDirectory(dataDirectory)
                .setCleanDataDirectory(false)
                .start();
    }

    @Bean(destroyMethod = "close")
    HikariDataSource dataSource(EmbeddedPostgres postgres) {
        HikariDataSource dataSource = new HikariDataSource();
        dataSource.setJdbcUrl(postgres.getJdbcUrl("postgres", "postgres"));
        return dataSource;
    }
}
