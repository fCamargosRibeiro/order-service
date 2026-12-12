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
public class ProcessesServiceOrderWaitingApproval implements ProcessesServiceOrder {

    private final ServiceOrderService service;

    @Override
    public void sues(ServiceOrder serviceOrder) {
        log.info("Processando ordem de serviço: " + serviceOrder.getOidServiceOrder());
        serviceOrder.setClosingDate(LocalDateTime.now().plusDays(3));
        service.saveServiceOrder(serviceOrder);
    }

    @Override
    public void handle(ServiceOrderEvent event) {
        log.debug("Evento {}: agendaria o fechamento para daqui a 3 dias", event.id());
    }

    @Override
    public boolean supports(StatusType status) {
        return status == StatusType.WAITING_APPROVAL;
    }
}
