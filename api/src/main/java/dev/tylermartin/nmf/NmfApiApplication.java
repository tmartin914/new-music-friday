package dev.tylermartin.nmf;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class NmfApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(NmfApiApplication.class, args);
	}

}
