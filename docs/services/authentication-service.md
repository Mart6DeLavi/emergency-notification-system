# authentication-service

## Role

Owns credentials and issues JWTs. It creates the initial account and publishes the registration event that causes the user-data service to create a profile.

## Technology

| Item | Value |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot, Spring Security |
| Port | `8001` |
| Database | PostgreSQL `Sensa_Authentication_Service` |
| Password hashing | BCrypt |
| Token | HMAC-signed JWT (deployed consumers expect HS512) |
| Events | Kafka producer `user.registered` |

## API

| Method | Path | Body / result |
|---|---|---|
| `POST` | `/api/v1/auth/register` | `RegisterRequest` → `AuthResponse` |
| `POST` | `/api/v1/auth/login` | `LoginRequest` → `AuthResponse` |
| `POST` | `/api/v1/auth/validate` | `TokenValidationRequest` → `TokenValidationResponse` |

`AuthResponse`:

```json
{
  "token": "<jwt>",
  "userId": "uuid",
  "email": "user@example.com"
}
```

Registration accepts email, password, first/last name, phone, country, city, street and home number. The password is hashed with BCrypt.

## JWT

Claims include `userId` and `email` (subject), with issued-at and expiry. Other services verify the token with the shared secret and read the `userId` claim.

## Kafka

After registration:

```json
{
  "userId": "uuid",
  "firstName": "Jan",
  "lastName": "Kowalski",
  "email": "jan@example.com",
  "phoneNumber": "+48...",
  "country": "Poland",
  "city": "Opole",
  "street": "Mikolajczyka",
  "homeNumber": "14"
}
```

Topic: `user.registered`. The user-data service consumes it and creates the profile.

## Interactions

- → PostgreSQL: account record.
- → Kafka: `user.registered`.
- ← API gateway: register/login/validate requests.
- No synchronous call to user-data-management-service.

## Notes

- Registration must remain fast; profile creation and geocoding are asynchronous.
- The same JWT secret is used by the other business services (`JWT_USER_SECRET`).
