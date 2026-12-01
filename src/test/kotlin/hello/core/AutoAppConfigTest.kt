package hello.core


import org.assertj.core.api.Assertions
import org.junit.jupiter.api.Test
import org.springframework.context.annotation.AnnotationConfigApplicationContext

// 예상 3: RateDiscountPolicy 에도 @Component 를 붙이면 테스트는 ...
class AutoAppConfigTest {

    val ac = AnnotationConfigApplicationContext(AutoAppConfig::class.java)

    @Test
    fun beanNames(){
        for (name in ac.beanDefinitionNames){
            println(name)
        }

    }

    @Test
    fun orderService(){
        val orderService: OrderService = ac.getBean(OrderService::class.java)
        val orderService2: OrderService = ac.getBean(OrderService::class.java)
        val order = orderService.createOrder(grade = Grade.VIP, price = 10000)
        Assertions.assertThat(order.discountPrice).isEqualTo(1000)
        Assertions.assertThat(orderService.discountPolicy).isInstanceOf(RateDiscountPolicy::class.java)
        Assertions.assertThat(orderService).isSameAs(orderService2)
    }

}