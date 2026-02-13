package co.ke.emtechhousee.emtr.pageagent;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/robot")
@Slf4j
@RequiredArgsConstructor
public class RobotController {
    private final PageLoader robotLoader;

    @GetMapping("/load")
    public void runTest(){
        robotLoader.load();

    }
}
