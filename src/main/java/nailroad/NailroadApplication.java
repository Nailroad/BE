package nailroad;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class NailroadApplication {

	public static void main(String[] args) {
		SpringApplication.run(NailroadApplication.class, args);
	}

}
