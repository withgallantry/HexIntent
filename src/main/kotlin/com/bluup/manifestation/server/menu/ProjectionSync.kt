package com.bluup.manifestation.server

import com.bluup.manifestation.common.ManifestationNetworking
import com.bluup.manifestation.common.menu.MenuEntryState
import com.bluup.manifestation.common.menu.ProjectedMenu
import com.bluup.manifestation.common.menu.ProjectionHost
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs
import net.fabricmc.fabric.api.networking.v1.PlayerLookup
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.core.BlockPos
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.level.block.entity.BlockEntity
import java.util.TreeSet
import java.util.UUID

object ProjectionSync {

    private class Changes(val menuId: UUID) {
        val entries = TreeSet<Int>()
    }

    private val changed = LinkedHashMap<BlockEntity, Changes>()

    fun register() {
        ServerTickEvents.END_SERVER_TICK.register(ServerTickEvents.EndTick { _ -> flush() })
        ServerLifecycleEvents.SERVER_STOPPED.register(ServerLifecycleEvents.ServerStopped { _ -> changed.clear() })
    }

    fun apply(host: BlockEntity, menu: ProjectedMenu, states: Map<Int, MenuEntryState>) {
        for ((index, state) in states) {
            if (index !in 0 until menu.size()) {
                continue
            }
            val before = menu.state(index)
            menu.setState(index, state)
            if (ProjectedMenu.sameState(before, menu.state(index))) {
                continue
            }
            var changes = changed[host]
            if (changes == null || changes.menuId != menu.id()) {
                changes = Changes(menu.id())
                changed[host] = changes
            }
            changes.entries.add(index)
            host.setChanged()
        }
    }

    fun answer(player: ServerPlayer, pos: BlockPos, menu: ProjectedMenu, entries: Collection<Int>) {
        ServerPlayNetworking.send(player, ManifestationNetworking.PROJECTOR_STATE_S2C, write(pos, menu, entries, true))
    }

    private fun flush() {
        if (changed.isEmpty()) {
            return
        }
        for ((host, changes) in changed) {
            val menu = (host as? ProjectionHost)?.projection()
            if (host.isRemoved || menu == null || menu.id() != changes.menuId) {
                continue
            }
            val buf = write(host.blockPos, menu, changes.entries, false)
            for (viewer in PlayerLookup.tracking(host)) {
                ServerPlayNetworking.send(viewer, ManifestationNetworking.PROJECTOR_STATE_S2C, buf)
            }
        }
        changed.clear()
    }

    private fun write(pos: BlockPos, menu: ProjectedMenu, entries: Collection<Int>, answer: Boolean): FriendlyByteBuf {
        val known = entries.filter { it in 0 until menu.size() }
        val buf = PacketByteBufs.create()
        buf.writeBlockPos(pos)
        buf.writeUUID(menu.id())
        buf.writeBoolean(answer)
        buf.writeVarInt(known.size)
        for (index in known) {
            buf.writeVarInt(index)
            menu.state(index).write(buf)
        }
        return buf
    }
}
