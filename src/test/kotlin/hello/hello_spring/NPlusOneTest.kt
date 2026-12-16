package hello.hello_spring

import jakarta.persistence.Entity
import jakarta.persistence.EntityManager
import jakarta.persistence.EntityManagerFactory
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.OneToMany
import org.assertj.core.api.Assertions.assertThat
import org.hibernate.SessionFactory
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.annotation.Transactional

/*
 * 8회차: N+1 과 fetch join
 *
 * 한 줄 요약
 *   지연 로딩(LAZY)은 연관 엔티티 자리에 "프록시"를 넣어 두고, 그 프록시의 필드를 처음 읽는 순간
 *   SELECT 를 한 번 날린다. 목록을 돌며 연관 엔티티를 읽으면 "목록 1번 + 연관 N번" = N+1.
 *
 * Django 대조
 *   for p in Player.objects.all(): p.team.name     → N+1        (2단계)
 *   Player.objects.select_related("team")          → join fetch (3단계)
 *   Team.objects.prefetch_related("players")       → batch size (5단계)
 *
 * 쿼리 수는 로그를 눈으로 세지 않고 Hibernate 통계(prepareStatementCount)로 센다.
 * 데이터를 넣은 뒤 em.clear() 로 1차 캐시를 비우고, 통계도 0 으로 되돌린 상태에서 시작한다.
 */

/** 팀 1 : 선수 N. 연관관계의 주인은 FK(team_id)를 가진 Player 쪽이다 */
@Entity
class Team(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
    var name: String = "",
) {
    // mappedBy: 이 컬렉션은 FK 를 직접 관리하지 않고 Player.team 을 거울처럼 비춘다.
    // @OneToMany 의 기본 fetch 는 LAZY 다.
    @OneToMany(mappedBy = "team")
    var players: MutableList<Player> = mutableListOf()
}

@Entity
class Player(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
    var name: String = "",

    // @ManyToOne 의 기본값은 EAGER 다. 9회차에서 EAGER 가 왜 위험한지 본다.
    // 실무에서는 전부 LAZY 로 두고, 필요한 곳에서만 fetch join 으로 당겨 온다.
    @ManyToOne(fetch = FetchType.LAZY)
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
class NPlusOneTest {

    @Autowired
    lateinit var em: EntityManager

    @Autowired
    lateinit var emf: EntityManagerFactory

    @Test
    fun `2단계 - 선수 목록을 돌며 팀 이름에 접근하면 팀 수만큼 쿼리가 더 나간다`() {
        // Given: 팀 3개 × 선수 2명
        saveTeamsAndPlayers()

        // When: 선수만 조회한다. 이 시점의 player.team 은 id 만 든 프록시다
        println("--- 선수 전체 조회")
        val players = em.createQuery("select p from Player p", Player::class.java).resultList
        assertThat(players.none { isLoaded(it.team) }).isTrue()

        // 프록시의 name 을 읽는 순간 SELECT team 이 나간다 (= 프록시 초기화)
        println("--- 루프에서 팀 이름 접근")
        players.forEach { println("${it.name} -> ${it.team?.name}") }

        // Then: 선수 1번 + 팀 3번 = 4. 선수 수(6)가 아니라 "서로 다른 팀 수"(3) 만큼이다.
        // 같은 영속성 컨텍스트 안에서 같은 id 의 엔티티는 하나뿐이라(7회차 1차 캐시),
        // A-선수1 과 A-선수2 는 같은 팀 프록시를 공유한다. 첫 번째가 초기화하면 두 번째는 쿼리 없이 읽는다.
        // 그래서 N+1 의 N 은 "행 수"가 아니라 "처음 만나는 연관 엔티티 수"다. 최악은 선수마다 팀이 다를 때.
        println("=== 쿼리 수 = ${queryCount()}")
        assertThat(queryCount()).isEqualTo(4)
    }

    @Test
    fun `3단계a - 그냥 join 은 조건에만 쓰이고 팀을 채우지 않아 N+1 이 그대로다`() {
        // Given
        saveTeamsAndPlayers()

        // When: SQL 에 JOIN 이 들어가지만 select 절에는 선수 컬럼만 있다
        println("--- join 으로 조회")
        val players = em.createQuery(
            "select p from Player p join p.team t where t.name like '팀%'",
            Player::class.java,
        ).resultList
        assertThat(players.none { isLoaded(it.team) }).isTrue()

        println("--- 루프에서 팀 이름 접근")
        players.forEach { println("${it.name} -> ${it.team?.name}") }

        // Then: 2단계와 똑같이 1 + 3. join 은 "어떤 선수를 가져올지" 걸러낼 뿐이다.
        // Django 로 치면 Player.objects.filter(team__name__startswith="팀") — JOIN 은 하지만 team 을 캐시하지 않는다.
        println("=== 쿼리 수 = ${queryCount()}")
        assertThat(queryCount()).isEqualTo(4)
    }

    @Test
    fun `3단계b - join fetch 는 팀까지 한 번에 채워 쿼리가 1번이다`() {
        // Given
        saveTeamsAndPlayers()

        // When: fetch 를 붙이면 select 절에 팀 컬럼까지 들어가고, 결과로 프록시가 아닌 진짜 Team 을 채운다
        println("--- join fetch 로 조회")
        val players = em.createQuery(
            "select p from Player p join fetch p.team",
            Player::class.java,
        ).resultList
        assertThat(players.all { isLoaded(it.team) }).isTrue()

        println("--- 루프에서 팀 이름 접근 (쿼리 없음)")
        players.forEach { println("${it.name} -> ${it.team?.name}") }

        // Then: 1번. Django select_related("team") 와 같은 SQL 모양(INNER JOIN 한 방)이다.
        // 차이: join fetch 는 INNER JOIN 이라 팀이 없는 선수는 결과에서 빠진다. 다 가져오려면 left join fetch.
        println("=== 쿼리 수 = ${queryCount()}")
        assertThat(queryCount()).isEqualTo(1)
    }

    @Test
    fun `4단계a - 컬렉션 fetch join 은 한 번에 오지만 SQL 결과 행은 선수 수만큼이다`() {
        // Given
        saveTeamsAndPlayers()

        // When: 팀 → 선수들(1:N) 방향으로 fetch join
        println("--- 팀 + 선수 컬렉션 join fetch")
        val teams = em.createQuery(
            "select t from Team t join fetch t.players",
            Team::class.java,
        ).resultList

        // Then: SQL 결과는 팀 3 × 선수 2 = 6행이다. JOIN 하면 1 쪽(팀)이 N 쪽 수만큼 반복된다.
        // Hibernate 6 부터는 같은 엔티티를 자동으로 하나로 합쳐 3개를 돌려준다.
        // (Hibernate 5 까지는 6개가 와서 "select distinct t" 를 직접 써야 했다. 옛 글에서 distinct 가 보이는 이유)
        println("=== 팀 수 = ${teams.size}, 쿼리 수 = ${queryCount()}")
        assertThat(teams).hasSize(3)
        assertThat(teams.all { it.players.size == 2 }).isTrue()
        assertThat(queryCount()).isEqualTo(1)
    }

    @Test
    fun `4단계b - 컬렉션 fetch join 에 페이징을 걸면 Hibernate 7 은 서브쿼리로 바꿔 DB 에서 자른다`() {
        // Given
        saveTeamsAndPlayers()

        // When: 팀 2개만 달라고 한다
        println("--- 컬렉션 join fetch + 페이징 (SQL 모양을 확인)")
        val teams = em.createQuery(
            "select t from Team t join fetch t.players order by t.id",
            Team::class.java,
        )
            .setFirstResult(0)
            .setMaxResults(2)
            .resultList

        // Then: 팀 2개, 쿼리 1번. 실제로 나간 SQL 은 이 모양이다.
        //   select ... from (select t.id, t.name from team t
        //                    where exists(select 1 from player p where t.id = p.team_id)
        //                    order by t.id offset ? rows fetch first ? rows only) t
        //   join player p on t.id = p.team_id
        //
        // 문제의 뿌리: DB 의 LIMIT 는 "행" 기준인데 JOIN 결과의 행은 (팀, 선수) 조합이다.
        // 그냥 LIMIT 2 를 걸면 팀A 의 선수 2명만 오고 팀B 가 통째로 잘린다.
        //
        // 버전마다 대응이 다르다 — 이게 이 단계의 핵심이다.
        //   Hibernate 5·6: LIMIT 없이 전 행을 읽고 메모리에서 자른다. 경고 HHH90003004
        //                  ("firstResult/maxResults specified with collection fetch; applying in memory").
        //                  팀 10만 개면 10만 × 선수 전부가 메모리에 올라온다 → 운영 OOM 원인. 대부분의 강의·블로그가 이 시절 기준.
        //   Hibernate 7.4 (이 프로젝트): 위처럼 "팀만 먼저 페이징하는 서브쿼리"로 바꿔 DB 에서 자른다. 경고도 없다.
        //                  where exists 는 join fetch 가 INNER JOIN 이라 "선수 없는 팀은 빠진다"는 의미를 지키려고 붙었다.
        //
        // 면접 답: "컬렉션 fetch join + 페이징은 구버전에서 메모리 페이징이라 금지였고, 7.x 에서는 서브쿼리로 바뀌는 걸
        // 직접 확인했다. 그래도 버전에 기대지 않는 표준 해법은 5단계 batch size 다."
        println("=== 팀 수 = ${teams.size}, 쿼리 수 = ${queryCount()}")
        assertThat(teams).hasSize(2)
        assertThat(queryCount()).isEqualTo(1)
    }

    private fun saveTeamsAndPlayers() = saveTeamsAndPlayers(em, emf)

    private fun queryCount() = statistics(emf).prepareStatementCount

    private fun isLoaded(entity: Any?) = emf.persistenceUnitUtil.isLoaded(entity)
}

/*
 * 5단계는 설정이 달라 클래스를 나눴다.
 * default_batch_fetch_size: 프록시나 지연 컬렉션을 하나 초기화할 때, 같은 영속성 컨텍스트에 있는
 * "아직 초기화 안 된 같은 종류"를 최대 N 개까지 모아 IN (...) 한 번으로 가져온다.
 * Django prefetch_related 가 "WHERE team_id IN (...)" 쿼리를 하나 더 날리는 것과 같은 결과다.
 * 차이: Django 는 쿼리셋을 만들 때 명시하고, JPA 는 처음 접근할 때 모아서 나간다.
 */
@SpringBootTest(
    properties = [
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "spring.jpa.properties.hibernate.default_batch_fetch_size=100",
    ]
)
@Transactional
class BatchFetchTest {

    @Autowired
    lateinit var em: EntityManager

    @Autowired
    lateinit var emf: EntityManagerFactory

    @Test
    fun `5단계a - batch size 를 켜면 2단계와 같은 코드가 1 + 1 로 줄어든다`() {
        // Given
        saveTeamsAndPlayers(em, emf)

        // When: 2단계와 똑같은 코드
        println("--- 선수 전체 조회")
        val players = em.createQuery("select p from Player p", Player::class.java).resultList
        println("--- 루프에서 팀 이름 접근 (첫 접근에 팀 3개를 한 번에)")
        players.forEach { println("${it.name} -> ${it.team?.name}") }

        // Then: 선수 1번 + 팀 IN 1번 = 2. 코드를 바꾸지 않고 설정만으로 N+1 이 1+1 이 됐다.
        // 로그의 IN 절에는 팀이 3개뿐인데도 ? 가 100개다. Hibernate 가 IN 의 길이를 batch size 로 고정하고
        // 남는 자리를 채워서, 몇 개를 가져오든 같은 SQL 문(=같은 prepared statement)을 재사용하게 하려는 것이다.
        println("=== 쿼리 수 = ${statistics(emf).prepareStatementCount}")
        assertThat(statistics(emf).prepareStatementCount).isEqualTo(2)
    }

    @Test
    fun `5단계b - 컬렉션은 fetch join 대신 batch size 로 가져오면 페이징이 DB 에서 된다`() {
        // Given
        saveTeamsAndPlayers(em, emf)

        // When: 4단계b 와 같은 요구(팀 2개 + 각 팀의 선수들)를 fetch join 없이
        println("--- 팀만 페이징 조회 (SQL 에 LIMIT/FETCH FIRST 가 있는지 확인)")
        val teams = em.createQuery("select t from Team t order by t.id", Team::class.java)
            .setFirstResult(0)
            .setMaxResults(2)
            .resultList
        println("--- 선수 컬렉션 접근 (팀 2개의 선수를 한 번에)")
        teams.forEach { team -> println("${team.name}: ${team.players.map { it.name }}") }

        // Then: 팀 1번(offset/fetch first 로 DB 에서 2개만) + 선수 IN 1번 = 2.
        // 4단계b 보다 쿼리가 하나 많지만, 어느 Hibernate 버전에서도 같은 모양이고 SQL 도 단순하다.
        // 실무 정리: ToOne(ManyToOne·OneToOne)은 fetch join 으로 한 방에,
        // ToMany 컬렉션은 페이징이 필요하면 fetch join 하지 않고 batch size 로.
        println("=== 팀 수 = ${teams.size}, 쿼리 수 = ${statistics(emf).prepareStatementCount}")
        assertThat(teams).hasSize(2)
        assertThat(statistics(emf).prepareStatementCount).isEqualTo(2)
    }
}

/** 팀 A·B·C, 팀마다 선수 2명을 넣고 1차 캐시와 쿼리 통계를 비운다 */
private fun saveTeamsAndPlayers(em: EntityManager, emf: EntityManagerFactory) {
    listOf("A", "B", "C").forEach { teamName ->
        val team = Team(name = "팀$teamName")
        em.persist(team)
        repeat(2) { i -> em.persist(Player(name = "$teamName-선수${i + 1}", team = team)) }
    }
    em.flush()
    em.clear()
    statistics(emf).clear()
}

private fun statistics(emf: EntityManagerFactory) = emf.unwrap(SessionFactory::class.java).statistics
