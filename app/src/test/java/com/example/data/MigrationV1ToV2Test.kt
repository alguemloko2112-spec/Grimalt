package com.example.data

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.CampaignBackupManager
import com.example.data.db.Fts5SchemaInitializer
import com.example.data.db.GrimorioDatabase
import com.example.data.db.GrimorioMigrations
import com.example.data.repository.CampaignRepository
import com.example.domain.rules.CurrencyCodec
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MigrationV1ToV2Test {

    @Test
    fun `migrates real SQLite v1 database to v2 non-destructively with FTS backfill`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(context.cacheDir, "test_v1_to_v2_${System.nanoTime()}.db")
        dbFile.delete()

        val v1Helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `campaign` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `genre_tone` TEXT NOT NULL, `setting_description` TEXT NOT NULL, `campaign_bible` TEXT NOT NULL, `style_guide` TEXT NOT NULL, `lethality_level` TEXT NOT NULL, `play_style` TEXT NOT NULL, `lines_and_veils_json` TEXT NOT NULL, `ai_companions_enabled` INTEGER NOT NULL, `ruleset_pack_id` TEXT NOT NULL, `enabled_rule_modules_json` TEXT NOT NULL, `current_location_id` TEXT, `current_location_name` TEXT NOT NULL, `world_time_minutes` INTEGER NOT NULL, `last_provider_id` TEXT, `last_model_id` TEXT, `session_zero_completed` INTEGER NOT NULL, `created_at_epoch_ms` INTEGER NOT NULL, `updated_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `session` (`id` TEXT NOT NULL, `campaign_id` TEXT NOT NULL, `session_number` INTEGER NOT NULL, `title` TEXT NOT NULL, `started_at_epoch_ms` INTEGER NOT NULL, `ended_at_epoch_ms` INTEGER, `recap_text` TEXT, `spending_cap_usd` REAL, `total_tokens` INTEGER NOT NULL, `estimated_cost_usd` REAL NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`campaign_id`) REFERENCES `campaign`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_session_campaign_id` ON `session` (`campaign_id`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `turn` (`id` TEXT NOT NULL, `campaign_id` TEXT NOT NULL, `session_id` TEXT NOT NULL, `turn_index` INTEGER NOT NULL, `player_action` TEXT NOT NULL, `narration` TEXT NOT NULL, `structured_json` TEXT NOT NULL, `suggestions_json` TEXT NOT NULL, `provider_id` TEXT NOT NULL, `model_id` TEXT NOT NULL, `input_tokens` INTEGER NOT NULL, `output_tokens` INTEGER NOT NULL, `cached_tokens` INTEGER NOT NULL, `latency_ms` INTEGER NOT NULL, `is_rewound` INTEGER NOT NULL, `created_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`campaign_id`) REFERENCES `campaign`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`session_id`) REFERENCES `session`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_turn_campaign_id_turn_index` ON `turn` (`campaign_id`, `turn_index`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_turn_session_id` ON `turn` (`session_id`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `event` (`id` TEXT NOT NULL, `campaign_id` TEXT NOT NULL, `session_id` TEXT NOT NULL, `turn_id` TEXT NOT NULL, `turn_index` INTEGER NOT NULL, `event_type` TEXT NOT NULL, `payload_json` TEXT NOT NULL, `searchable_text` TEXT NOT NULL, `importance` INTEGER NOT NULL, `is_pinned` INTEGER NOT NULL, `created_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`campaign_id`) REFERENCES `campaign`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_event_campaign_id_turn_index` ON `event` (`campaign_id`, `turn_index`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_event_turn_id` ON `event` (`turn_id`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `summary` (`id` TEXT NOT NULL, `campaign_id` TEXT NOT NULL, `session_id` TEXT, `tier` TEXT NOT NULL, `from_turn_index` INTEGER NOT NULL, `to_turn_index` INTEGER NOT NULL, `content` TEXT NOT NULL, `open_hooks_json` TEXT NOT NULL, `token_estimate` INTEGER NOT NULL, `created_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`campaign_id`) REFERENCES `campaign`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_summary_campaign_id_tier` ON `summary` (`campaign_id`, `tier`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_summary_session_id` ON `summary` (`session_id`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `entity` (`id` TEXT NOT NULL, `campaign_id` TEXT NOT NULL, `kind` TEXT NOT NULL, `name` TEXT NOT NULL, `aliases_json` TEXT NOT NULL, `tags_json` TEXT NOT NULL, `card_json` TEXT NOT NULL, `is_alive` INTEGER NOT NULL, `is_pinned` INTEGER NOT NULL, `importance` INTEGER NOT NULL, `last_seen_turn_index` INTEGER NOT NULL, `updated_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`campaign_id`) REFERENCES `campaign`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_entity_campaign_id_kind` ON `entity` (`campaign_id`, `kind`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_entity_campaign_id_name` ON `entity` (`campaign_id`, `name`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `fact` (`id` TEXT NOT NULL, `campaign_id` TEXT NOT NULL, `subject` TEXT NOT NULL, `predicate` TEXT NOT NULL, `object_value` TEXT NOT NULL, `importance` INTEGER NOT NULL, `visibility` TEXT NOT NULL, `known_by_json` TEXT NOT NULL, `status` TEXT NOT NULL, `supersedes_fact_id` TEXT, `supersede_reason` TEXT, `origin_turn_index` INTEGER NOT NULL, `created_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`campaign_id`) REFERENCES `campaign`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_fact_campaign_id_status` ON `fact` (`campaign_id`, `status`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_fact_campaign_id_visibility` ON `fact` (`campaign_id`, `visibility`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `clock` (`id` TEXT NOT NULL, `campaign_id` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `faction_or_source` TEXT NOT NULL, `current_segments` INTEGER NOT NULL, `max_segments` INTEGER NOT NULL, `visibility` TEXT NOT NULL, `status` TEXT NOT NULL, `updated_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`campaign_id`) REFERENCES `campaign`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_clock_campaign_id_status` ON `clock` (`campaign_id`, `status`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `relation` (`id` TEXT NOT NULL, `campaign_id` TEXT NOT NULL, `npc_entity_id` TEXT NOT NULL, `npc_name` TEXT NOT NULL, `attitude_score` INTEGER NOT NULL, `trust_notes` TEXT NOT NULL, `last_updated_turn_index` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`campaign_id`) REFERENCES `campaign`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_relation_campaign_id_npc_entity_id` ON `relation` (`campaign_id`, `npc_entity_id`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `random_table` (`id` TEXT NOT NULL, `campaign_id` TEXT, `category` TEXT NOT NULL, `culture_or_biome` TEXT NOT NULL, `entries_json` TEXT NOT NULL, `recently_used_json` TEXT NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_random_table_campaign_id_category` ON `random_table` (`campaign_id`, `category`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `player_note` (`id` TEXT NOT NULL, `campaign_id` TEXT NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `is_pinned` INTEGER NOT NULL, `updated_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`campaign_id`) REFERENCES `campaign`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_player_note_campaign_id` ON `player_note` (`campaign_id`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `character` (`id` TEXT NOT NULL, `campaign_id` TEXT NOT NULL, `name` TEXT NOT NULL, `is_player` INTEGER NOT NULL, `archetype_or_class` TEXT NOT NULL, `level` INTEGER NOT NULL, `hp_current` INTEGER NOT NULL, `hp_max` INTEGER NOT NULL, `defense_ac` INTEGER NOT NULL, `stress_current` INTEGER NOT NULL, `stress_max` INTEGER NOT NULL, `wounds_json` TEXT NOT NULL, `attributes_json` TEXT NOT NULL, `skills_json` TEXT NOT NULL, `conditions_json` TEXT NOT NULL, `gold` INTEGER NOT NULL, `max_carry_weight` REAL NOT NULL, `notes` TEXT NOT NULL, `updated_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`campaign_id`) REFERENCES `campaign`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_character_campaign_id_is_player` ON `character` (`campaign_id`, `is_player`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `inventory_item` (`id` TEXT NOT NULL, `campaign_id` TEXT NOT NULL, `owner_character_id` TEXT NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL, `quantity` INTEGER NOT NULL, `unit_weight` REAL NOT NULL, `is_equipped` INTEGER NOT NULL, `tags_json` TEXT NOT NULL, `updated_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`campaign_id`) REFERENCES `campaign`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`owner_character_id`) REFERENCES `character`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_inventory_item_campaign_id` ON `inventory_item` (`campaign_id`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_inventory_item_owner_character_id` ON `inventory_item` (`owner_character_id`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `roll_log` (`id` TEXT NOT NULL, `campaign_id` TEXT NOT NULL, `turn_id` TEXT, `turn_index` INTEGER NOT NULL, `request_id` TEXT NOT NULL, `kind` TEXT NOT NULL, `expression` TEXT NOT NULL, `individual_rolls_json` TEXT NOT NULL, `modifier` INTEGER NOT NULL, `total` INTEGER NOT NULL, `dc` INTEGER, `success` INTEGER, `advantage_mode` TEXT NOT NULL, `reason` TEXT NOT NULL, `created_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`campaign_id`) REFERENCES `campaign`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_roll_log_campaign_id_turn_index` ON `roll_log` (`campaign_id`, `turn_index`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_roll_log_turn_id` ON `roll_log` (`turn_id`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `combat_state` (`id` TEXT NOT NULL, `campaign_id` TEXT NOT NULL, `is_active` INTEGER NOT NULL, `round_number` INTEGER NOT NULL, `active_combatant_index` INTEGER NOT NULL, `combatants_json` TEXT NOT NULL, `updated_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`campaign_id`) REFERENCES `campaign`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_combat_state_campaign_id` ON `combat_state` (`campaign_id`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `ruleset_pack` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `version` TEXT NOT NULL, `is_built_in` INTEGER NOT NULL, `json_content` TEXT NOT NULL, `created_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `provider_key` (`id` TEXT NOT NULL, `provider_type` TEXT NOT NULL, `label` TEXT NOT NULL, `base_url` TEXT NOT NULL, `allow_local_http` INTEGER NOT NULL, `encrypted_api_key_b64` TEXT NOT NULL, `iv_b64` TEXT NOT NULL, `default_model_id` TEXT NOT NULL, `narration_priority` INTEGER NOT NULL, `maintenance_priority` INTEGER NOT NULL, `is_enabled` INTEGER NOT NULL, `disabled_reason` TEXT, `cooldown_until_epoch_ms` INTEGER NOT NULL, `consecutive_failures` INTEGER NOT NULL, `created_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_provider_key_provider_type` ON `provider_key` (`provider_type`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_provider_key_narration_priority` ON `provider_key` (`narration_priority`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_provider_key_maintenance_priority` ON `provider_key` (`maintenance_priority`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `llm_call_log` (`id` TEXT NOT NULL, `campaign_id` TEXT, `session_id` TEXT, `turn_id` TEXT, `task_role` TEXT NOT NULL, `provider_id` TEXT NOT NULL, `model_id` TEXT NOT NULL, `key_alias` TEXT NOT NULL, `prompt_tokens_estimated` INTEGER NOT NULL, `prompt_tokens_actual` INTEGER NOT NULL, `completion_tokens_actual` INTEGER NOT NULL, `cached_tokens_actual` INTEGER NOT NULL, `latency_ms` INTEGER NOT NULL, `estimated_cost_usd` REAL NOT NULL, `status` TEXT NOT NULL, `error_detail` TEXT, `created_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_llm_call_log_campaign_id_created_at_epoch_ms` ON `llm_call_log` (`campaign_id`, `created_at_epoch_ms`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_llm_call_log_session_id` ON `llm_call_log` (`session_id`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                        db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '2f6a69926d5f87485d7db8956247ff04')")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )

        val v1Db = v1Helper.writableDatabase
        v1Db.execSQL(
            """
            INSERT INTO campaign VALUES (
                'camp-v1', 'Crônica Antiga v1', 'Fantasia Sombria', 'Vale antigo', 'Bíblia v1', 'Segunda pessoa',
                'STANDARD', 'BALANCED', '["Sem tortura"]', 0, 'hybrid_d20_ptbr', '["classic_d20","wounds"]',
                'loc-1', 'Estalagem Velha', 720, NULL, NULL, 1, 1000, 2000
            )
            """.trimIndent()
        )
        v1Db.execSQL("INSERT INTO session VALUES ('sess-v1', 'camp-v1', 1, 'Sessão 1', 1000, NULL, NULL, NULL, 0, 0.0)")
        v1Db.execSQL("INSERT INTO turn VALUES ('turn-v1', 'camp-v1', 'sess-v1', 1, 'Entro na taverna', 'A lareira crepita.', '{}', '[]', 'GEMINI', 'gemini-2.5-flash', 100, 40, 0, 250, 0, 1500)")
        v1Db.execSQL(
            """
            INSERT INTO character VALUES (
                'pc-v1', 'camp-v1', 'Aldric', 1, 'Guardião', 3, 22, 26, 15, 2, 10,
                '[]', '{"FOR":14,"DES":12,"CON":14,"INT":10,"SAB":12,"CAR":10}', '["atletismo"]', '[]', 42, 70.0, '', 2000
            )
            """.trimIndent()
        )
        v1Db.execSQL(
            """
            INSERT INTO inventory_item VALUES (
                'item-v1', 'camp-v1', 'pc-v1', 'Espada Longa Ancestral', 'Lâmina rúnica antiga', 1, 1.5, 1, '["arma","aco"]', 2000
            )
            """.trimIndent()
        )
        v1Db.execSQL(
            """
            INSERT INTO random_table VALUES (
                'rt-v1', 'camp-v1', 'RUMOR', 'Geral', '["O sino tocou sozinho"]', '[]'
            )
            """.trimIndent()
        )
        v1Helper.close()

        val v2Db = Room.databaseBuilder(context, GrimorioDatabase::class.java, dbFile.absolutePath)
            .allowMainThreadQueries()
            .addMigrations(*GrimorioMigrations.ALL)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    Fts5SchemaInitializer.ensureFtsTablesAndTriggers(db)
                }
            })
            .build()

        try {
            val camp = v2Db.campaignDao().getCampaign("camp-v1")
            assertNotNull(camp)
            assertEquals("Crônica Antiga v1", camp!!.title)
            assertEquals("MODERADO", camp.askLevel)
            assertEquals("", camp.houseRules)

            val turns = v2Db.campaignDao().getAllTurnsForCampaign("camp-v1")
            assertEquals(1, turns.size)
            assertEquals("main", turns.first().branchId)

            val player = v2Db.characterDao().getPlayerCharacter("camp-v1")!!
            assertEquals("Aldric", player.name)
            assertEquals(42, player.gold)
            val purse = CurrencyCodec.fromCharacter(player.currencyJson, player.gold)
            assertEquals(42, purse.po)
            assertEquals(0, purse.pp)

            val inv = v2Db.characterDao().getAllInventoryForCampaign("camp-v1")
            assertEquals(1, inv.size)
            assertEquals("Espada Longa Ancestral", inv.first().name)
            assertEquals("BACKPACK", inv.first().containerId)
            assertEquals("GERAL", inv.first().category)

            val repo = CampaignRepository(v2Db, Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build())
            val ftsHits = repo.searchInventoryIds("camp-v1", "ancestral")
            assertTrue(ftsHits.contains("item-v1"))

            val rt = v2Db.worldDao().getRandomTable("rt-v1")!!
            assertEquals("LAST_N", rt.antiRepeatMode)
            assertEquals(5, rt.antiRepeatWindow)
        } finally {
            v2Db.close()
            dbFile.delete()
        }
    }

    @Test
    fun `v1 JSON backup without v2 fields imports cleanly into v2 database`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GrimorioDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    Fts5SchemaInitializer.ensureFtsTablesAndTriggers(db)
                }
            })
            .build()

        try {
            val v1BackupJson = """
                {
                  "schemaVersion": 1,
                  "exportedAtEpochMs": 1700000000000,
                  "campaign": {
                    "id": "v1-json-camp",
                    "title": "Backup Legado v1",
                    "genreTone": "Fantasia Sombria",
                    "settingDescription": "Pântano esquecido",
                    "campaignBible": "Bíblia legada",
                    "styleGuide": "Conciso",
                    "lethalityLevel": "STANDARD",
                    "playStyle": "BALANCED",
                    "linesAndVeilsJson": "[]",
                    "aiCompanionsEnabled": false,
                    "rulesetPackId": "hybrid_d20_ptbr",
                    "enabledRuleModulesJson": "[\"classic_d20\"]",
                    "currentLocationId": null,
                    "currentLocationName": "Porto Nebuloso",
                    "worldTimeMinutes": 480,
                    "lastProviderId": null,
                    "lastModelId": null,
                    "sessionZeroCompleted": true,
                    "createdAtEpochMs": 1000,
                    "updatedAtEpochMs": 2000
                  },
                  "sessions": [
                    {
                      "id": "s1",
                      "campaignId": "v1-json-camp",
                      "sessionNumber": 1,
                      "title": "Sessão 1",
                      "startedAtEpochMs": 1000,
                      "endedAtEpochMs": null,
                      "recapText": null,
                      "spendingCapUsd": null,
                      "totalTokens": 0,
                      "estimatedCostUsd": 0.0
                    }
                  ],
                  "turns": [
                    {
                      "id": "t1",
                      "campaignId": "v1-json-camp",
                      "sessionId": "s1",
                      "turnIndex": 1,
                      "playerAction": "Início",
                      "narration": "O nevoeiro cobre o cais.",
                      "structuredJson": "{}",
                      "suggestionsJson": "[]",
                      "providerId": "SESSION_ZERO",
                      "modelId": "offline",
                      "inputTokens": 0,
                      "outputTokens": 0,
                      "cachedTokens": 0,
                      "latencyMs": 0,
                      "isRewound": false,
                      "createdAtEpochMs": 1000
                    }
                  ],
                  "events": [],
                  "summaries": [],
                  "characters": [
                    {
                      "id": "pc1",
                      "campaignId": "v1-json-camp",
                      "name": "Breno",
                      "isPlayer": true,
                      "archetypeOrClass": "Batedor",
                      "level": 2,
                      "hpCurrent": 16,
                      "hpMax": 16,
                      "defenseAc": 14,
                      "stressCurrent": 1,
                      "stressMax": 10,
                      "woundsJson": "[]",
                      "attributesJson": "{\"FOR\":12,\"DES\":16,\"CON\":12,\"INT\":10,\"SAB\":12,\"CAR\":10}",
                      "skillsJson": "[\"furtividade\"]",
                      "conditionsJson": "[]",
                      "gold": 37,
                      "maxCarryWeight": 60.0,
                      "notes": "",
                      "updatedAtEpochMs": 2000
                    }
                  ],
                  "inventory": [
                    {
                      "id": "inv1",
                      "campaignId": "v1-json-camp",
                      "ownerCharacterId": "pc1",
                      "name": "Adaga Enferrujada",
                      "description": "Arma reserva",
                      "quantity": 1,
                      "unitWeight": 0.5,
                      "isEquipped": true,
                      "tagsJson": "[\"arma\"]",
                      "updatedAtEpochMs": 2000
                    }
                  ],
                  "rollLogs": [],
                  "combatState": null,
                  "entities": [],
                  "facts": [],
                  "clocks": [],
                  "relations": [],
                  "playerNotes": [],
                  "rulesetPack": null
                }
            """.trimIndent()

            val manager = CampaignBackupManager(context, db)
            val summary = manager.importCampaignJson(v1BackupJson).getOrThrow()
            assertEquals("Backup Legado v1", summary.title)
            assertEquals(1, summary.turnsImported)

            val player = db.characterDao().getPlayerCharacter(summary.campaignId)!!
            assertEquals(37, player.gold)
            val purse = CurrencyCodec.fromCharacter(player.currencyJson, player.gold)
            assertEquals(37, purse.po)
            assertEquals(1, db.characterDao().getAllInventoryForCampaign(summary.campaignId).size)
        } finally {
            db.close()
        }
    }
}
