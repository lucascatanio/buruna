package com.buruna.work;

import com.buruna.work.web.IngestJobRunner;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * O profile {@code ingest} do Cloud Run Job sobe sem servidor web, sem Flyway e com pool de 2
 * conexões (#205). Sete execuções simultâneas com o pool padrão (10) esgotaram o
 * max_connections da VM do banco.
 */
@SpringBootTest
@ActiveProfiles({"local", "test", "ingest"})
class IngestProfileIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    // Em produção o serviço já migrou o banco quando o Job sobe. Aqui o Job não migra,
    // então o teste aplica as migrations antes do contexto (o Hibernate valida o schema).
    static {
        POSTGRES.start();
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .load()
                .migrate();
    }

    // sem --ingest.chapter-id, o runner real encerraria a JVM com System.exit(1)
    @MockitoBean
    IngestJobRunner ingestJobRunner;

    @Autowired
    ApplicationContext context;

    @Autowired
    DataSource dataSource;

    @Test
    void sobeSemServidorWeb() {
        assertThat(context).isNotInstanceOf(WebApplicationContext.class);
    }

    @Test
    void naoRodaFlyway() {
        assertThat(context.getBeanNamesForType(Flyway.class)).isEmpty();
    }

    @Test
    void usaPoolDeDuasConexoes() throws SQLException {
        assertThat(dataSource.unwrap(HikariDataSource.class).getMaximumPoolSize()).isEqualTo(2);
    }
}
