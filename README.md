cat > README.md <<'EOF'
# Payment Service

Payment Service is a Spring Boot microservice responsible for processing and managing payments in the Marketplace application.

It stores payment information in MongoDB, validates JWT access tokens issued by the Auth Service, and publishes payment events to Kafka.

## Tech Stack

- Java 21
- Spring Boot 3.4.0
- Spring Security OAuth2 Resource Server
- MongoDB
- Apache Kafka
- Mongock
- Maven
- Docker

## Architecture

Payment Service is part of the Marketplace microservices architecture.

Main integrations:

- **API Gateway** — external entry point for payment requests.
- **Auth Service** — provides JWT tokens and public keys for token validation.
- **MongoDB** — stores payment records.
- **Kafka** — distributes payment events to other services.

## Configuration

The service supports two configuration profiles:

- `local` — for running the application outside Docker.
- `docker` — for running the application inside Docker Compose.

Configuration is provided through environment variables.

| Variable | Description | Default |
|---|---|---|
| `SERVER_PORT` | Application port | `8083` |
| `MONGODB_HOST` | MongoDB hostname | `mongodb` |
| `MONGODB_PORT` | MongoDB port | `27017` |
| `MONGODB_DATABASE` | MongoDB database | `payment_db` |
| `MONGODB_USERNAME` | MongoDB username | — |
| `MONGODB_PASSWORD` | MongoDB password | — |
| `MONGODB_URI` | MongoDB connection URI for local profile | `mongodb://localhost:27017/payment_db` |
| `KAFKA_BOOTSTRAP_SERVERS` | Kafka bootstrap servers | `kafka:9092` |
| `AUTH_JWKS_URI` | Auth Service JWKS endpoint | `http://auth-service:8082/.well-known/jwks.json` |
| `PAYMENT_EVENTS_TOPIC` | Kafka topic for payment events | `payment-events` |
| `PAYMENT_GATEWAY_BASE_URL` | External payment gateway base URL | `https://www.random.org` |

Sensitive values must be provided through environment variables. Do not commit real credentials or `.env` files.

## Running Locally

### Prerequisites

- Java 21
- MongoDB
- Kafka

### Build

On Linux or macOS:

```bash
./mvnw clean package