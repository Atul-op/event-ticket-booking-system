# Eventora — Event Ticket Booking System

Eventora is a full-stack event discovery and ticket booking
application developed for the Incubyte TDD Kata assessment.

## Features

### User
- Registration and login
- JWT-based authentication
- Upcoming event discovery
- Search by name, venue and category
- Date and price range filters
- Multiple-ticket booking
- Personal booking history
- Booking cancellation

### Administrator
- Create, update and delete events
- Manage ticket prices
- Add available seats
- Role-based access control

## Technology Stack

- Java 21
- Spring Boot
- Spring Security and JWT
- Spring Data JPA
- Spring JDBC
- PostgreSQL
- Flyway
- React, Vite and Tailwind CSS
- JUnit 5, MockMvc and Testcontainers
- Docker Compose

Spring Boot was selected following confirmation from
Incubyte that alternative frameworks were permitted.

## Architecture

React frontend communicates with the Spring Boot REST API.
PostgreSQL provides persistent storage.

Authentication uses Spring Data JPA. Event and booking
operations use Spring JDBC for explicit transactional
queries and database row locking.

## Business Rules

- Event codes must be unique.
- Ticket quantities must be positive whole numbers.
- Bookings cannot exceed available seats.
- Past events cannot be booked.
- Booking prices are preserved at purchase time.
- Only booking owners can cancel their bookings.
- Cancellation is allowed only before the event starts.
- A booking cannot be cancelled twice.
- Cancellation restores seat availability.
- Concurrent seat modifications use database row locks.

Events are soft deleted to preserve historical bookings.
Seat additions are managed through a dedicated endpoint
rather than through the event details update endpoint.

## Prerequisites

- Java 21
- Node.js 22.12 or newer on a supported release line
- Docker and Docker Compose
- Git
- OpenSSL

## Local Setup

Clone the repository and navigate to the project root.

### 1. Environment configuration

```bash
cp .env.example .env

# Replace the empty JWT secret entry with a generated value.
printf '\nJWT_SECRET_BASE64=%s\n' "$(openssl rand -base64 32)" >> .env
```

### 2. Start PostgreSQL

```bash
docker compose up -d --wait
```

### 3. Start the backend

From the repository root:

```bash
set -a
source .env
set +a

cd backend
./mvnw spring-boot:run
```

Backend URL: http://localhost:8080

Health endpoint: http://localhost:8080/actuator/health

### 4. Start the frontend

In another terminal, from the repository root:

```bash
cd frontend
npm install
npm run dev
```

Frontend URL: http://localhost:5173

### 5. Administrator setup

Register an account using the application.

From the repository root:

```bash
docker compose exec postgres psql -U eventora -d eventora
```

Promote the desired account:

```sql
UPDATE users SET role = 'ADMIN'
WHERE email = 'your-admin-email@example.com';
```

Exit PostgreSQL and log in again.

Public registration always assigns the USER role.

## REST API

| Method | Endpoint | Access |
|---|---|---|
| POST | /api/auth/register | Public |
| POST | /api/auth/login | Public |
| GET | /api/events | Authenticated |
| GET | /api/events/search | Authenticated |
| POST | /api/events | Admin |
| PUT | /api/events/{id} | Admin |
| DELETE | /api/events/{id} | Admin |
| POST | /api/events/{id}/book | Authenticated |
| POST | /api/events/{id}/add-seats | Admin |
| GET | /api/bookings/me | Authenticated |
| POST | /api/bookings/{id}/cancel | Booking owner |

Protected endpoints require the Authorization header:

Authorization: Bearer YOUR_JWT

Search parameters:
name, venue, category, startDate, endDate, minPrice, maxPrice.

Dates use ISO-8601 timestamps with timezone offsets.

## Testing

The project follows the Red-Green-Refactor approach,
with incremental commits documenting development.

Start Docker before running tests.

```bash
cd backend
./mvnw clean test
```

Integration tests use isolated PostgreSQL containers.

Frontend checks:

```bash
cd frontend
npm run lint
npm run build
```

Actual automated backend test reports are available in
[docs/test-reports](docs/test-reports).

## Screenshots

### Authentication
![Login](docs/screenshots/login.png)

### Event Discovery

![Event Discovery 1](docs/screenshots/explore1.png)

![Event Discovery 2](docs/screenshots/explore2.png)

### Ticket Booking
![Booking](docs/screenshots/booking.png)

### My Bookings
![My Bookings](docs/screenshots/my-bookings.png)

### Administrator Dashboard
![Admin Dashboard](docs/screenshots/admin.png)

## My AI Usage

### Tools Used

ChatGPT.

### How AI Was Used

I used ChatGPT to assist with:

- Assessment requirements analysis.
- Architecture and development planning.
- Test case identification and test implementation.
- Spring Boot and PostgreSQL configuration.
- Authentication and authorization implementation.
- Event management and transactional booking logic.
- React frontend implementation and styling.
- Debugging development environment issues.
- README and submission preparation.

AI-assisted commits include the required co-author trailer.

### Reflection

AI assistance accelerated development by helping translate
requirements into implementation steps, identify edge cases,
and provide guidance for debugging and testing.

The development process emphasized incremental integration,
running tests and verifying behavior before accepting changes.

Complete AI conversation history is provided in the
[prompts](prompts) directory.

## Limitations

- No payment gateway is integrated.
- Deployment is local.
- Event deletion preserves historical booking records.
- JWTs remain valid until their configured expiration.

## Author

Atul Gupta

Developed as part of the Incubyte Event Ticket Booking
System TDD Kata assessment.