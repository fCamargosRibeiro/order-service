package com.orderservice.service;

import com.orderservice.client.address.AddressClient;
import com.orderservice.dto.AddressDTO;
import com.orderservice.dto.ServiceOrderDTO;
import com.orderservice.enumeration.StatusType;
import com.orderservice.model.ServiceOrder;
import com.orderservice.repository.ServiceOrderRepository;
import com.orderservice.util.ConstantsUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class ServiceOrderService {

    private final ServiceOrderRepository repository;
    private final AddressClient client;

    public void createServiceOrder(ServiceOrderDTO serviceOrderDTO) {
        serviceOrderDTO.getContactType().validate(serviceOrderDTO.getContact());
        ServiceOrder serviceOrder = toEntity(serviceOrderDTO);
        completeServiceOrder(serviceOrderDTO, serviceOrder);
        repository.save(serviceOrder);
    }

    public List<ServiceOrder> findAllServiceOrders() {
        return repository.findAll();
    }

    public void saveServiceOrder(ServiceOrder serviceOrder) {
        repository.save(serviceOrder);
    }

    private ServiceOrder toEntity(ServiceOrderDTO dto) {
        ServiceOrder serviceOrder = new ServiceOrder();
        serviceOrder.setCustomerName(dto.getCustomerName());
        serviceOrder.setTaxIdNumber(dto.getTaxIdNumber());
        serviceOrder.setContactType(dto.getContactType());
        serviceOrder.setContact(dto.getContact());
        serviceOrder.setServiceOrderType(dto.getServiceOrderType());
        serviceOrder.setJobDescription(dto.getJobDescription());
        return serviceOrder;
    }

    private void completeServiceOrder(ServiceOrderDTO serviceOrderDTO, ServiceOrder serviceOrder) {
        AddressDTO addressDTO = client.getAddress(serviceOrderDTO.getPostalCode());
        log.info("Endereço: {}", addressDTO);
        serviceOrder.setAddress(addressDTO.getLogradouro());
        serviceOrder.setOpenDate(LocalDateTime.now());
        serviceOrder.setClosingDate(LocalDateTime.now().plusDays(1));
        serviceOrder.setResponsible(ConstantsUtil.RESPONSIBLE);
        serviceOrder.setStatusType(StatusType.OPEN);
    }
}
