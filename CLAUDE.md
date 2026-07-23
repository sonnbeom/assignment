# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Spring Boot 4.1.0 / Java 17 기반 EAI(Enterprise Application Integration) 과제 프로젝트.
Spring Initializr로 생성된 스켈레톤 상태이며, 아직 비즈니스 로직은 없음 (`AssignmentApplication.java`가 전부).

실제 구현 스펙은 코드가 아니라 `docs/`와 `schema/ddl.sql`에 있으므로, 관련 기능을 구현하기 전에 반드시 아래 문서를 먼저 읽을 것:
- `docs/Common.MD` — 공통 요구사항 (로깅, 예외처리, 제출물)
- `docs/ Principles.MD` — 설계 원칙 (EAI 패턴, SOLID 등) — **파일명 맨 앞에 공백 있음, 그대로 입력해야 함**
- `docs/Scenario1.MD` — 시나리오 1: 주문 API (동기, JDBC+FTP)
- `docs/ Scenario2.MD` — 시나리오 2: 배치 스케줄러 (5분 주기) — **파일명 맨 앞에 공백 있음, 그대로 입력해야 함**
- `schema/ddl.sql` — ORDER_TB / SHIPMENT_TB DDL (Oracle 문법: VARCHAR2, SYSDATE, REGEXP_LIKE)

주의: `docs/Common.MD` 내부에서는 `docs/SCENARIO1.md`/`docs/SCENARIO2.md`로 참조하고 있으나, 이는 실제 파일명(대소문자·공백)과 다름. 위 목록의 실제 경로를 기준으로 할 것.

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

Java 17, Spring Boot 4.1.0, Gradle wrapper, Lombok. 현재 `build.gradle`에는 `spring-boot-starter-webmvc`만 있고, DB 드라이버 / FTP 클라이언트 / 스케줄러 관련 의존성은 아직 추가되지 않음 — 구현 진행하면서 필요에 따라 추가할 것 (대상 DB는 Oracle).
