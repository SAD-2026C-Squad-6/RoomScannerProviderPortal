package shrinejar.roomscanner_apigateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.netflix.eureka.server.EnableEurekaServer;

@SpringBootApplication
@EnableEurekaServer
public class RoomscannerApigatewayApplication {

	public static void main(String[] args) {
		SpringApplication.run(RoomscannerApigatewayApplication.class, args);
	}

}
