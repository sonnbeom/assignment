# 02. 부분 실패 (일부 주문만 실패, 나머지는 계속 처리)

## 테스트 목적

`Scenario2.MD`가 명시적으로 요구하는 케이스: 조회된 주문 중 **일부만 적재에 실패해도 나머지는 계속 처리**되는지 확인한다(전체 롤백 아님). `ShipmentServiceImpl`의 루프가 `OrderPersistenceException` 한 건 때문에 나머지 주문 처리를 멈추지 않는다는 걸 직접 눈으로 확인하는 게 목표.

## 실패를 인위적으로 만드는 방법

`SequentialShipmentIdGenerator`는 앱 재시작 시 `A001`부터 다시 채번한다(이건 우리가 "이 과제 범위에선 상관없다"고 확정한 것과 같은 특성). 이 특성을 역이용해서, **재시작 직후 첫 채번 값(`A001`)과 충돌하는 더미 행을 미리 `SHIPMENT_TB`에 심어두면** 그 자리에 배정된 주문만 실패하고 나머지는 정상 처리되는 걸 재현할 수 있다.

## 사전 준비

`01-basic-batch-run.md`를 이미 성공적으로 돌렸다면 `SHIPMENT_TB`에 실 데이터가 이미 쌓여있고 `STATUS='N'`인 주문도 0건일 것이다 — 그 상태에서 바로 더미 INSERT를 하면 `SHIPMENT_ID='A001'`이 이미 실제 데이터로 존재해서 **INSERT 자체가 PK 충돌로 실패**한다. 그러니 매번 이 순서로 초기화하고 시작한다:

1. **`SHIPMENT_TB` 비우기** (ID 공간을 다시 비워서 `A001`부터 쓸 수 있게):
   ```sql
   TRUNCATE TABLE SHIPMENT_TB;
   ```
2. **기존 주문 중 3건을 `STATUS='N'`으로 되돌리기** (새로 API 호출 안 해도 재사용 가능):
   ```sql
   UPDATE ORDER_TB SET STATUS = 'N' WHERE APPLICANT_KEY = 'SSB00018' AND ORDER_ID IN ('A001','A002','A003');
   COMMIT;
   ```
   (이미 `STATUS='N'`인 주문이 3건 이상 있다면 이 단계는 생략 가능 — `SELECT COUNT(*) FROM ORDER_TB WHERE APPLICANT_KEY = 'SSB00018' AND STATUS = 'N';`로 먼저 확인)
3. 타이밍 여유를 위해 `application.yaml`의 `app.scheduler.shipment.fixed-delay-ms`를 잠깐 넉넉하게(예: `60000`, 1분) 늘려두기 — 재시작 직후 SQL 심을 시간을 벌기 위함. 너무 짧으면 배치가 먼저 돌아버릴 수 있음.

## 실행

1. 앱을 **재시작**한다(`SequentialShipmentIdGenerator`가 `A001`부터 다시 시작하게 하기 위함)
2. 재시작 직후, 배치가 돌기 전에 아래 SQL로 `A001` 자리를 선점하는 더미 행을 심는다(`SHIPMENT_TB`를 비워뒀으니 이번엔 충돌 없이 들어감):
   ```sql
   INSERT INTO SHIPMENT_TB (SHIPMENT_ID, APPLICANT_KEY, ORDER_ID, ITEM_ID, ADDRESS)
   VALUES ('A001', 'SSB00018', 'DUMMY', 'DUMMY', '더미 주소');
   COMMIT;
   ```
3. `fixed-delay-ms`만큼 기다리면 배치가 자동으로 돈다
4. `logs/monitoring/monitoring.log` 확인

## 예상 결과

**로그**: 준비한 주문이 3건이면
```
... INFO ... MONITORING - 배치 완료: 대상 3건, 성공 2건, 실패 1건
```
`logs/db/error.log`에 실패한 주문의 `orderId`가 포함된 ERROR 한 줄:
```
... ERROR ... DB_ERROR - 배송 적재 실패: orderId=(A001을 배정받은 주문 ID), message=SHIPMENT_TB 적재 중 오류가 발생했습니다 (ORDER_ID=...).
```
(`findPendingOrders()`가 정렬 없이 조회하므로 어느 주문이 `A001`을 배정받을지는 매번 달라질 수 있음 — 상관없이 "정확히 1건만 실패"하면 됨)

**DB 확인**:
```sql
-- 실패한 1건은 STATUS가 여전히 'N'이어야 함(재시도 대상으로 남음)
-- 성공한 2건은 STATUS='Y'로 바뀌어야 함
SELECT ORDER_ID, STATUS FROM ORDER_TB WHERE APPLICANT_KEY = 'SSB00018' AND ORDER_ID IN (...준비한 3건...);

-- SHIPMENT_TB엔 더미 1건 + 성공한 2건(A002, A003)만 있어야 함 — 실패한 주문의 행은 없어야 정상
SELECT * FROM SHIPMENT_TB WHERE APPLICANT_KEY = 'SSB00018' ORDER BY CREATE_DATE DESC;
```

## 재시도 확인 (다음 배치 사이클)

실패했던 주문은 `STATUS`가 여전히 `'N'`이라 **다음 배치 사이클에 자동으로 다시 포함**된다(별도 재시도 코드 없이 "다음 조회에 또 걸림"이 곧 재시도). `fixed-delay-ms`만큼 한 번 더 기다리면:
```
... INFO ... MONITORING - 배치 완료: 대상 1건, 성공 1건, 실패 0건
```
이번엔 `A001`이 아니라 다음 시퀀스 값(`A004` 등)으로 채번되므로 더미 행과 안 겹쳐서 성공해야 정상. 이걸로 "실패 → 다음 배치에서 자동 재시도 → 성공"까지 한 사이클 확인됨.

## 정리

테스트 끝나면:
```sql
DELETE FROM SHIPMENT_TB WHERE SHIPMENT_ID = 'A001' AND ORDER_ID = 'DUMMY';
COMMIT;
```
그리고 `application.yaml`의 `fixed-delay-ms`를 원래 테스트하던 값(`10000` 또는 최종적으로 `300000`)으로 되돌리기.

## 왜 이렇게 나와야 하는가 (설계 근거)

`ShipmentServiceImpl.processPendingShipments()`의 루프는 주문마다 `try`로 감싸서 `OrderPersistenceException`만 잡고 `failCount`를 늘린 뒤 `continue`(다음 반복)한다 — 예외가 루프 밖으로 안 던져지므로 한 건의 실패가 나머지 주문 처리를 막지 않는다. 그리고 `JdbcShipmentRepository.saveAndConfirmOrder()`가 주문 1건을 하나의 트랜잭션으로 묶어놨기 때문에, 실패한 주문은 `SHIPMENT_TB` INSERT도 `ORDER_TB.STATUS` UPDATE도 둘 다 롤백되어 깨끗하게 `STATUS='N'` 상태로 남는다 — 그래서 다음 배치가 정상적으로 재시도 대상으로 다시 집어올 수 있다.
