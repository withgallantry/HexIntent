package com.bluup.manifestation.server.action

import at.petrak.hexcasting.api.casting.castables.ConstMediaAction
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment
import at.petrak.hexcasting.api.casting.iota.Iota
import at.petrak.hexcasting.api.casting.iota.NullIota
import com.bluup.manifestation.server.MenuIntentState
import com.bluup.manifestation.server.MenuSessionRegistry
import com.bluup.manifestation.server.mishap.MishapNoMenuState
import net.minecraft.server.level.ServerPlayer

object OpReadIntentState : ConstMediaAction {
    override val argc = 1

    override fun execute(args: List<Iota>, env: CastingEnvironment): List<Iota> {
        val idIota = args[0]
        val id = MenuIntentState.idFrom(idIota) ?: throw MenuIntentState.invalidId(idIota, 0)

        val player = env.castingEntity as? ServerPlayer ?: throw MishapNoMenuState()
        val session = MenuSessionRegistry.stateSessionFor(player) ?: throw MishapNoMenuState()
        val index = session.indexOf(id) ?: return listOf(NullIota())

        return listOf(MenuIntentState.toIota(session.entry(index), session.state(index), env.world))
    }
}
