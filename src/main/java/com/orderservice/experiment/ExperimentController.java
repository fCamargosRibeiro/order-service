package com.orderservice.experiment;

import com.orderservice.contract.ExperimentTopic;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/experiment")
@RequiredArgsConstructor
public class ExperimentController {

    private final ExperimentService service;

    @Operation(summary = "Liga os listeners e marca o início do drain",
            description = "group: balanced, by-type-status ou both")
    @PostMapping("/start")
    public List<ArmStatus> start(@RequestParam(defaultValue = "both") String group) {
        List<ExperimentTopic> topics = "both".equals(group)
                ? List.of(ExperimentTopic.values())
                : List.of(ExperimentTopic.fromArm(group));
        return service.start(topics);
    }

    @Operation(summary = "Lag, partições vazias e tempo de drain de cada braço")
    @GetMapping("/status")
    public List<ArmStatus> status() {
        return service.status();
    }
}
