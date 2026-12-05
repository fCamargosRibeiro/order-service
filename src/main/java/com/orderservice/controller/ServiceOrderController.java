package com.orderservice.controller;

import com.orderservice.dto.ServiceOrderDTO;
import com.orderservice.service.ServiceOrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/service-orders")
public class ServiceOrderController {

    private final ServiceOrderService service;

    @PostMapping
    @Operation(summary = "Criar uma ordem de serviço.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Ordem de serviço criada com sucesso."),
            @ApiResponse(responseCode = "400", description = "Erro validação."),
            @ApiResponse(responseCode = "500", description = "Erro interno.")})
    public ResponseEntity<Void> createServiceOrder(@RequestBody @Valid ServiceOrderDTO serviceOrderDTO) {
        service.createServiceOrder(serviceOrderDTO);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }
}
