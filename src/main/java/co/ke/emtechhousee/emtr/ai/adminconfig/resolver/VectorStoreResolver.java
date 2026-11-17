package co.ke.emtechhousee.emtr.ai.adminconfig.resolver;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.provider.ModelFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Builds and caches {@link PgVectorStore} instances dynamically.
 *
 * <p>The migration engine uses this to create new vector tables for different embedding
 * dimensions without restarting the application. Each store is keyed by
 * {@code (tableName, dimension, embeddingModelName)}.
 *
 * <p>Uses Spring AI 1.1.1's {@code PgVectorStore.builder()} API:
 * <pre>
 * PgVectorStore.builder(jdbcTemplate, embeddingModel)
 *     .vectorTableName(tableName)
 *     .dimensions(dimension)
 *     .initializeSchema(true)
 *     .build();
 * </pre>
 *
 * <p>Thread-safe: uses ConcurrentHashMap for caching.
 */
@Service
@Slf4j
public class VectorStoreResolver {

    private final JdbcTemplate jdbcTemplate;
    private final ModelFactory modelFactory;

    /** Cache of built vector stores keyed by (tableName|dimension|modelName) */
    private final Map<String, VectorStore> storeCache = new ConcurrentHashMap<>();

    public VectorStoreResolver(JdbcTemplate jdbcTemplate, ModelFactory modelFactory) {
        this.jdbcTemplate = jdbcTemplate;
        this.modelFactory = modelFactory;
    }

    /**
     * Get or create a PgVectorStore for the given table, dimension, and embedding model.
     *
     * <p>If the table doesn't exist, {@code initializeSchema(true)} will create it with
     * the appropriate vector dimension and an HNSW index.
     *
     * @param tableName       the PostgreSQL table name (e.g., "vector_store_profile_123")
     * @param dimension       the embedding dimension (e.g., 768, 1536, 3072)
     * @param embeddingConfig the embedding model configuration from the registry
     * @return a VectorStore instance for the specified table
     */
    public VectorStore resolve(String tableName, int dimension, AiModelConfig embeddingConfig) {
        String cacheKey = cacheKey(tableName, dimension, embeddingConfig.getName());

        return storeCache.computeIfAbsent(cacheKey, key -> {
            log.info("Building PgVectorStore: table={}, dim={}, model={}",
                    tableName, dimension, embeddingConfig.getName());

            EmbeddingModel embeddingModel = modelFactory.buildEmbeddingModel(embeddingConfig);

            PgVectorStore store = PgVectorStore.builder(jdbcTemplate, embeddingModel)
                    .vectorTableName(tableName)
                    .dimensions(dimension)
                    .initializeSchema(true)
                    .build();

            // Force schema initialization by calling afterPropertiesSet if not already done
            // PgVectorStore creates the table lazily, but we want it now
            ensureTableCreated(tableName, dimension);

            log.info("Created PgVectorStore for table '{}' ({}d)", tableName, dimension);
            return store;
        });
    }

    /**
     * Ensure the vector table exists by creating it directly if needed.
     * This handles cases where PgVectorStore's lazy initialization hasn't triggered yet.
     */
    private void ensureTableCreated(String tableName, int dimension) {
        if (tableExists(tableName)) {
            log.debug("Table '{}' already exists", tableName);
            return;
        }

        log.info("Creating vector table '{}' with dimension {}", tableName, dimension);
        String safeName = sanitizeTableName(tableName);
        
        // Create the table with the same schema PgVectorStore uses
        String createTableSql = String.format("""
            CREATE TABLE IF NOT EXISTS %s (
                id uuid DEFAULT gen_random_uuid() PRIMARY KEY,
                content text,
                metadata json,
                embedding vector(%d)
            )
            """, safeName, dimension);
        
        jdbcTemplate.execute(createTableSql);
        
        // Create HNSW index for fast similarity search
        String createIndexSql = String.format("""
            CREATE INDEX IF NOT EXISTS %s_embedding_idx 
            ON %s USING hnsw (embedding vector_cosine_ops)
            """, safeName, safeName);
        
        try {
            jdbcTemplate.execute(createIndexSql);
            log.info("Created HNSW index on '{}'", tableName);
        } catch (Exception e) {
            log.warn("Could not create HNSW index on '{}': {}", tableName, e.getMessage());
        }
    }

    /**
     * Get or create a PgVectorStore using an already-built embedding model.
     *
     * <p>Useful when the caller has already resolved the embedding model separately.
     *
     * @param tableName      the PostgreSQL table name
     * @param dimension      the embedding dimension
     * @param embeddingModel the pre-built embedding model
     * @param modelName      the model name (for cache keying)
     * @return a VectorStore instance
     */
    public VectorStore resolve(String tableName, int dimension, EmbeddingModel embeddingModel, String modelName) {
        String cacheKey = cacheKey(tableName, dimension, modelName);

        return storeCache.computeIfAbsent(cacheKey, key -> {
            log.info("Building PgVectorStore: table={}, dim={}, model={}",
                    tableName, dimension, modelName);

            PgVectorStore store = PgVectorStore.builder(jdbcTemplate, embeddingModel)
                    .vectorTableName(tableName)
                    .dimensions(dimension)
                    .initializeSchema(true)
                    .build();

            // Force table creation
            ensureTableCreated(tableName, dimension);

            log.info("Created PgVectorStore for table '{}' ({}d)", tableName, dimension);
            return store;
        });
    }

    /**
     * Check if a vector table exists in the database.
     *
     * @param tableName the table name to check
     * @return true if the table exists
     */
    public boolean tableExists(String tableName) {
        try {
            String sql = """
                SELECT EXISTS (
                    SELECT FROM information_schema.tables 
                    WHERE table_schema = 'public' 
                    AND table_name = ?
                )
                """;
            Boolean exists = jdbcTemplate.queryForObject(sql, Boolean.class, tableName);
            return Boolean.TRUE.equals(exists);
        } catch (Exception e) {
            log.warn("Could not check if table '{}' exists: {}", tableName, e.getMessage());
            return false;
        }
    }

    /**
     * Drop a vector table (used after successful migration to clean up old tables).
     *
     * <p><b>Warning:</b> This is a destructive operation. Only call after confirming
     * the new table is serving correctly.
     *
     * @param tableName the table to drop
     */
    public void dropTable(String tableName) {
        // Safety: refuse to drop the default table
        if ("vector_store".equalsIgnoreCase(tableName)) {
            throw new IllegalArgumentException("Cannot drop the default vector_store table");
        }

        log.warn("Dropping vector table: {}", tableName);
        jdbcTemplate.execute("DROP TABLE IF EXISTS " + sanitizeTableName(tableName) + " CASCADE");

        // Remove from cache
        storeCache.entrySet().removeIf(e -> e.getKey().startsWith(tableName + "|"));
    }

    /**
     * Get the row count for a vector table.
     *
     * @param tableName the table name
     * @return row count, or -1 if table doesn't exist
     */
    public long getRowCount(String tableName) {
        if (!tableExists(tableName)) {
            return -1;
        }
        try {
            String sql = "SELECT COUNT(*) FROM " + sanitizeTableName(tableName);
            Long count = jdbcTemplate.queryForObject(sql, Long.class);
            return count != null ? count : 0;
        } catch (Exception e) {
            log.warn("Could not get row count for table '{}': {}", tableName, e.getMessage());
            return -1;
        }
    }

    /**
     * Invalidate a cached vector store (e.g., when dropping a table or changing config).
     */
    public void invalidate(String tableName) {
        storeCache.entrySet().removeIf(e -> e.getKey().startsWith(tableName + "|"));
        log.debug("Invalidated cache for table: {}", tableName);
    }

    /**
     * Clear all cached vector stores.
     */
    public void clearCache() {
        storeCache.clear();
        log.info("Cleared all VectorStore caches");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Helpers
    // ══════════════════════════════════════════════════════════════════════════

    private String cacheKey(String tableName, int dimension, String modelName) {
        return tableName + "|" + dimension + "|" + modelName;
    }

    /**
     * Basic SQL injection protection for table names.
     * Only allows alphanumeric and underscores.
     */
    private String sanitizeTableName(String tableName) {
        if (tableName == null || !tableName.matches("^[a-zA-Z_][a-zA-Z0-9_]*$")) {
            throw new IllegalArgumentException("Invalid table name: " + tableName);
        }
        return tableName;
    }
}
