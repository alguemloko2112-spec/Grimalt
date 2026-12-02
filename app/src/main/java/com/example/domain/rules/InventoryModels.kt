package com.example.domain.rules

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

enum class ItemCategory(val labelPtBr: String) {
    WEAPON("Arma"),
    ARMOR("Armadura"),
    SHIELD("Escudo"),
    POTION("Poção / Consumível"),
    TOOL("Ferramenta"),
    TREASURE("Tesouro / Joia"),
    QUEST("Item de Missão"),
    GERAL("Geral");

    companion object {
        fun fromRaw(raw: String): ItemCategory =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: GERAL
    }
}

enum class ItemContainer(
    val labelPtBr: String,
    val countsTowardEncumbrance: Boolean,
) {
    BACKPACK("Mochila", countsTowardEncumbrance = true),
    BELT("Cinto (Rápido)", countsTowardEncumbrance = true),
    MOUNT("Montaria / Alforje", countsTowardEncumbrance = false),
    STASH("Baú / Cofre", countsTowardEncumbrance = false);

    companion object {
        fun fromRaw(raw: String): ItemContainer =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BACKPACK
    }
}

enum class EquipSlot(val labelPtBr: String) {
    NONE("Nenhum"),
    MAIN_HAND("Mão Principal"),
    OFF_HAND("Mão Secundária"),
    ARMOR("Corpo / Armadura"),
    ACCESSORY("Acessório");

    companion object {
        fun fromRaw(raw: String): EquipSlot =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NONE
    }
}

@JsonClass(generateAdapter = true)
data class CurrencyPurse(
    val po: Int = 0,
    val pp: Int = 0,
    val pc: Int = 0,
) {
    val totalCp: Int get() = (po.coerceAtLeast(0) * 100) + (pp.coerceAtLeast(0) * 10) + pc.coerceAtLeast(0)

    fun normalized(): CurrencyPurse {
        val total = totalCp
        return CurrencyPurse(
            po = total / 100,
            pp = (total % 100) / 10,
            pc = total % 10,
        )
    }

    fun addCp(deltaCp: Int): CurrencyPurse {
        val next = (totalCp + deltaCp).coerceAtLeast(0)
        return CurrencyPurse(
            po = next / 100,
            pp = (next % 100) / 10,
            pc = next % 10,
        )
    }

    fun formatPtBr(): String = "$po PO · $pp PP · $pc PC"

    companion object {
        fun fromTotalCp(totalCp: Int): CurrencyPurse = CurrencyPurse().addCp(totalCp)

        fun formatValueCp(valueCp: Int): String {
            if (valueCp <= 0) return "Sem valor"
            val p = fromTotalCp(valueCp)
            return buildList {
                if (p.po > 0) add("${p.po} PO")
                if (p.pp > 0) add("${p.pp} PP")
                if (p.pc > 0) add("${p.pc} PC")
            }.joinToString(" ")
        }
    }
}

object CurrencyCodec {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val adapter = moshi.adapter(CurrencyPurse::class.java)

    fun fromCharacter(currencyJson: String, legacyGold: Int): CurrencyPurse {
        if (currencyJson.isBlank() || currencyJson.trim() == "{}") {
            return CurrencyPurse(po = legacyGold.coerceAtLeast(0), pp = 0, pc = 0)
        }
        val parsed = try {
            adapter.fromJson(currencyJson)
        } catch (_: Throwable) {
            null
        } ?: return CurrencyPurse(po = legacyGold.coerceAtLeast(0))

        // If caller explicitly mutated legacy gold outside purse UI, keep PO in sync
        return if (parsed.po != legacyGold && parsed.pp == 0 && parsed.pc == 0) {
            CurrencyPurse(po = legacyGold.coerceAtLeast(0))
        } else {
            CurrencyPurse(
                po = parsed.po.coerceAtLeast(0),
                pp = parsed.pp.coerceAtLeast(0),
                pc = parsed.pc.coerceAtLeast(0),
            )
        }
    }

    fun toJson(purse: CurrencyPurse): String = adapter.toJson(purse.normalized())
}

object InventoryPropertiesCodec {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val listAdapter = moshi.adapter<List<String>>(
        Types.newParameterizedType(List::class.java, String::class.java)
    )

    fun parseList(json: String): List<String> = try {
        listAdapter.fromJson(json).orEmpty()
    } catch (_: Throwable) {
        emptyList()
    }

    fun toJson(items: List<String>): String = listAdapter.toJson(items)
}
