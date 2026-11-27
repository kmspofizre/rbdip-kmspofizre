-- Expand: both legacy and new applications may write during deployment.
ALTER TABLE customers ADD COLUMN first_name VARCHAR(255), ADD COLUMN last_name VARCHAR(255);

CREATE FUNCTION sync_customer_names() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.first_name IS NULL
       OR (TG_OP = 'UPDATE' AND NEW.full_name IS DISTINCT FROM OLD.full_name
           AND (NEW.first_name, NEW.last_name) IS NOT DISTINCT FROM (OLD.first_name, OLD.last_name)) THEN
        IF strpos(NEW.full_name, ' ') > 0 AND strpos(NEW.full_name, ' ') < length(NEW.full_name) THEN
            NEW.first_name := substr(NEW.full_name, 1, strpos(NEW.full_name, ' ') - 1);
            NEW.last_name := substr(NEW.full_name, strpos(NEW.full_name, ' ') + 1);
        ELSE
            NEW.first_name := NEW.full_name;
            NEW.last_name := '';
        END IF;
    ELSE
        NEW.full_name := CASE WHEN coalesce(NEW.last_name, '') = '' THEN NEW.first_name
                             ELSE NEW.first_name || ' ' || NEW.last_name END;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER customers_sync_names BEFORE INSERT OR UPDATE ON customers
FOR EACH ROW EXECUTE FUNCTION sync_customer_names();
