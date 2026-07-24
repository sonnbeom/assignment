# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Spring Boot 4.1.0 / Java 17 기반 EAI(Enterprise Application Integration) 과제 프로젝트.
시나리오1(동기 주문 API)을 단계별로 구현 중 — 진행 상황은 `com.example.assignment` 패키지와 아래 "Architecture Conventions"를 참고할 것 (더 이상 빈 스켈레톤이 아님).

실제 구현 스펙은 코드가 아니라 `docs/`와 `schema/ddl.sql`에 있으므로, 관련 기능을 구현하기 전에 반드시 아래 문서를 먼저 읽을 것:
- `docs/Common.MD` — 공통 요구사항 (로깅, 예외처리, 제출물)
- `docs/ Principles.MD` — 설계 원칙 (EAI 패턴, SOLID 등) — **파일명 맨 앞에 공백 있음, 그대로 입력해야 함**
- `docs/Scenario1.MD` — 시나리오 1: 주문 API (동기, JDBC+FTP)
- `docs/order_seq.MD` — 시나리오1 JDBC+FTP 동기화 실패 전략 (INSERT는 STATUS=NULL로 먼저 적재 → FTP 성공 시에만 STATUS='N'으로 UPDATE → 재시도까지 실패하면 NULL 유지). **Scenario1.MD만 읽고 넘어가면 이 문서를 놓치기 쉬운데, 시나리오1 동기화 설계의 핵심 문서임**
- `docs/input_examplde,MD` — 시나리오1 요청 XML 실사용 예제 (**파일명에 오타 있음, `input_example.md`가 아니라 이 철자 그대로**). HEADER:ITEM이 순서가 아니라 USER_ID 값 기준으로 조인되고, 대응하는 HEADER가 없는 ITEM(orphan)이 섞여 있는 실전 엣지케이스 포함
- `docs/mail.MD` — 담당자에게 문의한 이메일과 답변. HEADER/ITEM의 USER_ID가 서로 다를 수 있음(orphan ITEM)은 "정상 수신 데이터"라고 확인받음, 루트 태그 없음도 확인받음
- `docs/s01.MD` — 과제 장표 원문(mail.MD가 "장표 4페이지"라고 지칭하는 문서). ORDER_TB 컬럼 순서/파일 포맷 필드 순서로 USER_ID가 HEADER가 아니라 ITEM 쪽 값이어야 함을 유추하는 근거
- `docs/ Scenario2.MD` — 시나리오 2: 배치 스케줄러 (5분 주기) — **파일명 맨 앞에 공백 있음, 그대로 입력해야 함**
- `schema/ddl.sql` — ORDER_TB / SHIPMENT_TB DDL (Oracle 문법: VARCHAR2, SYSDATE, REGEXP_LIKE)

주의: `docs/Common.MD` 내부에서는 `docs/SCENARIO1.md`/`docs/SCENARIO2.md`로 참조하고 있으나, 이는 실제 파일명(대소문자·공백)과 다름. 위 목록의 실제 경로를 기준으로 할 것.

## Architecture Conventions

- **패키지는 도메인이 아니라 계층 기준으로 최상위에 둘 것**: `com.example.assignment.{sender, service, mapper, receiver, scheduler, monitoring, config, exception, domain, dto}`. `sender`=REST 진입점, `mapper`=XML→도메인 변환, `receiver`=JDBC/FTP 타겟 어댑터(`docs/ Principles.MD`의 EAI Sender/Mapper/Receiver 용어와 대응), `scheduler`=시나리오2용(아직 비어있음), `monitoring`=요청 단위 로깅/traceId. `order.mapper`/`order.sender`처럼 도메인 이름으로 먼저 묶지 말 것.
- **모든 계층은 구체 클래스가 아니라 인터페이스에 의존할 것** (DIP) — Service/Mapper/Receiver 전부 인터페이스+구현체 분리. 결합도를 낮게 유지하는 게 이 프로젝트에서 최우선 원칙.
- **동기화 실패는 정상 응답이 아니라 예외로 표현**: `OrderService`는 INSERT/FTP 실패 시 구체적 예외(`OrderPersistenceException`, `OrderFtpTransferException` 등)를 던지고, `GlobalExceptionHandler`(`exception` 패키지)가 한 곳에서 잡아 실패 응답으로 변환. 성공 응답 조립은 `OrderService` 단 한 곳에서만.
- **로깅은 요청 단위 traceId(MDC) + 카테고리별 파일 분리**: `logs/{app,monitoring,mapping,db,ftp}/`처럼 디렉토리 단위로 로그를 나눔. 새 컴포넌트를 만들 때마다 거기서 뭘 로그로 남길지 먼저 논의하고 진행할 것.
- **사용자는 Java Stream을 모름** — 컬렉션 처리는 항상 명시적 `for`문으로 작성할 것 (`.stream()`, 메서드 레퍼런스(`Type::method`) 금지). 짧은 한 줄로 끝나는 경우도 예외 없음.
- **로컬 FTP 테스트 서버**: `docker-compose.yml`의 `ftp` 서비스(`fauria/vsftpd`, `docker compose up -d ftp`)로 로컬에 떠 있음. 이 이미지 쓸 때 두 가지 필수 설정 — ① `REVERSE_LOOKUP_ENABLE: "NO"` 안 하면 로그인이 무한 대기함(컨테이너 안에서 역방향 DNS 조회가 안 끝남), ② `FTPClient.setControlEncoding("UTF-8")` 안 하면 한글 파일명이 `?????`로 깨짐 (둘 다 실제로 겪고 고친 버그).

## Workflow

- 한 번에 한 가지 작업만 진행할 것
- 각 단계를 완료하면 다음 단계로 넘어가기 전에 반드시 사용자에게 확인받을 것
- 여러 파일을 동시에 대량으로 수정하지 말 것

## Commands

- Build: `./gradlew build`
- Run all tests: `./gradlew test`
- Run a single test: `./gradlew test --tests "com.example.assignment.AssignmentApplicationTests"`
- Run app: `./gradlew bootRun`

## Stack

Java 17, Spring Boot 4.1.0, Gradle wrapper, Lombok. `build.gradle`에 `spring-boot-starter-webmvc`, Oracle JDBC 드라이버(`ojdbc11`), FTP 클라이언트(`commons-net`)까지 추가됨. DB 접근은 JPA가 아니라 `JdbcTemplate` 사용(이유: INSERT 이후 별도 시점에 조건부 UPDATE가 필요한 2단계 쓰기 흐름이라 명시적 SQL 호출이 트랜잭션 통제에 유리). 스케줄러(시나리오2) 관련 의존성은 아직 추가되지 않음 — 필요할 때 추가할 것.
