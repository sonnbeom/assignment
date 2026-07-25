# B-2. HEADER가 0건 (`400 Bad Request`)

## 테스트 목적

`ITEM`이 아무리 많아도 `HEADER`가 요청에 단 하나도 없으면, XML 파싱 자체는 성공하더라도(well-formed) 그 다음 단계에서 즉시 `400`으로 요청 전체를 거부하는지 확인한다. B-1(파싱 자체 실패)과 달리 이건 "구조는 정상인데 필수 요소 하나가 통째로 빠진" 경우다.

관련 코드: `OrderMapperImpl.groupHeadersByUserId()`
```java
NodeList headerNodes = document.getElementsByTagName(TAG_HEADER);
if (headerNodes.getLength() == 0) {
    throw new OrderXmlValidationException("HEADER가 최소 1건 이상 필요합니다.");
}
```
이 체크는 `groupItemsByUserId()`보다 먼저 실행되므로, ITEM 쪽에 문제가 있는지 없는지는 아예 확인하지도 않고 바로 예외가 던져진다.

## Input

`POST /api/orders`, Body(raw):

```xml
<ITEM>
    <USER_ID>T901</USER_ID>
    <ITEM_ID>I901</ITEM_ID>
    <ITEM_NAME>가방</ITEM_NAME>
    <PRICE>20000</PRICE>
</ITEM>

<ITEM>
    <USER_ID>T902</USER_ID>
    <ITEM_ID>I902</ITEM_ID>
    <ITEM_NAME>모자</ITEM_NAME>
    <PRICE>15000</PRICE>
</ITEM>

<ITEM>
    <USER_ID>T903</USER_ID>
    <ITEM_ID>I903</ITEM_ID>
    <ITEM_NAME>신발</ITEM_NAME>
    <PRICE>52000</PRICE>
</ITEM>
```

`ITEM`은 3건이나 있지만 `HEADER`가 요청에 아예 없다. XML 자체는 well-formed라서 B-1과 달리 파싱은 성공한다.

## 예상 결과

**HTTP Status**: `400 Bad Request`

**응답 바디**:
```json
{
  "message": "HEADER가 최소 1건 이상 필요합니다.",
  "traceId": "(랜덤 UUID)",
  "orderIds": [],
  "orderIdsDescription": null
}
```

- `ITEM`이 3건이나 있다는 사실은 응답에 전혀 반영 안 됨 — HEADER 체크가 ITEM 체크보다 먼저라 ITEM 쪽은 검사하지도 않는다.
- `orderIds`는 빈 배열, `orderIdsDescription`은 `null` (B-1과 동일한 이유)

**DB 확인**:
```sql
SELECT COUNT(*) FROM ORDER_TB WHERE USER_ID IN ('T901','T902','T903');
```
→ **0**이어야 정상.

**FTP 확인**: 새 파일 없어야 정상.

## 왜 이렇게 나와야 하는가 (설계 근거)

`docs/Scenario1.MD`상 `HEADER`는 주문자 정보(이름/주소)를 담는 필수 구성요소라, `HEADER`가 하나도 없으면 `ITEM`이 있어도 배송지를 특정할 방법 자체가 없다 — A 카테고리의 "고아 ITEM"(대응 HEADER는 없지만 다른 유효 HEADER는 존재)과는 다른 상황이다. 고아 ITEM은 "이 그룹만 문제", HEADER 0건은 "요청 전체가 애초에 성립 불가"로 분류된다. 그래서 `groupHeadersByUserId()`는 `Map`을 만들기도 전에 개수부터 확인해서 0건이면 그 자리에서 바로 예외를 던지고, 그룹핑/배제 판정 로직까지 아예 도달하지 않는다.

## 예상 로그

`logs/mapping/error.log`:
```
... WARN ... MAPPING_ERROR - 주문 요청 XML 검증 실패: HEADER가 최소 1건 이상 필요합니다.
```
`logs/monitoring/monitoring.log`에는 `FAILURE` 기록.
