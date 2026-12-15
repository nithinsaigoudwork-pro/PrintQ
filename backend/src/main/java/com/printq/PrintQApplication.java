package com.printq;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class PrintQApplication {

    public static void main(String[] args) {
        SpringApplication.run(PrintQApplication.class, args);
    }
}
