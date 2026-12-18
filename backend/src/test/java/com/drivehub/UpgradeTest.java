package com.drivehub;

import static org.assertj.core.api.Assertions.assertThat;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.mysql.MySQLContainer;

class UpgradeTest {
    @Test void upgradePreservesData() throws Exception {
        try(var mysql=new MySQLContainer("mysql:8.4")){
            mysql.start();
            var config=Flyway.configure().dataSource(mysql.getJdbcUrl(),mysql.getUsername(),mysql.getPassword());
            config.target("5").load().migrate();
            try(var conn=mysql.createConnection("");var sql=conn.createStatement()){
                sql.executeUpdate("INSERT INTO users(email_normalized,display_name,password_hash,status,created_at,updated_at) VALUES('upgrade@example.invalid','Upgrade','unused','ACTIVE',UTC_TIMESTAMP(),UTC_TIMESTAMP())");
                assertThat(config.target("6").load().migrate().migrationsExecuted).isOne();
                var restart=Flyway.configure().dataSource(mysql.getJdbcUrl(),mysql.getUsername(),mysql.getPassword()).load();
                assertThat(restart.migrate().migrationsExecuted).isGreaterThanOrEqualTo(1);
                restart.validate();
                assertThat(restart.migrate().migrationsExecuted).isZero();
                try(var rs=sql.executeQuery("SELECT COUNT(*) FROM users WHERE display_name='Upgrade' AND verification='LEGACY'")){
                    rs.next();assertThat(rs.getInt(1)).isOne();
                }
            }
        }
    }
}
