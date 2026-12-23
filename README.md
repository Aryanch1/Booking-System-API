# Booking System API

A transactional reservation API for bookable resources — meeting rooms, services,
equipment — built with Java 17 and Spring Boot 3.3. Its core guarantee:
**the same slot can never be double booked**, even when many clients race for it
at the same moment.

Copyright (c) 2026 Aryanmouli Cherupalli. MIT License.

## What it does

- **Resources**: create, update, deactivate and list bookable rooms, services and
  equipment, each with a capacity and an hourly rate.
- **Availability search**: which resources are free for a window (filter by type
  and minimum capacity), and whether one resource is free, naming the bookings
  that conflict when it is not.
- **Bookings**: create a reservation with guest details, validated time window
  (15 minutes to 7 days), capacity check and an automatically computed price.
- **Pricing quotes**: itemised price for any window before booking — billable
  time rounded up to the nearest half hour, 10% weekend surcharge, 8% tax.
- **Lifecycle**: `PENDING -> CONFIRMED -> COMPLETED`, plus cancel from
  `PENDING`/`CONFIRMED`. Cancelling frees the slot immediately.
- **Reschedule**: move a booking to a new window with the same conflict
  protection as creation, repriced for the new window.
- **Seed data**: five demo resources and bookings for tomorrow load on first
  startup, so the API is explorable immediately.

## How double booking is prevented

The naive approach — check for overlaps, then insert — has a race: two
concurrent requests can both see a free slot and both insert. This API closes
the race with a **pessimistic row lock** inside a single transaction:

1. `SELECT ... FOR UPDATE` on the resource row
   (`ResourceRepository.findByIdForUpdate`). Concurrent creates for the same
   resource queue on this lock; different resources lock different rows and
   never block each other.
2. Only after the lock is held, query for overlapping `PENDING`/`CONFIRMED`
   bookings. The previous transaction had to commit (releasing the lock)
   before this one proceeds, so its booking is visible to the check.
3. Insert and commit, releasing the lock for the next waiter.

Exactly one of any set of concurrent overlapping requests succeeds; the rest
receive HTTP 409. Reschedule takes the same lock, so a move cannot race a new
booking into the target slot. Optimistic `@Version` columns additionally
protect single-row updates (cancel/confirm/complete) from lost updates.

Time ranges are **half-open** `[start, end)`: a booking ending at 11:00 and
another starting at 11:00 do not overlap, so back-to-back bookings work.
Overlap is tested as `existing.start < :end AND :start < existing.end`, and
only `PENDING`/`CONFIRMED` bookings hold a slot — cancelled and completed
bookings never block new ones.

This is verified by a concurrency test in which 10 threads race for the same
slot: exactly one booking is created and nine requests are rejected.

## Architecture

```
src/main/java/com/aryanmouli/booking/
  BookingSystemApplication.java   entry point
  config/SeedData.java            demo resources + bookings on startup
  controller/                     REST controllers + one JSON error shape
  dto/                            request/response records (entities stay internal)
  model/                          BookableResource, Booking, status/type enums
  repository/                     Spring Data JPA, incl. the locking + overlap queries
  service/                        BookingService (rules, lifecycle, locking),
                                  ResourceService (catalogue, availability),
                                  PricingService (pure price calculation)
```

Stack: Java 17, Spring Boot 3.3.5 (Web, Data JPA, Validation), Hibernate,
H2 in-memory database. No external services or secrets; swap the datasource
properties for PostgreSQL/MySQL to run it against a real database — the
locking design carries over unchanged.

## Endpoints

| Method | Path | Description |
| --- | --- | --- |
| GET | `/api/resources?type=ROOM&includeInactive=false` | List resources |
| POST | `/api/resources` | Create a resource |
| GET | `/api/resources/{id}` | Get one resource |
| PUT | `/api/resources/{id}` | Update a resource (including active flag) |
| GET | `/api/resources/{id}/availability?start=...&end=...` | Is this resource free? Names conflicts |
| GET | `/api/availability?start=...&end=...&type=ROOM&minCapacity=4` | All resources free for a window |
| POST | `/api/bookings` | Create a booking (201, or 409 on overlap) |
| POST | `/api/bookings/quote` | Itemised price quote + slot availability |
| GET | `/api/bookings?resourceId=&status=&guestEmail=` | List bookings, filtered |
| GET | `/api/bookings/{id}` | Get one booking |
| POST | `/api/bookings/{id}/reschedule` | Move to a new window (409 on conflict) |
| POST | `/api/bookings/{id}/cancel` | Cancel and free the slot |
| POST | `/api/bookings/{id}/confirm` | PENDING -> CONFIRMED |
| POST | `/api/bookings/{id}/complete` | CONFIRMED -> COMPLETED |

Errors share one JSON shape: `status`, `error`, `message`, `fieldErrors`,
`timestamp`. Validation failures are 400 with per-field messages, unknown ids
are 404, and slot conflicts or illegal lifecycle transitions are 409.

## Run it

Requires JDK 17+ and Maven.

```bash
mvn spring-boot:run
# API on http://localhost:8080, seeded with demo data
```

```bash
# What is free tomorrow morning?
curl "http://localhost:8080/api/availability?start=2027-01-04T10:00:00&end=2027-01-04T12:00:00"

# Price quote
curl -X POST http://localhost:8080/api/bookings/quote \
  -H 'Content-Type: application/json' \
  -d '{"resourceId":1,"startTime":"2027-01-04T10:00:00","endTime":"2027-01-04T12:00:00"}'
# {"resourceId":1,"resourceName":"Aurora Meeting Room","available":true,
#  "hourlyRate":40.00,"billableHours":2.0,"baseAmount":80.00,
#  "weekendSurcharge":0.00,"tax":6.40,"total":86.40}

# Book it
curl -X POST http://localhost:8080/api/bookings \
  -H 'Content-Type: application/json' \
  -d '{"resourceId":1,"guestName":"Priya Nair","guestEmail":"priya@example.com",
       "guests":4,"startTime":"2027-01-04T10:00:00","endTime":"2027-01-04T12:00:00"}'
```

## Tests

```bash
mvn test
```

43 tests, all passing:

- **PricingServiceTest** (7) — half-hour rounding, weekend surcharge, tax,
  zero-rate resources, invalid windows.
- **BookingServiceTest** (21) — overlap rejection (partial, contained,
  covering), adjacent bookings allowed, same slot on different resources,
  cancel frees the slot, reschedule success/conflict/within-own-window,
  lifecycle transitions, capacity and inactive-resource rules, availability
  search, filtering.
- **BookingConcurrencyTest** (2) — 10 threads racing for one slot produce
  exactly one booking; concurrent adjacent slots all succeed.
- **BookingControllerTest** (13) — HTTP status codes, JSON shape, validation
  field errors, 404/409 bodies, quote, cancel-and-rebook, reschedule conflict.

Real output from the test run:

```
[INFO] Tests run: 13, Failures: 0, Errors: 0, Skipped: 0 -- in com.aryanmouli.booking.controller.BookingControllerTest
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.aryanmouli.booking.service.BookingConcurrencyTest
[INFO] Tests run: 21, Failures: 0, Errors: 0, Skipped: 0 -- in com.aryanmouli.booking.service.BookingServiceTest
[INFO] Tests run: 7, Failures: 0, Errors: 0, Skipped: 0 -- in com.aryanmouli.booking.service.PricingServiceTest
[INFO] Tests run: 43, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

## License

MIT License. Copyright (c) 2026 Aryanmouli Cherupalli. See [LICENSE](LICENSE).
