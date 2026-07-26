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
