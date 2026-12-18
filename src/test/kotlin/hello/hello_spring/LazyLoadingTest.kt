package hello.hello_spring

import jakarta.persistence.Entity
import jakarta.persistence.EntityManager
import jakarta.persistence.EntityManagerFactory
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.hibernate.Hibernate
import org.hibernate.LazyInitializationException
import org.hibernate.SessionFactory
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.annotation.Transactional

/*
 * 9회차: 즉시 로딩(EAGER)과 지연 로딩(LAZY)
 *
 * 무엇을 확인하나
 *   1단계 — @ManyToOne 의 기본값은 EAGER 다. em.find 에서는 조인 한 번이라 좋아 보이지만,
 *           JPQL 목록 조회에서는 연관 엔티티를 "건드리지도 않았는데" N+1 이 나간다.
 *   2단계 — LAZY 가 넣어 두는 프록시의 성질. 언제 초기화되나, 영속성 컨텍스트가 닫히면 어떻게 되나,
 *           타입 비교는 어떻게 하나, FK 만 필요할 때 조회 없이 넣는 법.
 *
 * Team 과 Player(LAZY)는 8회차 NPlusOneTest.kt 에 있는 엔티티를 그대로 쓴다. 같은 패키지라 보인다.
 * EAGER 비교용 EagerPlayer 만 여기 새로 둔다.
 */

/** @ManyToOne 에 fetch 를 적지 않았다 = 기본값 EAGER */
@Entity
class EagerPlayer(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
    var name: String = "",

    @ManyToOne
    @JoinColumn(name = "team_id")
    var team: Team? = null,
)

@SpringBootTest(
    properties = [
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.generate_statistics=true",
    ]
)
@Transactional
class LazyLoadingTest {

    @Autowired
    lateinit var em: EntityManager

    @Autowired
    lateinit var emf: EntityManagerFactory

    // ---------------------------------------------------------------- 1단계: EAGER

    @Test
    fun `1단계a - EAGER 는 em find 로 한 건 조회할 때는 조인 한 번이다`() {
        // Given
        val playerId = saveTeamsAndPlayers().eagerPlayerIds.first()

        // When
        println("--- EagerPlayer 한 건 find")
        val player = em.find(EagerPlayer::class.java, playerId)

        // Then: id 로 한 건 찾을 때는 Hibernate 가 엔티티 설정(EAGER)을 보고 SQL 을 직접 짠다 → left join 한 번.
        // 여기까지만 보면 EAGER 가 편해 보인다. 그래서 기본값이 EAGER 인 채로 두는 실수가 생긴다.
        assertThat(isLoaded(player.team)).isTrue()
        println("=== 쿼리 수 = ${queryCount()}")
        assertThat(queryCount()).isEqualTo(1)
    }

    @Test
    fun `1단계b - EAGER 는 JPQL 목록 조회에서 팀을 건드리지 않아도 N+1 이 바로 나간다`() {
        // Given
        saveTeamsAndPlayers()

        // When: 선수 이름만 쓸 생각으로 목록을 조회한다. 팀에는 손대지 않는다
        println("--- EagerPlayer 목록 JPQL (팀 접근 없음)")
        val players = em.createQuery("select p from EagerPlayer p", EagerPlayer::class.java).resultList
        players.forEach { println(it.name) }

        // Then: 1 + 3 = 4. 8회차 2단계(LAZY)와 쿼리 수는 같은데 성격이 다르다.
        //   LAZY  — 팀에 "접근했을 때" 나간다. 안 쓰면 안 나간다. fetch join 으로 고칠 수 있다.
        //   EAGER — 팀을 안 써도 "조회 직후에 무조건" 나간다.
        // 이유: JPQL 은 쓴 그대로 SQL 로 옮긴다("select p from EagerPlayer p" → 선수만 SELECT).
        // 결과를 받은 뒤에야 Hibernate 가 "어, EAGER 네" 하고 팀을 채우러 간다 → 팀마다 1번.
        // 그래서 실무 규칙은 "@ManyToOne·@OneToOne 은 전부 LAZY 로 바꾸고, 필요한 쿼리에서만 fetch join".
        // (@OneToMany·@ManyToMany 는 기본값이 이미 LAZY)
        println("=== 쿼리 수 = ${queryCount()}")
        assertThat(queryCount()).isEqualTo(4)
    }

    @Test
    fun `1단계c - EAGER 여도 join fetch 를 쓰면 한 번이다 - 결국 해법은 쿼리마다 정하는 것`() {
        // Given
        saveTeamsAndPlayers()

        // When
        println("--- EagerPlayer 목록 + join fetch")
        val players = em.createQuery("select p from EagerPlayer p join fetch p.team", EagerPlayer::class.java).resultList

        // Then: 1. 즉, EAGER 가 도와주는 건 없다. 필요한 곳에서는 어차피 join fetch 를 써야 하고,
        // 필요 없는 곳에서는 EAGER 가 N+1 을 만든다. LAZY 를 기본으로 두고 쿼리마다 정하는 이유다.
        // Django 도 같은 생각이다 — 연관은 기본이 지연이고, 필요한 쿼리셋에서만 select_related 를 붙인다.
        assertThat(players).hasSize(6)
        println("=== 쿼리 수 = ${queryCount()}")
        assertThat(queryCount()).isEqualTo(1)
    }

    // ---------------------------------------------------------------- 2단계: LAZY 프록시

    @Test
    fun `2단계a - LAZY 로 받은 팀은 Team 을 상속한 프록시이고 id 는 초기화 없이 읽힌다`() {
        // Given
        val playerId = saveTeamsAndPlayers().lazyPlayerIds.first()

        // When
        println("--- Player 한 건 find (팀은 프록시)")
        val player = em.find(Player::class.java, playerId)
        val team = player.team!!
        println("팀 객체의 실제 클래스 = ${team.javaClass.name}")

        // Then 1: 실제 클래스는 Team 이 아니라 Team 을 상속해 런타임에 만든 클래스다 (실행 결과: hello.hello_spring.Team$HibernateProxy).
        // 상속을 하려면 클래스가 open 이어야 해서 build.gradle.kts 의 allOpen 이 필요했다 (6회차 Kotlin final 함정과 같은 이유).
        assertThat(team.javaClass).isNotEqualTo(Team::class.java)
        assertThat(team).isInstanceOf(Team::class.java)
        assertThat(isLoaded(team)).isFalse()

        // Then 2: id 는 선수 행의 team_id 컬럼에서 이미 알고 있으니 읽어도 SELECT 가 안 나간다.
        println("--- 팀 id 읽기")
        println("팀 id = ${team.id}")
        assertThat(isLoaded(team)).isFalse()
        assertThat(queryCount()).isEqualTo(1)

        // Then 3: id 가 아닌 필드를 읽는 순간 초기화 = SELECT 한 번.
        println("--- 팀 name 읽기")
        println("팀 이름 = ${team.name}")
        assertThat(isLoaded(team)).isTrue()
        println("=== 쿼리 수 = ${queryCount()}")
        assertThat(queryCount()).isEqualTo(2)
    }

    @Test
    fun `2단계b - 영속성 컨텍스트가 닫힌 뒤 프록시를 초기화하면 LazyInitializationException`() {
        // Given
        val playerId = saveTeamsAndPlayers().lazyPlayerIds.first()
        val player = em.find(Player::class.java, playerId)

        // When: 영속성 컨텍스트를 비운다. 실제 서비스에서는 @Transactional 메서드가 끝나 컨텍스트가 닫힌 뒤
        // 컨트롤러나 응답 직렬화(JSON 변환)에서 팀에 접근하는 상황이다
        em.clear()

        // Then: 프록시는 "나를 채워 줄 세션" 이 없어서 초기화하지 못하고 예외를 던진다.
        assertThatThrownBy { player.team!!.name }
            .isInstanceOf(LazyInitializationException::class.java)
            .hasMessageContaining("no session")

        // Spring Boot 는 이걸 덜 보이게 하려고 open-in-view(OSIV) 를 기본으로 켠다.
        // 테스트 로그의 "spring.jpa.open-in-view is enabled by default" 경고가 그것이다.
        // 요청이 끝날 때까지 영속성 컨텍스트와 DB 커넥션을 붙잡아 두어 컨트롤러·뷰에서도 지연 로딩이 된다.
        // 대가: 트랜잭션이 끝나도 커넥션을 응답이 나갈 때까지 들고 있다. 트래픽이 몰리면 커넥션 풀이 먼저 바닥난다.
        // 그래서 실무에서는 OSIV 를 끄고(spring.jpa.open-in-view=false), 응답에 필요한 연관은
        // 서비스 안에서 fetch join 으로 다 채워 DTO 로 바꿔 내보낸다.
        //
        // Django 대조: Django 는 이 예외가 없다. 요청 중 어디서든 obj.team 에 접근하면 그때 쿼리를 날린다
        // (CONN_MAX_AGE 에 따라 커넥션을 재사용). 대신 템플릿·직렬화에서 조용히 N+1 이 생긴다.
        // JPA 는 "모르게 쿼리가 나가는 것" 을 예외로 막고, Django 는 허용한다 — 같은 문제의 다른 선택이다.
    }

    @Test
    fun `2단계c - 프록시끼리 타입 비교는 javaClass 가 아니라 is 로 한다`() {
        // Given: 같은 팀 선수 둘 중 하나는 LAZY 로(프록시), 같은 팀을 find 로(진짜 객체) 각각 받는다
        val saved = saveTeamsAndPlayers()
        val player = em.find(Player::class.java, saved.lazyPlayerIds.first())
        val proxyTeam = player.team!!

        // When: 같은 id 를 find 하면, 이미 1차 캐시에 프록시가 있으므로 진짜 객체가 아니라 그 프록시를 돌려준다
        val foundTeam = em.find(Team::class.java, proxyTeam.id)

        // Then 1: 같은 영속성 컨텍스트 안에서 같은 id 는 같은 객체 (7회차 1차 캐시). find 해도 프록시가 나온다.
        // 다만 find 는 "초기화된 객체" 를 약속하므로 이때 프록시를 채운다 — 로그의 마지막 SELECT team 이 그것이다.
        assertThat(foundTeam).isSameAs(proxyTeam)

        // Then 2: 그래서 equals 나 타입 검사에서 javaClass 를 비교하면 틀린다.
        assertThat(proxyTeam.javaClass == Team::class.java).isFalse()
        assertThat(proxyTeam is Team).isTrue()
        // 진짜 클래스가 필요하면 Hibernate.getClass(), 진짜 객체가 필요하면 Hibernate.unproxy().
        assertThat(Hibernate.getClass(proxyTeam)).isEqualTo(Team::class.java)
        // equals() 를 직접 구현할 때도 javaClass 대신 is 와 id 로 비교해야 프록시와 진짜가 같다고 나온다.
    }

    @Test
    fun `2단계d - FK 만 필요하면 getReference 로 팀을 조회하지 않고 선수를 저장한다`() {
        // Given: 팀 id 만 알고 있다 (예: 요청 바디의 teamId)
        val teamId = saveTeamsAndPlayers().teamIds.first()

        // When: find 대신 getReference — SELECT 없이 id 만 든 프록시를 받는다
        println("--- getReference 로 팀 프록시 받고 선수 저장")
        val teamRef = em.getReference(Team::class.java, teamId)
        em.persist(Player(name = "새 선수", team = teamRef))
        em.flush()

        // Then: INSERT 1번뿐, 팀 SELECT 는 없다. find 였다면 SELECT 1 + INSERT 1 = 2.
        // Django 대조: Player.objects.create(name=..., team_id=team_id) — Team 을 가져오지 않고 FK 만 넣는 것과 같다.
        // 주의: 그 id 의 팀이 없으면 여기서가 아니라 INSERT 할 때 FK 제약 위반으로 터진다.
        assertThat(isLoaded(teamRef)).isFalse()
        println("=== 쿼리 수 = ${queryCount()}")
        assertThat(queryCount()).isEqualTo(1)
    }

    // ---------------------------------------------------------------- 공통

    private data class Saved(val teamIds: List<Long>, val lazyPlayerIds: List<Long>, val eagerPlayerIds: List<Long>)

    /** 팀 A·B·C, 팀마다 LAZY 선수 2명·EAGER 선수 2명. 저장 뒤 1차 캐시와 쿼리 통계를 비운다 */
    private fun saveTeamsAndPlayers(): Saved {
        val teams = listOf("A", "B", "C").map { Team(name = "팀$it").also(em::persist) }
        val lazyPlayers = teams.flatMap { t -> (1..2).map { Player(name = "${t.name}-선수$it", team = t).also(em::persist) } }
        val eagerPlayers = teams.flatMap { t -> (1..2).map { EagerPlayer(name = "${t.name}-선수$it", team = t).also(em::persist) } }
        em.flush()
        em.clear()
        statistics().clear()
        return Saved(teams.map { it.id!! }, lazyPlayers.map { it.id!! }, eagerPlayers.map { it.id!! })
    }

    private fun statistics() = emf.unwrap(SessionFactory::class.java).statistics

    private fun queryCount() = statistics().prepareStatementCount

    private fun isLoaded(entity: Any?) = emf.persistenceUnitUtil.isLoaded(entity)
}
