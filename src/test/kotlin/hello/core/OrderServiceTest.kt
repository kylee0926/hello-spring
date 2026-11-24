package hello.core

import org.junit.jupiter.api.Test
import org.assertj.core.api.Assertions

class OrderServiceTest {

    val appConfig: AppConfig = AppConfig()

    @Test
    fun createOrder() {
        val orderService: OrderService = appConfig.orderService()
        val order = orderService.createOrder(grade=Grade.VIP, 200_000)
        Assertions.assertThat(order.discountPrice).isEqualTo(1000)
    }
}