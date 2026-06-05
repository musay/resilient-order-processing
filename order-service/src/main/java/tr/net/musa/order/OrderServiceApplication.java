package tr.net.musa.order;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Order Service — saga orchestrator entry point.
 *
 * <p>Virtual threads are enabled via spring.threads.virtual.enabled=true in
 * application.yml.
 * This allows the embedded Tomcat to handle each request on a lightweight
 * virtual thread, eliminating thread-pool exhaustion when saga steps perform I/O-bound waits
 * e.g. waiting for Payment Gateway response before deciding to compensate.</p>
 */
@SpringBootApplication
@EnableScheduling
public class OrderServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(OrderServiceApplication.class, args);
    }
}
