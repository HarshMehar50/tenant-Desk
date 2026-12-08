package org.example.tenatdesk;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class TenatDeskApplication {

    public static void main(String[] args) {
        SpringApplication.run(TenatDeskApplication.class, args);
    }

}
