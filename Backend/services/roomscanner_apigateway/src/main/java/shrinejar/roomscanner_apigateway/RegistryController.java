package shrinejar.roomscanner_apigateway;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.netflix.appinfo.InstanceInfo;
import com.netflix.discovery.shared.Application;
import com.netflix.eureka.registry.PeerAwareInstanceRegistry;

@RestController
class RegistryController {

    private static final Logger log = LoggerFactory.getLogger(RegistryController.class);

    // Eureka's own list of what is registered
    private final PeerAwareInstanceRegistry registry;

    RegistryController(PeerAwareInstanceRegistry registry) {
        this.registry = registry;
    }

    @GetMapping("/services")
    List<String> listServices() {
        List<String> lines = new ArrayList<>();
        for (Application application : registry.getSortedApplications()) {   // each service name
            for (InstanceInfo instance : application.getInstances()) {       // each running copy
                lines.add(application.getName() + " " + instance.getHostName() + ":" + instance.getPort()
                    + " " + instance.getStatus());
            }
        }

        log.info("Registered services: {}", lines.size());
        for (String line : lines) {
            log.info("  {}", line);                                          // printed in the terminal
        }
        return lines;
    }
}