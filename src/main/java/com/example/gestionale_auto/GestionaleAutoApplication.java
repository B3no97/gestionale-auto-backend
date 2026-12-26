package com.example.gestionale_auto;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class GestionaleAutoApplication {

	public static void main(String[] args) {
		SpringApplication.run(GestionaleAutoApplication.class, args);
	}

}
