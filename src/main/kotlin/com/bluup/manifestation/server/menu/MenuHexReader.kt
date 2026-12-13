package com.bluup.manifestation.server

import at.petrak.hexcasting.api.casting.eval.sideeffects.OperatorSideEffect
import at.petrak.hexcasting.api.casting.eval.vm.CastingImage
import at.petrak.hexcasting.api.casting.eval.vm.CastingVM
import at.petrak.hexcasting.api.casting.eval.vm.FrameEvaluate
import at.petrak.hexcasting.api.casting.eval.vm.SpellContinuation
import at.petrak.hexcasting.api.casting.iota.Iota
import at.petrak.hexcasting.api.casting.iota.IotaType
import at.petrak.hexcasting.api.casting.iota.ListIota
import at.petrak.hexcasting.api.casting.mishaps.Mishap
import at.petrak.hexcasting.api.casting.mishaps.MishapEvalTooMuch
import at.petrak.hexcasting.api.casting.mishaps.MishapInvalidIota
import at.petrak.hexcasting.api.casting.mishaps.MishapStackSize
import at.petrak.hexcasting.api.mod.HexConfig
import com.bluup.manifestation.common.menu.MenuPayload
import com.bluup.manifestation.server.mishap.MishapMenuHexFailed
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.MinecraftServer

object MenuHexReader {

    sealed interface Reading

    class Menu(val payload: MenuPayload, val image: CompoundTag) : Reading

    class NoMenu(val mishap: Mishap) : Reading

    private var server: MinecraftServer? = null

    private var stepsLeft = 0
    private var stepsTick = -1

    fun register() {
        ServerLifecycleEvents.SERVER_STARTING.register(ServerLifecycleEvents.ServerStarting { started ->
            server = started
            stepsTick = -1
        })
        ServerLifecycleEvents.SERVER_STOPPED.register(ServerLifecycleEvents.ServerStopped { _ ->
            server = null
        })
    }

    fun read(hex: Iota): Reading {
        val server = server
        if (hex !is ListIota || server == null || !server.isSameThread) {
            return notAMenu(hex)
        }
        if (stepsTick != server.tickCount) {
            stepsTick = server.tickCount
            stepsLeft = HexConfig.server().maxOpCount()
        }

        val world = server.overworld()
        val env = MenuReadingEnv(world)
        val vm = CastingVM(CastingImage(), env)
        var continuation: SpellContinuation = SpellContinuation.Done.pushFrame(FrameEvaluate(hex.list, false))
        while (continuation is SpellContinuation.NotDone) {
            if (stepsLeft <= 0) {
                return failed(env, MishapEvalTooMuch())
            }
            stepsLeft--

            val result = continuation.frame.evaluate(continuation.next, world, vm)
            for (effect in result.sideEffects) {
                if (effect is OperatorSideEffect.DoMishap) {
                    return failed(env, effect.mishap, effect.errorCtx)
                }
            }
            result.newData?.let { vm.image = it }
            if (IotaType.isTooLargeToSerialize(vm.image.stack)) {
                return failed(env, MishapStackSize())
            }
            env.opened?.let { return it }
            continuation = result.continuation
        }
        return notAMenu(hex)
    }

    private fun notAMenu(iota: Iota): NoMenu = NoMenu(MishapInvalidIota.of(iota, 0, "manifestation.menu"))

    private fun failed(
        env: MenuReadingEnv,
        mishap: Mishap,
        context: Mishap.Context = Mishap.Context(null, null)
    ): NoMenu = NoMenu(MishapMenuHexFailed(mishap.errorMessageWithName(env, context)))
}
