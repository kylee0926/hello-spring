package hello.core

import org.assertj.core.api.Assertions
import org.junit.jupiter.api.Test
import org.springframework.context.annotation.AnnotationConfigApplicationContext

class ApplicationContextTest {

    val ac = AnnotationConfigApplicationContext(AppConfig::class.java)

    @Test
    fun definitionNames(){
        val defNames = ac.beanDefinitionNames
        for (name in defNames){
            println(name)
        }
    }

    @Test
    fun rateDiscountPolicy(){
        val discountPolicy = ac.getBean("rateDiscountPolicy", DiscountPolicy::class.java)
        Assertions.assertThat(discountPolicy).isInstanceOf(RateDiscountPolicy::class.java)
    }


}