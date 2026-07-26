# 01. 기본 배치 실행 + 멱등성 확인

## 테스트 목적

`ShipmentScheduler`가 `ORDER_TB`의 `STATUS='N'` 주문을 `SHIPMENT_TB`로 옮기고 `STATUS='Y'`로 갱신하는 기본 흐름을 확인하고, **같은 배치를 두 번 돌려도 중복 적재가 없는지(멱등성)**까지 확인한다.

## 사전 준비 — STATUS='N' 데이터 만들기

시나리오1 API로 정상 요청을 보내면 성공한 주문은 `STATUS='N'`으로 남는다(FTP까지 성공해야 `'N'`이 됨 — `docs/order_seq.MD` 참고). 이미 있는 데이터를 써도 되고, 없으면 `test-scenarios/scenario1-order-api/`의 아무 성공 케이스나 Postman으로 한 번 호출하면 된다.

먼저 지금 몇 건이 대기 중인지 확인:
```sql
SELECT COUNT(*) FROM ORDER_TB WHERE APPLICANT_KEY = 'SSB00018' AND STATUS = 'N';
```
0건이면 `test-scenarios/scenario1-order-api/A-1-header-field-missing.md` 등 아무 정상 케이스나 먼저 호출해서 몇 건 만들어두기.

## 로컬 테스트용 주기 단축 (선택)

기본 주기는 5분(`app.scheduler.shipment.fixed-delay-ms: 300000`)이라 매번 기다리기 번거로우면, `application-local.yaml`에 짧은 값을 임시로 추가:
```yaml
app:
  scheduler:
    shipment:
      fixed-delay-ms: 10000
```
`application-local.yaml`이 `application.yaml`보다 우선 적용되므로 이 값이 먹는다. **테스트 끝나면 이 블록 삭제해서 원래대로 되돌릴 것** (안 지우면 로컬에서 계속 10초마다 배치가 돎).

## 실행

1. 인텔리제이에서 앱 실행(Active profiles: `local`)
2. 아무것도 안 해도 `fixed-delay-ms` 지난 뒤 자동으로 첫 배치가 돔
3. `logs/monitoring/monitoring.log` 확인:
```
... INFO ... MONITORING - 배치 완료: 대상 N건, 성공 M건, 실패 K건
```
- `N == M`이고 `K == 0`이면 정상(사전 준비한 주문 전부 성공)

## 예상 결과 (DB)

```sql
-- SHIPMENT_TB에 방금 처리된 주문 수만큼 새 행이 생겼는지
SELECT * FROM SHIPMENT_TB WHERE APPLICANT_KEY = 'SSB00018' ORDER BY CREATE_DATE DESC;

-- 처리된 ORDER_TB 행이 전부 STATUS='Y'로 바뀌었는지
SELECT ORDER_ID, STATUS FROM ORDER_TB WHERE APPLICANT_KEY = 'SSB00018' AND STATUS = 'Y';

-- 이제 STATUS='N'인 건 0건이어야 정상(전부 처리됨)
SELECT COUNT(*) FROM ORDER_TB WHERE APPLICANT_KEY = 'SSB00018' AND STATUS = 'N';
```

`SHIPMENT_TB` 각 행의 `ORDER_ID`/`ITEM_ID`/`ADDRESS`가 해당 `ORDER_TB` 원본 행과 일치하는지도 같이 확인(예: `ADDRESS`가 그대로 복사됐는지).

## 멱등성 확인 (2회 연속 실행)

앱을 그대로 둔 채로(또는 재시작해서) 배치가 한 번 더 돌게 둔다.

- `logs/monitoring/monitoring.log`에 두 번째 `배치 완료: 대상 0건, 성공 0건, 실패 0건`이 찍혀야 정상 — 이미 전부 `STATUS='Y'`라 조회 대상(`STATUS='N'`)이 하나도 없기 때문
- ```sql
  SELECT ORDER_ID, COUNT(*) FROM SHIPMENT_TB WHERE APPLICANT_KEY = 'SSB00018' GROUP BY ORDER_ID HAVING COUNT(*) > 1;
  ```
  → **0건 나와야 정상**(같은 `ORDER_ID`로 `SHIPMENT_TB`에 중복 행이 없어야 함). 이게 나오면 멱등성이 깨진 것.

## 왜 이렇게 나와야 하는가 (설계 근거)

`ShipmentServiceImpl.processPendingShipments()`는 매번 `STATUS='N'`인 행만 조회하고, `JdbcShipmentRepository.saveAndConfirmOrder()`가 `SHIPMENT_TB INSERT`와 `ORDER_TB.STATUS='Y' UPDATE`를 하나의 트랜잭션으로 묶는다. 그래서 한 번 성공적으로 처리된 주문은 그 즉시 다음 조회 대상에서 빠지고, 재실행돼도 다시 안 걸린다 — `SHIPMENT_TB`엔 `ORDER_ID` 기준 유니크 제약이 없어서 이 트랜잭션 경계가 유일한 멱등성 방어선이다(`plan/scenario2-shipment-scheduler.md` 참고).

## 예상 로그

`logs/monitoring/monitoring.log` (1차 실행):
```
... INFO ... MONITORING - 배치 완료: 대상 3건, 성공 3건, 실패 0건
```
(2차 실행, 처리할 게 없음):
```
... INFO ... MONITORING - 배치 완료: 대상 0건, 성공 0건, 실패 0건
```
실패가 있었다면 `logs/db/error.log`에 `orderId` 포함 ERROR 한 줄씩 추가로 남아야 함.
