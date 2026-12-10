package hello.core


import org.junit.jupiter.api.Test
import kotlin.test.assertFailsWith

// ① 인터페이스: 호출하는 쪽은 이것만 안다
interface PointService {
    fun charge(userId: Long, amount: Int)
}

// ② 진짜 일을 하는 클래스
class PointServiceImpl : PointService {
    override fun charge(userId: Long, amount: Int) {
        if (amount <= 0){
            throw IllegalArgumentException()
        } else {
            println("포인트 충전: userID= $userId, amount= $amount")
        }
    }
}

// ③ 프록시: 같은 인터페이스를 구현하고, 진짜 객체를 생성자로 받는다
class TxProxy(val pointService: PointService) : PointService {
    override fun charge(userId: Long, amount: Int) {
        println("[tx] 시작")
        try {
            pointService.charge(userId, amount)
            println("[tx] 커밋")
        }
        catch (e: Exception){
            println("[tx] 롤백")
            throw e
        }
    }
}

class ProxyTest {
    val pointService: PointServiceImpl = PointServiceImpl()
    @Test
    fun `정상 충전은 시작-충전-커밋 순서로 찍힌다`() {
        val service: PointService = TxProxy(pointService = pointService)
        service.charge(100_000, 100)
    }

    @Test
    fun `0원 충전은 롤백이 찍히고 예외가 올라온다`() {
        val service: PointService = TxProxy(pointService = pointService)
        assertFailsWith<IllegalArgumentException> { service.charge(100_000,0)  }
    }
}