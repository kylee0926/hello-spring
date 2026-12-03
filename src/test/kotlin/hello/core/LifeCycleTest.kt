package hello.core

import org.junit.jupiter.api.Test
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import jakarta.annotation.PostConstruct
import jakarta.annotation.PreDestroy

class NetworkClient {
    var url: String? = null
    init {
        println("생성자 호출, url = $url")
    }
    fun connect(){
        println("connect: $url")
    }
    fun disconnect(){
        println("close: $url")
    }

    @PostConstruct
    fun init(){
        connect()
    }

    @PreDestroy
    fun close(){
        disconnect()
    }
}

@Configuration
class LifeCycleConfig {
    @Bean
    fun networkClient(): NetworkClient {
        val networkClient = NetworkClient()
        networkClient.url = "http://hello-spring.dev"
        return networkClient
    }
}

class LifeCycleTest {

    // 예상 1: "생성자 호출, url = " 뒤에 찍히는 값은 ... 왜 null인지?
    // 예상 2: 출력 순서는 ... init -> fun init -> fun close(
    // 예상 3: ac.close() 를 지우면 "close: ..." 는 (찍힌다 / 안 찍힌다) -> 안찍힘

    @Test
    fun lifeCycle(){
        val ac = AnnotationConfigApplicationContext(LifeCycleConfig::class.java)
        val networkClient = ac.getBean(NetworkClient::class.java)
        ac.close()
    }
}