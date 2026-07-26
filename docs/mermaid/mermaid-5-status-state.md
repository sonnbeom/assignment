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
