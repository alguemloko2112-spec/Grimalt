package com.example.data.db

import androidx.sqlite.db.SupportSQLiteDatabase

enum class FtsEngine {
    FTS5,
    FTS4,
    NONE,
}

data class FtsInitStatus(
    val engine: FtsEngine,
    val fts5Error: String? = null,
)

object Fts5SchemaInitializer {

    @Volatile
    var lastStatus: FtsInitStatus = FtsInitStatus(FtsEngine.NONE)
        private set

    fun ensureFtsTablesAndTriggers(db: SupportSQLiteDatabase): FtsInitStatus {
        val fts5Attempt = tryInitFts5(db)
        if (fts5Attempt == null) {
            lastStatus = FtsInitStatus(FtsEngine.FTS5)
            return lastStatus
        }
        val fts4Ok = tryInitFts4Fallback(db)
        lastStatus = if (fts4Ok) {
            FtsInitStatus(FtsEngine.FTS4, fts5Error = fts5Attempt)
        } else {
            FtsInitStatus(FtsEngine.NONE, fts5Error = fts5Attempt)
        }
        return lastStatus
    }

    private fun tryInitFts5(db: SupportSQLiteDatabase): String? {
        return try {
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS entity_fts USING fts5(
                    record_id UNINDEXED,
                    campaign_id UNINDEXED,
                    name,
                    aliases_json,
                    tags_json,
                    card_json,
                    tokenize='unicode61'
                )
                """.trimIndent()
            )
            createEntityTriggers(db)

            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS event_fts USING fts5(
                    record_id UNINDEXED,
                    campaign_id UNINDEXED,
                    event_type UNINDEXED,
                    searchable_text,
                    tokenize='unicode61'
                )
                """.trimIndent()
            )
            createEventTriggers(db)

            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS inventory_fts USING fts5(
                    record_id UNINDEXED,
                    campaign_id UNINDEXED,
                    owner_character_id UNINDEXED,
                    name,
                    description,
                    tags_json,
                    properties_json,
                    notes,
                    tokenize='unicode61'
                )
                """.trimIndent()
            )
            createInventoryTriggers(db)
            null
        } catch (t: Throwable) {
            t.message ?: t::class.java.simpleName
        }
    }

    private fun tryInitFts4Fallback(db: SupportSQLiteDatabase): Boolean {
        return try {
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS entity_fts USING fts4(
                    record_id,
                    campaign_id,
                    name,
                    aliases_json,
                    tags_json,
                    card_json,
                    tokenize=unicode61
                )
                """.trimIndent()
            )
            createEntityTriggers(db)

            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS event_fts USING fts4(
                    record_id,
                    campaign_id,
                    event_type,
                    searchable_text,
                    tokenize=unicode61
                )
                """.trimIndent()
            )
            createEventTriggers(db)

            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS inventory_fts USING fts4(
                    record_id,
                    campaign_id,
                    owner_character_id,
                    name,
                    description,
                    tags_json,
                    properties_json,
                    notes,
                    tokenize=unicode61
                )
                """.trimIndent()
            )
            createInventoryTriggers(db)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun createEntityTriggers(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS entity_ai AFTER INSERT ON entity BEGIN
                INSERT INTO entity_fts(record_id, campaign_id, name, aliases_json, tags_json, card_json)
                VALUES (new.id, new.campaign_id, new.name, new.aliases_json, new.tags_json, new.card_json);
            END
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS entity_ad AFTER DELETE ON entity BEGIN
                DELETE FROM entity_fts WHERE record_id = old.id;
            END
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS entity_au AFTER UPDATE ON entity BEGIN
                DELETE FROM entity_fts WHERE record_id = old.id;
                INSERT INTO entity_fts(record_id, campaign_id, name, aliases_json, tags_json, card_json)
                VALUES (new.id, new.campaign_id, new.name, new.aliases_json, new.tags_json, new.card_json);
            END
            """.trimIndent()
        )
    }

    private fun createEventTriggers(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS event_ai AFTER INSERT ON event BEGIN
                INSERT INTO event_fts(record_id, campaign_id, event_type, searchable_text)
                VALUES (new.id, new.campaign_id, new.event_type, new.searchable_text);
            END
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS event_ad AFTER DELETE ON event BEGIN
                DELETE FROM event_fts WHERE record_id = old.id;
            END
            """.trimIndent()
        )
    }

    private fun createInventoryTriggers(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS inventory_ai AFTER INSERT ON inventory_item BEGIN
                INSERT INTO inventory_fts(record_id, campaign_id, owner_character_id, name, description, tags_json, properties_json, notes)
                VALUES (new.id, new.campaign_id, new.owner_character_id, new.name, new.description, new.tags_json, new.properties_json, new.notes);
            END
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS inventory_ad AFTER DELETE ON inventory_item BEGIN
                DELETE FROM inventory_fts WHERE record_id = old.id;
            END
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS inventory_au AFTER UPDATE ON inventory_item BEGIN
                DELETE FROM inventory_fts WHERE record_id = old.id;
                INSERT INTO inventory_fts(record_id, campaign_id, owner_character_id, name, description, tags_json, properties_json, notes)
                VALUES (new.id, new.campaign_id, new.owner_character_id, new.name, new.description, new.tags_json, new.properties_json, new.notes);
            END
            """.trimIndent()
        )
    }
}
