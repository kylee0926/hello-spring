package hello.core

import org.junit.jupiter.api.Test
import org.assertj.core.api.Assertions
import org.springframework.context.annotation.AnnotationConfigApplicationContext

class OrderServiceTest {

    val ac = AnnotationConfigApplicationContext(AppConfig::class.java)

    @Test
    fun createOrder() {
        val orderService: OrderService = ac.getBean(OrderService::class.java)
        val order = orderService.createOrder(grade=Grade.VIP, 200_000)
        Assertions.assertThat(order.discountPrice).isEqualTo(1000)
    }
}