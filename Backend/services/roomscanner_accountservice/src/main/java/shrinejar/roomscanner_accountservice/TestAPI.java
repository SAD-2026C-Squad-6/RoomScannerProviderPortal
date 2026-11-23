package shrinejar.roomscanner_accountservice;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController 
@RequestMapping("/api/v1/test") 
public class TestAPI {

    @GetMapping("/hello")
    public String sayHello() {
        return "Hello World";
    }
}
