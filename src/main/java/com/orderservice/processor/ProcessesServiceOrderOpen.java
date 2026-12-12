package com.orderservice.processor;

import com.orderservice.enumeration.StatusType;
import com.orderservice.model.ServiceOrder;
import com.orderservice.service.ServiceOrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProcessesServiceOrderOpen implements ProcessesServiceOrder {

    private final ServiceOrderService service;

    @Override
    public void sues(ServiceOrder serviceOrder) {
        log.info("Processando ordem de serviço: " + serviceOrder.getOidServiceOrder());
        serviceOrder.setStatusType(StatusType.PROCESSING);
        service.saveServiceOrder(serviceOrder);
    }

    @Override
    public boolean supports(StatusType status) {
        return status == StatusType.OPEN;
    }
}
