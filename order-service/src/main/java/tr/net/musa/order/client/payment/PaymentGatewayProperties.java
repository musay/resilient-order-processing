package tr.net.musa.order.client.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;


@ConfigurationProperties(prefix = "app.payment-gateway")
public record PaymentGatewayProperties(
        String url,
        int readTimeoutMs
) {}
