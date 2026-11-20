-- Test data for tenantA.
-- Every user's password is "password"; each hash has its own salt (BcryptUtil.bcryptHash).
INSERT INTO users (username, roles, email, password, first_name, last_name) VALUES
    ('alice.anderson', 'ROLE_ADMIN', 'alice.anderson@tenant-a.example', '$2a$10$TOcWOsdA9cNxjGiC/C.xS.CWir7KZXCvobhn5OZw91hFHz9qhpNRO', 'Alice', 'Anderson'),
    ('adam.adler',     'ROLE_USER',  'adam.adler@tenant-a.example',     '$2a$10$6bnzLWUbNJhSeQJjv23CLOghkjZNT0IRTWpjs9ro5vqK0zJoRblwy', 'Adam',  'Adler');

INSERT INTO plant (common_name, scientific_name, family, location, height_cm, watering_interval_days, sunlight, toxic_to_pets, planted_on) VALUES
    ('Monstera',    'Monstera deliciosa',     'Araceae',       'Living room', 120,  7, 'PARTIAL_SHADE', TRUE,  '2023-04-12'),
    ('Snake Plant', 'Dracaena trifasciata',   'Asparagaceae',  'Bedroom',      60, 14, 'SHADE',         TRUE,  '2022-11-03'),
    ('Basil',       'Ocimum basilicum',       'Lamiaceae',     'Kitchen',      30,  2, 'FULL_SUN',      FALSE, '2024-05-20'),
    ('Aloe Vera',   'Aloe vera',              'Asphodelaceae', 'Office',       45, 21, 'FULL_SUN',      TRUE,  '2021-08-15'),
    ('Peace Lily',  'Spathiphyllum wallisii', 'Araceae',       'Hallway',      50,  5, 'SHADE',         TRUE,  '2023-01-30');
