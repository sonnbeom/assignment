# 시나리오 1 — 주문 API 구현 계획

## Context

`docs/Scenario1.MD`(동기 주문 API: REST → XML 검증 → JDBC 적재 → FTP 전송 → JSON 응답)를 구현한다. 기존 스켈레톤 커밋(`49a8372`)의 5개 파일(OrderController/OrderService/OrderMapper/OrderMapperImpl/OrderLine)은 working tree에서 삭제 스테이징된 상태이며, 사용자가 이를 확정하고 새로 작성하기로 결정했다.

핵심 설계 결정 (사용자 확인 완료):
- **동기화 실패 전략**: `docs/order_seq.MD`에 정의된 흐름을 그대로 따른다 — `ORDER_TB`에 `STATUS=NULL`로 먼저 INSERT → FTP 전송 시도(타임아웃) → 실패 시 2~3회 동기 재시도 → 성공하면 `STATUS='N'`으로 UPDATE 후 SUCCESS 응답, 재시도까지 모두 실패하면 `STATUS`는 NULL로 유지(시나리오2 스케줄러가 `STATUS='N'` 조건으로만 조회하므로 이 행을 건드리지 않음) + ERROR 로그 기록 후 FAILURE 응답. DDL상 `STATUS`는 NOT NULL 제약이 없어 NULL 삽입이 CHECK 제약과 충돌하지 않음을 확인함.
- **DB 접근 방식**: `JdbcTemplate` 사용 (JPA 아님). 이유: INSERT는 FTP 실패와 무관하게 반드시 커밋되어야 하고, 그 이후 별도 시점에 조건부 UPDATE가 필요한 2단계 쓰기 흐름이라 JPA의 트랜잭션/flush 타이밍보다 명시적 SQL 호출이 통제하기 쉬움. 복합 PK(`ORDER_ID`,`APPLICANT_KEY`)에 대한 `@IdClass`/`@EmbeddedId` 보일러플레이트도 불필요.

CLAUDE.md 워크플로 규칙(한 번에 한 작업만, 단계마다 사용자 확인 후 다음 단계 진행, 다수 파일 동시 대량 수정 금지)에 따라 아래 순서로 **하나씩** 진행한다. 각 단계 완료 후 사용자 확인을 받고 다음 단계로 넘어간다.

## 진행 상황 (요약)

완료: 1, 2, 3, 4, 5, 6, 7, 8, 9
부분 완료: 11번 (로컬 통합 검증 — A/B 카테고리는 `test-scenarios/`에 정식 문서화 후 전부 통과, C 카테고리는 대화 중 즉석 테스트만 하고 별도 문서화는 생략하기로 함)
미착수: 10번 (`OrderRepository` 테스트 — 사용자 요청으로 우선순위 최대한 뒤로 미룸)

**추가 작업(계획에 없었으나 진행)**:
- FTP 어댑터 리네임 — `FtpSender`/`CommonsNetFtpSender` → `FtpReceiver`/`CommonsNetFtpReceiver`. EAI 역할(Sender=REST 진입점, Receiver=JDBC/FTP 타겟 어댑터) 기준으로 이름이 반대로 되어 있던 것을 바로잡음(메서드명 `send(...)`는 실제 동작을 표현하므로 유지).
- **응답 메시지 3단계 분기** (`OrderServiceImpl`): `orders` 있음+`excludedItems` 없음 → 완전 성공, `orders` 있음+`excludedItems` 있음 → `PARTIAL_SUCCESS_MESSAGE`("일부 주문은 정상 처리되었고, 일부는 검증에 실패하여 제외되었습니다."), `orders` 없음 → `EMPTY_ORDERS_MESSAGE`. 실제 테스트 중 "부분 성공인데 완전 성공 메시지가 나온다"는 피드백을 받고 추가함.
- **배제 메시지 필드별 세분화** (`OrderMapperImpl`): `INVALID_HEADER_FIELD`는 `NAME`/`ADDRESS` 중 실제로 빈 필드만 콕 집어서(`필드(NAME)`/`필드(ADDRESS)`/`필드(NAME, ADDRESS)`), `INVALID_ITEM_FIELD`는 ITEM별로 자기 필드 문제인지(`필드(ITEM_ID)` 등) 아니면 같은 그룹 다른 ITEM 때문에 끌려온 건지("다른 ITEM의 필수 필드 누락으로... 함께 제외") 구분해서 메시지를 만듦. `INVALID_PRICE_FORMAT`/`DUPLICATE_HEADER`는 이번 세분화 범위 밖(그룹 공통 메시지 유지).
- **`OrderErrorResponse`에 `orderIdsDescription` 필드 추가**: DB 실패("...트랜잭션이 롤백되었습니다. 해당 주문은 DB에 저장되지 않았습니다.")와 FTP 실패("...STATUS=NULL로 적재되었으나... 관리자 확인이 필요합니다.")를 구분해서 `orderIds`가 뭘 의미하는지 설명. `DuplicateKeyException`(PK/유니크 제약 위반)은 일반 DB 오류와 다른 전용 메시지("중복된 ORDER_ID가 있습니다.")로 분리.
- **`OrderServiceImpl` 흐름 단계별 로깅 추가**: 매핑 완료/INSERT 완료/FTP 1차·재시도 각각의 성공·실패/STATUS 갱신 완료를 `app` 카테고리(일반 클래스 로거)에 INFO/WARN으로 남김 — 실패 시 traceId로 `app.log`를 필터링하면 "어디까지 갔다가 멈췄는지"를 재구성할 수 있게 함(기존엔 실패/배제 지점에서만 로그가 남아 traceId로 묶어볼 로그 자체가 부족했음).
- **JPA 의존성 제거**: 실제로 JPA를 전혀 안 쓰는데(`@Entity`/`JpaRepository`/`EntityManager` 전부 없음) `spring-boot-starter-data-jpa`가 남아있어 Hibernate가 불필요하게 초기화되고 부팅 로그에 노이즈가 많았음 → `spring-boot-starter-jdbc`로 교체, `application-local.yaml`/`application-remote.yaml`의 `spring.jpa.*` 설정 삭제. `logback.xml`에도 `org.hibernate`/`com.zaxxer.hikari`/`org.springframework`/`org.apache` 로거를 `WARN`으로 낮춰서 프레임워크 부팅 노이즈를 추가로 줄임.
- **ID 채번 재시작 취약점은 개선하지 않기로 확정**: `SequentialOrderIdGenerator`가 순수 `AtomicInteger`라 앱 재시작 시 `A001`부터 다시 시작해서 기존 DB 데이터와 PK 충돌할 수 있음(테스트 중 실제로 겪음). DB 조회 기반 채번/재시도 로직으로 개선하는 방안을 논의했으나, 사용자가 "이 과제 범위에서는 상관없다"고 확정 — **더 이상 손대지 않음**.

**다음 세션에서 시작할 지점**: `test-scenarios/C-*` 카테고리(FTP 실패/DB PK 충돌)를 A/B처럼 정식 문서화할지 결정, 또는 시나리오2(스케줄러) 착수. `OrderRepository` 테스트(10번)는 사용자가 명시적으로 뒤로 미룸.

## Mapper 검증 규칙 재설계 (완료 — OrderMapperImpl에 반영됨, OrderMapperImplTest 16개 케이스 통과)

`docs/mail.MD`(담당자 이메일 답변) + `docs/s01.MD`(장표 4페이지) 확인 후 사용자와 논의해서 확정한 내용.

- **USER_ID는 ITEM 것을 저장** (HEADER 것 아님) — `s01.MD`의 ORDER_TB 컬럼 순서/파일 포맷 필드 순서(`USER_ID^ITEM_ID`가 붙어있고 그 뒤에 `NAME^ADDRESS`가 옴, ITEM 자신의 필드 순서와 일치)로 유추. **이미 현재 코드가 이렇게 되어 있어서 변경 불필요** (`toOrder()`에서 `item`의 USER_ID를 씀).
- **매칭은 위치가 아니라 USER_ID 값으로** (이미 구현됨, Map 기반 조회) — HEADER 먼저 전부 모아 `Map<USER_ID, HEADER>` 조회표 생성 후 ITEM을 순회하며 조회.
- **고아 ITEM (대응 HEADER 없음)**: `docs/mail.MD`가 "정상 수신 데이터"라고 확인해줌 → **그 ITEM 하나만 배제**(skip), 요청은 계속 진행. `MAPPING_ERROR` 로거에 WARN 로그 남김. **로그뿐 아니라 응답(`OrderSuccessResponse`)에도 스킵된 목록을 포함시키기로 확정** (구현 완료 — `ExcludedItemResponse`/`OrderSuccessResponse.excludedItems`).
- **헤더 중복 (같은 USER_ID의 HEADER가 2개 이상)**: 이메일/샘플 어디에도 정상 사례로 확인된 적 없음(고아 ITEM과 다름) + 돈/배송 관련 데이터라 안전 우선 → **그 USER_ID 그룹(그 HEADER에 속한 모든 ITEM) 전체를 배제**, 다른 정상 헤더 그룹은 그대로 처리 (요청 전체 거부 아님 — 최초엔 전체 거부로 논의했다가, PRICE 규칙과의 일관성 위해 그룹 단위로 정정함).
- **PRICE 형식 위반** (숫자 아님/소수점/음수/앞자리 0): 돈 관련 필드라 엄격하게 — 순수 자연수 또는 0 허용(`0`,`21000`은 OK, `021000`/`21000.5`/`-21000`은 위반). 위반 시 **그 ITEM이 속한 USER_ID 그룹 전체를 배제** (헤더 중복과 같은 범위). **PRICE `"0"` 허용 여부는 이 문서 작성 당시엔 미정이었으나, 구현 단계에서 사용자와 추가 논의를 거쳐 "허용"으로 확정함**(정규식 `^(0|[1-9][0-9]*)$`). 또한 **한 그룹에 `INVALID_ITEM_FIELD`와 `INVALID_PRICE_FORMAT`이 동시에 해당하면 두 사유 모두 배제 레코드로 남긴다**(그룹 내 각 ITEM이 사유별로 배제 레코드를 하나씩 가짐) — 이 역시 구현 단계에서 추가로 확정된 세부 규칙.
- **HEADER 필드 부실 (NAME/ADDRESS 누락)**: 헤더 중복과 같은 급의 결함으로 판단 → **그 USER_ID 그룹 전체 배제**.
- **ITEM 필드 부실 (ITEM_ID/ITEM_NAME 누락)**: PRICE 위반과 같은 급의 결함으로 판단("결제는 전부 되거나 전부 안 되거나"라는 논리와 일관) → **그 USER_ID 그룹 전체 배제**.
- **ITEM이 하나도 없는 HEADER**: 고아 ITEM과 대칭되는 케이스지만 "배제"가 아님 — ITEM 기준으로 순회하는 구조상 애초에 아무 Order도 만들어지지 않으므로 배제 로직 자체가 불필요. `MAPPING_ERROR` 로거에 "미사용 헤더" WARN 로그만 남기고 응답(`excludedItems`)에는 포함하지 않음.
- **같은 그룹 내 ITEM_ID 중복**: 수량 필드가 없는 스펙 특성상 같은 상품을 여러 번 주문한 정상 케이스로 간주 → **허용, 배제 대상 아님**.
- **필드 값에 구분자(`^`) 문자가 섞여 있는 경우**: 검증 대상에서 제외하기로 확정. 시나리오2(스케줄러)는 FTP 파일을 다시 파싱하는 게 아니라 DB `STATUS` 컬럼 기준으로 조회하므로, FTP 파일 포맷 손상 여부는 이 시스템의 책임 범위 밖.
- **필드 값 trim 여부**: 실제 테스트 fixture는 `docs/INPUT_EXAMPLE.MD` 기준으로 하며, 여기엔 필드가 한 줄로 들어있어 `s01.MD` 샘플에서 봤던 멀티라인 들여쓰기(`STATUS` 등) 이슈가 없음 → 별도 trim 로직 불필요.
- **정리된 배제 범위 표**:
  | 이상 상황 | 배제 범위 |
  |---|---|
  | 고아 ITEM | 그 ITEM 하나만 |
  | HEADER 필드 부실 (NAME/ADDRESS 누락) | 그 USER_ID 그룹 전체 |
  | ITEM 필드 부실 (ITEM_ID/ITEM_NAME 누락) | 그 USER_ID 그룹 전체 |
  | PRICE 형식 위반 | 같은 USER_ID 그룹 전체 |
  | 헤더 중복 | 그 USER_ID 그룹 전체 |
  | ITEM 없는 HEADER | 배제 아님(로직 자체가 불필요) — WARN 로그만 |
  | 그룹 내 ITEM_ID 중복 | 정상 — 허용 |

### 0건 처리 문제 — 해결됨

매핑 단계의 배제는 더 이상 예외가 아니라 결과 객체의 일부이므로, 모든 그룹이 배제돼서 성공 주문이 0건이어도 `OrderMappingResult(빈 orders, 배제 목록 가득)`을 정상 반환하면 된다. `OrderService`는 `orders`가 비어있으면 DB INSERT/FTP 전송을 건너뛰고 바로 응답(빈 `orderIds` + `excludedItems`)을 만든다. 별도 예외 처리 불필요.

### 확정된 타입 설계 (`mapper` 패키지)

```java
public record OrderMappingResult(List<Order> orders, List<MappingExclusion> excludedItems) {}

public record MappingExclusion(String userId, String itemId, MappingExclusionReason reason, String message) {}

public enum MappingExclusionReason {
    ORPHAN_ITEM,           // 대응 HEADER 없음
    DUPLICATE_HEADER,      // 같은 USER_ID의 HEADER 2개 이상
    INVALID_HEADER_FIELD,  // HEADER의 NAME/ADDRESS 누락
    INVALID_ITEM_FIELD,    // ITEM의 ITEM_ID/ITEM_NAME 누락
    INVALID_PRICE_FORMAT   // PRICE 형식 위반
}
```
- `OrderMappingResult`/`MappingExclusion`은 생성 후 값이 안 바뀌므로 `record` (Order는 STATUS가 바뀌어서 mutable class인 것과 대비됨).
- `OrderMapper.map(String rawXml)`의 리턴 타입은 `List<Order>` → `OrderMappingResult`로 변경.
- XML 자체가 파싱 불가하거나 HEADER/ITEM이 통째로 0건인 경우는 여전히 `OrderXmlValidationException` (개별 데이터 문제가 아니라 요청 자체가 성립하지 않는 경우).

### 알고리즘 (2-패스)

1. HEADER를 USER_ID별로 그룹핑 → 그룹당 HEADER 2개 이상이면 `DUPLICATE_HEADER`, NAME/ADDRESS 비어있으면 `INVALID_HEADER_FIELD`, 아니면 유효 헤더로 등록.
2. HEADER는 있는데 매칭되는 ITEM이 하나도 없으면 WARN 로그만 남김(응답에는 미포함).
3. ITEM을 USER_ID별로 그룹핑해서 순회:
   - 매칭 헤더 없음 → 그룹 내 모든 ITEM을 `ORPHAN_ITEM`으로 배제
   - 매칭 헤더가 무효 판정(1번) → 그룹 내 모든 ITEM을 해당 사유로 배제
   - 매칭 헤더 유효 → 그룹 내 각 ITEM의 ITEM_ID/ITEM_NAME/PRICE 검사, 하나라도 위반 있으면 그룹 전체 배제(`INVALID_ITEM_FIELD`/`INVALID_PRICE_FORMAT`), 없으면 그룹 전체를 `Order`로 변환
4. `OrderMappingResult(orders, excludedItems)` 반환.

### 응답 DTO 변경 (`dto` 패키지)

```java
public record ExcludedItemResponse(String userId, String itemId, String reason, String message) {}

public record OrderSuccessResponse(
    String message,
    String traceId,
    List<String> orderIds,
    List<ExcludedItemResponse> excludedItems
) {}
```
`OrderErrorResponse`는 변경 없음 — DB/FTP 시스템 실패 전용으로 유지.

## 작업 순서

1. **[완료] Gradle 의존성 + 설정값 추가**
   - `build.gradle`에 FTP 클라이언트(Apache Commons Net `commons-net`) 추가
   - `application*.yaml` / `.env.example`에 `APPLICANT_KEY`(지원자 키), 참여자명(한글, 파일명용) 설정값 추가 — 현재 `OrderMapperImpl`에 하드코딩된 `"지원자키"` 제거 대상
   - `local` 프로필에 FTP 테스트 설정 필요 여부 확인 (현재 `remote`에만 `app.ftp.*` 있음)

2. **[완료] ORDER_ID 채번 전략 구현** (`OrderIdGenerator`+`SequentialOrderIdGenerator`, `mapper` 패키지)
   - 형식은 DDL 제약과 동일: 알파벳 대문자 1개 + 숫자 3개 (`^[A-Z][0-9]{3}$`)
   - **재시작 취약점 있음, 개선 안 하기로 확정**: 순수 in-memory `AtomicInteger`라 앱 재시작하면 `A001`부터 다시 채번됨 — DB에 이미 같은 ID가 있으면 `insertAll`에서 `DuplicateKeyException`으로 걸러지긴 하지만(안전망은 있음), 채번 자체가 충돌을 피해가진 못함. DB 조회 기반 채번/PK 충돌 시 재시도 등 개선안을 논의했으나 사용자가 "이 과제 범위에서는 상관없다"고 판단해 더 이상 손대지 않기로 함.

3. **[완료] XML 파싱/검증 + Mapper 재설계**
   - `OrderMapperImpl` 전면 재작성 완료 — 2-패스 알고리즘(HEADER 그룹핑/검증 → ITEM 그룹핑/배제 판정)
   - 신규 작성 완료: `OrderMappingResult`, `MappingExclusion`, `MappingExclusionReason` (`mapper` 패키지)
   - `OrderMapperImplTest` 16개 케이스 전부 통과 (고아 ITEM/헤더 중복/필드 부실/PRICE 위반 4종/PRICE 0 허용/복수 사유 동시 배제/그룹 내 ITEM_ID 중복 허용/전 그룹 배제 시 0건 정상 반환 등)

4. **[완료] JDBC Repository (`receiver` 패키지)**
   - `OrderRepository`(인터페이스) + `JdbcOrderRepository`(구현체): `insertAll(List<Order>)`(STATUS=NULL 배치 적재), `confirmSent(List<Order>)`(STATUS='N' 배치 UPDATE, 성공 시 각 `Order.confirmSent()` 호출해 인메모리 상태도 동기화)
   - `insertAll`은 `@Transactional`로 감싸서 N건 배치 INSERT가 원자적으로 전부 성공/실패하게 함 (JdbcTemplate은 기본적으로 트랜잭션을 안 묶어주므로 명시 필요)
   - STATUS는 `BatchPreparedStatementSetter`에서 `ps.setNull(9, Types.VARCHAR)`로 명시 (Oracle이 타입 없는 null을 거부할 수 있음)
   - `confirmSent`는 `NamedParameterJdbcTemplate`으로 `WHERE APPLICANT_KEY=:applicantKey AND ORDER_ID IN (:orderIds)` 단일 UPDATE, 영향받은 행 수가 orders.size()와 다르면 `OrderPersistenceException`
   - 실패 시 `OrderPersistenceException(message, orderIds, cause)` 던짐 — Repository 자체는 별도 로깅 안 하고 `GlobalExceptionHandler`가 DB_ERROR 로그+모니터링 기록을 전담 (중복 로깅 방지)
   - 인터페이스로 분리해 Mock 가능하게 (Principles.MD DIP, 이후 계층은 전부 인터페이스 의존)

5. **[완료] FTP 파일 생성 + 전송 Adapter**
   - `OrderFileFormatter`(`mapper` 패키지, `generateFileName()`/`buildContent()`), `FtpReceiver`+`CommonsNetFtpReceiver`(`receiver` 패키지, 원래 이름 `FtpSender`/`CommonsNetFtpSender`에서 EAI 역할(Receiver)과 일치하도록 리네임)
   - 로컬 FTP 테스트 컨테이너로 실제 업로드까지 검증 완료 (`REVERSE_LOOKUP_ENABLE`, UTF-8 인코딩 버그 수정 포함 — 위 Architecture Conventions 참고)
   - 타임아웃: 1차 connect=2000ms/data=3000ms, 재시도(2회)=1500ms — `send(orders, connectTimeoutMs, dataTimeoutMs)`로 호출 측(Service)이 값을 넘김, 재시도 루프는 Service 책임

6. **[완료] OrderService 오케스트레이션** (`service` 패키지, `OrderService`+`OrderServiceImpl`)
   - `order_seq.MD` 흐름 그대로 구현: mapper.map() → orders 비어있으면 DB/FTP 스킵하고 바로 성공 응답 → insertAll(STATUS=NULL) → FTP 1차 시도(connect=2000ms/data=3000ms) → 실패 시 재시도 2회(retry-timeout-ms=1500ms 공용) → 전부 실패하면 "ORDER_ID=... 영수증 실패, 관리 필요" 메시지를 담은 `OrderFtpTransferException`을 catch 없이 그대로 전파(GlobalExceptionHandler가 유일하게 로깅) → 성공하면 confirmSent(STATUS='N') → `RequestMonitor.recordSuccess()` 호출(프로젝트 최초로 성공 경로 모니터링 연결) → 응답 조립
   - `OrderServiceImpl`에는 `@Transactional` 미부착(INSERT/UPDATE가 FTP 전송을 사이에 두고 각각 별도 트랜잭션으로 커밋되어야 하므로)
   - `OrderServiceImplTest` 8개 + 신규 1개(부분 성공 메시지) 케이스 전부 통과
   - **[추가] 응답 메시지 3단계 분기**(완전 성공/부분 성공/빈 주문) + **단계별 흐름 로깅**(매핑/INSERT/FTP 1차·재시도/STATUS갱신, 위 "추가 작업" 참고)

7. **[완료] 응답 DTO + Sender 작성**
   - `OrderSuccessResponse`/`ExcludedItemResponse`는 6번 작업에서 완성됨(변경 없음)
   - `OrderSender`(`sender` 패키지, `POST /api/orders`) 작성 완료 — `OrderService.processOrder(rawXml)` 호출 결과를 그대로 `ResponseEntity`로 리턴하는 얇은 진입점, 예외/로깅 없음. 클래스명은 Spring 관용어인 `OrderController`가 아니라 `OrderMapper`/`OrderService`/`FtpReceiver`와 같은 `Order{계층명}` 패턴을 따라 `OrderSender`로 확정(EAI 개념 평가 과제라는 특성 반영, 사용자 확정)
   - `OrderSenderTest`(`@WebMvcTest`, 5개 케이스) 통과

8. **[완료] 예외 계층 + 글로벌 핸들러**
   - `OrderXmlValidationException`/`OrderPersistenceException`/`OrderFtpTransferException` + `GlobalExceptionHandler`(`@RestControllerAdvice`, `exception` 패키지) — 예외 타입별로 카테고리 로그 남기고 `RequestMonitor.recordFailure()` 호출 후 `OrderErrorResponse` 리턴
   - **[추가] `OrderErrorResponse.orderIdsDescription` 필드**로 DB 실패/FTP 실패 시 `orderIds`가 뭘 의미하는지 설명 추가, `JdbcOrderRepository`에서 `DuplicateKeyException`을 별도로 잡아 "중복된 ORDER_ID가 있습니다." 전용 메시지 반환

9. **[완료] 요청 단위 모니터링 로그**
   - `TraceIdFilter`(MDC traceId, `monitoring` 패키지) + `RequestTimer`(elapsedMs) + `RequestMonitor`/`Slf4jRequestMonitor`
   - `logback.xml`(← `logback-spring.xml`에서 변경: 순수 JUnit 테스트에서도 인식되게) — `logs/{app,monitoring,mapping,db,ftp}/` 카테고리별 파일 분리, 전부 `charset UTF-8` 명시(한글 깨짐 버그 실제로 겪고 고침)
   - 성공 기록은 `OrderService`(`OrderServiceImpl.processOrder`) 단 한 곳, 실패 기록은 `GlobalExceptionHandler` 단 한 곳에서만 호출하는 구조
   - **[추가]** `MONITORING`/`MAPPING_ERROR`/`DB_ERROR`/`FTP_ERROR` 로거에 `CONSOLE` 어펜더 추가(콘솔에서도 바로 보이게), `org.hibernate`/`com.zaxxer.hikari`/`org.springframework`/`org.apache`는 `WARN`으로 낮춰 프레임워크 노이즈 억제, `OrderServiceImpl`에 단계별 흐름 로그 추가(위 "추가 작업" 참고)

10. **테스트** (`OrderRepository` 테스트는 사용자 요청으로 후순위로 미룸)
    - [완료] `OrderMapperImplTest` (16 + 신규 3개 = 19 케이스, mapper 단위 테스트, Principles.MD 필수 요구사항 충족)
    - [완료] `OrderServiceImplTest` (8 + 신규 1개 = 9 케이스, 4개 의존성 전부 Mock)
    - [완료] `OrderSenderTest` (5 케이스, `@WebMvcTest` 슬라이스)
    - [보류] `OrderRepository`(JDBC) 테스트 — 외부 I/O Mock 필요, 사용자가 최대한 나중으로 미룸

11. **로컬 통합 검증**
    - `docker-compose`로 로컬 Oracle+FTP 기동 → 실제 `ORDER_TB` INSERT/UPDATE, FTP 파일 업로드까지 DBeaver/컨테이너 직접 접속으로 확인 완료
    - `test-scenarios/` 디렉토리에 Postman 수동 테스트용 시나리오 문서화:
      - A 카테고리(매핑 배제, 7개: 헤더필드누락/ITEM필드누락/PRICE위반4종/PRICE0허용/헤더중복/필드+PRICE동시위반/전체배제) — 전부 문서화 + 실제 테스트 통과
      - B 카테고리(XML 검증 실패, 3개: 파싱불가/HEADER0건/ITEM0건) — 전부 문서화 + 실제 테스트 통과
      - C 카테고리(FTP 실패, DB PK 충돌) — 대화 중 즉석 테스트만 진행, 정식 문서화는 생략(다음 세션에서 필요시 정리)

## 참고

- 아키텍처 다이어그램(수기 처리 → 구현 아키텍처) 제출물은 Common.MD 요구사항이나, 코드 구현과 별개 작업이므로 이 계획에는 포함하지 않음 (필요 시 이후 별도 요청)
- 각 단계는 개별적으로 완결된 작업 단위이며, 완료 후 사용자 확인 없이 다음 단계로 넘어가지 않는다
