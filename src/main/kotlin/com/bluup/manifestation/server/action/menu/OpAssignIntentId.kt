package com.bluup.manifestation.server.action

import at.petrak.hexcasting.api.casting.castables.ConstMediaAction
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment
import at.petrak.hexcasting.api.casting.iota.Iota
import at.petrak.hexcasting.api.casting.mishaps.MishapInvalidIota
import com.bluup.manifestation.server.MenuIntentState
import com.bluup.manifestation.server.iota.UiButtonIota
import com.bluup.manifestation.server.iota.UiCheckboxIota
import com.bluup.manifestation.server.iota.UiDropdownIota
import com.bluup.manifestation.server.iota.UiIdentifiedIota
import com.bluup.manifestation.server.iota.UiInputIota
import com.bluup.manifestation.server.iota.UiNumericInputIota
import com.bluup.manifestation.server.iota.UiSectionIota
import com.bluup.manifestation.server.iota.UiSelectListIota
import com.bluup.manifestation.server.iota.UiSliderIota
import net.minecraft.network.chat.Component

object OpAssignIntentId : ConstMediaAction {
    override val argc = 2

    override fun execute(args: List<Iota>, env: CastingEnvironment): List<Iota> {
        val intent = args[0]
        val idIota = args[1]
        if (!isIntent(intent)) {
            throw MishapInvalidIota(intent, 1, Component.translatable("hexcasting.mishap.invalid_value.manifestation.intent"))
        }
        MenuIntentState.idFrom(idIota) ?: throw MenuIntentState.invalidId(idIota, 0)
        return listOf(UiIdentifiedIota(idIota, intent))
    }

    private fun isIntent(iota: Iota): Boolean = when (iota) {
        is UiIdentifiedIota,
        is UiButtonIota,
        is UiInputIota,
        is UiNumericInputIota,
        is UiSliderIota,
        is UiCheckboxIota,
        is UiSelectListIota,
        is UiDropdownIota,
        is UiSectionIota -> true
        else -> false
    }
}
