package com.orderservice.client.address;

import com.orderservice.exception.HttpClientException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

/**
 * Substitui o antigo Feign: interface HTTP declarativa sobre o RestClient do Spring.
 * O RestClient.Builder do Boot já vem instrumentado pelo Micrometer (http.client.requests).
 */
@Configuration
public class AddressClientConfig {

    @Bean
    public AddressClient addressClient(RestClient.Builder builder,
                                       @Value("${viacep.base-url}") String baseUrl) {
        RestClient restClient = builder
                .baseUrl(baseUrl)
                .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
                    throw new HttpClientException(response.getStatusCode().value(), response.getStatusText());
                })
                .build();
        return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(restClient))
                .build()
                .createClient(AddressClient.class);
    }
}
