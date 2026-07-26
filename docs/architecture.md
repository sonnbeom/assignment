# 아키텍처 문서 (제출물)

`docs/Common.MD`의 "아키텍처 문서화" 요구사항에 따라, 기존 수기 처리 프로세스가 본 과제에서 구현한 EAI(Enterprise Application Integration) 아키텍처로 어떻게 전환되었는지를 기록한다.

## 1. 개요

이 프로젝트는 `docs/ Principles.MD`가 정의하는 EAI 3계층 역할을 코드 패키지로 그대로 구현했다.

| EAI 역할 | 정의 (Principles.MD) | 대응 패키지 |
|---|---|---|
| **Sender** | 외부 요청을 받는 진입점 (프로토콜 담당) | `sender` (REST), `scheduler` (5분 주기 트리거) |
| **Mapper** | 프로토콜 데이터를 도메인 모델로 변환 (비즈니스 변환 담당) | `mapper` |
| **Receiver** | 실제 연계 대상(DB/FTP)과 통신하는 어댑터 | `receiver` |
| 오케스트레이션 | Sender/Mapper/Receiver를 순서대로 호출, 트랜잭션 경계 결정 | `service` |
| 횡단 관심사 | traceId/로깅, 예외 변환 | `monitoring`, `exception` |

핵심 원칙(Principles.MD 6가지)이 코드에 반영된 지점:
- **느슨한 결합**: `service`는 `OrderMapper`/`OrderRepository`/`FtpReceiver` **인터페이스**에만 의존 (§7 표 참고).
- **프로토콜-비즈니스 분리**: XML 파싱은 `mapper`, FTP/JDBC 프로토콜 처리는 `receiver`에만 존재.
- **트랜잭션 경계 설계**: `order_seq.MD`의 INSERT(STATUS=NULL) → FTP → UPDATE(STATUS='N') 2단계 쓰기로 구현 (§4).
- **장애 격리**: 시나리오1은 예외 전파 후 `GlobalExceptionHandler`가 흡수, 시나리오2는 건별 try/catch로 격리 (§5).
- **추적성**: `TraceIdFilter`/`ShipmentScheduler`가 모든 요청·배치 실행에 UUID traceId를 MDC로 부여.

## 2. Before — 기존 수기 처리

```mermaid
flowchart LR
    A["주문 접수<br/>(메일/전화)"] --> B["담당자가 수기로<br/>엑셀에 주문 입력"]
    B --> C["엑셀 파일을<br/>운송사에 수기 전달<br/>(메일 첨부 등)"]
    C --> D["운송사가 수기로<br/>확인 후 배송 처리"]
```

사람이 매 주문마다 직접 입력·전달하므로 지연·오탈자·전달 누락 위험이 있고, 처리 이력이 표준화되어 남지 않는다.

## 3. After — 구현된 EAI 아키텍처

```mermaid
flowchart TB
    Client(["주문 클라이언트"])

    subgraph S1["시나리오1: 동기 주문 API (5분 주기 아님, 요청 즉시 처리)"]
        Sender1["OrderSender<br/>(Sender · REST)"]
        Service1["OrderServiceImpl<br/>(Service)"]
        Mapper1["OrderMapper / OrderMapperImpl<br/>(Mapper · XML→Order)"]
        RecvDbInsert["JdbcOrderRepository<br/>.insertAll()<br/>(Receiver · JDBC Target)"]
        RecvFtp["FtpReceiverImpl<br/>.send()<br/>(Receiver · FTP Target)"]
        RecvDbConfirm["JdbcOrderRepository<br/>.confirmSent()<br/>(Receiver · JDBC Target)"]
    end

    OrderTb[("ORDER_TB<br/>STATUS: NULL → N → Y")]

    subgraph S2["시나리오2: 배치 스케줄러 (5분 주기)"]
        Sender2["ShipmentScheduler<br/>(Sender · @Scheduled 트리거)"]
        Service2["ShipmentServiceImpl<br/>(Service)"]
        RecvDb2r["PendingOrderRepository<br/>(Receiver · JDBC 조회)"]
        Mapper2["ShipmentMapper / ShipmentMapperImpl<br/>(Mapper · Order→Shipment)"]
        RecvDb2w["ShipmentRepository / JdbcShipmentRepository<br/>(Receiver · JDBC 저장)"]
    end

    ShipmentTb[("SHIPMENT_TB")]

    Client --> Sender1 --> Service1
    Service1 -- "① map()" --> Mapper1
    Service1 -- "② insertAll()<br/>STATUS=NULL" --> RecvDbInsert
    RecvDbInsert --> OrderTb
    Service1 -- "③ send()" --> RecvFtp
    RecvFtp -. "재시도까지 모두 실패 시<br/>STATUS=NULL 그대로 유지" .-> OrderTb
    Service1 -- "④ send() 성공 시에만<br/>confirmSent()<br/>STATUS='N'" --> RecvDbConfirm
    RecvDbConfirm --> OrderTb

    Sender2 --> Service2
    Service2 --> RecvDb2r
    RecvDb2r -- "SELECT WHERE STATUS='N'" --> OrderTb
    Service2 --> Mapper2
    Service2 --> RecvDb2w
    RecvDb2w -- "INSERT<br/>/ UPDATE STATUS='Y'" --> ShipmentTb
    RecvDb2w -.-> OrderTb

    Cross["횡단 관심사<br/>TraceIdFilter / RequestMonitor / GlobalExceptionHandler"]
    Cross -.-> Service1
    Cross -.-> Service2

    style OrderTb fill:#fff3cd,stroke:#c9a227
    style ShipmentTb fill:#d4edda,stroke:#4b8f5e
    style Cross fill:#f0f0f0,stroke:#999,stroke-dasharray: 3 3
```

`ORDER_TB.STATUS`가 두 시나리오를 잇는 공유 채널이다 — 시나리오1이 쓰고(`NULL`→`N`), 시나리오2가 읽어서(`N`→`Y`) 소비한다 (`docs/ Scenario2.MD`가 요구하는 "두 시나리오 간 데이터 흐름 연결").

## 4. 시나리오1 시퀀스 — 동기 주문 API (`docs/order_seq.MD` 반영)

```mermaid
sequenceDiagram
    participant C as Client
    participant Sender as OrderSender
    participant Svc as OrderServiceImpl
    participant Map as OrderMapper
    participant Db as JdbcOrderRepository
    participant Ftp as FtpReceiverImpl
    participant Ex as GlobalExceptionHandler

    C->>Sender: POST /api/orders (raw XML)
    Sender->>Svc: processOrder(rawXml)
    Svc->>Map: map(rawXml)
    alt XML 검증 실패
        Map-->>Ex: OrderXmlValidationException
        Ex-->>C: 400 실패 응답
    else 검증 성공 (orphan ITEM 등은 excludedItems로 분리)
        Map-->>Svc: OrderMappingResult(orders, excludedItems)
        Svc->>Db: insertAll(orders) [STATUS=NULL]
        alt INSERT 실패
            Db-->>Ex: OrderPersistenceException
            Ex-->>C: 500 실패 응답 (DB 롤백됨)
        else INSERT 성공
            Svc->>Ftp: send(orders) [재시도 2~3회]
            alt 모든 재시도 실패
                Ftp-->>Ex: OrderFtpTransferException
                Ex-->>C: 500 실패 응답 (STATUS=NULL 유지, 관리 필요 ERROR 로그)
            else FTP 성공
                Svc->>Db: confirmSent(orders) [STATUS='N']
                Svc-->>C: 200 OrderSuccessResponse (traceId, orderIds, excludedItems)
            end
        end
    end
```

## 5. 시나리오2 흐름 — 배치 스케줄러 (5분 주기)

```mermaid
flowchart TB
    Start(["@Scheduled fixedDelay=300000ms<br/>ShipmentScheduler.run()"]) --> Query["PendingOrderRepository<br/>.findPendingOrders(applicantKey)<br/>WHERE STATUS='N'"]
    Query --> Loop{"건별 순회"}
    Loop --> Map["ShipmentMapper.map(order)"]
    Map --> Save["ShipmentRepository<br/>.saveAndConfirmOrder(shipment)<br/>(SHIPMENT_TB INSERT + ORDER_TB.STATUS='Y' UPDATE,<br/>단일 트랜잭션)"]
    Save -->|성공| Next["successCount++"]
    Save -->|실패| Catch["DB_ERROR 로그 기록<br/>failCount++<br/>(해당 건만 스킵, 전체 롤백 아님)"]
    Next --> Loop
    Catch --> Loop
    Loop -->|모든 건 처리 완료| Summary["MONITORING 로그:<br/>배치 완료 대상/성공/실패 건수"]
```

- **멱등성**: 실패한 건은 `STATUS`가 그대로 `'N'`으로 남아 다음 5분 주기에 자동 재시도되고, 성공한 건만 `'Y'`로 바뀌므로 재실행해도 중복 적재되지 않는다.
- **부분 실패 처리**: 건별 try/catch로 개별 실패가 배치 전체를 중단시키지 않는다 (Principles.MD의 "전체 롤백 대신 건별 처리 권장" 반영).

## 6. ORDER_TB.STATUS 상태 전이

```mermaid
stateDiagram-v2
    [*] --> NULL: 시나리오1 INSERT
    NULL --> N: 시나리오1 FTP 성공 후 confirmSent
    N --> Y: 시나리오2 배치가 SHIPMENT_TB 적재 성공 후

    note right of NULL
        FTP 전송 최종 실패 시 NULL로 유지됨.
        스케줄러(PendingOrderRepository)는
        STATUS='N'만 조회하므로
        NULL 행은 절대 건드리지 않음.
        ERROR 로그로 수동 조치 유도.
    end note
```

## 7. 계층별 인터페이스 ↔ 구현체 매핑

| 인터페이스 | 구현체 | 호출자 |
|---|---|---|
| `OrderService` | `OrderServiceImpl` | `OrderSender` |
| `ShipmentService` | `ShipmentServiceImpl` | `ShipmentScheduler` |
| `OrderMapper` | `OrderMapperImpl` | `OrderServiceImpl` |
| `ShipmentMapper` | `ShipmentMapperImpl` | `ShipmentServiceImpl` |
| `OrderIdGenerator` | `SequentialOrderIdGenerator` | `OrderMapperImpl` |
| `ShipmentIdGenerator` | `SequentialShipmentIdGenerator` | `ShipmentMapperImpl` |
| `OrderRepository` | `JdbcOrderRepository` | `OrderServiceImpl` |
| `PendingOrderRepository` | `JdbcOrderRepository` (동일 클래스, 별도 인터페이스) | `ShipmentServiceImpl` |
| `ShipmentRepository` | `JdbcShipmentRepository` | `ShipmentServiceImpl` |
| `FtpReceiver` | `FtpReceiverImpl` | `OrderServiceImpl` |
| `RequestMonitor` | `Slf4jRequestMonitor` | `OrderServiceImpl`, `GlobalExceptionHandler` |

모든 계층이 구체 클래스가 아니라 인터페이스에 의존하므로(DIP), 예를 들어 FTP 연계처가 SFTP로 바뀌어도 `FtpReceiver` 구현체 하나만 교체하면 되고 `OrderServiceImpl`/`OrderMapper`는 영향받지 않는다.
