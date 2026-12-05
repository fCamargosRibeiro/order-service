package com.orderservice.service;

import com.orderservice.model.ServiceOrder;
import com.orderservice.processor.ProcessesServiceOrder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class ProcessingServiceOrderService {

    private final ServiceOrderService service;
    private final List<ProcessesServiceOrder> processesServiceOrder;

    public void processingOrders() {
        log.info("Consultando ordens de serviço cadastradas.");
        List<ServiceOrder> list = service.findAllServiceOrders();
        list.stream()
                .forEach(serviceOrder -> {
                    processesServiceOrder.stream()
                            .filter(processes -> processes.supports(serviceOrder.getStatusType()))
                            .findFirst()
                            .ifPresent(processes -> processes.sues(serviceOrder));
                });
    }
}
