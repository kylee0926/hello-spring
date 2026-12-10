package hello.core

import org.junit.jupiter.api.Test
import org.springframework.aop.support.AopUtils
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.EnableAutoConfiguration
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronizationManager

open class PointTxService: PointService {
    @Transactional
    override fun charge(userId: Long, amount: Int) {
        println("트랜잭션 활성: ${TransactionSynchronizationManager.isActualTransactionActive()}")
    }

    open fun chargeWithLog(userId: Long, amount: Int){
        println("바깥 메서드 트랜잭션 활성: ${TransactionSynchronizationManager.isActualTransactionActive()}")
        charge(userId, amount)
    }
}

class PointFacade(val pointService: PointService){
    fun chargeWithLog(userId: Long, amount: Int){
        println("바깥 메서드 트랜잭션 활성: ${TransactionSynchronizationManager.isActualTransactionActive()}")
        pointService.charge(userId, amount)
    }

}

@Configuration
@EnableAutoConfiguration   // H2 데이터소스·트랜잭션 매니저를 스프링 부트가 자동으로 만든다
class TxProxyTestConfig {
    @Bean
    fun pointTxService(): PointTxService = PointTxService()

    @Bean
    fun pointFacade(): PointFacade = PointFacade(pointService = pointTxService())
}

@SpringBootTest(classes = [TxProxyTestConfig::class])
class TxProxyTest {
    @Autowired
    lateinit var service: PointTxService

    @Autowired
    lateinit var facade: PointFacade

    @Test
    fun `주입된 빈은 프록시다`() {
        println(service.javaClass)
        println(AopUtils.isAopProxy(service))
        service.charge(1, 100)
    }

    @Test
    fun `같은 클래스 안에서 호출하면 트랜잭션이 걸리지 않는다`() {
        service.chargeWithLog(1, 100)
    }

    @Test
    fun `다른 빈을 거쳐 호출하면 트랜잭션이 걸린다`() {
        facade.chargeWithLog(1, 100)
    }
}