-- Add the missing email column to the delivery_partners table
ALTER TABLE delivery_partners ADD COLUMN IF NOT EXISTS email VARCHAR(255);