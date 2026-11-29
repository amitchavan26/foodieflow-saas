-- Add the missing status column to the admins table
ALTER TABLE admins ADD COLUMN IF NOT EXISTS status VARCHAR(50) DEFAULT 'ACTIVE';