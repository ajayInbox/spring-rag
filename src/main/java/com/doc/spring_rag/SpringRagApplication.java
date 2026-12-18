package com.doc.spring_rag;

import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableJpaAuditing
@ConfigurationPropertiesScan
@EnableAsync
public class SpringRagApplication {

	public static void main(String[] args) {
		// Prevent PgJDBC from sending legacy Windows/India "Asia/Calcutta" ID rejected by Postgres 16
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
		SpringApplication.run(SpringRagApplication.class, args);
	}

}
