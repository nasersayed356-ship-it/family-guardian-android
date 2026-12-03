CREATE EXTENSION IF NOT EXISTS pgcrypto;
CREATE TABLE IF NOT EXISTS users(id uuid PRIMARY KEY DEFAULT gen_random_uuid(),email text NOT NULL UNIQUE,password_hash text NOT NULL,created_at timestamptz NOT NULL DEFAULT now());
CREATE TABLE IF NOT EXISTS families(id uuid PRIMARY KEY DEFAULT gen_random_uuid(),owner_user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,name text NOT NULL DEFAULT 'أسرتي',created_at timestamptz NOT NULL DEFAULT now());
CREATE TABLE IF NOT EXISTS pairing_tokens(id uuid PRIMARY KEY DEFAULT gen_random_uuid(),family_id uuid NOT NULL REFERENCES families(id) ON DELETE CASCADE,token_hash text NOT NULL UNIQUE,expires_at timestamptz NOT NULL,consumed_at timestamptz,created_at timestamptz NOT NULL DEFAULT now());
CREATE TABLE IF NOT EXISTS child_devices(id uuid PRIMARY KEY DEFAULT gen_random_uuid(),family_id uuid NOT NULL REFERENCES families(id) ON DELETE CASCADE,device_name text NOT NULL,platform text NOT NULL CHECK(platform='android'),device_key_hash text NOT NULL UNIQUE,paired_at timestamptz NOT NULL DEFAULT now(),last_seen_at timestamptz,revoked_at timestamptz);
CREATE INDEX IF NOT EXISTS child_devices_family_idx ON child_devices(family_id);
