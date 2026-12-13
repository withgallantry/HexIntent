package com.bluup.manifestation.server.action

import at.petrak.hexcasting.api.casting.castables.ConstMediaAction
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment
import at.petrak.hexcasting.api.casting.iota.Iota
import com.bluup.manifestation.server.mishap.MishapRequiresCasterWill
import com.bluup.manifestation.server.splinter.SplinterOwner
import com.bluup.manifestation.server.splinter.SplinterRuntime

object OpDestroySplinters : ConstMediaAction {
    override val argc = 0

    override fun execute(args: List<Iota>, env: CastingEnvironment): List<Iota> {
        val owner = SplinterOwner.resolve(env) ?: throw MishapRequiresCasterWill()
        SplinterRuntime.removeAll(owner.server, owner.id)
        return listOf()
    }
}
