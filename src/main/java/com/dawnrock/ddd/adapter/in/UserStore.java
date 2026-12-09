package com.dawnrock.ddd.adapter.in;

import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.JdbcUserDetailsManager;
import org.springframework.security.provisioning.UserDetailsManager;

/**
 * Almacén de los usuarios (#150, ADR 0019): las tablas estándar de Spring Security en la base de datos, así que los
 * clientes que se dan de alta conservan su usuario tras un reinicio. Vive aparte de {@link SecuritySupport} para que
 * los tests de los controladores, sin base de datos, importen la seguridad con un almacén en memoria.
 */
@Configuration
public class UserStore {

    /**
     * Los usuarios configurados ({@link SecuritySupport#configuredUsers}) se crean al arrancar si no existen y, si
     * existen, toman la contraseña y el rol configurados: la configuración manda sobre ellos (así se cambia la
     * contraseña del administrador en Render). Los demás usuarios no se tocan. Espera a que Flyway haya creado las
     * tablas.
     *
     * @param dataSource base de datos donde se guardan los usuarios
     * @param properties usuarios configurados en {@code app.security.users}
     * @param encoder codificador de contraseñas con el que se preparan los usuarios configurados
     * @param adminUsername usuario del administrador de las variables de entorno; vacío si no hay
     * @param adminPassword contraseña de ese administrador
     * @return el gestor de usuarios de Spring Security, sobre la base de datos
     */
    @Bean
    @DependsOnDatabaseInitialization
    public UserDetailsManager userDetailsService(DataSource dataSource, SecurityUsersProperties properties,
                                                 PasswordEncoder encoder,
                                                 @Value("${APP_ADMIN_USERNAME:}") String adminUsername,
                                                 @Value("${APP_ADMIN_PASSWORD:}") String adminPassword) {
        JdbcUserDetailsManager manager = new JdbcUserDetailsManager(dataSource);
        for (UserDetails user : SecuritySupport.configuredUsers(properties, encoder, adminUsername, adminPassword)) {
            if (manager.userExists(user.getUsername())) {
                manager.updateUser(user);
            } else {
                manager.createUser(user);
            }
        }
        return manager;
    }

    /**
     * Las identidades de Auth0 vinculadas a los usuarios (#196, ADR 0024), en la tabla {@code external_identity}.
     *
     * @param dataSource base de datos donde están las identidades vinculadas
     * @return el almacén JDBC de identidades externas
     */
    @Bean
    @DependsOnDatabaseInitialization
    public ExternalIdentities externalIdentities(DataSource dataSource) {
        return new JdbcExternalIdentities(JdbcClient.create(dataSource));
    }
}
