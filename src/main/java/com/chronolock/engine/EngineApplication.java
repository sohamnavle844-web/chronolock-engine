package com.chronolock.engine;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;

@SpringBootApplication
public class EngineApplication {

	public static void main(String[] args) {
		SpringApplication.run(EngineApplication.class, args);
	}

	@EventListener(ApplicationReadyEvent.class)
	public void openBrowserAfterStartup() {
		try {
			new ProcessBuilder("cmd", "/c", "start", "http://localhost:8080").start();
		} catch (Exception e) {
			System.out.println("Could not open browser automatically: " + e.getMessage());
		}
	}
}