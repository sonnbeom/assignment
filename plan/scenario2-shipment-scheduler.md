# 시나리오 2 — 운송회사 전송 배치 스케줄러 구현 계획

## Context

`docs/Scenario2.MD`(5분 주기 배치: `ORDER_TB`에서 `STATUS='N'`인 미전송 주문 조회 → `SHIPMENT_TB`로 변환 적재 → 성공 건만 `STATUS='N'→'Y'`)를 구현한다. 브랜치는 `feature/scenario2-shipment-scheduler`.

시나리오1과 가장 다른 점은 **HTTP 요청이 아니라 시간이 트리거**라는 것 — `OrderSender` 같은 REST 진입점이 없고, `TraceIdFilter`도 안 탄다. 그리고 " Principles.MD"의 요구사항이 시나리오1과 정반대인 지점이 있다: 시나리오1의 `insertAll`은 배치 전체를 하나의 트랜잭션으로 묶어 원자적 성공/실패를 만들었지만, `Scenario2.MD`는 명시적으로 "전체 롤백 대신 건별 처리 권장"이라고 요구한다.

## 진행 상황

**완료**: 계층 구조 전체 구현(아래 클래스 목록), 로컬 통합 테스트 2건(`test-scenarios/scenario2-shipment-scheduler/01-basic-batch-run.md` 정상 흐름, `02-partial-failure.md` 부분 실패+재시도+멱등성) 전부 통과. `.env`(APPLICANT_KEY/PARTICIPANT_NAME) 로딩 버그(`spring-dotenv`가 Spring Boot 4.1과 호환 안 됨)를 발견해서 `spring.config.import: optional:file:.env[.properties]`(Boot 내장 기능)로 교체, 라이브러리 의존성 제거.

**의도적으로 보류(스킵)한 것**:
- **단위테스트**: `ShipmentMapperImpl`/`ShipmentServiceImpl`/`SequentialShipmentIdGenerator` 전부 테스트 없음. 로컬 통합 테스트로 동작은 확인됐으나, 자동화된 회귀 테스트는 아직 없음. 사용자가 명시적으로 "테스트 코드는 배제하자"고 결정.
- **예외처리 빈틈 2개**: ① `ShipmentServiceImpl.processPendingShipments()`에서 `pendingOrderRepository.findPendingOrders()` 조회 실패가 안 잡힘(우리 `DB_ERROR` 로거를 안 타고 Spring 기본 스케줄러 예외 처리로 샘). ② 루프가 `OrderPersistenceException`만 잡아서, 예상 못 한 `RuntimeException`이면 그 배치 사이클의 나머지 주문 처리가 끊김("건별 처리" 요구사항과 충돌 가능하나, " Principles.MD"의 "광범위한 catch 지양" 원칙과도 충돌해서 어느 쪽으로 갈지 미결정).
- **스케줄러 `initialDelay`**: 재시작 직후 `fixedDelay`가 바로 1회 실행되는 Spring 기본 동작 확인함(테스트 중 실제로 겪음). 운영상 완충 시간을 두는 게 나을 수 있어 논의했으나 결론 안 냄.
- **멀티 인스턴스 동시 실행 리스크**: 이 앱을 여러 인스턴스로 띄우면 두 인스턴스가 같은 `STATUS='N'` 행을 동시에 읽어갈 수 있음(단일 인스턴스 로컬 실행 전제인 이 과제 범위에선 실질적으로 발생 안 해서 방어 코드 추가 안 하기로 함).

**다음 세션에서 시작할 지점**: 코드 작업은 일단 마무리, 아키텍처 다이어그램(Common.MD 제출물) 작성으로 이동.

핵심 설계 결정 (사용자와 논의 후 확정):
- **읽기 책임 분리(OCP)**: 기존 `OrderRepository`(시나리오1 전용)는 손대지 않고, 새 인터페이스 `PendingOrderRepository`를 추가해서 `JdbcOrderRepository`가 두 인터페이스를 함께 구현한다. 시나리오1 코드는 새 메서드의 존재를 몰라도 됨 — "연계처 추가 시 기존 코드 무수정" 원칙을 문자 그대로 지킴.
- **ID 채번은 완전히 별도로 새로 만든다**: `OrderIdGenerator`를 재사용/일반화하지 않는다. 지금은 형식(`[A-Z][0-9]{3}`)이 우연히 같지만, 이후 규칙이 갈라질 수 있어서 미리 공통화하지 않기로 함(섣부른 추상화보다 지금은 중복이 낫다는 CLAUDE.md 원칙과 일치). → `ShipmentIdGenerator`/`SequentialShipmentIdGenerator` 신규.
- **Mapper도 신규**: `OrderMapper`는 "XML→Order"라 입출력이 전혀 다름 → `ShipmentMapper` 신규(`Order`→`Shipment` 변환 + `SHIPMENT_ID` 채번).
- **스케줄 방식은 `fixedDelay`**: 이전 실행이 끝난 뒤부터 5분을 세서 다음 실행이 겹치지 않게 함(`fixedRate`/`cron`은 이전 실행이 안 끝나도 다음 트리거가 겹칠 수 있어서 위험 — 겹치면 같은 `STATUS='N'` 행을 두 실행이 동시에 읽어갈 위험이 생김).
- **멱추성의 유일한 방어선은 "주문 1건 = 트랜잭션 1개"**: `SHIPMENT_TB`엔 `ORDER_ID` 기준 유니크 제약이 없어서(PK는 `SHIPMENT_ID`+`APPLICANT_KEY`뿐), 시나리오1의 PK 안전망 같은 게 없다. `SHIPMENT_TB INSERT`와 `ORDER_TB.STATUS='Y' UPDATE`를 **주문 1건당 하나의 로컬 DB 트랜잭션**으로 묶어야 "적재는 됐는데 STATUS는 안 바뀐" 반쪽 상태 자체가 원천 차단된다(시나리오1은 FTP가 트랜잭션 밖 시스템이라 이렇게 못 묶었지만, 시나리오2는 양쪽 다 DB라 가능).
- **Self-invocation 함정 주의**: `@Transactional`은 프록시를 거쳐야 동작하므로, 스케줄러/서비스의 루프 안에서 같은 클래스의 메서드를 직접 호출하면 안 되고, **Repository(다른 빈)의 `@Transactional` 메서드를 매 주문마다 호출**하는 구조로 간다.
- **추적성**: HTTP 요청이 없어 `TraceIdFilter`가 안 동작하므로, 스케줄러가 배치 실행 1회당 traceId를 직접 생성해서 MDC에 심는다(실행 시작~끝까지 유지). 실패 로그엔 반드시 `ORDER_ID`를 포함.

## 계층 구조 / 클래스 목록

```
scheduler/
  ShipmentScheduler          — @Component, @Scheduled(fixedDelay=...), traceId 발급 + MDC 세팅 후 ShipmentService 위임 (얇은 트리거, 로직 없음 — OrderSender와 같은 원칙)

service/
  ShipmentService (interface)
  ShipmentServiceImpl        — findPendingOrders() 조회 → 주문별로 순회하며 ShipmentRepository의 개별 트랜잭션 메서드 호출 → 성공/실패 카운트 집계 → 배치 요약 로그

mapper/
  ShipmentMapper (interface)
  ShipmentMapperImpl         — Order → Shipment 변환, ShipmentIdGenerator로 SHIPMENT_ID 채번
  ShipmentIdGenerator (interface)
  SequentialShipmentIdGenerator

domain/
  Shipment (record)          — shipmentId, applicantKey, orderId, itemId, address (STATUS 없음 — SHIPMENT_TB엔 그 컬럼 자체가 없음, Order처럼 mutable일 필요 없어 record로 충분)

receiver/
  PendingOrderRepository (interface) — findPendingOrders(applicantKey): List<Order>, JdbcOrderRepository에 추가 구현
  ShipmentRepository (interface)     — saveAndConfirmOrder(Shipment): 1건 처리, @Transactional로 INSERT+UPDATE 원자적 처리
  JdbcShipmentRepository             — 구현체
```

## 트랜잭션/예외 흐름 (주문 1건 기준)

```
ShipmentServiceImpl.processPendingShipments()
  orders = pendingOrderRepository.findPendingOrders(applicantKey)
  for order in orders:
      try:
          shipment = shipmentMapper.map(order)              // SHIPMENT_ID 채번
          shipmentRepository.saveAndConfirmOrder(shipment)  // @Transactional: INSERT SHIPMENT_TB + UPDATE ORDER_TB.STATUS='Y'
          successCount++
      catch (OrderPersistenceException e):                  // 기존 예외 재사용 — DB 저장 실패라는 성격이 시나리오1과 동일
          DB_ERROR 로그(orderId 포함) 남기고 계속 진행
          failCount++
  MONITORING 로그: "배치 완료: 대상 N건, 성공 M건, 실패 K건"
```
`OrderPersistenceException`은 여기서 **전파하지 않고 루프 안에서 잡는다** — 시나리오1은 이 예외가 `GlobalExceptionHandler`까지 올라가서 HTTP 에러 응답으로 바뀌었지만, 시나리오2엔 응답할 대상(HTTP 클라이언트)이 없으므로 "잡아서 로그 남기고 다음 건 계속"이 맞는 처리다.

## 검증 방법

- `SequentialShipmentIdGenerator`/`ShipmentMapperImpl` 단위테스트 (Mock 기반, `OrderMapperImplTest` 패턴 재사용)
- `ShipmentServiceImpl` 단위테스트: 부분 실패(N건 중 일부만 `OrderPersistenceException`) 시 나머지가 계속 처리되는지, 최종 성공/실패 카운트가 맞는지
- 로컬 통합: 시나리오1로 `STATUS='N'` 주문을 몇 건 만들어두고 스케줄러 수동 트리거(또는 `fixedDelay`를 짧게 임시 설정) → `SHIPMENT_TB`에 적재되고 `ORDER_TB.STATUS`가 `'Y'`로 바뀌는지 DBeaver로 확인, 배치를 두 번 연속 돌려도 중복 적재가 없는지(멱등성) 확인

## 참고 (열린 결정 — 진행하면서 필요시 조정)

- 배치 요약 로그(성공/실패 카운트)를 기존 `RequestMonitor`/`MONITORING` 로거로 같이 쓸지, 시나리오2 전용으로 분리할지는 구현하면서 결정 — 일단은 `MONITORING` 로거 재사용으로 시작(카테고리 늘리는 것보다 재사용이 더 간단)
- `SHIPMENT_TB` 실패 시 예외는 일단 기존 `OrderPersistenceException` 재사용(DB 저장 실패라는 의미가 동일) — 나중에 구분이 필요해지면 분리
