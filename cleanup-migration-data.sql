-- ============================================================================
-- CLEANUP SCRIPT: Remove stale/failed migration data
-- Run this in your PostgreSQL client (pgAdmin, DBeaver, psql, etc.)
-- Database: famrecondb
-- ============================================================================

-- 1. Show current state before cleanup
SELECT '=== CURRENT RAG PROFILES ===' as info;
SELECT id, name, build_status, vector_table, is_active, created_at 
FROM kb_rag_profile 
ORDER BY created_at DESC;

SELECT '=== VECTOR STORE TABLES ===' as info;
SELECT table_name 
FROM information_schema.tables 
WHERE table_schema = 'public' 
  AND table_name LIKE 'vector_store%' 
ORDER BY table_name;

SELECT '=== CHUNK REGISTRY COUNTS ===' as info;
SELECT embedding_model, embedding_dim, COUNT(*) as chunk_count 
FROM kb_chunk_registry 
GROUP BY embedding_model, embedding_dim;

-- ============================================================================
-- 2. CLEANUP OPERATIONS (uncomment to execute)
-- ============================================================================

-- 2a. Reset any BUILDING/FAILED profiles back to PENDING
-- UPDATE kb_rag_profile 
-- SET build_status = 'PENDING', 
--     build_message = 'Reset after failed migration',
--     is_active = false
-- WHERE build_status IN ('BUILDING', 'FAILED');

-- 2b. Drop orphaned migration vector tables (tables not referenced by any profile)
-- Run this query first to see what would be dropped:
SELECT 'Orphaned tables to drop:' as info;
SELECT table_name 
FROM information_schema.tables t
WHERE t.table_schema = 'public' 
  AND t.table_name LIKE 'vector_store_%'
  AND t.table_name != 'vector_store'
  AND NOT EXISTS (
    SELECT 1 FROM kb_rag_profile p WHERE p.vector_table = t.table_name
  );

-- Then drop them (uncomment and modify table names):
-- DROP TABLE IF EXISTS vector_store_XXXXXXXX_XXXXX CASCADE;

-- 2c. Clear chunk registry entries for a fresh start (DANGEROUS - removes all chunk tracking)
-- Only do this if you plan to re-ingest everything:
-- TRUNCATE TABLE kb_chunk_registry;

-- 2d. Delete chunk registry entries that reference non-existent documents
-- DELETE FROM kb_chunk_registry 
-- WHERE doc_id NOT IN (SELECT doc_id FROM kb_document_registry);

-- ============================================================================
-- 3. VERIFY CLEANUP
-- ============================================================================
-- After running cleanup, re-run the queries in section 1 to verify state.
