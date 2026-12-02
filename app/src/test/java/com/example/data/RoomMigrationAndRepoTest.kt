package com.example.data

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.Fts5SchemaInitializer
import com.example.data.db.GrimorioDatabase
import com.example.data.db.entities.CampaignEntity
import com.example.data.db.entities.EventEntity
import com.example.data.db.entities.TurnEntity
import com.example.data.repository.CampaignRepository
import com.example.data.repository.CommittedTurnBundle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomMigrationAndRepoTest {

    @Test
    fun `atomic turn commit and soft rewind preserve append only events`() = runBlocking {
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
            val repo = CampaignRepository(db)
            repo.ensureBuiltInRulesetSeeded()
            assertNotNull(db.characterDao().getRulesetPack("hybrid_d20_ptbr"))

            val now = 1700000000000L
            val campaign = CampaignEntity(
                id = "c-1",
                title = "Crônica",
                genreTone = "Sombrio",
                settingDescription = "Vale",
                campaignBible = "Bíblia",
                styleGuide = "Direto",
                lethalityLevel = "STANDARD",
                playStyle = "BALANCED",
                linesAndVeilsJson = "[]",
                aiCompanionsEnabled = false,
                rulesetPackId = "hybrid_d20_ptbr",
                enabledRuleModulesJson = "[\"classic_d20\",\"wounds\",\"stress\"]",
                currentLocationId = "l-1",
                currentLocationName = "Portão",
                worldTimeMinutes = 480L,
                lastProviderId = null,
                lastModelId = null,
                sessionZeroCompleted = true,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
            )
            db.campaignDao().upsertCampaign(campaign)
            val session = repo.createInitialSession("c-1", 1, "Sessão 1")

            for (i in 1..2) {
                repo.commitTurnAtomically(
                    CommittedTurnBundle(
                        campaignUpdated = campaign.copy(worldTimeMinutes = 480L + i * 10L),
                        turn = TurnEntity(
                            id = "t-$i",
                            campaignId = "c-1",
                            sessionId = session.id,
                            turnIndex = i,
                            playerAction = "Ação $i",
                            narration = "Narração $i",
                            structuredJson = "{}",
                            suggestionsJson = "[]",
                            providerId = "fake",
                            modelId = "fake-model",
                            inputTokens = 500,
                            outputTokens = 120,
                            cachedTokens = 100,
                            latencyMs = 200,
                            createdAtEpochMs = now + i,
                        ),
                        events = listOf(
                            EventEntity(
                                id = "ev-$i",
                                campaignId = "c-1",
                                sessionId = session.id,
                                turnId = "t-$i",
                                turnIndex = i,
                                eventType = "TIME_ADVANCE",
                                payloadJson = "{\"minutes\":10}",
                                searchableText = "Avanço de tempo turno $i",
                                importance = 3,
                                createdAtEpochMs = now + i,
                            )
                        ),
                        updatedPlayerCharacter = null,
                    )
                )
            }

            assertEquals(2, repo.observeActiveTurns("c-1").first().size)
            repo.rewindToTurn("c-1", 1)
            val activeAfterRewind = repo.observeActiveTurns("c-1").first()
            assertEquals(1, activeAfterRewind.size)
            assertEquals(1, activeAfterRewind.first().turnIndex)

            val allEvents = db.campaignDao().getEventsUpToTurn("c-1", 2)
            assertEquals(3, allEvents.size)
        } finally {
            db.close()
        }
    }
}
