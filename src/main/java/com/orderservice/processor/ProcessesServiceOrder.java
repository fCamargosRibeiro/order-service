package com.orderservice.processor;

import com.orderservice.enumeration.StatusType;
import com.orderservice.model.ServiceOrder;

public interface ProcessesServiceOrder {
    void sues(ServiceOrder serviceOrder);

    boolean supports(StatusType status);
}
