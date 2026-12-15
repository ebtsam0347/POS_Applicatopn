package com.pos;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class PosApplication {

    public static void main(String[] args) {
        // Single-country shop: server, JVM and database all run on Karachi time,
        // so plain LocalDateTime.now() is correct everywhere (FSHRMS rule).
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Karachi"));
        SpringApplication.run(PosApplication.class, args);
    }
}
