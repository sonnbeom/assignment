# A-5. HEADER 중복 (`DUPLICATE_HEADER`)

## 테스트 목적

같은 `USER_ID`로 `HEADER`가 2건 이상 들어오면, HEADER 필드가 각각 멀쩡해도 그 `USER_ID` 그룹 전체(소속 ITEM 전부)가 배제되는지 확인한다. "어느 HEADER를 믿어야 할지 판단할 근거가 없다"는 이유로, 개별 필드 이상보다 더 안전 지향적으로 처리하는 케이스다.

관련 코드: `OrderMapperImpl.classifyHeaders()`
```java
List<Element> headers = entry.getValue();
if (headers.size() > 1) {
    invalidHeaderReasonByUserId.put(userId, MappingExclusionReason.DUPLICATE_HEADER);
    continue;
}
```
`DUPLICATE_HEADER`는 이번 A-1 메시지 세분화 작업 범위 밖이라 `buildExclusionMessage()`의 그룹 공통 메시지를 그대로 쓴다(NAME/ADDRESS 부실처럼 "어느 필드가 문제"인 게 아니라 "HEADER 개수 자체"가 문제라 세분화할 필드가 없음).

## Input

`POST /api/orders`, Body(raw):

```xml
<HEADER>
    <USER_ID>T501</USER_ID>
    <NAME>가테스트</NAME>
    <ADDRESS>서울특별시 강남구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T501</USER_ID>
    <ITEM_ID>I501</ITEM_ID>
    <ITEM_NAME>우산</ITEM_NAME>
    <PRICE>12000</PRICE>
</ITEM>

<ITEM>
    <USER_ID>T501</USER_ID>
    <ITEM_ID>I502</ITEM_ID>
    <ITEM_NAME>장화</ITEM_NAME>
    <PRICE>17000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T502</USER_ID>
    <NAME>나테스트</NAME>
    <ADDRESS>서울특별시 서초구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T502</USER_ID>
    <ITEM_ID>I503</ITEM_ID>
    <ITEM_NAME>모자</ITEM_NAME>
    <PRICE>18000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T503</USER_ID>
    <NAME>다테스트</NAME>
    <ADDRESS>서울특별시 송파구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<HEADER>
    <USER_ID>T503</USER_ID>
    <NAME>다테스트2</NAME>
    <ADDRESS>서울특별시 강동구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T503</USER_ID>
    <ITEM_ID>I504</ITEM_ID>
    <ITEM_NAME>목도리</ITEM_NAME>
    <PRICE>13000</PRICE>
</ITEM>

<ITEM>
    <USER_ID>T503</USER_ID>
    <ITEM_ID>I505</ITEM_ID>
    <ITEM_NAME>장갑</ITEM_NAME>
    <PRICE>9000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T504</USER_ID>
    <NAME>라테스트</NAME>
    <ADDRESS>서울특별시 중구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T504</USER_ID>
    <ITEM_ID>I506</ITEM_ID>
    <ITEM_NAME>양말</ITEM_NAME>
    <PRICE>3000</PRICE>
</ITEM>
```

`T503`이 `HEADER`를 정확히 2번(둘 다 필드는 멀쩡함) 보냈다는 게 핵심 — 각 HEADER 자체는 흠이 없는데도 "2건 이상"이라는 이유만으로 배제된다.

## 예상 결과

**HTTP Status**: `200 OK`

**응답 바디**:
```json
{
  "message": "일부 주문은 정상 처리되었고, 일부는 검증에 실패하여 제외되었습니다.",
  "traceId": "(랜덤 UUID)",
  "orderIds": ["...", "...", "...", "..."],
  "excludedItems": [
    {
      "userId": "T503",
      "itemId": "I504",
      "reason": "DUPLICATE_HEADER",
      "message": "USER_ID=T503의 HEADER가 2건 이상 중복되어 해당 그룹을 배제합니다."
    },
    {
      "userId": "T503",
      "itemId": "I505",
      "reason": "DUPLICATE_HEADER",
      "message": "USER_ID=T503의 HEADER가 2건 이상 중복되어 해당 그룹을 배제합니다."
    }
  ]
}
```

- `orderIds.length == 4` (T501×2, T502×1, T504×1)
- `excludedItems.length == 2` (T503의 ITEM 2건, 둘 다 동일 메시지)

**DB 확인**:
```sql
SELECT USER_ID, COUNT(*) FROM ORDER_TB WHERE USER_ID IN ('T501','T502','T503','T504') GROUP BY USER_ID;
```
→ `T503`은 안 나와야 정상.

**FTP 확인**: 업로드 파일에 `T503` 관련 줄이 없어야 정상.

## 왜 이렇게 나와야 하는가 (설계 근거)

`plan/scenario1-order-api.md`에 기록된 결정 사항: 헤더 중복은 "이메일/샘플 어디에도 정상 사례로 확인된 적 없음(고아 ITEM과 다름) + 돈/배송 관련 데이터라 안전 우선"이라는 이유로 그룹 전체 배제로 처리하기로 확정했다. 특히 "어느 HEADER의 이름/주소를 써야 하는가"라는 질문에 시스템이 임의로 답을 고를 근거가 없다는 게 핵심이다(첫 번째 걸 쓸지, 마지막 걸 쓸지 등 자의적 선택은 배송 데이터에서 위험). 그래서 `classifyHeaders()`는 `headers.size() > 1`이면 어느 필드가 맞는지 따지지도 않고 바로 `DUPLICATE_HEADER`로 확정하고, `validHeadersByUserId`에 아예 등록조차 하지 않는다 — 이후 `processItemGroup()`에서 이 `USER_ID`는 유효 헤더를 절대 찾을 수 없다.

## 예상 로그

`logs/mapping/error.log`:
```
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T503, itemId=I504, reason=DUPLICATE_HEADER, message=USER_ID=T503의 HEADER가 2건 이상 중복되어 해당 그룹을 배제합니다.
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T503, itemId=I505, reason=DUPLICATE_HEADER, message=USER_ID=T503의 HEADER가 2건 이상 중복되어 해당 그룹을 배제합니다.
```
`logs/monitoring/monitoring.log`에는 `SUCCESS orderIds=[...4개...]` 기록.
