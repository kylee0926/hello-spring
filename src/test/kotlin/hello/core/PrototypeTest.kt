package hello.core

import jakarta.annotation.PostConstruct
import jakarta.annotation.PreDestroy
import org.assertj.core.api.Assertions

import org.junit.jupiter.api.Test
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.context.annotation.Scope

@Scope("prototype")
class PrototypeBean {
    @PostConstruct
    fun init() {
        println("PrototypeBean.init $this")
    }

    @PreDestroy
    fun close() {
        println("PrototypeBean.close")
    }
}

class PrototypeTest {

    // 예상 4: 두 번 꺼낸 객체는 (같다 / 다르다) - 다르다
    // 예상 5: "PrototypeBean.init" 은 (컨테이너를 만들 때 / 꺼낼 때) 찍히고, 모두 ( )번 찍힌다 -> 만들때 2번
    // 예상 6: ac.close() 때 "PrototypeBean.close" 는 (찍힌다 / 안 찍힌다) ->  안 찍힌다

    @Test
    fun prototypeBean() {
        val ac = AnnotationConfigApplicationContext(PrototypeBean::class.java)
        println("컨테이너 생성 끝")
        // PrototypeBean 을 두 번 꺼낸다
        val protoType1 = ac.getBean(PrototypeBean::class.java)
        val protoType2 = ac.getBean(PrototypeBean::class.java)
        // 두 객체가 같은지 다른지 확인한다 (isSameAs 또는 isNotSameAs)
        Assertions.assertThat(protoType1).isNotSameAs(protoType2)
        ac.close()
    }
}