package com.example;

import org.springframework.web.client.RestTemplate;

class PaymentClient {

    private final RestTemplate http = new RestTemplate();

    String status(String orderId) {
        return http.getForObject("https://payments.example.com/orders/{id}", String.class, orderId);
    }
}
