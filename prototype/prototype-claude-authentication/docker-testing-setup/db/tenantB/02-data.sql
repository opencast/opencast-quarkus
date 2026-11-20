-- Test data for tenantB.
-- Every user's password is "password"; each hash has its own salt (BcryptUtil.bcryptHash).
INSERT INTO users (username, roles, email, password, first_name, last_name) VALUES
    ('bob.brown',  'ROLE_ADMIN', 'bob.brown@tenant-b.example',  '$2a$10$IUpzxaKP7WiRpuY08jcLOeu7.D58hRkCQjml5EVkmumAQ0OtHwbjO', 'Bob',   'Brown'),
    ('bella.berg', 'ROLE_USER',  'bella.berg@tenant-b.example', '$2a$10$ezJUtFdUq7rqMrvFmlmny.nY/gFxg6yTllxICGxIoXWu8JfRRdj0a', 'Bella', 'Berg');

INSERT INTO plant (common_name, scientific_name, family, location, height_cm, watering_interval_days, sunlight, toxic_to_pets, planted_on) VALUES
    ('Fiddle Leaf Fig', 'Ficus lyrata',         'Moraceae',         'Living room', 150,  7, 'FULL_SUN',      TRUE,  '2022-03-08'),
    ('Rosemary',        'Salvia rosmarinus',    'Lamiaceae',        'Balcony',      70,  4, 'FULL_SUN',      FALSE, '2024-04-02'),
    ('Spider Plant',    'Chlorophytum comosum', 'Asparagaceae',     'Bathroom',     35,  6, 'PARTIAL_SHADE', FALSE, '2023-09-17'),
    ('Jade Plant',      'Crassula ovata',       'Crassulaceae',     'Windowsill',   40, 18, 'FULL_SUN',      TRUE,  '2020-12-24'),
    ('Boston Fern',     'Nephrolepis exaltata', 'Lomariopsidaceae', 'Bathroom',     55,  3, 'SHADE',         FALSE, '2023-06-11');
