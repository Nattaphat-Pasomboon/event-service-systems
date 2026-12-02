# Booth Event Management System v3 — Spring Boot Backend Agent Guide

เอกสารฉบับนี้ใช้เป็น **System Prompt Instruction & Architecture Specification** สำหรับ AI Developer Agent ในการสร้างและพัฒนาโปรเจกต์ Spring Boot (Java 21) ร่วมกับ PostgreSQL 16, MinIO และ Docker Containerization สำหรับระบบ **Booth Event Management System v3 (`booth_event_system`)**

---

## 1. Context & Core Technology Stack

* **Domain**: Booth Event Management System v3 (ระบบจัดงานแบบออกบูท — ครอบคลุมการสร้างงาน, สมัครบูท, มัดจำ/ชำระเงิน, ยกเลิก/คืนเงิน, เช็คอิน และปิดงาน)
* **Tech Stack**:
  * **Language**: Java 21 (Eclipse Temurin JDK)
  * **Framework**: Spring Boot 3.x (Spring Web, Spring Data JPA, Spring Security + JWT, Spring Validation, Spring Scheduling)
  * **Database**: PostgreSQL 16 (รองรับ `UUID`, `JSONB`, `TIMESTAMPTZ`, PostgreSQL Enums)
  * **Migration Tool**: Flyway (`classpath:db/migration`)
  * **Object Storage**: MinIO / S3 Compatible (รองรับ Presigned URL Upload สำหรับเอกสารร้านค้า)
  * **Containerization**: Docker & Docker Compose
  * **Documentation**: Springdoc OpenAPI / Swagger 3
* **Architectural Pattern**: Modular Architecture (Feature-based Package Structure)

---

## 2. Directory & Package Structure (Modular Standard)

Agent ต้องสร้างและวางไฟล์โดยอ้างอิงโครงสร้างแบบ **Feature-based / Modular Packaging** ดังนี้เท่านั้น:

```text
booth-event-backend/
├── Dockerfile                           <-- Multi-stage Docker Build
├── docker-compose.yml                   <-- Orchestration (App + PostgreSQL + MinIO)
├── build.gradle / pom.xml               <-- Build configuration
├── src/
│   ├── main/
│   │   ├── java/com/boothevent/app/
│   │   │   ├── common/                  <-- Cross-cutting concerns สำหรับทั้งระบบ
│   │   │   │   ├── config/              <-- Security (JWT + RBAC), CORS, Swagger, S3/MinIO, JPA Audit
│   │   │   │   ├── constants/           <-- Global Enums & Platform Config Keys
│   │   │   │   ├── exception/           <-- Global Exception Handler & Business Exceptions
│   │   │   │   ├── response/            <-- Standardized API Response Wrapper
│   │   │   │   └── utils/               <-- Running Code Gen (APP-YYMM-XXXX), QR Token, Refund Calculator
│   │   │   └── modules/                 <-- Feature Domain Modules (แบ่งตามขอบเขต DBML)
│   │   │       ├── auth/                <-- Authentication, JWT Token, Role-based Access (ADMIN/ORGANIZER/VENDOR/FINANCE)
│   │   │       ├── user/                <-- Users, Vendor Profiles, Vendor Documents & POST /uploads/presign
│   │   │       ├── event/               <-- Events, Category Quotas, Zones, Booths, Add-ons & Public Floorplan
│   │   │       ├── application/         <-- ใบสมัครบูท, Snapshot ราคา, อนุมัติ/กันบูท, ยกเลิก & ล็อกยอดคืนเงิน (Finance)
│   │   │       ├── payment/             <-- PromptPay QR, Idempotency Key, Payment Webhook & Expiry Scheduler
│   │   │       ├── checkin/             <-- QR Check-in หน้าประตู & Offline Batch Sync (/events/{id}/checkin/sync)
│   │   │       └── admin/               <-- Platform Configs (Commission Rate) & Event Approval Workflow
│   │   └── resources/
│   │       ├── application.yml          <-- Global Configuration
│   │       ├── application-dev.yml      <-- Dev Profile Configuration
│   │       └── db/migration/            <-- Flyway SQL Migration scripts (V1__init_schema.sql)
```

---

## 3. PostgreSQL & Storage Configuration (`application.yml`)

```yaml
spring:
  application:
    name: booth-event-backend
  profiles:
    active: ${SPRING_PROFILES_ACTIVE:dev}

  datasource:
    url: jdbc:postgresql://${DB_HOST:localhost}:${DB_PORT:5432}/${DB_NAME:booth_event_db}
    username: ${DB_USER:booth_admin}
    password: ${DB_PASSWORD:booth_secret_123}
    driver-class-name: org.postgresql.Driver
    hikari:
      maximum-pool-size: 15
      minimum-idle: 5
      idle-timeout: 300000
      connection-timeout: 20000

  jpa:
    database-platform: org.hibernate.dialect.PostgreSQLDialect
    hibernate:
      ddl-auto: validate # ใช้ Flyway จัดการ Schema ทั้งหมด
    show-sql: false
    properties:
      hibernate:
        format_sql: true
        jdbc:
          lob:
            non_contextual_creation: true

  flyway:
    enabled: true
    baseline-on-migrate: true
    locations: classpath:db/migration

app:
  jwt:
    secret: ${JWT_SECRET:change-this-to-a-256-bit-secret-key-in-production}
    expiration-ms: ${JWT_EXPIRATION_MS:86400000}
  storage:
    endpoint: ${S3_ENDPOINT:http://localhost:9000}
    access-key: ${S3_ACCESS_KEY:minioadmin}
    secret-key: ${S3_SECRET_KEY:minioadmin123}
    bucket-name: ${S3_BUCKET:booth-event-docs}
    presign-expiry-minutes: 15

server:
  port: 8080
```

---

## 4. Docker Environment Setup

### 4.1 Multi-Stage `Dockerfile`

```dockerfile
# Stage 1: Build Phase
FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /app

# Copy Gradle wrapper and dependency definition files
COPY gradle gradle
COPY gradlew build.gradle settings.gradle ./
RUN ./gradlew dependencies --no-daemon

# Copy source code and build runnable JAR
COPY src src
RUN ./gradlew bootJar --no-daemon -x test

# Stage 2: Production Runtime Phase
FROM eclipse-temurin:21-jre-alpine AS runner
WORKDIR /app

# Create non-root user for security
RUN addgroup -S boothevent && adduser -S boothevent -G boothevent
USER boothevent:boothevent

# Copy compiled JAR from builder stage
COPY --from=builder /app/build/libs/*.jar app.jar

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=3s --retries=3 \
  CMD wget --quiet --tries=1 --spider http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["java", "-jar", "-Dspring.profiles.active=prod", "app.jar"]
```

### 4.2 `docker-compose.yml`

```yaml
services:
  mysql:
    image: mysql:8.4
    container_name: event-mysql
    restart: unless-stopped
    environment:
      MYSQL_ROOT_PASSWORD: ${MYSQL_ROOT_PASSWORD}
      MYSQL_DATABASE: ${MYSQL_DATABASE}
      MYSQL_USER: ${MYSQL_USER}
      MYSQL_PASSWORD: ${MYSQL_PASSWORD}
      TZ: Asia/Bangkok
    ports:
      - "3306:3306"
    volumes:
      - mysql_data:/var/lib/mysql
    command: --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci
    healthcheck:
      test: ["CMD", "mysqladmin", "ping", "-h", "localhost", "-u", "root", "-p${MYSQL_ROOT_PASSWORD}"]
      interval: 10s
      timeout: 5s
      retries: 10
      start_period: 30s
    networks:
      - event-net

  minio:
    image: cgr.dev/chainguard/minio:latest
    container_name: event-minio
    restart: unless-stopped
    command: server /data --console-address ":9001"
    environment:
      MINIO_ROOT_USER: ${MINIO_ROOT_USER}
      MINIO_ROOT_PASSWORD: ${MINIO_ROOT_PASSWORD}
    ports:
      - "9000:9000"   # S3 API
      - "9001:9001"   # Web Console
    volumes:
      - minio_data:/data
    networks:
      - event-net

  backend:
    build:
      context: .
      dockerfile: Dockerfile
    container_name: event-backend
    restart: unless-stopped
    depends_on:
      mysql:
        condition: service_healthy
      minio:
        condition: service_started
    environment:
      SPRING_DATASOURCE_URL: jdbc:mysql://mysql:3306/${MYSQL_DATABASE}?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Bangkok
      SPRING_DATASOURCE_USERNAME: ${MYSQL_USER}
      SPRING_DATASOURCE_PASSWORD: ${MYSQL_PASSWORD}
      MINIO_ENDPOINT: http://minio:9000
      MINIO_ACCESS_KEY: ${MINIO_ROOT_USER}
      MINIO_SECRET_KEY: ${MINIO_ROOT_PASSWORD}
      MINIO_BUCKET: ${MINIO_BUCKET}
      SPRING_SECURITY_USER_NAME: ${SECURITY_USER_NAME}
      SPRING_SECURITY_USER_PASSWORD: ${SECURITY_USER_PASSWORD}
    ports:
      - "8080:8080"
    networks:
      - event-net

volumes:
  mysql_data:
  minio_data:

networks:
  event-net:
    driver: bridge

```

---

## 5. Critical Domain & Concurrency Rules (Agent Guardrails)

Agent ต้องปฏิบัติตามกฎทางธุรกิจและ Concurrency ต่อไปนี้อย่างเคร่งครัดเมื่อเขียน Service Layer:

1. **Booth Locking & Concurrency (`booths`)**:
   * เมื่อ Organizer กดอนุมัติใบสมัครและระบุ `assigned_booth_id` ต้องใช้ Database Lock (`@Lock(LockModeType.PESSIMISTIC_WRITE)`) บนเรคคอร์ด `booths` เพื่อตรวจสอบว่า `status == AVAILABLE` และเปลี่ยนเป็น `RESERVED` แบบ Atomic ป้องกันการจ่ายบูทซ้ำซ้อน
2. **Financial & Policy Snapshots (`events` & `applications`)**:
   * ล็อก `events.commission_rate` จาก `platform_configs` (`default_commission_rate`) ทันทีที่สร้างงาน และห้ามแก้ไข `refund_policy_preset` เมื่อมีใบสมัครเกิดขึ้นแล้ว
   * ล็อกราคาบูท (`booth_price_snapshot`), บริการเสริม (`application_addons.unit_price_snapshot`) และยอดรวม (`total_amount_snapshot`) ณ ตอนส่ง/อนุมัติใบสมัคร
   * หากอนุมัติใบสมัครเลยกำหนด `events.balance_due_at` ระบบต้องสลับ `payment_mode` เป็น `FULL_100` อัตโนมัติ
3. **Refund Calculation & Locking (`applications`)**:
   * คำนวณและล็อก `locked_refund_percent` และ `locked_refund_amount` ณ วินาทีที่กดยกเลิก (`cancelled_at`) ตาม `refund_policy_preset` (`FLEXIBLE`, `STANDARD`, `NO_REFUND`) หรือคืน `100%` หากงานถูกยกเลิกโดยผู้จัด (`events.status == CANCELLED`)
   * Role `FINANCE` อนุมัติการคืนเงินได้ตามยอด `locked_refund_amount` เท่านั้น ห้ามคำนวณใหม่
4. **Payment Idempotency & Webhook (`payments`)**:
   * บังคับตรวจ `idempotency_key` ทุกครั้งที่สร้างรายการชำระเงิน และจัดเก็บ `raw_webhook_payload` ลงคอลัมน์ `jsonb` พร้อมตรวจสอบ `gateway_ref` แบบ Idempotent เพื่อป้องกัน Webhook ยิงซ้ำ
5. **Scheduled Expiration Jobs (`@Scheduled`)**:
   * **QR Expiration**: ปรับสถานะ `payments` จาก `PENDING` เป็น `EXPIRED` เมื่อเลย `expires_at`
   * **Deposit / Balance Expiration**: ปรับใบสมัครที่ไม่ชำระตามกำหนด (`deposit_deadline_at` หรือ `balance_due_at`) เป็น `DEPOSIT_EXPIRED` หรือ `BALANCE_EXPIRED` พร้อมคืนสถานะบูทกลับเป็น `AVAILABLE` และคืนสต็อก `event_addons`
6. **Offline Check-in Sync (`booth_checkins`)**:
   * Endpoint `POST /events/{id}/checkin/sync` ต้องบันทึก `scanned_at` ตามเวลาจริงจากเครื่องที่สแกน ตั้งค่า `is_offline_sync = true` และจัดการกรณี `application_id` ซ้ำ (Unique Constraint) แบบ Idempotent โดยไม่ทำให้ Batch ทั้งชุดล้มเหลว

---

## 6. PostgreSQL Schema Definition (Source of Truth for `V1__init_schema.sql`)

```dbml
// Booth Event Management System v3 — Full Database Schema (DBML)

Project booth_event_system {
  database_type: 'PostgreSQL'
  Note: 'ระบบจัดงานแบบออกบูท — ครอบคลุมการสร้างงาน, สมัครบูท, มัดจำ/ชำระเงิน, ยกเลิก/คืนเงิน, เช็คอิน และปิดงาน'
}

// ==========================================
// 1. ENUMS (สถานะและค่าคงที่ทั้งหมดในระบบ)
// ==========================================

Enum user_role {
  ADMIN     [note: 'แอดมินแพลตฟอร์ม (อนุมัติงาน)']
  ORGANIZER [note: 'ผู้จัดงาน']
  VENDOR    [note: 'แม่ค้า / ร้านค้า']
  FINANCE   [note: 'ฝ่ายการเงิน (อนุมัติคืนเงิน)']
}

Enum event_status {
  DRAFT                [note: 'ร่าง (กำลังตั้งค่า)']
  PENDING_APPROVAL     [note: 'รออนุมัติจากแอดมิน']
  REJECTED             [note: 'ไม่อนุมัติ (ส่งกลับแก้ไข)']
  APPROVED             [note: 'อนุมัติแล้ว (รอผู้จัดกดเผยแพร่)']
  OPEN_FOR_APPLICATION [note: 'เผยแพร่และเปิดรับสมัคร']
  CLOSED               [note: 'ปิดงานแล้ว (สรุปรายได้)']
  CANCELLED            [note: 'ผู้จัดยกเลิกงาน (คืนเงินแม่ค้า 100% ทุกกรณี)']
}

Enum refund_policy_preset {
  FLEXIBLE  [note: 'ยืดหยุ่น: >=7 วัน คืน 100%, 3-6 วัน คืน 50%, <3 วัน คืน 0%']
  STANDARD  [note: 'มาตรฐาน (ค่าเริ่มต้น): >=14 วัน คืน 100%, 7-13 วัน คืน 50%, <7 วัน คืน 0%']
  NO_REFUND [note: 'ไม่คืนเงิน: คืน 0% ทุกช่วงเวลา']
}

Enum booth_status {
  AVAILABLE [note: 'ว่าง']
  RESERVED  [note: 'ถูกกันไว้ (ผู้จัดอนุมัติร้าน รอมัดจำ)']
  CONFIRMED [note: 'ยืนยันสิทธิ์ (มัดจำสำเร็จ)']
  OCCUPIED  [note: 'มีร้านแล้ว (ชำระครบ)']
  CLOSED    [note: 'ปิดไม่ให้จอง (ผู้จัดปิดบูท)']
}

Enum application_status {
  DRAFT                    [note: 'ร่าง']
  SUBMITTED                [note: 'ส่งแล้ว']
  UNDER_REVIEW             [note: 'กำลังพิจารณา']
  APPROVED_PENDING_DEPOSIT [note: 'อนุมัติรอมัดจำ / รอชำระเงิน']
  WAITLISTED               [note: 'รายชื่อสำรอง']
  REJECTED                 [note: 'ไม่อนุมัติ (จบใบสมัคร ต้องสมัครใหม่)']
  DEPOSIT_PAID             [note: 'มัดจำแล้ว']
  FULLY_PAID               [note: 'ชำระครบ (ออก QR เช็คอินแล้ว)']
  DEPOSIT_EXPIRED          [note: 'หมดเวลามัดจำ (บูทหลุด)']
  BALANCE_EXPIRED          [note: 'หมดเวลาชำระครบ (บูทหลุด)']
  CANCELLED                [note: 'ยกเลิก (รอดำเนินการคืนเงิน)']
  REFUNDED                 [note: 'คืนเงินแล้ว']
  CANCELLED_NO_REFUND      [note: 'จบโดยไม่คืน (ตาม Preset ไม่คืนเงิน)']
}

Enum payment_collection_mode {
  FULL_100            [note: 'เก็บเต็ม 100% รอบเดียว']
  DEPOSIT_AND_BALANCE [note: 'เก็บมัดจำ + ส่วนที่เหลือ']
}

Enum payment_type {
  FULL    [note: 'ชำระเต็มจำนวน 100%']
  DEPOSIT [note: 'ชำระเงินมัดจำ']
  BALANCE [note: 'ชำระส่วนที่เหลือ']
}

Enum payment_status {
  PENDING [note: 'รอชำระ (สร้าง PromptPay QR แล้ว)']
  PAID    [note: 'ชำระสำเร็จ (Webhook ยืนยันแล้ว)']
  EXPIRED [note: 'หมดเวลาชำระ']
  FAILED  [note: 'ชำระไม่สำเร็จ']
}

// ==========================================
// 2. USERS & VENDORS (ผู้ใช้งานและโปรไฟล์ร้านค้า)
// ==========================================

Table platform_configs {
  key         varchar(50)  [pk, note: 'เช่น default_commission_rate']
  value       varchar(100) [not null, note: 'เช่น 3.50 (ค่าธรรมเนียมแพลตฟอร์ม 3-5%)']
  description text
  updated_at  timestamptz  [not null, default: `now()`]
}

Table users {
  id            uuid         [pk, default: `gen_random_uuid()`]
  email         varchar(150) [unique, not null]
  password_hash text         [not null]
  display_name  varchar(100) [not null]
  phone         varchar(20)
  role          user_role    [not null]
  is_active     boolean      [not null, default: true]
  created_at    timestamptz  [not null, default: `now()`]
  updated_at    timestamptz  [not null, default: `now()`]
}

Table vendor_profiles {
  id               uuid         [pk, default: `gen_random_uuid()`]
  user_id          uuid         [unique, not null, ref: > users.id]
  shop_name        varchar(150) [not null, note: 'ชื่อร้านค้า']
  category         varchar(80)  [not null, note: 'หมวดหมู่สินค้า/อาหาร เช่น เครื่องดื่ม, ของคาว']
  menu_description text         [note: 'รายละเอียดเมนู / สินค้าที่ขาย']
  tax_or_reg_no    varchar(50)  [note: 'เลขทะเบียนพาณิชย์ / บัตรประชาชน']
  contact_phone    varchar(20)  [not null]
  created_at       timestamptz  [not null, default: `now()`]
  updated_at       timestamptz  [not null, default: `now()`]

  indexes {
    category
  }
}

Table vendor_documents {
  id          uuid         [pk, default: `gen_random_uuid()`]
  vendor_id   uuid         [not null, ref: > vendor_profiles.id]
  doc_type    varchar(50)  [not null, note: 'SHOP_PHOTO, MENU, ID_CARD, BUSINESS_REG']
  file_url    text         [not null, note: 'URL จาก POST /uploads/presign']
  uploaded_at timestamptz  [not null, default: `now()`]

  indexes {
    vendor_id
  }
}

// ==========================================
// 3. EVENTS, ZONES, BOOTHS & ADD-ONS (ส่วนที่ 1: สร้างงาน)
// ==========================================

Table events {
  id                      uuid                 [pk, default: `gen_random_uuid()`]
  organizer_id            uuid                 [not null, ref: > users.id]
  slug                    varchar(120)         [unique, not null, note: 'ใช้กับผังสาธารณะ /public/events/{slug}/booths']
  title                   varchar(200)         [not null]
  description             text
  location                varchar(255)         [not null]
  start_date              date                 [not null, note: 'วันเริ่มงาน (งาน 3-5 วัน)']
  end_date                date                 [not null, note: 'วันจบงาน']

  // กติการับสมัคร
  application_start_at    timestamptz          [not null]
  application_end_at      timestamptz          [not null]
  required_documents_note text                 [note: 'รายการเอกสารที่ผู้จัดกำหนดให้แม่ค้าแนบ']
  max_booths_per_vendor   smallint             [not null, default: 1, note: 'เพดานบูทต่อร้าน (ค่าเริ่มต้น 1)']

  // กติกาการเงินและคืนเงิน
  deposit_percent         smallint             [not null, default: 50, note: 'สัดส่วนมัดจำ: 30, 50 (ค่าเริ่มต้น), หรือ 100']
  balance_due_at          timestamptz          [note: 'วันครบกำหนดจ่ายส่วนที่เหลือ (null เมื่อเก็บเต็ม 100%)']
  refund_policy_preset    refund_policy_preset [not null, default: 'STANDARD', note: 'ห้ามแก้หลังมีใบสมัครแล้ว']
  commission_rate         numeric(5,2)         [not null, note: 'อัตรา Commission แพลตฟอร์ม 3-5% ล็อกตาม Config ตอนสร้างงาน']

  // สถานะและการตรวจสอบ
  status                  event_status         [not null, default: 'DRAFT']
  reviewed_by             uuid                 [ref: > users.id, note: 'แอดมินที่อนุมัติ/ปฏิเสธ']
  reviewed_at             timestamptz
  reject_reason           text                 [note: 'เหตุผลเมื่อแอดมินปฏิเสธ']
  published_at            timestamptz
  closed_at               timestamptz
  cancelled_at            timestamptz

  created_at              timestamptz          [not null, default: `now()`]
  updated_at              timestamptz          [not null, default: `now()`]

  indexes {
    status
    (start_date, end_date)
  }
}

Table event_category_quotas {
  id          uuid        [pk, default: `gen_random_uuid()`]
  event_id    uuid        [not null, ref: > events.id]
  category    varchar(80) [not null, note: 'หมวดอาหาร/สินค้า']
  quota_limit smallint    [not null, note: 'โควตาแนะนำ (ระบบเตือนตอนอนุมัติ แต่ไม่บล็อก)']

  indexes {
    (event_id, category) [unique]
  }
}

Table zones {
  id          uuid         [pk, default: `gen_random_uuid()`]
  event_id    uuid         [not null, ref: > events.id]
  name        varchar(100) [not null, note: 'เช่น โซน A อาหาร, โซน B เครื่องดื่ม']
  description text
  sort_order  smallint     [not null, default: 0]
  created_at  timestamptz  [not null, default: `now()`]

  indexes {
    event_id
  }
}

Table booths {
  id         uuid          [pk, default: `gen_random_uuid()`]
  event_id   uuid          [not null, ref: > events.id]
  zone_id    uuid          [not null, ref: > zones.id]
  code       varchar(30)   [not null, note: 'เลขบูท เช่น A-01']
  size       varchar(50)   [not null, note: 'ขนาดบูท เช่น 2x2 ม.']
  price      numeric(10,2) [not null, note: 'ราคาเหมาตลอดรอบงาน']
  status     booth_status  [not null, default: 'AVAILABLE']
  created_at timestamptz   [not null, default: `now()`]
  updated_at timestamptz   [not null, default: `now()`]

  indexes {
    (event_id, code) [unique]
    (event_id, status)
  }
}

Table event_addons {
  id          uuid          [pk, default: `gen_random_uuid()`]
  event_id    uuid          [not null, ref: > events.id]
  name        varchar(120)  [not null, note: 'เช่น ปลั๊กไฟเพิ่ม, โต๊ะเสริม']
  description text
  price       numeric(10,2) [not null, default: 0, note: 'ตั้งราคาเองได้ 0 บาทได้']
  total_stock integer       [not null, note: 'สต็อกทั้งหมดสำหรับคุมจำนวน']
  is_active   boolean       [not null, default: true]
  created_at  timestamptz   [not null, default: `now()`]

  indexes {
    event_id
  }
}

// ==========================================
// 4. APPLICATIONS & ADD-ON SNAPSHOTS (ส่วนที่ 2: สมัครและคัดเลือก)
// ==========================================

Table applications {
  id                      uuid                    [pk, default: `gen_random_uuid()`]
  application_no          varchar(30)             [unique, not null, note: 'เลขที่ใบสมัคร เช่น APP-2612-0001']
  event_id                uuid                    [not null, ref: > events.id]
  vendor_id               uuid                    [not null, ref: > vendor_profiles.id, note: '1 ใบสมัคร = 1 บูท']
  preferred_zone_id       uuid                    [not null, ref: > zones.id, note: 'โซนที่แม่ค้าเลือกตอนสมัคร']
  assigned_booth_id       uuid                    [ref: > booths.id, note: 'บูทที่ผู้จัดเลือกให้ตอนกดอนุมัติ']
  status                  application_status      [not null, default: 'DRAFT']
  note_from_vendor        text

  // Snapshot ราคาและเงื่อนไขการเงิน (ล็อกตอนส่งใบสมัคร/อนุมัติ ไม่เปลี่ยนตามราคาหน้างานทีหลัง)
  booth_price_snapshot    numeric(10,2)           [not null, note: 'ราคาบูทที่ล็อกไว้']
  addons_total_snapshot   numeric(10,2)           [not null, default: 0, note: 'ยอดรวมบริการเสริมที่ล็อกไว้']
  total_amount_snapshot   numeric(10,2)           [not null, note: 'ยอดสุทธิรวมทั้งหมด (บูท + บริการเสริม)']
  payment_mode            payment_collection_mode [not null, note: 'ตัดเป็น FULL_100 อัตโนมัติถ้าอนุมัติเลย balance_due_at']
  deposit_percent_applied smallint                [not null, note: 'สัดส่วนมัดจำที่ใช้จริง (30, 50 หรือ 100)']
  deposit_amount          numeric(10,2)           [not null, note: 'ยอดที่ต้องจ่ายรอบแรก (มัดจำ หรือ เต็ม 100%)']
  balance_amount          numeric(10,2)           [not null, default: 0, note: 'ยอดส่วนที่เหลือ']
  deposit_deadline_at     timestamptz             [note: 'กำหนดเวลาโอนมัดจำหลังได้รับอนุมัติ']

  // การพิจารณาของแอดมิน/ผู้จัด
  submitted_at            timestamptz
  reviewed_by             uuid                    [ref: > users.id]
  reviewed_at             timestamptz
  reject_reason           text                    [note: 'เหตุผลเมื่อผู้จัดปฏิเสธ']

  // เช็คอินวันงาน
  checkin_qr_token        varchar(64)             [unique, note: 'ออกเมื่อสถานะเป็น FULLY_PAID ใช้แสดงหน้าประตู']

  // การยกเลิกและล็อกยอดคืนเงิน (ล็อก ณ วินาทีที่กดยกเลิก)
  cancelled_at            timestamptz
  cancel_reason           text
  locked_refund_percent   smallint                [note: 'เปอร์เซ็นต์คืนเงินที่คำนวณ ณ วินาทีกดยกเลิก (100, 50, 0)']
  locked_refund_amount    numeric(10,2)           [note: 'ยอดคืนเงินที่ล็อกไว้ (Finance อนุมัติตามยอดนี้เท่านั้น)']
  refund_approved_by      uuid                    [ref: > users.id, note: 'FINANCE ผู้กดอนุมัติคืนเงิน']
  refund_approved_at      timestamptz

  created_at              timestamptz             [not null, default: `now()`]
  updated_at              timestamptz             [not null, default: `now()`]

  indexes {
    (event_id, vendor_id)
    (event_id, status)
    assigned_booth_id
  }
}

Table application_addons {
  id                  uuid          [pk, default: `gen_random_uuid()`]
  application_id      uuid          [not null, ref: > applications.id]
  addon_id            uuid          [not null, ref: > event_addons.id]
  quantity            smallint      [not null, default: 1]
  unit_price_snapshot numeric(10,2) [not null, note: 'ล็อกราคาบริการเสริมตอนแม่ค้ากดส่งใบสมัคร']
  subtotal            numeric(10,2) [not null, note: 'quantity * unit_price_snapshot']

  indexes {
    (application_id, addon_id) [unique]
  }
}

// ==========================================
// 5. PAYMENTS & CHECK-IN (ส่วนที่ 3: ชำระเงินและเช็คอินวันงาน)
// ==========================================

Table payments {
  id                   uuid           [pk, default: `gen_random_uuid()`]
  application_id       uuid           [not null, ref: > applications.id]
  idempotency_key      varchar(100)   [unique, not null, note: 'ป้องกันการกดสร้างรายการชำระซ้ำจาก Header']
  payment_type         payment_type   [not null, note: 'FULL, DEPOSIT, BALANCE']
  amount               numeric(10,2)  [not null]
  status               payment_status [not null, default: 'PENDING']
  promptpay_qr_payload text           [note: 'ข้อมูลสำหรับสร้าง PromptPay QR']
  expires_at           timestamptz    [not null, note: 'เวลานับถอยหลังของ QR']
  paid_at              timestamptz    [note: 'เวลาที่ Webhook แจ้งชำระสำเร็จ']
  gateway_ref          varchar(100)   [unique, note: 'เลขอ้างอิงจาก Payment Gateway']
  raw_webhook_payload  jsonb          [note: 'เก็บ payload ดิบจาก POST /webhooks/payments ไว้ตรวจสอบ']
  created_at           timestamptz    [not null, default: `now()`]
  updated_at           timestamptz    [not null, default: `now()`]

  indexes {
    application_id
    status
  }
}

Table booth_checkins {
  id              uuid        [pk, default: `gen_random_uuid()`]
  event_id        uuid        [not null, ref: > events.id]
  application_id  uuid        [unique, not null, ref: > applications.id, note: '1 ใบสมัครเช็คอินได้ 1 ครั้ง (ป้องกันสแกนซ้ำ)']
  booth_id        uuid        [not null, ref: > booths.id]
  scanned_by      uuid        [not null, ref: > users.id, note: 'ผู้จัดงานที่สแกน QR']
  scanned_at      timestamptz [not null, note: 'เวลาที่สแกนจริงบนเครื่อง (รองรับโหมดออฟไลน์)']
  synced_at       timestamptz [not null, default: `now()`, note: 'เวลาที่ซิงค์ขึ้นเซิร์ฟเวอร์']
  is_offline_sync boolean     [not null, default: false, note: 'true หากมาจาก POST /events/{id}/checkin/sync']

  indexes {
    event_id
    booth_id
  }
}
```

---

## 7. Commands Reference for Developers / Agents

### Run with Docker Compose
```bash
# Start Database, MinIO & Backend Services
docker-compose up -d --build

# View Backend Container Logs
docker-compose logs -f backend

# Stop All Services & Remove Volumes
docker-compose down -v
```