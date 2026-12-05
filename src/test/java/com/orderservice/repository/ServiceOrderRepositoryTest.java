package com.orderservice.repository;

import com.orderservice.model.ServiceOrder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.jdbc.Sql;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Sql("classpath:insert_service_order.sql")
class ServiceOrderRepositoryTest {

    @Autowired
    private ServiceOrderRepository repository;

    @Test
    void shouldFindAll() {
        List<ServiceOrder> list = repository.findAll();
        assertThat(list).isNotEmpty();
        assertThat(list.getFirst().getTaxIdNumber()).isEqualTo("08901432692");
    }
}
