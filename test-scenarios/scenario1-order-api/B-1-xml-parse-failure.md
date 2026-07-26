# B-1. XML 파싱 불가 (`400 Bad Request`)

## 테스트 목적

XML 자체가 well-formed하지 않으면(태그가 안 닫히는 등) `OrderMapperImpl.parse()` 단계에서 DOM 파서가 예외를 던지고, 이건 A 카테고리(매핑 배제)와 달리 **개별 그룹 문제가 아니라 요청 전체가 성립하지 않는 경우**라 `OrderXmlValidationException` → `400 Bad Request`로 요청 전체가 실패해야 한다. A 카테고리는 문제 있는 그룹만 빠지고 나머지는 정상 처리됐지만, 여기서는 **정상 그룹이 아무리 많이 섞여 있어도 태그 하나만 깨지면 전부 실패**한다는 게 핵심 대조 포인트다.

관련 코드: `OrderMapperImpl.parse()`
```java
try {
    ...
    return builder.parse(new InputSource(new StringReader(wrapped)));
} catch (ParserConfigurationException | SAXException | IOException e) {
    throw new OrderXmlValidationException("주문 요청 XML을 파싱할 수 없습니다.", e);
}
```
`groupHeadersByUserId`/`groupItemsByUserId` 이전 단계라서, 매핑 배제 로직(`excludedItems`)이 개입할 여지 자체가 없다 — DOM 트리를 아예 못 만들면 그 다음 아무것도 실행 안 됨.

## Input

`POST /api/orders`, Body(raw):

```xml
<HEADER>
    <USER_ID>T801</USER_ID>
    <NAME>가테스트</NAME>
    <ADDRESS>서울특별시 마포구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T801</USER_ID>
    <ITEM_ID>I801</ITEM_ID>
    <ITEM_NAME>가방</ITEM_NAME>
    <PRICE>20000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T802</USER_ID>
    <NAME>나테스트</NAME>
    <ADDRESS>서울특별시 은평구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T802</USER_ID>
    <ITEM_ID>I802
    <ITEM_NAME>모자</ITEM_NAME>
    <PRICE>15000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T803</USER_ID>
    <NAME>다테스트</NAME>
    <ADDRESS>서울특별시 용산구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T803</USER_ID>
    <ITEM_ID>I803</ITEM_ID>
    <ITEM_NAME>신발</ITEM_NAME>
    <PRICE>52000</PRICE>
</ITEM>
```

`T802`의 `<ITEM_ID>I802` 태그를 의도적으로 안 닫았다(`</ITEM_ID>` 누락). `T801`/`T803`은 완전히 정상인 그룹이지만, 이 XML 전체가 well-formed가 아니라서 DOM 파싱 자체가 실패한다.

## 예상 결과

**HTTP Status**: `400 Bad Request`

**응답 바디**:
```json
{
  "message": "주문 요청 XML을 파싱할 수 없습니다.",
  "traceId": "(랜덤 UUID)",
  "orderIds": [],
  "orderIdsDescription": null
}
```

- `orderIds`는 항상 빈 배열(A 카테고리의 `excludedItems`와 달리 이 경로엔 애초에 `orderIds` 개념이 없음 — `OrderErrorResponse` 공통 포맷이라 필드는 있지만 항상 비어 있음)
- `orderIdsDescription`은 `null` (`GlobalExceptionHandler.handleValidation()`이 `respond(..., null)`로 호출)
- **`T801`/`T803`처럼 완전히 정상인 그룹이 섞여 있어도 구제되지 않는다** — A 카테고리와 가장 다른 지점

**DB 확인**:
```sql
SELECT COUNT(*) FROM ORDER_TB WHERE USER_ID IN ('T801','T802','T803');
```
→ **0**이어야 정상(매핑 단계까지 못 가서 `insertAll` 자체가 호출 안 됨).

**FTP 확인**: 새 파일 없어야 정상.

## 왜 이렇게 나와야 하는가 (설계 근거)

A 카테고리(HEADER/ITEM 필드 부실, PRICE 위반 등)는 **XML 구조 자체는 정상**이고 그 안의 "데이터 값"이 이상한 경우라서, `OrderMapperImpl`이 DOM 트리를 만드는 데는 성공하고 그 다음 값 검증 단계에서 그룹 단위로 배제한다. 반면 B-1은 **XML 구조 자체가 깨진 경우**라 DOM 파서가 트리를 만드는 것부터 실패한다 — `groupHeadersByUserId()`/`groupItemsByUserId()` 이전이라 어떤 그룹이 정상이고 어떤 그룹이 문제인지 판단할 대상 자체가 존재하지 않는다. 그래서 이건 "일부 데이터 이상"이 아니라 "요청 자체가 성립하지 않음"으로 분류되어 `OrderXmlValidationException`을 던지고, `GlobalExceptionHandler`가 `400 Bad Request`로 응답한다(CLAUDE.md 원칙: "동기화 실패는 정상 응답이 아니라 예외로 표현").

## 예상 로그

`logs/mapping/error.log`:
```
... WARN ... MAPPING_ERROR - 주문 요청 XML 검증 실패: 주문 요청 XML을 파싱할 수 없습니다.
```
(스택트레이스도 같이 찍힘 — `MAPPING_ERROR_LOG.warn(..., e)` 마지막 인자로 예외 객체를 넘기기 때문)

`logs/monitoring/monitoring.log`에는 `FAILURE` 기록(`GlobalExceptionHandler`의 `respond()`가 `requestMonitor.recordFailure(...)` 호출).
