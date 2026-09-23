-- Flyway migration: create users and devices tables

CREATE TABLE IF NOT EXISTS users (
    id uuid PRIMARY KEY,
    firebase_uid varchar(128) NOT NULL UNIQUE,
    username varchar(50) NOT NULL UNIQUE,
    email varchar(255) NOT NULL UNIQUE,
    first_name varchar(100),
    last_name varchar(100),
    phone_number varchar(30),
    created_at timestamp NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS devices (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    device_id varchar(255) NOT NULL UNIQUE,
    device_name varchar(100),
    platform varchar(20) NOT NULL,
    last_login_at timestamp NOT NULL DEFAULT now(),
    created_at timestamp NOT NULL DEFAULT now()
);
