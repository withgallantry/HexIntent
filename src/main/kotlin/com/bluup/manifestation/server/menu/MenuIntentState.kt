package com.bluup.manifestation.server

import at.petrak.hexcasting.api.casting.iota.BooleanIota
import at.petrak.hexcasting.api.casting.iota.DoubleIota
import at.petrak.hexcasting.api.casting.iota.Iota
import at.petrak.hexcasting.api.casting.iota.ListIota
import at.petrak.hexcasting.api.casting.iota.NullIota
import at.petrak.hexcasting.api.casting.iota.PatternIota
import at.petrak.hexcasting.api.casting.mishaps.MishapInvalidIota
import at.petrak.hexcasting.common.lib.hex.HexActions
import com.bluup.manifestation.Manifestation
import com.bluup.manifestation.common.menu.MenuEntry
import com.bluup.manifestation.common.menu.MenuEntryState
import com.bluup.manifestation.common.menu.MenuStateId
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import ram.talia.moreiotas.api.casting.iota.StringIota

object MenuIntentState {
    const val READ_STATE_ACTION = "read_intent_state"

    private val readStateSignature: String? by lazy {
        HexActions.REGISTRY.get(Manifestation.id(READ_STATE_ACTION))?.prototype?.anglesSignature()
    }

    fun idFrom(iota: Iota): MenuStateId? = when (iota) {
        is DoubleIota -> MenuStateId.ofNumber(iota.double)
        is StringIota -> MenuStateId.ofString(iota.string)
        else -> null
    }

    fun invalidId(iota: Iota, reverseIdx: Int): MishapInvalidIota =
        MishapInvalidIota(iota, reverseIdx, Component.translatable("hexcasting.mishap.invalid_value.manifestation.intent_id"))

    fun usesStateRead(actions: List<Iota>): Boolean {
        val signature = readStateSignature ?: return false
        return actions.any { it is PatternIota && it.pattern.anglesSignature() == signature }
    }

    fun toIota(entry: MenuEntry, state: MenuEntryState, world: ServerLevel): Iota = when (entry.kind()) {
        MenuEntry.Kind.INPUT ->
            if (state.text().isEmpty()) NullIota() else StringIota.makeUnchecked(state.text())

        MenuEntry.Kind.NUMERIC_INPUT ->
            parseStrictDouble(state.text())?.let { DoubleIota(it) } ?: NullIota()

        MenuEntry.Kind.SLIDER -> DoubleIota(state.number())

        MenuEntry.Kind.CHECKBOX -> DoubleIota(if (state.checked()) 1.0 else 0.0)

        MenuEntry.Kind.DROPDOWN -> {
            val options = entry.dropdownOptions()
            if (options.isEmpty()) NullIota()
            else StringIota.makeUnchecked(options[state.index().coerceIn(0, options.size - 1)].string)
        }

        MenuEntry.Kind.SELECT_LIST -> {
            val options = entry.selectOptions()
            ListIota(state.selection().filter { it in options.indices }.map { options[it].toIota(world) })
        }

        MenuEntry.Kind.BUTTON, MenuEntry.Kind.SECTION -> StringIota.makeUnchecked(state.label().string)
    }

    fun fromIota(entry: MenuEntry, value: Iota, world: ServerLevel): MenuEntryState = when (entry.kind()) {
        MenuEntry.Kind.INPUT -> MenuEntryState.text(MenuEntry.Kind.INPUT, textOf(value))

        MenuEntry.Kind.NUMERIC_INPUT -> when (value) {
            is NullIota -> MenuEntryState.text(MenuEntry.Kind.NUMERIC_INPUT, "")
            is DoubleIota -> MenuEntryState.text(MenuEntry.Kind.NUMERIC_INPUT, MenuEntryState.formatNumberPrecise(value.double))
            else -> throw invalidValue(value, "number_or_null")
        }

        MenuEntry.Kind.SLIDER -> when (value) {
            is DoubleIota -> MenuEntryState.slider(value.double)
            else -> throw invalidValue(value, "number")
        }

        MenuEntry.Kind.CHECKBOX -> when (value) {
            is BooleanIota -> MenuEntryState.checkbox(value.bool)
            is DoubleIota -> MenuEntryState.checkbox(value.double != 0.0)
            else -> throw invalidValue(value, "boolean_or_number")
        }

        MenuEntry.Kind.DROPDOWN -> {
            val options = entry.dropdownOptions()
            val index = when (value) {
                is DoubleIota -> Math.round(value.double).toInt().takeIf { it in options.indices }
                is StringIota -> options.indexOfFirst { it.string == value.string }.takeIf { it >= 0 }
                else -> null
            } ?: throw invalidValue(value, "dropdown_option")
            MenuEntryState.dropdown(index)
        }

        MenuEntry.Kind.SELECT_LIST -> {
            val wanted: List<Iota> = when (value) {
                is NullIota -> emptyList()
                is ListIota -> value.list.toList()
                else -> listOf(value)
            }
            val options = entry.selectOptions().map { it.toIota(world) }
            val selected = mutableListOf<Int>()
            for (candidate in wanted) {
                val match = options.indices.firstOrNull { it !in selected && Iota.tolerates(options[it], candidate) }
                if (match != null) {
                    selected.add(match)
                }
            }
            MenuEntryState.selectList(selected)
        }

        MenuEntry.Kind.BUTTON, MenuEntry.Kind.SECTION -> MenuEntryState.label(entry.kind(), value.display())
    }

    private fun textOf(value: Iota): String = when (value) {
        is NullIota -> ""
        is StringIota -> value.string
        else -> value.display().string
    }

    private fun invalidValue(value: Iota, expected: String): MishapInvalidIota =
        MishapInvalidIota(value, 0, Component.translatable("hexcasting.mishap.invalid_value.manifestation.intent_state.$expected"))

    private fun parseStrictDouble(text: String): Double? {
        if (text.isBlank()) {
            return null
        }
        return text.toDoubleOrNull()?.takeIf { it.isFinite() }
    }
}
