-- Test data for tenantC.
-- Every user's password is "password"; each hash has its own salt (BcryptUtil.bcryptHash).
INSERT INTO users (username, roles, email, password, first_name, last_name) VALUES
    ('carla.clark', 'ROLE_ADMIN', 'carla.clark@tenant-c.example', '$2a$10$WW5nylP96lrh4W7B5r7JdOmW.6wm32dEqXzoQ3BNyRQxPo3h1JE.K', 'Carla', 'Clark'),
    ('chris.cole',  'ROLE_USER',  'chris.cole@tenant-c.example',  '$2a$10$TM7KWIDsYtAKXNpk8j7t1uUVybi4AJ9Y6MXtDLRML1Uc5b8ZMnMDS', 'Chris', 'Cole');

INSERT INTO plant (common_name, scientific_name, family, location, height_cm, watering_interval_days, sunlight, toxic_to_pets, planted_on) VALUES
    ('Lavender', 'Lavandula angustifolia', 'Lamiaceae',   'Garden',       60,  7, 'FULL_SUN',      FALSE, '2022-05-14'),
    ('ZZ Plant', 'Zamioculcas zamiifolia', 'Araceae',     'Office',       70, 20, 'SHADE',         TRUE,  '2021-10-01'),
    ('Pothos',   'Epipremnum aureum',      'Araceae',     'Bookshelf',   200,  8, 'PARTIAL_SHADE', TRUE,  '2023-02-19'),
    ('Tomato',   'Solanum lycopersicum',   'Solanaceae',  'Greenhouse',  110,  1, 'FULL_SUN',      TRUE,  '2024-04-27'),
    ('Calathea', 'Goeppertia orbifolia',   'Marantaceae', 'Living room',  65,  5, 'PARTIAL_SHADE', FALSE, '2023-11-05');
