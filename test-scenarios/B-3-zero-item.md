# B-3. ITEM이 0건 (`400 Bad Request`)

## 테스트 목적

B-2와 대칭되는 케이스 — `HEADER`가 아무리 많아도 `ITEM`이 요청에 단 하나도 없으면 `400`으로 요청 전체를 거부하는지 확인한다.

관련 코드: `OrderMapperImpl.groupItemsByUserId()`
```java
NodeList itemNodes = document.getElementsByTagName(TAG_ITEM);
if (itemNodes.getLength() == 0) {
    throw new OrderXmlValidationException("ITEM이 최소 1건 이상 필요합니다.");
}
```
`map()` 안에서 `groupHeadersByUserId()` 다음에 바로 호출되므로, HEADER 쪽이 전부 정상이어도(B-2와 반대 상황) 이 체크에 걸리면 역시 그 자리에서 예외가 던져진다.

## Input

`POST /api/orders`, Body(raw):

```xml
<HEADER>
    <USER_ID>T1001</USER_ID>
    <NAME>가테스트</NAME>
    <ADDRESS>서울특별시 종로구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<HEADER>
    <USER_ID>T1002</USER_ID>
    <NAME>나테스트</NAME>
    <ADDRESS>서울특별시 중구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<HEADER>
    <USER_ID>T1003</USER_ID>
    <NAME>다테스트</NAME>
    <ADDRESS>서울특별시 성동구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>
```

`HEADER`는 3건이나 있지만(전부 필드도 멀쩡함) `ITEM`이 요청에 아예 없다.

## 예상 결과

**HTTP Status**: `400 Bad Request`

**응답 바디**:
```json
{
  "message": "ITEM이 최소 1건 이상 필요합니다.",
  "traceId": "(랜덤 UUID)",
  "orderIds": [],
  "orderIdsDescription": null
}
```

- `HEADER`가 3건이나 멀쩡하게 있다는 사실은 응답에 전혀 반영 안 됨.
- `orderIds`는 빈 배열, `orderIdsDescription`은 `null`.

**DB 확인**:
```sql
SELECT COUNT(*) FROM ORDER_TB WHERE USER_ID IN ('T1001','T1002','T1003');
```
→ **0**이어야 정상.

**FTP 확인**: 새 파일 없어야 정상.

## 왜 이렇게 나와야 하는가 (설계 근거)

`ORDER_TB`의 각 행은 결국 "ITEM 1건 = 주문 1건"으로 저장된다(`toOrder()`가 `item`을 기준으로 `Order`를 만듦 — HEADER는 이름/주소만 붙여주는 보조 역할). `ITEM`이 하나도 없으면 애초에 만들 `Order`가 하나도 없다는 뜻이라, HEADER가 아무리 완벽해도 처리할 실체가 없다. 이건 A-7("모든 그룹이 배제되어 0건")과 겉보기엔 비슷해 보이지만 성격이 다르다 — A-7은 **일단 그룹핑까지는 성공하고 그 다음 개별 판정에서 전부 배제**된 경우라 `200 OK`(정상 처리 결과가 우연히 0건)였고, B-3은 **애초에 판정할 대상(ITEM) 자체가 없어서 그룹핑 단계 진입도 못 하는** 경우라 `400`(요청 자체가 불완전)이다.

## 예상 로그

`logs/mapping/error.log`:
```
... WARN ... MAPPING_ERROR - 주문 요청 XML 검증 실패: ITEM이 최소 1건 이상 필요합니다.
```
`logs/monitoring/monitoring.log`에는 `FAILURE` 기록.
