package hello.core

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class AppConfig {
    @Bean
    fun discountPolicy(): DiscountPolicy {
        println("call discountpolicy")
        return FixDiscountPolicy()
    }

    @Bean
    fun orderService(): OrderService {
        println("call orderService")
        return OrderService(discountPolicy = this.discountPolicy())
    }

    @Bean
    fun rateDiscountPolicy(): DiscountPolicy {
        return RateDiscountPolicy()
    }
}