package hello.core

class AppConfig {
    fun discountPolicy(): DiscountPolicy {
        return FixDiscountPolicy()
    }

    fun orderService(): OrderService {
        return OrderService(discountPolicy = this.discountPolicy())
    }
}