package hello.core

import org.assertj.core.api.Assertions
import org.junit.jupiter.api.Test
import org.springframework.context.annotation.AnnotationConfigApplicationContext

class SingletonTest {
    val ac = AnnotationConfigApplicationContext(AppConfig::class.java)

    @Test
    fun pureContainer(){
        val appConfig: AppConfig = AppConfig()
        val orderService1: OrderService = appConfig.orderService()
        val orderService2: OrderService = appConfig.orderService()
        println(orderService1)
        println(orderService2)
        Assertions.assertThat(orderService1).isNotSameAs(orderService2)
    }

    @Test
    fun springContainer(){
        val orderService1: OrderService = ac.getBean("orderService", OrderService::class.java)
        val orderService2: OrderService = ac.getBean("orderService", OrderService::class.java)
        println(orderService1)
        println(orderService2)
        Assertions.assertThat(orderService1).isSameAs(orderService2)
    }

    @Test
    fun configurationDeep(){
        println(ac.getBean(AppConfig::class.java))
    }
}