package com.example.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object GrimorioMigrations {

    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // CampaignEntity v2 columns
            db.execSQL("ALTER TABLE campaign ADD COLUMN tone_profile_json TEXT NOT NULL DEFAULT '{}'")
            db.execSQL("ALTER TABLE campaign ADD COLUMN play_style_profile_json TEXT NOT NULL DEFAULT '{}'")
            db.execSQL("ALTER TABLE campaign ADD COLUMN pillars_json TEXT NOT NULL DEFAULT '{}'")
            db.execSQL("ALTER TABLE campaign ADD COLUMN safety_config_json TEXT NOT NULL DEFAULT '{}'")
            db.execSQL("ALTER TABLE campaign ADD COLUMN ask_level TEXT NOT NULL DEFAULT 'MODERADO'")
            db.execSQL("ALTER TABLE campaign ADD COLUMN house_rules TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE campaign ADD COLUMN environment_state_json TEXT NOT NULL DEFAULT '{}'")

            // TurnEntity v2 columns (parent_turn_id has no defaultValue in Entity -> omit DEFAULT)
            db.execSQL("ALTER TABLE turn ADD COLUMN pending_ask_json TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE turn ADD COLUMN branch_id TEXT NOT NULL DEFAULT 'main'")
            db.execSQL("ALTER TABLE turn ADD COLUMN parent_turn_id TEXT")
            db.execSQL("ALTER TABLE turn ADD COLUMN rules_snapshot_json TEXT NOT NULL DEFAULT ''")

            // CharacterEntity v2 columns
            db.execSQL("ALTER TABLE character ADD COLUMN currency_json TEXT NOT NULL DEFAULT '{}'")
            db.execSQL("ALTER TABLE character ADD COLUMN system_extras_json TEXT NOT NULL DEFAULT '{}'")

            // InventoryItemEntity v2 columns
            db.execSQL("ALTER TABLE inventory_item ADD COLUMN category TEXT NOT NULL DEFAULT 'GERAL'")
            db.execSQL("ALTER TABLE inventory_item ADD COLUMN container_id TEXT NOT NULL DEFAULT 'BACKPACK'")
            db.execSQL("ALTER TABLE inventory_item ADD COLUMN equip_slot TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE inventory_item ADD COLUMN slots REAL NOT NULL DEFAULT 1.0")
            db.execSQL("ALTER TABLE inventory_item ADD COLUMN value_cp INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE inventory_item ADD COLUMN properties_json TEXT NOT NULL DEFAULT '[]'")
            db.execSQL("ALTER TABLE inventory_item ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE inventory_item ADD COLUMN origin TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE inventory_item ADD COLUMN is_quest_item INTEGER NOT NULL DEFAULT 0")

            // RandomTableEntity v2 columns (source_template_id has no defaultValue -> omit DEFAULT)
            db.execSQL("ALTER TABLE random_table ADD COLUMN title TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE random_table ADD COLUMN is_built_in INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE random_table ADD COLUMN die_type TEXT NOT NULL DEFAULT 'd20'")
            db.execSQL("ALTER TABLE random_table ADD COLUMN anti_repeat_mode TEXT NOT NULL DEFAULT 'LAST_N'")
            db.execSQL("ALTER TABLE random_table ADD COLUMN anti_repeat_window INTEGER NOT NULL DEFAULT 5")
            db.execSQL("ALTER TABLE random_table ADD COLUMN source_template_id TEXT")
            db.execSQL("ALTER TABLE random_table ADD COLUMN updated_at_epoch_ms INTEGER NOT NULL DEFAULT 0")

            // RulesetPackEntity v2 columns
            db.execSQL("ALTER TABLE ruleset_pack ADD COLUMN schema_version INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE ruleset_pack ADD COLUMN mechanic_type TEXT NOT NULL DEFAULT 'D20_MODULAR'")

            // Ensure FTS5/FTS4 tables including inventory_fts and backfill pre-existing items
            val status = Fts5SchemaInitializer.ensureFtsTablesAndTriggers(db)
            if (status.engine != FtsEngine.NONE) {
                db.execSQL(
                    """
                    INSERT INTO inventory_fts(record_id, campaign_id, owner_character_id, name, description, tags_json, properties_json, notes)
                    SELECT id, campaign_id, owner_character_id, name, description, tags_json, properties_json, notes
                    FROM inventory_item
                    WHERE id NOT IN (SELECT record_id FROM inventory_fts)
                    """.trimIndent()
                )
            }
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2)
}
