package hello.hello_spring

import hello.hello_spring.domain.Member
import jakarta.persistence.Entity
import jakarta.persistence.EntityManager
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import org.assertj.core.api.Assertions
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.annotation.Transactional

/** 2단계 비교용. Member 와 달리 id 를 DB 시퀀스에서 미리 받아 온다 */
@Entity
class Item(
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE)
    var id: Long? = null,
    var name: String = "",
)

@SpringBootTest(properties = ["spring.jpa.hibernate.ddl-auto=create-drop"])
@Transactional
class PersistenceContextTest {

    @Autowired
    lateinit var em: EntityManager

    @Test
    fun `같은 트랜잭션에서 같은 id 를 두 번 조회하면 쿼리는 한 번이다`() {
        // Given: 1차 캐시를 비운 상태에서 시작한다
        val member = Member(name = "A")
        em.persist(member)
        em.flush()
        em.clear()

        // When: 같은 id 로 두 번 조회한다
        println("--- 첫 조회")
        val first = em.find(Member::class.java, member.id)
        println("--- 두 번째 조회")
        val second = em.find(Member::class.java, member.id)

        // Then: 두 결과는 메모리에서 같은 객체다
        Assertions.assertThat(first).isSameAs(second)
    }

    @Test
    fun `IDENTITY 는 persist 할 때 바로 INSERT 하고 SEQUENCE 는 flush 까지 미룬다`() {
        // Given
        val member = Member(name = "A")
        val item = Item(name = "B")

        // When: persist 와 flush 사이에 표시를 찍어 INSERT 가 나가는 시점을 본다
        println("--- Member persist")
        em.persist(member)
        println("--- Item persist")
        em.persist(item)
        println("--- Item persist 직후 id = ${item.id}")
        println("--- flush")
        em.flush()
        println("--- flush 끝")

        // Then: 둘 다 flush 전에 id 를 이미 갖고 있다
        Assertions.assertThat(member.id).isNotNull()
        Assertions.assertThat(item.id).isNotNull()
    }

    @Test
    fun `조회한 엔티티의 값만 바꿔도 flush 때 UPDATE 가 나간다`() {
        // Given: DB 에서 조회해 영속성 컨텍스트가 관리하는 엔티티를 만든다
        val member = Member(name = "A")
        em.persist(member)
        em.flush()
        em.clear()
        val found = em.find(Member::class.java, member.id)!!

        // When: save 같은 호출 없이 값만 바꾼다
        println("--- 이름 변경")
        found.name = "B"
        println("--- flush")
        em.flush()
        println("--- flush 끝")

        // Then: 1차 캐시를 비우고 DB 에서 다시 읽어도 바뀐 값이다
        em.clear()
        val reloaded = em.find(Member::class.java, member.id)!!
        Assertions.assertThat(reloaded.name).isEqualTo("B")
    }

    @Test
    fun `영속성 컨텍스트에서 떨어진 엔티티는 값을 바꿔도 UPDATE 가 나가지 않는다`() {
        // Given: 조회한 뒤 영속성 컨텍스트에서 떼어 낸다 (준영속)
        val member = Member(name = "A")
        em.persist(member)
        em.flush()
        em.clear()
        val found = em.find(Member::class.java, member.id)!!
        em.detach(found)
        println("--- 관리 중인가 = ${em.contains(found)}")

        // When: 떼어 낸 엔티티의 값을 바꾸고 flush 한다
        println("--- 이름 변경")
        found.name = "B"
        println("--- flush")
        em.flush()
        println("--- flush 끝")

        // Then: DB 값은 그대로다
        em.clear()
        val reloaded = em.find(Member::class.java, member.id)!!
        Assertions.assertThat(reloaded.name).isEqualTo("A")
    }
}
