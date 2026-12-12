package com.orderservice.processor;

import com.orderservice.contract.ServiceOrderEvent;
import com.orderservice.enumeration.StatusType;
import com.orderservice.model.ServiceOrder;

public interface ProcessesServiceOrder {
    void sues(ServiceOrder serviceOrder);

    /** Fluxo por mensageria: trata o evento sem ir ao banco (o custo é simulado pelo consumer). */
    void handle(ServiceOrderEvent event);

    boolean supports(StatusType status);
}
