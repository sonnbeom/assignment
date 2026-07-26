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
