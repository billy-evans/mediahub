-- ============================================================================
-- Reassign ownership of every object in the public schema to the app role.
--
-- Needed when a database was created/restored by another role (e.g. postgres)
-- before MediaHub was configured. This is non-destructive: it only changes
-- ownership and grants, never data or definitions.
--
-- Run as a superuser against the target database:
--   sudo -u postgres psql -d hubdb -v owner=mediahub -f scripts/fix-db-ownership.sql
-- ============================================================================
\set ON_ERROR_STOP on

-- The new owner needs CREATE on the schema before it can own objects in it.
ALTER SCHEMA public OWNER TO :"owner";
GRANT ALL PRIVILEGES ON SCHEMA public TO :"owner";

SELECT format('ALTER TABLE public.%I OWNER TO %I;', c.relname, :'owner')
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public' AND c.relkind IN ('r', 'p')
\gexec

SELECT format('ALTER SEQUENCE public.%I OWNER TO %I;', c.relname, :'owner')
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public' AND c.relkind = 'S'
\gexec

SELECT format('ALTER VIEW public.%I OWNER TO %I;', c.relname, :'owner')
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public' AND c.relkind = 'v'
\gexec

SELECT format('ALTER MATERIALIZED VIEW public.%I OWNER TO %I;', c.relname, :'owner')
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public' AND c.relkind = 'm'
\gexec

-- Large objects (if any) may also belong to the original role.
SELECT format('ALTER LARGE OBJECT %s OWNER TO %I;', oid, :'owner')
FROM pg_largeobject_metadata
\gexec

GRANT ALL PRIVILEGES ON ALL TABLES    IN SCHEMA public TO :"owner";
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO :"owner";
GRANT ALL PRIVILEGES ON ALL FUNCTIONS IN SCHEMA public TO :"owner";
