# 05 – Users, plants and passwords

## Entities

- `Plant` (modules/database): 10 attributes incl. id – common/scientific name, family, location,
  height, watering interval, `Sunlight` enum (stored as VARCHAR), toxic to pets, planted on.
- `User`: table `users` (`user` is reserved in PostgreSQL) – username, email, password, first and
  last name. Originally in modules/database, now in `core/` (see file 06).

`modules/database` has a test that loads the real `db/` scripts into H2 (PostgreSQL mode) and lets
Hibernate validate the entity mapping against them.

## Passwords

- Column `password VARCHAR(60)`, holding a bcrypt hash in modular crypt format (`$2a$10$…`).
- Hashes created with `BcryptUtil.bcryptHash(password)`. `BcryptUtil` comes with
  `quarkus-security-jpa` (via `quarkus-elytron-security-common`); the dependency is
  `quarkus-security-jpa`, by choice, not `quarkus-elytron-security-common` directly.
- `User.setPlainPassword(String)` hashes and stores; the field only ever holds the hash.
- Every test user's password is `password`; each has its own hash (random salt). The six hashes were
  generated with `BcryptUtil` and verified with Elytron and with PostgreSQL's `crypt()`.

## Update (2026-11-18, see 07)

`User` is now the interface in `authentication-api` (no password getter); the entity is
`core/JpaUser implements User`. quarkus-security-jpa moved from `database` to `authentication-impl`.
