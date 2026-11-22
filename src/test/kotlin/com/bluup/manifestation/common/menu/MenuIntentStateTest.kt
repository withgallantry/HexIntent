package com.bluup.manifestation.common.menu

import io.netty.buffer.Unpooled
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.world.InteractionHand
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class MenuIntentStateTest {

    @Test
    fun numericIdsMatchDefaultIndexWithinHexTolerance() {
        assertEquals(MenuStateId.ofIndex(1), MenuStateId.ofNumber(1.0))
        assertEquals(MenuStateId.ofIndex(1), MenuStateId.ofNumber(1.00001))
        assertEquals(MenuStateId.ofIndex(1).hashCode(), MenuStateId.ofNumber(1.00001).hashCode())
        assertEquals(MenuStateId.ofNumber(0.0), MenuStateId.ofNumber(-0.0))
        assertNotEquals(MenuStateId.ofIndex(1), MenuStateId.ofIndex(2))
    }

    @Test
    fun numberAndStringIdsNeverCollide() {
        assertNotEquals(MenuStateId.ofIndex(1), MenuStateId.ofString("1"))
        assertEquals(MenuStateId.ofString("name"), MenuStateId.ofString("name"))
        assertEquals("3", MenuStateId.ofIndex(3).toString())
        assertEquals("\"name\"", MenuStateId.ofString("name").toString())
    }

    @Test
    fun sliderStateClampsToRange() {
        val slider = MenuEntry.slider(Component.literal("s"), 0.0, 10.0, 5.0)
        assertEquals(10.0, MenuEntryState.slider(42.0).sanitizedFor(slider).number())
        assertEquals(0.0, MenuEntryState.slider(-3.0).sanitizedFor(slider).number())
        assertEquals(5.0, MenuEntryState.slider(Double.NaN).sanitizedFor(slider).number())
    }

    @Test
    fun selectListDropsUnknownOptionsAndHonoursSingleSelect() {
        val options = listOf(Component.literal("a"), Component.literal("b"), Component.literal("c"))
        val stored = options.map { StoredIota(net.minecraft.nbt.CompoundTag()) }
        val single = MenuEntry.selectList(Component.literal("l"), stored, options, 3, false)
        val multi = MenuEntry.selectList(Component.literal("l"), stored, options, 3, true)

        val picked = MenuEntryState.selectList(listOf(2, 7, 0, 2))
        assertEquals(listOf(0, 2), picked.sanitizedFor(multi).selection())
        assertEquals(listOf(0), picked.sanitizedFor(single).selection())
    }

    @Test
    fun mismatchedKindFallsBackToInitialState() {
        val checkbox = MenuEntry.checkbox(Component.literal("c"), true)
        val state = MenuEntryState.text(MenuEntry.Kind.INPUT, "hello").sanitizedFor(checkbox)
        assertEquals(MenuEntry.Kind.CHECKBOX, state.kind())
        assertTrue(state.checked())
    }

    @Test
    fun initialNumericStateUsesExistingDefaultFormatting() {
        val numeric = MenuEntry.numericInput(Component.literal("n"), 3.14159)
        assertEquals("3.14", MenuEntryState.initial(numeric).text())
        assertEquals("", MenuEntryState.initial(MenuEntry.numericInput(Component.literal("n"), null)).text())
        assertEquals("3.14159", MenuEntryState.formatNumberPrecise(3.14159))
        assertEquals("7", MenuEntryState.formatNumberPrecise(7.0))
    }

    @Test
    fun statesRoundTripOverTheWire() {
        val states = listOf(
            MenuEntryState.text(MenuEntry.Kind.INPUT, "typed"),
            MenuEntryState.text(MenuEntry.Kind.NUMERIC_INPUT, "12.5"),
            MenuEntryState.slider(0.25),
            MenuEntryState.checkbox(true),
            MenuEntryState.dropdown(2),
            MenuEntryState.selectList(listOf(3, 1)),
            MenuEntryState.label(MenuEntry.Kind.SECTION, Component.literal("Count: 4"))
        )
        val buf = FriendlyByteBuf(Unpooled.buffer())
        states.forEach { it.write(buf) }

        val read = states.map { MenuEntryState.read(buf) }
        assertFalse(buf.isReadable)
        assertEquals("typed", read[0].text())
        assertEquals("12.5", read[1].text())
        assertEquals(0.25, read[2].number())
        assertTrue(read[3].checked())
        assertEquals(2, read[4].index())
        assertEquals(listOf(1, 3), read[5].selection())
        assertEquals("Count: 4", read[6].label().string)
    }

    @Test
    fun keepOpenFlagSurvivesPayloadRoundTrip() {
        val payload = payloadOf(
            MenuEntry.button(Component.literal("submit"), listOf(StoredIota(net.minecraft.nbt.CompoundTag()))),
            MenuEntry.button(Component.literal("stay"), listOf(StoredIota(net.minecraft.nbt.CompoundTag())), true)
        )
        val buf = FriendlyByteBuf(Unpooled.buffer())
        payload.write(buf)

        val read = MenuPayload.read(buf)
        assertFalse(read.entries()[0].keepOpen())
        assertTrue(read.entries()[1].keepOpen())
        assertFalse(buf.isReadable)
    }

    private fun payloadOf(vararg entries: MenuEntry): MenuPayload = MenuPayload(
        Component.literal("t"),
        entries.toList(),
        MenuPayload.Layout.LIST,
        MenuPayload.Theme.RITUAL,
        1,
        InteractionHand.MAIN_HAND,
        MenuPayload.DispatchSource.STAFF,
        UUID.randomUUID()
    )
}
