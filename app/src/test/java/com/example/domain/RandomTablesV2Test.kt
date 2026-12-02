package com.example.domain

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.Fts5SchemaInitializer
import com.example.data.db.GrimorioDatabase
import com.example.domain.dice.DiceEngine
import com.example.domain.random.AntiRepeatMode
import com.example.domain.random.RandomTableCategory
import com.example.domain.random.RandomTableCodec
import com.example.domain.random.RandomTableEntry
import com.example.domain.random.RandomTableJsonTransfer
import com.example.domain.random.RandomTableService
import com.example.domain.random.RandomTablesAndOracle
import com.example.domain.random.TableDieType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RandomTablesV2Test {

    private lateinit var db: GrimorioDatabase
    private lateinit var service: RandomTableService
    private val oracle = RandomTablesAndOracle(DiceEngine())

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, GrimorioDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    Fts5SchemaInitializer.ensureFtsTablesAndTriggers(db)
                }
            })
            .build()
        service = RandomTableService(db.worldDao(), oracle)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `every built-in table has at least 20 entries and covers all categories`() {
        val defs = RandomTablesAndOracle.builtInTableDefinitions
        assertTrue(defs.isNotEmpty())
        defs.forEach { def ->
            assertTrue(
                "Table ${def.id} has only ${def.entries.size} entries (<20)",
                def.entries.size >= 20,
            )
        }
        val categoriesCovered = defs.map { it.category }.toSet()
        assertEquals(RandomTableCategory.entries.toSet(), categoriesCovered)
    }

    @Test
    fun `drawAvoidingRepeats never repeats consecutive entries across 200 draws even when N exceeds size`() {
        val smallPool = listOf("Alpha", "Beta", "Gamma", "Delta")
        var history = emptyList<String>()
        var previous: String? = null
        repeat(200) {
            val res = oracle.drawAvoidingRepeats(
                category = RandomTableCategory.RANDOM_EVENT,
                cultureOrBiome = "Geral",
                entries = smallPool,
                recentlyUsed = history,
                maxRecentHistory = 8, // intentionally larger than smallPool.size
            )
            assertNotEquals("Consecutive repeat occurred at draw $it: ${res.entry}", previous, res.entry)
            assertTrue(res.updatedRecentlyUsed.size <= smallPool.size - 1)
            previous = res.entry
            history = res.updatedRecentlyUsed
        }
    }

    @Test
    fun `structured exhaust-all mode visits every active entry before repeating and skips banned`() {
        val entries = listOf(
            RandomTableEntry(id = "1", text = "Um", active = true),
            RandomTableEntry(id = "2", text = "Dois", active = true),
            RandomTableEntry(id = "3", text = "Três", active = true),
            RandomTableEntry(id = "4", text = "Banido", active = true, banned = true),
            RandomTableEntry(id = "5", text = "Inativo", active = false),
        )
        var history = emptyList<String>()
        val firstCycle = mutableListOf<String>()
        repeat(3) {
            val draw = oracle.drawFromStructuredEntries(
                category = RandomTableCategory.LOOT,
                cultureOrBiome = "Caverna",
                entries = entries,
                recentlyUsedTexts = history,
                antiRepeatMode = AntiRepeatMode.EXHAUST_ALL,
                dieType = TableDieType.D6,
            )
            firstCycle += draw.entry
            history = draw.updatedRecentlyUsed
        }
        assertEquals(setOf("Um", "Dois", "Três"), firstCycle.toSet())
        assertFalse(firstCycle.contains("Banido"))
        assertFalse(firstCycle.contains("Inativo"))
    }

    @Test
    fun `csv and json roundtrip preserves entries weights tags and flags`() {
        val original = listOf(
            RandomTableEntry(id = "a", text = "Ponte de \"pedra\", úmida", weight = 3, tags = listOf("clima", "rio"), active = true, pinned = true, banned = false),
            RandomTableEntry(id = "b", text = "Vigia sonolento", weight = 1, tags = listOf("cidade"), active = false, pinned = false, banned = true),
        )
        val csv = RandomTableCodec.exportCsv(original)
        val parsedCsv = RandomTableCodec.importCsv(csv)
        assertEquals(2, parsedCsv.size)
        assertEquals("Ponte de \"pedra\", úmida", parsedCsv[0].text)
        assertEquals(3, parsedCsv[0].weight)
        assertEquals(listOf("clima", "rio"), parsedCsv[0].tags)
        assertTrue(parsedCsv[0].pinned)
        assertFalse(parsedCsv[1].active)
        assertTrue(parsedCsv[1].banned)

        val transfer = RandomTableJsonTransfer(
            title = "Tabela Custom",
            category = RandomTableCategory.HOOK.name,
            cultureOrBiome = "Cidade",
            dieType = "d66",
            antiRepeatMode = AntiRepeatMode.EXHAUST_ALL.name,
            antiRepeatWindow = 4,
            entries = original,
        )
        val json = RandomTableCodec.exportJson(transfer)
        val parsedJson = RandomTableCodec.importJson(json)
        assertNotNull(parsedJson)
        assertEquals("Tabela Custom", parsedJson!!.title)
        assertEquals("d66", parsedJson.dieType)
        assertEquals(2, parsedJson.entries.size)
    }

    @Test
    fun `service seeds built-ins enforces read-only copies and resolves biome context`() = runBlocking {
        service.ensureBuiltInTablesSeeded()
        val builtInWeather = db.worldDao().getRandomTable("builtin_weather_pantano")
        assertNotNull(builtInWeather)
        assertTrue(builtInWeather!!.isBuiltIn)

        // Built-in is read-only & cannot be deleted
        assertFalse(service.deleteTable(builtInWeather.id))

        // Customize copy -> editable & restorable
        val copy = service.customizeBuiltInCopy(builtInWeather.id, campaignId = null)!!
        assertFalse(copy.isBuiltIn)
        assertEquals(builtInWeather.id, copy.sourceTemplateId)

        service.saveTable(copy.copy(entriesJson = RandomTableCodec.encodeEntries(listOf(RandomTableEntry(text = "Custom only")))))
        val afterEdit = db.worldDao().getRandomTable(copy.id)!!
        assertEquals(1, RandomTableCodec.parseEntries(afterEdit.entriesJson).size)

        val restored = service.restoreBuiltInDefault(copy.id)!!
        assertTrue(RandomTableCodec.parseEntries(restored.entriesJson).size >= 20)

        // Biome resolution picks matching biome tables
        val swampWeather = service.drawForContext(RandomTableCategory.WEATHER, "Brejo do Pântano Cinzento")
        assertEquals("Pântano", swampWeather.cultureOrBiome)

        val caveEncounter = service.drawForContext(RandomTableCategory.ENCOUNTER, "Catacumba Subterrânea")
        assertEquals("Caverna", caveEncounter.cultureOrBiome)

        val forestEncounter = service.drawForContext(RandomTableCategory.ENCOUNTER, "Bosque das Neves")
        assertEquals("Floresta", forestEncounter.cultureOrBiome)
    }
}
