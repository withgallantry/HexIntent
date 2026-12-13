package com.bluup.manifestation.server

import at.petrak.hexcasting.api.casting.eval.CastingEnvironment
import at.petrak.hexcasting.api.casting.eval.env.CircleCastEnv
import at.petrak.hexcasting.api.casting.eval.vm.CastingImage
import at.petrak.hexcasting.api.casting.eval.vm.CastingVM
import at.petrak.hexcasting.api.casting.iota.Iota
import com.bluup.manifestation.common.menu.MenuEntry
import com.bluup.manifestation.common.menu.MenuEntryState
import com.bluup.manifestation.common.menu.MenuPayload
import com.bluup.manifestation.common.menu.ProjectedMenu
import com.bluup.manifestation.common.menu.ProjectionHost
import com.bluup.manifestation.server.block.CircleProjectorBlockEntity
import com.bluup.manifestation.server.block.IntentProjectorBlockEntity
import com.bluup.manifestation.server.projector.CircleChoice
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.Vec3
import java.util.UUID

object IntentProjection {

    private const val CLICK_REACH = 10.0

    fun panelCenter(pos: BlockPos): Vec3 = Vec3(pos.x + 0.5, pos.y + 2.6, pos.z + 0.5)

    fun handleEdit(player: ServerPlayer, pos: BlockPos, menuId: UUID, edits: Map<Int, MenuEntryState>) {
        val level = player.serverLevel()
        if (!level.isLoaded(pos)) {
            return
        }
        val host = level.getBlockEntity(pos) ?: return
        val menu = (host as? ProjectionHost)?.projection() ?: return
        if (menu.id() != menuId) {
            return
        }
        if (canUse(player, pos)) {
            val entries = menu.payload().entries()
            ProjectionSync.apply(host, menu, edits.filterKeys { it in entries.indices && isInput(entries[it]) })
        }
        ProjectionSync.answer(player, pos, menu, edits.keys)
    }

    private fun canUse(player: ServerPlayer, pos: BlockPos): Boolean {
        return player.isAlive
            && !player.isSpectator
            && player.eyePosition.distanceToSqr(panelCenter(pos)) <= CLICK_REACH * CLICK_REACH
    }

    fun handleClick(
        player: ServerPlayer,
        pos: BlockPos,
        menuId: UUID,
        entryIndex: Int,
        inputOrder: List<Int>
    ) {
        val level = player.serverLevel()
        if (!player.isAlive || player.isSpectator || !level.isLoaded(pos)) {
            return
        }
        val host = level.getBlockEntity(pos) as? ProjectionHost ?: return
        val menu = host.projection()
        if (menu == null || menu.id() != menuId) {
            player.displayClientMessage(Component.translatable("message.manifestation.intent_projector.changed"), true)
            return
        }
        if (!canUse(player, pos)) {
            return
        }
        val entry = menu.payload().entries().getOrNull(entryIndex) ?: return
        if (!entry.isButton) {
            return
        }

        when (host) {
            is IntentProjectorBlockEntity -> runInstalled(player, pos, host, menu, entry, inputOrder)
            is CircleProjectorBlockEntity -> chooseForCircle(player, host, menu, entryIndex, inputOrder)
        }
    }

    private fun runInstalled(
        player: ServerPlayer,
        pos: BlockPos,
        projector: IntentProjectorBlockEntity,
        menu: ProjectedMenu,
        entry: MenuEntry,
        inputOrder: List<Int>
    ) {
        val level = player.serverLevel()
        val iotas: List<Iota> = entry.actions().map { it.toIota(level) }
        if (iotas.isEmpty()) {
            return
        }

        val env = ProjectedMenuCastEnv(player, pos)
        val session = sessionFor(menu, env)
        val storedImage = menu.image() ?: CompoundTag()
        val image = if (storedImage.isEmpty) CastingImage() else CastingImage.loadFromNbt(storedImage, level)
        MenuActionDispatcher.dispatchProjected(
            player, env, session, image, inputsFor(session, menu, iotas, inputOrder, level), iotas
        )

        if (!projector.isRemoved && projector.projection() === menu) {
            ProjectionSync.apply(projector, menu, session.drainDirty().toMap())
        }
    }

    private fun chooseForCircle(
        player: ServerPlayer,
        projector: CircleProjectorBlockEntity,
        menu: ProjectedMenu,
        entryIndex: Int,
        inputOrder: List<Int>
    ) {
        if (projector.choose(CircleChoice(player.uuid, menu, entryIndex, inputOrder))) {
            player.serverLevel().playSound(
                null, projector.blockPos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0f, 1.2f
            )
        } else {
            player.displayClientMessage(Component.translatable("message.manifestation.intent_projector.changed"), true)
        }
    }

    fun runChoice(choice: CircleChoice, image: CastingImage, circle: CircleCastEnv): CastingImage? {
        val level = circle.world
        val menu = choice.menu()
        val entry = menu.payload().entries().getOrNull(choice.button()) ?: return image
        val iotas = entry.actions().map { it.toIota(level) }

        val chooser = level.getEntity(choice.chooser()) as? ServerPlayer
        val env = CircleChoiceCastEnv(level, circle.circleState(), chooser)
        val session = sessionFor(menu, env)
        val left = menu.image()?.takeIf { !it.isEmpty }?.let { CastingImage.loadFromNbt(it, level).stack } ?: emptyList()
        val start = image.copy(
            stack = image.stack + left + inputsFor(session, menu, iotas, choice.inputOrder(), level)
        )
        if (iotas.isEmpty()) {
            return start
        }

        val vm = CastingVM(start, env)
        val result = if (chooser == null) {
            vm.queueExecuteAndWrapIotas(iotas, level)
        } else {
            MenuSessionRegistry.withDispatch(chooser, session) { vm.queueExecuteAndWrapIotas(iotas, level) }
        }
        return if (result.resolutionType.success) vm.image else null
    }

    private fun sessionFor(menu: ProjectedMenu, env: CastingEnvironment): MenuSession {
        val session = MenuSession(
            token = menu.id(),
            hand = InteractionHand.MAIN_HAND,
            source = MenuPayload.DispatchSource.PACKAGED_ITEM,
            expiresAtMs = Long.MAX_VALUE,
            circleContext = null,
            image = menu.image() ?: CompoundTag(),
            env = env,
            heldStack = ItemStack.EMPTY,
            menuEntries = menu.payload().entries()
        )
        for (index in 0 until menu.size()) {
            session.setState(index, menu.state(index))
        }
        session.drainDirty()
        return session
    }

    private fun inputsFor(
        session: MenuSession,
        menu: ProjectedMenu,
        iotas: List<Iota>,
        inputOrder: List<Int>,
        level: ServerLevel
    ): List<Iota> {
        if (MenuIntentState.usesStateRead(iotas)) {
            return emptyList()
        }
        val entries = menu.payload().entries()
        return inputOrder.distinct().sorted()
            .filter { it in entries.indices && isInput(entries[it]) }
            .map { MenuIntentState.toIota(entries[it], session.state(it), level) }
    }

    private fun isInput(entry: MenuEntry): Boolean = !entry.isButton && !entry.isSection
}
