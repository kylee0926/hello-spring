package hello.core

import org.springframework.stereotype.Component

@Component
class FixDiscountPolicy: DiscountPolicy {
    override fun discount(grade: Grade, price: Int): Int{
        when (grade) {
            Grade.BASIC -> return 0
            Grade.VIP -> return 1000
        }
    }
}