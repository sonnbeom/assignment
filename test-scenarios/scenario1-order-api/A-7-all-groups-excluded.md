# A-7. 모든 그룹이 배제돼도 정상 응답 (0건 처리)

## 테스트 목적

요청에 포함된 모든 `USER_ID` 그룹이 (사유는 제각각이더라도) 전부 배제되어 유효한 `Order`가 **0건**이 되는 극단적인 경우, 예외를 던지지 않고 **200 OK + 빈 `orderIds`**로 정상 응답하는지 확인한다. DB INSERT/FTP 전송은 아예 스킵되어야 하고, `ORDER_ID` 채번도 한 번도 안 일어나야 한다.

관련 코드: `OrderServiceImpl.processOrder()`
```java
if (orders.isEmpty()) {
    List<String> emptyOrderIds = Collections.emptyList();
    requestMonitor.recordSuccess(emptyOrderIds, RequestTimer.elapsedMs());
    return buildResponse(EMPTY_ORDERS_MESSAGE, emptyOrderIds, mappingResult.excludedItems());
}
```
`orders`가 비어있으면 `insertAll`/`sendToFtpWithRetry`/`confirmSent` 전부 호출되지 않고 바로 리턴한다 — DB/FTP 어댑터는 이 경우 아예 존재를 모른 채 끝난다.

## Input

`POST /api/orders`, Body(raw):

```xml
<HEADER>
    <USER_ID>T701</USER_ID>
    <ADDRESS>서울특별시 관악구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T701</USER_ID>
    <ITEM_ID>I701</ITEM_ID>
    <ITEM_NAME>텀블러</ITEM_NAME>
    <PRICE>13000</PRICE>
</ITEM>

<ITEM>
    <USER_ID>T702</USER_ID>
    <ITEM_ID>I702</ITEM_ID>
    <ITEM_NAME>보온병</ITEM_NAME>
    <PRICE>21000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T703</USER_ID>
    <NAME>다테스트</NAME>
    <ADDRESS>서울특별시 금천구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<HEADER>
    <USER_ID>T703</USER_ID>
    <NAME>다테스트2</NAME>
    <ADDRESS>서울특별시 구로구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T703</USER_ID>
    <ITEM_ID>I703</ITEM_ID>
    <ITEM_NAME>수건</ITEM_NAME>
    <PRICE>8000</PRICE>
</ITEM>

<ITEM>
    <USER_ID>T703</USER_ID>
    <ITEM_ID>I704</ITEM_ID>
    <ITEM_NAME>비누</ITEM_NAME>
    <PRICE>4000</PRICE>
</ITEM>
```

정상 그룹을 **하나도 안 섞었다**(A-1~A-6과 반대). `T701`은 `NAME` 누락(HEADER 필드 부실), `T702`는 대응 HEADER가 아예 없는 고아 ITEM, `T703`은 HEADER 2건 중복 — 서로 다른 배제 사유 3종을 섞어서 "사유가 다양해도 다 배제되면 orders가 0건"이라는 걸 확인한다.

## 예상 결과

**HTTP Status**: `200 OK` (실패 아님!)

**응답 바디**:
```json
{
  "message": "유효한 주문 데이터가 없어 DB 적재 및 FTP 전송 없이 처리를 종료했습니다.",
  "traceId": "(랜덤 UUID)",
  "orderIds": [],
  "excludedItems": [
    {
      "userId": "T701",
      "itemId": "I701",
      "reason": "INVALID_HEADER_FIELD",
      "message": "USER_ID=T701의 HEADER에 필수 필드(NAME)가 누락되어 해당 그룹을 배제합니다."
    },
    {
      "userId": "T702",
      "itemId": "I702",
      "reason": "ORPHAN_ITEM",
      "message": "USER_ID=T702에 대응하는 HEADER가 없습니다."
    },
    {
      "userId": "T703",
      "itemId": "I703",
      "reason": "DUPLICATE_HEADER",
      "message": "USER_ID=T703의 HEADER가 2건 이상 중복되어 해당 그룹을 배제합니다."
    },
    {
      "userId": "T703",
      "itemId": "I704",
      "reason": "DUPLICATE_HEADER",
      "message": "USER_ID=T703의 HEADER가 2건 이상 중복되어 해당 그룹을 배제합니다."
    }
  ]
}
```

- `orderIds.length == 0`, `orders` 자체가 빈 배열
- `excludedItems.length == 4` (T701×1 + T702×1 + T703×2)
- **`message`가 A-1~A-6의 "부분 성공"이 아니라 완전히 다른 "빈 주문" 전용 문구**라는 점이 핵심 — `orders`가 하나도 없으므로 `PARTIAL_SUCCESS_MESSAGE`/`SUCCESS_MESSAGE`가 아니라 `EMPTY_ORDERS_MESSAGE`가 나온다.
- 이 요청 안에 배제 사유가 3종(`INVALID_HEADER_FIELD`/`ORPHAN_ITEM`/`DUPLICATE_HEADER`) 섞여 있어도 orders가 0건이면 전부 이 메시지 하나로 통일됨(사유별로 응답 메시지가 갈리지 않음 — `excludedItems` 배열 안에서만 사유가 구분됨)

**DB 확인**:
```sql
SELECT COUNT(*) FROM ORDER_TB WHERE USER_ID IN ('T701','T702','T703');
```
→ **0**이어야 정상(INSERT 자체가 호출 안 됨).

**FTP 확인**: 새 파일이 아예 안 올라와야 정상 — `ls -la /home/vsftpd/testuser`로 이 요청 시각 이후 새 파일이 없는지 확인.

## 왜 이렇게 나와야 하는가 (설계 근거)

`docs/order_seq.MD`/CLAUDE.md 원칙상 "동기화 실패는 예외로 표현"하지만, 이건 **동기화 실패가 아니라 애초에 저장할 유효 데이터가 없는 경우**라 예외 대상이 아니다. 매핑 단계에서 이상 데이터는 예외가 아니라 `OrderMappingResult`의 `excludedItems`로 흡수되므로(0건 처리 문제는 `plan/scenario1-order-api.md`의 "0건 처리 문제 — 해결됨" 섹션에서 이미 결론남), `orders`가 우연히 0건이 되어도 `OrderMapperImpl.map()`은 정상적으로 값을 반환하고 예외를 던지지 않는다. `OrderServiceImpl`은 `orders.isEmpty()`를 확인해서 이 경우만 별도 메시지로 응답하고 DB/FTP 호출 자체를 건너뛴다 — `insertAll(빈 리스트)`를 호출해서 "0건 배치 INSERT"라는 의미 없는 호출을 만들지 않기 위함이다. `OrderIdGenerator.generate()`도 배제된 그룹에서는 절대 호출되지 않으므로(`OrderMapperImplTest`의 `배제된_그룹은_ORDER_ID를_채번하지_않는다` 케이스로 검증됨) ID 시퀀스도 낭비되지 않는다.

## 예상 로그

`logs/mapping/error.log`에 4줄(같은 `traceId`):
```
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T701, itemId=I701, reason=INVALID_HEADER_FIELD, message=USER_ID=T701의 HEADER에 필수 필드(NAME)가 누락되어 해당 그룹을 배제합니다.
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T702, itemId=I702, reason=ORPHAN_ITEM, message=USER_ID=T702에 대응하는 HEADER가 없습니다.
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T703, itemId=I703, reason=DUPLICATE_HEADER, message=USER_ID=T703의 HEADER가 2건 이상 중복되어 해당 그룹을 배제합니다.
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T703, itemId=I704, reason=DUPLICATE_HEADER, message=USER_ID=T703의 HEADER가 2건 이상 중복되어 해당 그룹을 배제합니다.
```
`logs/monitoring/monitoring.log`에는 `SUCCESS orderIds=[]` — **빈 배열이지만 여전히 SUCCESS로 기록됨**(실패가 아니므로 `recordFailure`가 아니라 `recordSuccess` 호출).
