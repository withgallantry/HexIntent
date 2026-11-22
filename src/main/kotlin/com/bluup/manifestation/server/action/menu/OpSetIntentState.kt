package com.bluup.manifestation.server.action

import at.petrak.hexcasting.api.casting.castables.ConstMediaAction
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment
import at.petrak.hexcasting.api.casting.iota.Iota
import com.bluup.manifestation.server.MenuIntentState
import com.bluup.manifestation.server.MenuSessionRegistry
import com.bluup.manifestation.server.mishap.MishapNoMenuState
import com.bluup.manifestation.server.mishap.MishapUnknownIntentId
import net.minecraft.server.level.ServerPlayer

object OpSetIntentState : ConstMediaAction {
    override val argc = 2

    override fun execute(args: List<Iota>, env: CastingEnvironment): List<Iota> {
        val idIota = args[0]
        val value = args[1]
        val id = MenuIntentState.idFrom(idIota) ?: throw MenuIntentState.invalidId(idIota, 1)

        val player = env.castingEntity as? ServerPlayer ?: throw MishapNoMenuState()
        val session = MenuSessionRegistry.stateSessionFor(player) ?: throw MishapNoMenuState()
        val index = session.indexOf(id) ?: throw MishapUnknownIntentId(id.toString())

        session.setState(index, MenuIntentState.fromIota(session.entry(index), value, env.world))
        return listOf()
    }
}
