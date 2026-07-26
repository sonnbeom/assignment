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
    Service1 -- "② insertAll() STATUS=NULL" --> RecvDbInsert
    RecvDbInsert --> OrderTb
    Service1 -- "③ send()" --> RecvFtp
    RecvFtp -. "재시도까지 모두 실패 시 STATUS=NULL 그대로 유지" .-> OrderTb
    Service1 -- "④ send() 성공 시에만 confirmSent() STATUS='N'" --> RecvDbConfirm
    RecvDbConfirm --> OrderTb

    Sender2 --> Service2
    Service2 --> RecvDb2r
    RecvDb2r -- "SELECT WHERE STATUS='N'" --> OrderTb
    Service2 --> Mapper2
    Service2 --> RecvDb2w
    RecvDb2w -- "INSERT / UPDATE STATUS='Y'" --> ShipmentTb
    RecvDb2w -.-> OrderTb

    Cross["횡단 관심사<br/>TraceIdFilter / RequestMonitor / GlobalExceptionHandler"]
    Cross -.-> Service1
    Cross -.-> Service2

    style OrderTb fill:#fff3cd,stroke:#c9a227
    style ShipmentTb fill:#d4edda,stroke:#4b8f5e
    style Cross fill:#f0f0f0,stroke:#999,stroke-dasharray: 3 3
