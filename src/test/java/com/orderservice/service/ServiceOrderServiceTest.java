package com.orderservice.service;

import com.orderservice.builder.AddressDTOBuilder;
import com.orderservice.builder.ServiceOrderDTOBuilder;
import com.orderservice.client.address.AddressClient;
import com.orderservice.exception.ContactTypeValidationException;
import com.orderservice.model.ServiceOrder;
import com.orderservice.repository.ServiceOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ServiceOrderServiceTest {

    @Mock
    private ServiceOrderRepository repository;

    @Mock
    private AddressClient client;

    private ServiceOrderService service;

    @BeforeEach
    void init() {
        service = new ServiceOrderService(repository, client);
    }

    @Test
    void shouldCreateServiceOrder() {
        when(client.getAddress("91370170")).thenReturn(AddressDTOBuilder.getAddressDTO());

        service.createServiceOrder(ServiceOrderDTOBuilder.getServiceOrderDTO());

        ArgumentCaptor<ServiceOrder> captor = ArgumentCaptor.forClass(ServiceOrder.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getTaxIdNumber()).isEqualTo("08901432692");
        assertThat(captor.getValue().getAddress()).isEqualTo(AddressDTOBuilder.getAddressDTO().getLogradouro());
    }

    @Test
    void shouldRejectInvalidContactType() {
        assertThatThrownBy(() ->
                service.createServiceOrder(ServiceOrderDTOBuilder.getServiceOrderDTOWithContactTypeError()))
                .isInstanceOf(ContactTypeValidationException.class);

        verify(repository, never()).save(any());
        verify(client, never()).getAddress(anyString());
    }
}
