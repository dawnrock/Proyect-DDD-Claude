package com.dawnrock.ddd;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Punto de entrada de la aplicación: arranca el contexto de Spring Boot con sus componentes y su configuración.
 */
@SpringBootApplication
public class DddLabApplication {

	/**
	 * Arranca la aplicación.
	 *
	 * @param args argumentos de la línea de comandos, que Spring Boot lee como propiedades
	 */
	public static void main(String[] args) {
		SpringApplication.run(DddLabApplication.class, args);
	}

}
