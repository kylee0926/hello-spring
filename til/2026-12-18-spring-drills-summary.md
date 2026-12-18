# 스프링 핵심 원리 드릴 1~9 정리 (Django 개발자 시점)

강의 대신 요구사항을 받고 Kotlin 으로 직접 짜서 돌려 보는 방식으로 9회 진행했다 (2026-11 ~ 12).
회차마다 결과(쿼리 수, 객체 동일성, 예외)를 테스트로 고정했다.

## 한눈에

| 회차 | 주제 | 확인한 것 | 코드 | Django 에서는 |
|---|---|---|---|---|
| 1 | DI 가 왜 필요한가 | 할인 정책을 바꾸려면 주문 서비스 코드를 고쳐야 했다 → 인터페이스 + 생성자 주입으로 바꾸니 서비스 코드는 그대로 | `hello/core/OrderService.kt`, `OrderServiceTest.kt` | 프레임워크 DI 가 없다. 함수 인자·설정값(`settings`)·모듈 import 로 바꿔 끼운다 |
| 2 | 컨테이너 | 객체를 만들고 잇는 일을 `AppConfig` 로 분리 → 스프링 컨테이너에 등록, 같은 타입 빈이 둘이면 이름으로 조회 | `AppConfig.kt`, `ApplicationContextTest.kt` | 조립은 모듈 수준 코드와 `INSTALLED_APPS`·`settings` 가 한다 |
| 3 | 싱글톤 | 컨테이너에서 꺼내면 같은 객체. `@Configuration` 은 CGLIB 프록시라 `@Bean` 메서드를 직접 여러 번 불러도 한 번만 만든다 | `SingletonTest.kt` | 모듈은 한 번만 import 되므로 모듈 전역 객체가 사실상 싱글톤 |
| 4 | 컴포넌트 스캔·자동 주입 | `@Component` 로 자동 등록, 같은 타입 빈이 둘이면 주입 실패 → `@Primary` 로 해결 | `AutoAppConfig.kt`, `AutoAppConfigTest.kt` | 앱 자동 발견(`apps.py`, `models.py`)과 비슷한 "규칙으로 찾기" |
| 5 | 생명주기·스코프 | `@PostConstruct`·`@PreDestroy` 호출 시점, 프로토타입 빈은 요청마다 새로 만들고 종료 콜백은 안 부른다 | `LifeCycleTest.kt`, `PrototypeTest.kt` | `AppConfig.ready()` 가 초기화 훅에 가깝다 |
| 6 | 프록시와 `@Transactional` | 트랜잭션은 프록시가 감싸서 건다. Kotlin 은 클래스가 기본 final 이라 상속 프록시가 안 된다(`allOpen`). 같은 객체 안에서 자기 메서드를 부르면 프록시를 안 거쳐 트랜잭션이 안 걸린다 → 빈을 나눈다 | `ProxyTest.kt`, `TxProxyTest.kt` | `transaction.atomic()` 은 데코레이터·컨텍스트 매니저라 자기 호출 함정이 없다 |
| 7 | 영속성 컨텍스트 | 같은 트랜잭션에서 같은 id 는 같은 객체(1차 캐시). IDENTITY 는 persist 때 바로 INSERT, SEQUENCE 는 flush 까지 미룸. 값만 바꾸면 커밋 때 UPDATE(변경 감지). 준영속은 바꿔도 반영 안 됨 | `PersistenceContextTest.kt` | 1차 캐시·변경 감지가 없다. `get()` 두 번이면 쿼리 두 번, 바꾸면 `save()` 를 직접 부른다 |
| 8 | N+1 과 fetch join | 지연 로딩 프록시를 루프에서 건드리면 1+N. 그냥 `join` 은 거르기만 하고, `join fetch` 가 채운다. 컬렉션 fetch join + 페이징은 Hibernate 7.4 에서 서브쿼리로 바뀌어 DB 에서 잘린다(5·6 은 메모리 페이징). `default_batch_fetch_size` 로 1+1 | `NPlusOneTest.kt` | `select_related` = fetch join, `prefetch_related` = batch size |
| 9 | EAGER 와 LAZY | `@ManyToOne` 기본 EAGER 는 JPQL 목록에서 팀을 안 써도 1+N. 프록시는 id 만 읽으면 초기화 안 됨, 컨텍스트가 닫히면 `LazyInitializationException`, 타입은 `is` 로 비교, FK 만 필요하면 `getReference` | `LazyLoadingTest.kt` | 연관은 기본이 지연. 컨텍스트 개념이 없어 아무 때나 쿼리가 나간다(예외 대신 조용한 N+1) |

## 9회차에서 확인한 숫자 (팀 3, 팀당 선수 2)

| 상황 | 쿼리 수 |
|---|---|
| EAGER, `em.find` 한 건 | 1 (left join) |
| EAGER, `select p from EagerPlayer p` — 팀은 건드리지 않음 | **4** (1 + 팀 3) |
| EAGER, `join fetch` | 1 |
| LAZY, 한 건 find → 팀 id 읽기 | 1 (프록시 그대로) |
| LAZY, 이어서 팀 name 읽기 | 2 |
| `getReference` 로 팀을 받아 선수 저장 | 1 (INSERT 만) |

## 면접 한 줄

- **DI**: "구현을 바꿀 때 쓰는 쪽 코드를 안 고치려고 씁니다. 조립을 컨테이너에 맡기면 객체는 자기 일만 합니다."
- **`@Transactional` 이 안 걸리는 경우**: "프록시가 감싸는 방식이라 같은 클래스 안에서 자기 메서드를 부르면 프록시를 안 거칩니다. Kotlin 에서는 클래스가 final 이라 `allOpen`(plugin.spring)이 없으면 프록시를 못 만듭니다."
- **영속성 컨텍스트**: "트랜잭션 안의 1차 캐시입니다. 같은 id 는 같은 객체, 값만 바꾸면 커밋 때 UPDATE 가 나갑니다. Django 는 이게 없어서 `save()` 를 직접 부릅니다."
- **N+1**: "연관을 전부 LAZY 로 두고, ToOne 은 필요한 쿼리에서 fetch join, 컬렉션은 batch size 로 IN 한 번에 가져옵니다. Django 의 `select_related`·`prefetch_related` 와 같은 구분입니다."
- **EAGER 를 안 쓰는 이유**: "JPQL 은 쓴 그대로 SQL 이 되고, 받은 뒤에 EAGER 연관을 채우러 가서 안 쓰는 연관까지 N+1 이 납니다. 필요한 곳은 어차피 fetch join 이라 EAGER 가 이득이 없습니다."
- **OSIV**: "켜 두면 요청 끝까지 커넥션을 잡아 지연 로딩이 컨트롤러에서도 되지만, 트래픽이 몰리면 커넥션 풀이 먼저 바닥납니다. 끄고 서비스 안에서 DTO 로 바꿔 내보내는 쪽을 택하겠습니다."
