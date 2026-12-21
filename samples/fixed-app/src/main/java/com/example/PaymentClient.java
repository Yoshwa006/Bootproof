package com.example;

import java.time.Duration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

class PaymentClient {

    private final RestTemplate http;

    PaymentClient() {
        SimpleClientHttpRequestFactory requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(Duration.ofSeconds(2));
        requests.setReadTimeout(Duration.ofSeconds(5));
        http = new RestTemplate(requests);
    }

    String status(String orderId) {
        return http.getForObject("https://payments.example.com/orders/{id}", String.class, orderId);
    }
}
