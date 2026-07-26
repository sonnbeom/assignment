package com.example.assignment;

import com.example.assignment.config.DotenvLoader;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class AssignmentApplication {

	public static void main(String[] args) {
		DotenvLoader.load();
		SpringApplication.run(AssignmentApplication.class, args);
	}

}
