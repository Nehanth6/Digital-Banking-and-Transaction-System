CREATE TABLE roles (
    id smallint PRIMARY KEY,
    name varchar(16) NOT NULL UNIQUE,
    CONSTRAINT valid_role CHECK (name IN ('CUSTOMER', 'EMPLOYEE', 'ADMIN'))
);

INSERT INTO roles (id, name) VALUES
    (1, 'CUSTOMER'), (2, 'EMPLOYEE'), (3, 'ADMIN');
