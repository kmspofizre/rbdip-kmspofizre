-- Run only after every application instance reads/writes first_name/last_name.
-- The trigger and legacy column disappear atomically in the Flyway transaction.
SET LOCAL lock_timeout = '5s';
DROP TRIGGER customers_sync_names ON customers;
DROP FUNCTION sync_customer_names();
ALTER TABLE customers DROP COLUMN full_name;
