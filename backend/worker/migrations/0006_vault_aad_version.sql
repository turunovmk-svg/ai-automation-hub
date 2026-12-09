ALTER TABLE user_vaults ADD COLUMN aad_version INTEGER NOT NULL DEFAULT 0 CHECK (aad_version IN (0, 1));
