# BookMySeat

A high-concurrency movie ticket booking backend built with **Spring Boot 4.2**, **Java 21 Virtual Threads**, **Spring `JdbcTemplate`**, **Flyway**, and **PostgreSQL 16**.

Instead of using JPA/Hibernate or heavy catalog CRUD, this project focuses directly on **SQL-first persistence**, **thread safety**, **deadlock prevention**, **two-layer seat locking**, and **timed reservation expiration**.

---

## Architecture & Concurrency Design

### 1. Java 21 Virtual Threads
`spring.threads.virtual.enabled=true` runs incoming Tomcat HTTP requests and scheduled tasks on lightweight virtual threads.

### 2. Two-Layer Seat Locking (In-Memory + Database)
1. **In-Memory Striped Locks (`SeatLockManager`)**
   - Uses a fixed array of `4096` non-fair `ReentrantLock`s (constant memory—avoids unbounded `ConcurrentHashMap` growth and eviction races, and avoids Java 21 carrier-thread pinning from `synchronized`).
   - Maps each `(showId, seatNumber)` key to a stripe via `Math.floorMod(key.hashCode(), 4096)`.
   - Deduplicates and sorts **stripe indices** ascending before acquiring locks with `tryLock(150ms)`—preventing JVM deadlocks and rejecting hot-seat bursts **before** borrowing a HikariCP DB connection.
2. **PostgreSQL Pessimistic Row Locking (`SELECT ... FOR UPDATE NOWAIT`)**
   - Executed inside a short `TransactionTemplate` block *after* acquiring in-memory locks.
   - Locks all selected `show_seats` rows atomically in **ascending `id` order** to prevent database deadlocks, and fails immediately on lock contention (`NOWAIT`) instead of holding DB connections idle.

### 3. All-or-Nothing Multi-Seat Reservation
If a user requests `["A1", "A2"]` and `"A2"` is already taken or locked, the entire transaction rolls back—no partial locks occur.

### 4. Timed Seat Hold (Lease) — No Long-Running DB Transactions
PostgreSQL row locks are held only for milliseconds and released on commit. The 5-minute checkout window lives in `bookings.expires_at` and `show_seats.lock_expires_at`:
- **Lazy expiration:** Read and lock queries treat `status = 'LOCKED' AND lock_expires_at < NOW()` as immediately reclaimable.
- **Active expiration sweeper (`BookingExpirationScheduler`):** Runs every `5000 ms` (`@Scheduled` + `FOR UPDATE SKIP LOCKED`), marking abandoned `PENDING` bookings `EXPIRED` and releasing their `LOCKED` seats without blocking active confirmations. Survives server restarts because expiry timestamps live in PostgreSQL.

### 5. Direct JDBC (`JdbcTemplate` + `NamedParameterJdbcTemplate`)
- Immutable Java `record` models with explicit `RowMapper`s.
- PostgreSQL `INSERT ... RETURNING` for generated IDs.
- `BatchPreparedStatementSetter` for bulk inserts (`show_seats` and `booking_history`).
- `NamedParameterJdbcTemplate` for dynamic `IN (:seatNumbers)` / `IN (:seatIds)` queries.

---

## Tech Stack

- **Java 21** (Virtual Threads, Records)
- **Spring Boot 4.2.0** (Web MVC, JDBC, Validation, Scheduling)
- **PostgreSQL 16**
- **Flyway** (SQL schema & index migrations)
- **Lombok**
- **Maven** & **Docker Compose**

---

## Project Structure (Modular Monolith)

```text
src/main/
├── resources/
│   ├── application.properties
│   └── db/migration/
│       ├── V1__init.sql
│       └── V2__add_indexes.sql
└── java/com/bms/
    ├── BookMySeatApplication.java
    ├── shared/
    │   ├── exceptions/        # GlobalExceptionHandler, ConflictException, ResourceNotFoundException
    │   └── response/          # ApiResponse<T>
    ├── user/                  # controller, dto, model, repository, service, serviceimpl
    ├── shows/                 # controller, dto, enums, model, repository, service, serviceimpl
    └── booking/
        ├── controller/        # BookingController
        ├── dto/               # BookSeatsRequest, BookingSeatsResponse, TicketBillResponse
        ├── enums/             # BookingStatus
        ├── lock/              # SeatLockManager (striped ReentrantLock)
        ├── model/             # Booking, BookingHistory
        ├── repository/        # BookingRepository, BookingHistoryRepository
        ├── scheduler/         # BookingExpirationScheduler (FOR UPDATE SKIP LOCKED)
        ├── service/           # BookingService
        └── serviceimpl/       # BookingServiceImpl
```

---

## Database Schema

Managed by Flyway migrations (`V1__init.sql` + `V2__add_indexes.sql`):

| Table | Purpose | Key Columns & Constraints |
| :--- | :--- | :--- |
| **`users`** | Registered customers | `id` (PK), `email` (UNIQUE), `full_name` |
| **`shows`** | Screenings (denormalized catalog) | `id` (PK), `movie_name`, `theatre_name`, `city`, `screen_name`, `start_time`, `end_time` |
| **`bookings`** | Checkout order & timer | `id` (PK), `user_id` (FK), `shows_id` (FK), `total_amount`, `status`, `expires_at`, `created_at`, `updated_at` |
| **`show_seats`** | Lockable per-show seat inventory | `id` (PK), `shows_id` (FK), `seat_number`, `category`, `price`, `status`, `locked_by` (FK), `lock_expires_at`, `UNIQUE (shows_id, seat_number)` |
| **`booking_history`** | Permanent seat & price snapshot | `(booking_id, show_seat_id)` (PK), `price` |

### Indexes (`V2__add_indexes.sql`)
- `idx_bookings_pending_expires` — partial index on `bookings (expires_at) WHERE status = 'PENDING'` for fast expiration sweeps.
- `idx_bookings_user_id`, `idx_bookings_shows_id` — foreign-key lookup indexes on `bookings`.
- `idx_show_seats_locked_by` — partial index on `show_seats (locked_by) WHERE locked_by IS NOT NULL` for confirm/cancel/expiry updates.
- `idx_booking_history_show_seat_id` — reverse lookup / FK index on `booking_history`.

---

## Booking Lifecycle

```text
AVAILABLE ──(POST /hold)──▶ LOCKED (PENDING booking + expires_at)
                                │
             ┌──────────────────┼──────────────────┐
             ▼                  ▼                  ▼
      (POST /confirm)    (POST /cancel)    (Timer expires /
        before expiry                       scheduler cleanup)
             │                  │                  │
             ▼                  ▼                  ▼
          BOOKED            AVAILABLE          AVAILABLE
        (CONFIRMED)        (CANCELLED)          (EXPIRED)
```

---

## API Endpoints

All responses use the `ApiResponse<T>` envelope (`serviceName`, `success`, `type`, `statusCode`, `payload`, `timeStamp`).

### Users (`/api/v1/bms/user`)
| Method | Path | Description |
| :--- | :--- | :--- |
| `POST` | `/api/v1/bms/user/registration` | Register a user (`email`, `fullName`) |

```json
{
  "email": "alex@example.com",
  "fullName": "Alex"
}
```

### Shows (`/api/v2/bms/show`)
| Method | Path | Description |
| :--- | :--- | :--- |
| `POST` | `/api/v2/bms/show/create` | Create a show and batch-insert seat tiers |
| `GET` | `/api/v2/bms/show/showSeats/{showId}` | Fetch seat map with live effective status |

```json
{
  "movieName": "Interstellar",
  "theatreName": "PVR Forum",
  "city": "Bengaluru",
  "screenName": "Screen 1",
  "startTime": "2026-12-25T18:30:00+05:30",
  "endTime": "2026-12-25T21:30:00+05:30",
  "seatTiers": [
    { "rowLabel": "A", "seatCount": 10, "category": "RECLINER", "price": 450.00 },
    { "rowLabel": "B", "seatCount": 10, "category": "REGULAR",  "price": 180.00 }
  ]
}
```

### Bookings (`/api/v3/bms/booking`)
| Method | Path | Description |
| :--- | :--- | :--- |
| `POST` | `/api/v3/bms/booking/hold` | Atomically lock selected seats with a hold timer (`201` or `409`) |
| `POST` | `/api/v3/bms/booking/{bookingId}/confirm` | Confirm a `PENDING` hold before expiry and return itemized `TicketBillResponse` |
| `POST` | `/api/v3/bms/booking/{bookingId}/cancel` | Cancel a `PENDING` booking and release locked seats |
| `GET` | `/api/v3/bms/booking/{bookingId}/bill` | Retrieve itemized ticket bill for a `CONFIRMED` booking |

```json
// POST /api/v3/bms/booking/hold
{
  "userId": 1,
  "showId": 1,
  "seatNumbers": ["A1", "B1"]
}
```

---

## Getting Started

### 1. Environment Variables
Create a `.env` file in the project root (auto-loaded by Spring Boot via `spring.config.import=optional:file:.env[.properties]`):

```properties
DB_URL=jdbc:postgresql://localhost:5438/bookmyseat
DB_USERNAME=postgres
DB_PASSWORD=your_password
DB_DRIVER=org.postgresql.Driver
```

### 2. Start PostgreSQL
```sh
docker compose up -d
```

### 3. Run the Application
```sh
./mvnw spring-boot:run
```
The server starts on `http://localhost:8900`.

### 4. Configuration (`application.properties`)
```properties
server.port=8900
spring.threads.virtual.enabled=true
booking.seat-lock-duration-seconds=300
booking.expiration-check-interval-ms=5000
```

---

## Concurrency Integration Tests

Integration tests boot the real Spring Boot server on a random port against PostgreSQL and use `Executors.newVirtualThreadPerTaskExecutor()` with a two-latch `CountDownLatch` starting gun so requests collide simultaneously.

- **`UserConcurrencyTest`**
  - 50 virtual threads registering distinct emails -> all `201`, 50 DB rows.
  - 20 virtual threads racing for the same email -> `1` winner (`201`), `19` conflicts (`409`).
- **`BookingConcurrencyTest`**
  - Overlapping multi-seat race (`["A1", "A2"]` vs `["A2", "A3"]`) -> `1` winner (`201`), `1` conflict (`409`), zero partial locks.
  - 20 virtual threads racing for the same seats (`["B2", "B1"]`) -> `1` winner (`201`), `19` conflicts (`409`).
  - 10 virtual threads booking disjoint seats in the same show in parallel -> all `201` (20 seats locked).
  - Confirm (`TicketBillResponse`), bill retrieval, and cancel flows.
  - Expired hold rejection on confirm (`409`), `BookingExpirationScheduler` cleanup, and reclaiming expired seats.

```sh
./mvnw test -Dtest=BookingConcurrencyTest
./mvnw test -Dtest=UserConcurrencyTest
./mvnw test
```

> **Note:** Each test method truncates tables in `@BeforeEach` to guarantee a clean, isolated database state.

---

## Key Design Decisions & Trade-offs

- **No Spring Security:** Intentionally omitted so the codebase and concurrency stress tests stay focused on locking and thread safety.
- **Denormalized `shows` metadata:** Keeps catalog fields (`movie_name`, `theatre_name`, `city`, `screen_name`) on `shows` instead of adding separate CRUD tables.
- **`TransactionTemplate` outside `SeatLockManager`:** Acquires in-memory `ReentrantLock`s *before* opening a DB transaction so contending virtual threads never hold HikariCP connections idle.
- **`bookings` + `booking_history`:** Keeps multi-seat checkouts atomic under one `booking_id` and timer while preserving itemized seat & price history after expired or cancelled locks are cleared on `show_seats`.
