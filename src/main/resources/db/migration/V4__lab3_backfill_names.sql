-- Backfill uses the same lossless first-space split as the compatibility trigger.
UPDATE customers SET
    first_name = CASE WHEN strpos(full_name, ' ') > 0 AND strpos(full_name, ' ') < length(full_name)
                      THEN substr(full_name, 1, strpos(full_name, ' ') - 1) ELSE full_name END,
    last_name = CASE WHEN strpos(full_name, ' ') > 0 AND strpos(full_name, ' ') < length(full_name)
                     THEN substr(full_name, strpos(full_name, ' ') + 1) ELSE '' END
WHERE first_name IS NULL OR last_name IS NULL;
ALTER TABLE customers ALTER COLUMN first_name SET NOT NULL, ALTER COLUMN last_name SET NOT NULL;
CREATE INDEX customers_identity_idx ON customers(first_name, last_name, address, phone);
