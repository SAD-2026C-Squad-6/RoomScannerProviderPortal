package shrinejar.roomscanner_servicediscovery;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// A dummy login: the app does not start without one
@SpringBootTest(properties = {"EUREKA_USER=test", "EUREKA_PASS=test"})
class RoomscannerServicediscoveryApplicationTests {

	@Test
	void contextLoads() {
	}

}
