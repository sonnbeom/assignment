# 시나리오 1 — 주문 발생 실시간 처리 (동기 처리)

## 흐름
1. 주문자가 **주문 생성 API** 호출 (REST, Sender)
2. 요청 XML 유효성 검증
3. 주문 데이터를 `ORDER_TB`(DB, JDBC Target)에 적재
4. 주문 데이터를 지정 포맷의 파일로 변환 후 **FTP 전송**
5. **JDBC 적재 + FTP 전송 두 작업이 모두 성공했을 때만** 주문자에게 처리 결과 응답 (동기화 고려 필요 — 한쪽만 성공한 경우 처리 전략을 설계할 것)
6. 응답은 JSON, 성공/실패 여부 반환

## 요청 데이터 (XML, HEADER:ITEM = 1:N 관계)
```xml
<HEADER>
    <USER_ID>USER1</USER_ID>
    <NAME>홍길동</NAME>
    <ADDRESS>서울특별시 금천구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>
<HEADER>
    <USER_ID>USER2</USER_ID>
    <NAME>유관순</NAME>
    <ADDRESS>서울특별시 구로구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>
<ITEM>
    <USER_ID>USER1</USER_ID>
    <ITEM_ID>ITEM1</ITEM_ID>
    <ITEM_NAME>청바지</ITEM_NAME>
    <PRICE>21000</PRICE>
</ITEM>
<ITEM>
    <USER_ID>USER2</USER_ID>
    <ITEM_ID>ITEM2</ITEM_ID>
    <ITEM_NAME>티셔츠</ITEM_NAME>
    <PRICE>15800</PRICE>
</ITEM>
```
- HEADER와 ITEM은 `USER_ID` 기준 1:N 관계
- HEADER와 ITEM을 **플랫 구조로 매핑**하여 `ORDER_TB`에 저장 (즉, USER1의 HEADER 정보 + ITEM1 정보가 한 행으로 합쳐짐)

## ORDER_TB 적재 시 특이사항
- 정확한 컬럼 타입/제약조건은 `schema/ddl.sql` 참고
- `ORDER_ID`: **자동 채번 아님, 지원자가 직접 생성/삽입**. 형식: 알파벳 대문자 1개 + 숫자 3개 (예: A113)
- `APPLICANT_KEY`: 발급받은 지원자 키를 고정 삽입
- `STATUS`: 초기값 `'N'`으로 저장 (시나리오2 배치에서 `'Y'`로 업데이트됨)

## 파일 생성 & FTP 전송 규칙
- 파일명 규칙: `INSPIEN_참여자명_yyyyMMddHHmmss.txt`
    - 참여자명은 **한글**로 작성
- 파일 내용 규칙 (라인당 1건, `^` 구분자, 필드/값/순서 유지):
  ```
  A113^USER1^ITEM1^지원자키^홍길동^서울특별시 금천구^청바지^21000
  B114^USER2^ITEM2^지원자키^유관순^서울특별시 구로구^티셔츠^15800
  ```
  필드 순서: `ORDER_ID^USER_ID^ITEM_ID^APPLICANT_KEY^NAME^ADDRESS^ITEM_NAME^PRICE`

## 동기화 처리 시 고려사항 (설계 필요)
- JDBC 적재와 FTP 전송 중 하나만 성공하고 하나가 실패하는 케이스를 어떻게 처리할지 명시적으로 설계
    - 예: 실패 시 전체 롤백 / 재시도 / 실패 로그 남기고 별도 보정 배치로 처리 등, 선택한 전략과 이유를 문서화
- 두 작업이 모두 성공한 경우에만 주문자에게 성공 응답