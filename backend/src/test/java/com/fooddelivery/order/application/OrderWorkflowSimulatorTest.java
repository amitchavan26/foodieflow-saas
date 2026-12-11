package com.fooddelivery.order.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.fooddelivery.order.infrastructure.OrderRepository;

class OrderWorkflowSimulatorTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(OrderWorkflowSimulator.class)
            .withBean(OrderRepository.class, () -> mock(OrderRepository.class))
            .withBean(OrderTrackingService.class, () -> mock(OrderTrackingService.class));

    @Test
    void simulatorBeanIsOptInViaProperty() {
        contextRunner.run(context ->
                assertThat(context).doesNotHaveBean(OrderWorkflowSimulator.class));

        contextRunner.withPropertyValues("app.workflow-simulator.enabled=false")
                .run(context ->
                        assertThat(context).doesNotHaveBean(OrderWorkflowSimulator.class));

        contextRunner.withPropertyValues("app.workflow-simulator.enabled=true")
                .run(context ->
                        assertThat(context).hasSingleBean(OrderWorkflowSimulator.class));
    }
}
