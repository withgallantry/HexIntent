package com.bluup.manifestation.server.action

import at.petrak.hexcasting.api.casting.castables.ConstMediaAction
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment
import at.petrak.hexcasting.api.casting.iota.Iota
import com.bluup.manifestation.server.mishap.MishapRequiresSplinterWill
import com.bluup.manifestation.server.splinter.SplinterEnvironment
import com.bluup.manifestation.server.splinter.SplinterRuntime

object OpDestroyCurrentSplinter : ConstMediaAction {
    override val argc = 0

    override fun execute(args: List<Iota>, env: CastingEnvironment): List<Iota> {
        val splinterEnv = env as? SplinterEnvironment ?: throw MishapRequiresSplinterWill()
        val owner = splinterEnv.splinterOwner
        SplinterRuntime.remove(owner.server, owner.id, splinterEnv.sourceSplinterId)
        return listOf()
    }
}