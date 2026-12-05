package com.orderservice.client.address;

import com.orderservice.dto.AddressDTO;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

@HttpExchange(accept = MediaType.APPLICATION_JSON_VALUE)
public interface AddressClient {

    @GetExchange("/{cep}/json")
    AddressDTO getAddress(@PathVariable("cep") String cep);
}
