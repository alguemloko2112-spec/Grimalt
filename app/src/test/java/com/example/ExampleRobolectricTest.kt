package com.example

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.Fts5SchemaInitializer
import com.example.data.db.FtsEngine
import com.example.data.db.GrimorioDatabase
import com.example.data.db.entities.CampaignEntity
import com.example.data.db.entities.CharacterEntity
import com.example.data.db.entities.GameEntityRecord
import com.example.data.db.entities.InventoryItemEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Grimório IA", appName)
    }

    @Test
    fun `database initializes schema and entity plus inventory fts triggers`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var ftsEngine = FtsEngine.NONE
        val db = Room.inMemoryDatabaseBuilder(context, GrimorioDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    val status = Fts5SchemaInitializer.ensureFtsTablesAndTriggers(db)
                    ftsEngine = status.engine
                }
            })
            .build()

        try {
            val now = 1700000000000L
            db.campaignDao().upsertCampaign(
                CampaignEntity(
                    id = "camp-1",
                    title = "Sombras de Valéria",
                    genreTone = "Fantasia Sombria",
                    settingDescription = "Reino em ruínas",
                    campaignBible = "Bíblia inicial",
                    styleGuide = "Segunda pessoa, presente",
                    lethalityLevel = "STANDARD",
                    playStyle = "BALANCED",
                    linesAndVeilsJson = "[]",
                    aiCompanionsEnabled = false,
                    rulesetPackId = "hybrid_d20_ptbr",
                    enabledRuleModulesJson = "[\"classic_d20\",\"wounds\",\"stress\"]",
                    currentLocationId = "loc-1",
                    currentLocationName = "Taverna do Corvo",
                    worldTimeMinutes = 480L,
                    lastProviderId = null,
                    lastModelId = null,
                    sessionZeroCompleted = true,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now,
                )
            )
            db.worldDao().upsertEntity(
                GameEntityRecord(
                    id = "ent-1",
                    campaignId = "camp-1",
                    kind = "NPC",
                    name = "Capitão Corvo",
                    aliasesJson = "[\"O Caolho\"]",
                    tagsJson = "[\"guarda\",\"dragão\"]",
                    cardJson = "{\"segredo\":\"Contrabandeia relíquias\"}",
                    isAlive = true,
                    isPinned = true,
                    importance = 8,
                    lastSeenTurnIndex = 1,
                    updatedAtEpochMs = now,
                )
            )
            db.characterDao().upsertCharacter(
                CharacterEntity(
                    id = "pc-1",
                    campaignId = "camp-1",
                    name = "Kael",
                    isPlayer = true,
                    archetypeOrClass = "Patrulheiro",
                    level = 1,
                    hpCurrent = 12,
                    hpMax = 12,
                    defenseAc = 13,
                    stressCurrent = 0,
                    stressMax = 10,
                    woundsJson = "[]",
                    attributesJson = "{\"FOR\":12,\"DES\":14,\"CON\":12,\"INT\":10,\"SAB\":12,\"CAR\":10}",
                    skillsJson = "[]",
                    conditionsJson = "[]",
                    gold = 15,
                    maxCarryWeight = 60.0,
                    notes = "",
                    updatedAtEpochMs = now,
                )
            )
            db.characterDao().upsertInventoryItem(
                InventoryItemEntity(
                    id = "inv-1",
                    campaignId = "camp-1",
                    ownerCharacterId = "pc-1",
                    name = "Lanterna de Bronze",
                    description = "Ilumina cavernas úmidas",
                    quantity = 1,
                    unitWeight = 1.0,
                    isEquipped = true,
                    tagsJson = "[\"exploracao\",\"fogo\"]",
                    updatedAtEpochMs = now,
                )
            )

            assertNotEquals(FtsEngine.NONE, ftsEngine)

            val querySql = if (ftsEngine == FtsEngine.FTS5) {
                "SELECT record_id AS recordId, bm25(entity_fts) AS rankScore FROM entity_fts WHERE entity_fts MATCH ?"
            } else {
                "SELECT record_id AS recordId, 1.0 AS rankScore FROM entity_fts WHERE entity_fts MATCH ?"
            }
            val hits = db.worldDao().queryFtsHits(
                SimpleSQLiteQuery(querySql, arrayOf("dragao"))
            )
            assertEquals(1, hits.size)
            assertEquals("ent-1", hits.first().recordId)

            val invSql = "SELECT record_id AS recordId, 1.0 AS rankScore FROM inventory_fts WHERE inventory_fts MATCH ?"
            val invHits = db.worldDao().queryFtsHits(SimpleSQLiteQuery(invSql, arrayOf("lanterna")))
            assertEquals(1, invHits.size)
            assertEquals("inv-1", invHits.first().recordId)
        } finally {
            db.close()
        }
    }
}
