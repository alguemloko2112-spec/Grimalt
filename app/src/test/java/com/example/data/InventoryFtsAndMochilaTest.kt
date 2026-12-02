package com.example.data

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.Fts5SchemaInitializer
import com.example.data.db.GrimorioDatabase
import com.example.data.db.entities.CampaignEntity
import com.example.data.db.entities.CharacterEntity
import com.example.data.db.entities.InventoryItemEntity
import com.example.data.repository.CampaignRepository
import com.example.domain.rules.CharacterSheetState
import com.example.domain.rules.CurrencyCodec
import com.example.domain.rules.CurrencyPurse
import com.example.domain.rules.EquipSlot
import com.example.domain.rules.InventoryEntry
import com.example.domain.rules.ItemCategory
import com.example.domain.rules.ItemContainer
import com.example.domain.rules.RulesEngine
import com.example.domain.rules.RulesetLoader
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InventoryFtsAndMochilaTest {

    private lateinit var db: GrimorioDatabase
    private lateinit var repo: CampaignRepository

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
        repo = CampaignRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun seedCampAndPlayer(initialGold: Int = 10): Pair<String, String> {
        val now = 1_000_000L
        db.campaignDao().upsertCampaign(
            CampaignEntity(
                id = "camp-bag",
                title = "Crônica da Mochila",
                genreTone = "Fantasia",
                settingDescription = "Estradas",
                campaignBible = "",
                styleGuide = "",
                lethalityLevel = "STANDARD",
                playStyle = "BALANCED",
                linesAndVeilsJson = "[]",
                aiCompanionsEnabled = false,
                rulesetPackId = "hybrid_d20_ptbr",
                enabledRuleModulesJson = "[\"classic_d20\"]",
                currentLocationId = null,
                currentLocationName = "Vila",
                worldTimeMinutes = 480L,
                lastProviderId = null,
                lastModelId = null,
                sessionZeroCompleted = true,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
            )
        )
        db.characterDao().upsertCharacter(
            CharacterEntity(
                id = "pc-bag",
                campaignId = "camp-bag",
                name = "Tarik",
                isPlayer = true,
                archetypeOrClass = "Mercador",
                level = 1,
                hpCurrent = 12,
                hpMax = 12,
                defenseAc = 12,
                stressCurrent = 0,
                stressMax = 10,
                woundsJson = "[]",
                attributesJson = "{\"FOR\":10,\"DES\":12,\"CON\":10,\"INT\":12,\"SAB\":12,\"CAR\":14}",
                skillsJson = "[]",
                conditionsJson = "[]",
                gold = initialGold,
                currencyJson = CurrencyCodec.toJson(CurrencyPurse(po = initialGold, pp = 5, pc = 3)),
                maxCarryWeight = 50.0,
                notes = "",
                updatedAtEpochMs = now,
            )
        )
        return "camp-bag" to "pc-bag"
    }

    @Test
    fun `currency purse normalizes PO PP PC and syncs with character gold`() = runBlocking {
        val (cid, _) = seedCampAndPlayer(initialGold = 10)
        val purse = CurrencyPurse(po = 1, pp = 12, pc = 25).normalized()
        // 1*100 + 12*10 + 25 = 245 cp -> 2 PO, 4 PP, 5 PC
        assertEquals(CurrencyPurse(po = 2, pp = 4, pc = 5), purse)

        repo.updateCurrencyPurse(cid, CurrencyPurse(po = 3, pp = 15, pc = 8))
        val updatedPlayer = db.characterDao().getPlayerCharacter(cid)!!
        assertEquals(4, updatedPlayer.gold) // 3 PO + 15 PP -> 4 PO 5 PP 8 PC
        val loadedPurse = CurrencyCodec.fromCharacter(updatedPlayer.currencyJson, updatedPlayer.gold)
        assertEquals(4, loadedPurse.po)
        assertEquals(5, loadedPurse.pp)
        assertEquals(8, loadedPurse.pc)
    }

    @Test
    fun `mount and stash containers do not count toward carried weight or slots`() {
        val engine = RulesEngine(RulesetLoader().loadDefault())
        val sheet = CharacterSheetState(
            id = "pc-1",
            name = "Tarik",
            level = 1,
            hpCurrent = 10,
            hpMax = 10,
            baseDefense = 12,
            stressCurrent = 0,
            stressMax = 10,
            attributes = mapOf("FOR" to 10), // 50 kg max, 10 slots max
            proficientSkills = emptySet(),
            wounds = emptyList(),
            conditions = emptySet(),
            gold = 0,
        )
        val items = listOf(
            InventoryEntry("1", "Corda", 1, 2.0, ItemContainer.BACKPACK, slots = 1.0),
            InventoryEntry("2", "Poção", 2, 0.5, ItemContainer.BELT, slots = 0.5),
            InventoryEntry("3", "Barril de Água", 1, 45.0, ItemContainer.MOUNT, slots = 6.0),
            InventoryEntry("4", "Armadura Reserva", 1, 30.0, ItemContainer.STASH, slots = 5.0),
        )

        val report = engine.computeEncumbrance(sheet, items)
        assertEquals(3.0, report.totalWeight, 0.01)
        assertEquals(2.0, report.carriedSlots, 0.01)
        assertEquals(75.0, report.storedWeight, 0.01)
        assertFalse(report.isOverburdened)
        assertFalse(report.isSlotOverburdened)
    }

    @Test
    fun `split stack move container sell item and FTS inventory search work together`() = runBlocking {
        val (cid, pid) = seedCampAndPlayer(initialGold = 5)
        val now = System.currentTimeMillis()
        val torches = InventoryItemEntity(
            id = "item-torch",
            campaignId = cid,
            ownerCharacterId = pid,
            name = "Tocha Resinosa",
            description = "Arde forte contra vento úmido",
            quantity = 6,
            unitWeight = 0.5,
            isEquipped = true,
            tagsJson = "[\"luz\",\"fogo\"]",
            category = ItemCategory.TOOL.name,
            containerId = ItemContainer.BELT.name,
            equipSlot = EquipSlot.OFF_HAND.name,
            slots = 0.5,
            valueCp = 25, // 2 PP 5 PC each
            notes = "Comprada no porto",
            updatedAtEpochMs = now,
        )
        val relic = InventoryItemEntity(
            id = "item-relic",
            campaignId = cid,
            ownerCharacterId = pid,
            name = "Astrolábio Élfico",
            description = "Instrumento astronômico de latão",
            quantity = 1,
            unitWeight = 1.2,
            isEquipped = false,
            tagsJson = "[\"raro\",\"navegacao\"]",
            category = ItemCategory.TREASURE.name,
            containerId = ItemContainer.BACKPACK.name,
            slots = 1.0,
            valueCp = 1200,
            notes = "Brilha sob estrelas",
            updatedAtEpochMs = now,
        )
        db.characterDao().upsertInventoryItem(torches)
        db.characterDao().upsertInventoryItem(relic)

        // FTS search across name / description / notes
        val torchHits = repo.searchInventoryIds(cid, "resinosa")
        assertEquals(listOf("item-torch"), torchHits)
        val starHits = repo.searchInventoryIds(cid, "estrelas")
        assertEquals(listOf("item-relic"), starHits)

        // Split stack of 6 torches into 4 + 2
        val splitCopy = repo.splitInventoryStack("item-torch", 2)
        assertNotNull(splitCopy)
        assertEquals(4, db.characterDao().getInventoryItem("item-torch")!!.quantity)
        assertEquals(2, splitCopy!!.quantity)

        // Moving to MOUNT unequips item
        repo.moveInventoryItemContainer("item-torch", ItemContainer.MOUNT)
        val moved = db.characterDao().getInventoryItem("item-torch")!!
        assertEquals(ItemContainer.MOUNT.name, moved.containerId)
        assertFalse(moved.isEquipped)
        assertEquals("", moved.equipSlot)

        // Sell 2 split torches for 50 cp (5 PP) and verify purse increases
        repo.sellInventoryItem(cid, splitCopy.id, sellQuantity = 2, totalSaleCp = 50)
        assertEquals(null, db.characterDao().getInventoryItem(splitCopy.id))
        val afterSellPlayer = db.characterDao().getPlayerCharacter(cid)!!
        val purseAfterSell = CurrencyCodec.fromCharacter(afterSellPlayer.currencyJson, afterSellPlayer.gold)
        // Initial was 10 PO 5 PP 3 PC = 1053 cp; +50 cp = 1103 cp -> 11 PO 0 PP 3 PC
        assertEquals(11, purseAfterSell.po)
        assertEquals(0, purseAfterSell.pp)
        assertEquals(3, purseAfterSell.pc)
        assertTrue(afterSellPlayer.gold == 11)
    }
}
