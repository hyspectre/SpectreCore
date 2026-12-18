package dev.spectrecore.storage.sqlite;

import dev.spectrecore.api.storage.StorageCondition;
import dev.spectrecore.api.storage.StorageKey;
import dev.spectrecore.api.storage.StorageMutation;
import dev.spectrecore.api.storage.StorageProvider;
import dev.spectrecore.api.storage.StorageValue;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Single-writer SQLite provider. All JDBC work is serialized on one bounded worker queue.
 * Database initialization and shutdown never run on the calling server thread.
 */
public final class SqliteStorageProvider implements StorageProvider {
    private static final int SCHEMA_VERSION = 1;

    private final ThreadPoolExecutor executor;
    private final CompletableFuture<Void> ready = new CompletableFuture<>();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final CompletableFuture<Void> closeFuture = new CompletableFuture<>();
    private volatile Connection connection;
    private volatile Path databaseFile;

    private SqliteStorageProvider(Path databaseFile, int queueCapacity) {
        ThreadFactory factory = task -> {
            Thread thread = new Thread(task, "spectrecore-sqlite");
            thread.setDaemon(true);
            return thread;
        };
        executor = new ThreadPoolExecutor(
                1, 1, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueCapacity), factory,
                new ThreadPoolExecutor.AbortPolicy());
        try {
            executor.execute(() -> initialize(databaseFile));
        } catch (RejectedExecutionException failure) {
            ready.completeExceptionally(failure);
            executor.shutdownNow();
        }
    }

    public static CompletionStage<SqliteStorageProvider> open(Path databaseFile, int queueCapacity) {
        Objects.requireNonNull(databaseFile, "databaseFile");
        if (queueCapacity < 1) {
            throw new IllegalArgumentException("queueCapacity must be positive");
        }
        SqliteStorageProvider provider = new SqliteStorageProvider(databaseFile, queueCapacity);
        return provider.ready.thenApply(ignored -> provider);
    }

    private static void verifyIntegrity(Connection database) throws SQLException {
        try (Statement statement = database.createStatement();
                ResultSet result = statement.executeQuery("PRAGMA quick_check")) {
            if (!result.next() || !"ok".equalsIgnoreCase(result.getString(1)) || result.next()) {
                throw new SQLException("SQLite quick_check reported database integrity errors");
            }
        }
    }

    private void initialize(Path databaseFile) {
        try {
            Class.forName("org.sqlite.JDBC");
            Path absolute = databaseFile.toAbsolutePath().normalize();
            this.databaseFile = absolute;
            Path parent = absolute.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Connection opened = DriverManager.getConnection("jdbc:sqlite:" + absolute);
            try (Statement statement = opened.createStatement()) {
                statement.execute("PRAGMA journal_mode=WAL");
                statement.execute("PRAGMA foreign_keys=ON");
                statement.execute("PRAGMA busy_timeout=5000");
                statement.execute("PRAGMA synchronous=FULL");
                int version;
                try (ResultSet result = statement.executeQuery("PRAGMA user_version")) {
                    version = result.next() ? result.getInt(1) : 0;
                }
                if (version > SCHEMA_VERSION) {
                    throw new SQLException("Database schema is newer than this SpectreCore build");
                }
                if (version < 1) {
                    statement.execute("""
                            CREATE TABLE IF NOT EXISTS sc_records (
                                namespace TEXT NOT NULL,
                                record_key TEXT NOT NULL,
                                schema_version INTEGER NOT NULL CHECK(schema_version > 0),
                                payload BLOB NOT NULL,
                                updated_at INTEGER NOT NULL,
                                PRIMARY KEY(namespace, record_key)
                            )
                            """);
                    statement.execute("PRAGMA user_version=1");
                }
            } catch (Exception failure) {
                opened.close();
                throw failure;
            }
            try {
                verifyIntegrity(opened);
            } catch (SQLException integrityFailure) {
                try {
                    opened.close();
                } catch (SQLException closeFailure) {
                    integrityFailure.addSuppressed(closeFailure);
                }
                throw integrityFailure;
            }
            connection = opened;
            ready.complete(null);
        } catch (Exception failure) {
            ready.completeExceptionally(failure);
            closed.set(true);
            executor.shutdown();
        }
    }

    /**
     * Creates a consistent online snapshot using SQLite VACUUM INTO. The operation
     * is serialized with reads and writes on the storage worker.
     */
    public CompletionStage<Path> backup(Path destination) {
        Objects.requireNonNull(destination, "destination");
        Path absolute = destination.toAbsolutePath().normalize();
        return submit(() -> {
            Path source = databaseFile;
            if (source == null || source.equals(absolute)) {
                throw new IllegalArgumentException("Backup destination must differ from the live database");
            }
            if (Files.exists(absolute)) {
                throw new IllegalArgumentException("Backup destination already exists: " + absolute);
            }
            Path parent = absolute.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path temporaryDirectory = Files.createTempDirectory(parent, ".spectrecore-backup-");
            Path temporaryFile = temporaryDirectory.resolve("snapshot.db");
            try {
                String escapedPath = temporaryFile.toString().replace("'", "''");
                try (Statement statement = connection.createStatement()) {
                    statement.execute("VACUUM INTO '" + escapedPath + "'");
                }
                // Verify the standalone snapshot before making it visible as a backup.
                try (Connection snapshot = DriverManager.getConnection("jdbc:sqlite:" + temporaryFile)) {
                    verifyIntegrity(snapshot);
                }
                // Publish only a complete, verified snapshot. The non-replacing move also
                // protects a destination created by another process after our check.
                Files.move(temporaryFile, absolute);
                return absolute;
            } finally {
                Files.deleteIfExists(temporaryFile);
                Files.deleteIfExists(temporaryDirectory);
            }
        });
    }

    @Override
    public CompletionStage<Optional<StorageValue>> read(StorageKey key) {
        Objects.requireNonNull(key, "key");
        return submit(() -> readSync(key));
    }

    private Optional<StorageValue> readSync(StorageKey key) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT schema_version, payload
                FROM sc_records
                WHERE namespace = ? AND record_key = ?
                """)) {
            statement.setString(1, key.namespace().toString());
            statement.setString(2, key.key());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }
                return Optional.of(new StorageValue(result.getInt(1), result.getBytes(2)));
            }
        }
    }

    @Override
    public CompletionStage<Void> writeBatch(List<? extends StorageMutation> mutations) {
        Objects.requireNonNull(mutations, "mutations");
        List<StorageMutation> copy = List.copyOf(mutations);
        ensureUniqueMutationKeys(copy);
        return submit(() -> {
            connection.setAutoCommit(false);
            try {
                applyMutations(copy);
                connection.commit();
            } catch (Exception failure) {
                rollback(failure);
                throw failure;
            } finally {
                connection.setAutoCommit(true);
            }
            return null;
        });
    }

    @Override
    public CompletionStage<Boolean> compareAndSetBatch(
            List<StorageCondition> conditions, List<? extends StorageMutation> mutations) {
        Objects.requireNonNull(conditions, "conditions");
        Objects.requireNonNull(mutations, "mutations");
        List<StorageCondition> conditionCopy = List.copyOf(conditions);
        List<StorageMutation> mutationCopy = List.copyOf(mutations);
        if (conditionCopy.isEmpty()) {
            throw new IllegalArgumentException("At least one storage condition is required");
        }
        Set<StorageKey> conditionKeys = new HashSet<>();
        for (StorageCondition condition : conditionCopy) {
            if (!conditionKeys.add(condition.key())) {
                throw new IllegalArgumentException("Duplicate storage condition: " + condition.key());
            }
        }
        ensureUniqueMutationKeys(mutationCopy);

        return submit(() -> {
            connection.setAutoCommit(false);
            try {
                for (StorageCondition condition : conditionCopy) {
                    if (!sameValue(readSync(condition.key()), condition.expected())) {
                        connection.rollback();
                        return false;
                    }
                }
                applyMutations(mutationCopy);
                connection.commit();
                return true;
            } catch (Exception failure) {
                rollback(failure);
                throw failure;
            } finally {
                connection.setAutoCommit(true);
            }
        });
    }

    private void ensureUniqueMutationKeys(List<StorageMutation> mutations) {
        Set<StorageKey> keys = new HashSet<>();
        for (StorageMutation mutation : mutations) {
            if (!keys.add(mutation.key())) {
                throw new IllegalArgumentException("Duplicate storage mutation: " + mutation.key());
            }
        }
    }

    private void applyMutations(List<StorageMutation> mutations) throws SQLException {
        for (StorageMutation mutation : mutations) {
            if (mutation instanceof StorageMutation.Upsert upsert) {
                upsert(upsert);
            } else if (mutation instanceof StorageMutation.Delete delete) {
                delete(delete);
            }
        }
    }

    private static boolean sameValue(
            Optional<StorageValue> left, Optional<StorageValue> right) {
        if (left.isEmpty() || right.isEmpty()) {
            return left.isEmpty() && right.isEmpty();
        }
        StorageValue first = left.orElseThrow();
        StorageValue second = right.orElseThrow();
        return first.schemaVersion() == second.schemaVersion()
                && Arrays.equals(first.payload(), second.payload());
    }

    private void rollback(Exception failure) {
        try {
            connection.rollback();
        } catch (SQLException rollbackFailure) {
            failure.addSuppressed(rollbackFailure);
        }
    }

    private void upsert(StorageMutation.Upsert mutation) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO sc_records(namespace, record_key, schema_version, payload, updated_at)
                VALUES(?, ?, ?, ?, ?)
                ON CONFLICT(namespace, record_key) DO UPDATE SET
                    schema_version = excluded.schema_version,
                    payload = excluded.payload,
                    updated_at = excluded.updated_at
                """)) {
            statement.setString(1, mutation.key().namespace().toString());
            statement.setString(2, mutation.key().key());
            statement.setInt(3, mutation.value().schemaVersion());
            statement.setBytes(4, mutation.value().payload());
            statement.setLong(5, System.currentTimeMillis());
            statement.executeUpdate();
        }
    }

    private void delete(StorageMutation.Delete mutation) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM sc_records WHERE namespace = ? AND record_key = ?")) {
            statement.setString(1, mutation.key().namespace().toString());
            statement.setString(2, mutation.key().key());
            statement.executeUpdate();
        }
    }

    private <T> CompletionStage<T> submit(SqlOperation<T> operation) {
        if (closed.get()) {
            return CompletableFuture.failedFuture(new IllegalStateException("Storage provider is closed"));
        }
        CompletableFuture<T> result = new CompletableFuture<>();
        try {
            executor.execute(() -> {
                if (!ready.isDone() || ready.isCompletedExceptionally()) {
                    result.completeExceptionally(new IllegalStateException("Storage provider is not ready"));
                    return;
                }
                try {
                    result.complete(operation.run());
                } catch (Exception failure) {
                    result.completeExceptionally(failure);
                }
            });
        } catch (RejectedExecutionException failure) {
            result.completeExceptionally(new StorageOverloadedException(
                    "SQLite operation queue is full or shutting down", failure));
        }
        return result;
    }

    @Override
    public CompletionStage<Void> closeAsync() {
        if (closed.compareAndSet(false, true)) {
            executor.shutdown();
            CompletableFuture.runAsync(() -> {
                try {
                    if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
                        executor.shutdownNow();
                        if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("SQLite worker did not terminate");
                        }
                    }
                    Connection opened = connection;
                    if (opened != null) {
                        opened.close();
                    }
                    closeFuture.complete(null);
                } catch (Exception failure) {
                    closeFuture.completeExceptionally(failure);
                }
            });
        }
        return closeFuture;
    }

    @FunctionalInterface
    private interface SqlOperation<T> {
        T run() throws Exception;
    }
}
