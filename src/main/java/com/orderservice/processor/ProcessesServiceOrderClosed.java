package com.orderservice.processor;

import com.orderservice.contract.ServiceOrderEvent;
import com.orderservice.enumeration.StatusType;
import com.orderservice.model.ServiceOrder;
import com.orderservice.service.ServiceOrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProcessesServiceOrderClosed implements ProcessesServiceOrder {

    private final ServiceOrderService service;

    @Override
    public void sues(ServiceOrder serviceOrder) {
        log.info("Processando ordem de serviço: " + serviceOrder.getOidServiceOrder());
        serviceOrder.setClosingDate(LocalDateTime.now());
        service.saveServiceOrder(serviceOrder);
    }

    @Override
    public void handle(ServiceOrderEvent event) {
        log.debug("Evento {}: registraria a data de fechamento", event.id());
    }

    @Override
    public boolean supports(StatusType status) {
        return status == StatusType.CLOSED;
    }
}
