package com.bluup.manifestation.server
import net.minecraft.nbt.CompoundTag
import at.petrak.hexcasting.api.casting.circles.BlockEntityAbstractImpetus
import com.bluup.manifestation.Manifestation
import com.bluup.manifestation.common.ManifestationNetworking
import com.bluup.manifestation.common.menu.MenuEntry
import com.bluup.manifestation.common.menu.MenuEntryState
import com.bluup.manifestation.common.menu.MenuPayload
import com.bluup.manifestation.common.menu.MenuStateId
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import java.util.UUID

/**
 * One manifested menu on the server: how to dispatch its buttons, plus the
 * global intent state that Read/Set Intent State work against.
 *
 * The client owns what the player types, so each button click sends every
 * input's state and [applyClientStates] adopts it. Set Intent State goes the
 * other way: [setState] records the change and marks it dirty, and
 * [MenuSessionRegistry.flushStateUpdates] pushes dirty entries to the open
 * screen at the end of the server tick. Buttons and sections hold their label
 * as state, which only the server changes.
 */
class MenuSession internal constructor(
    val token: UUID,
    val hand: InteractionHand,
    val source: MenuPayload.DispatchSource,
    var expiresAtMs: Long,
    val circleContext: MenuSessionRegistry.CircleContext?,
    val image: CompoundTag,
    private val menuEntries: List<MenuEntry>
) {
    private val idToIndex: Map<MenuStateId, Int> = buildMap {
        menuEntries.forEachIndexed { index, entry ->
            val id = entry.stateId() ?: return@forEachIndexed
            putIfAbsent(id, index)
        }
    }
    private val states: Array<MenuEntryState> = Array(menuEntries.size) { MenuEntryState.initial(menuEntries[it]) }
    private val dirty = LinkedHashSet<Int>()

    fun indexOf(id: MenuStateId): Int? = idToIndex[id]

    fun entry(index: Int): MenuEntry = menuEntries[index]

    fun state(index: Int): MenuEntryState = states[index]

    /** Hex-driven change: stored, then sent to the client on the next flush. */
    fun setState(index: Int, state: MenuEntryState) {
        states[index] = state.sanitizedFor(menuEntries[index])
        dirty.add(index)
    }

    /**
     * Adopt the client's view of its inputs. Labels are ignored because only
     * the server changes them. Entries with a hex write still waiting to be
     * sent keep that write: the client's copy predates it.
     */
    fun applyClientStates(clientStates: Map<Int, MenuEntryState>) {
        for ((index, state) in clientStates) {
            if (index < 0 || index >= menuEntries.size || index in dirty) {
                continue
            }
            val entry = menuEntries[index]
            if (entry.isButton || entry.isSection || state.kind() != entry.kind()) {
                continue
            }
            states[index] = state.sanitizedFor(entry)
        }
    }

    internal fun drainDirty(): List<Pair<Int, MenuEntryState>> {
        if (dirty.isEmpty()) {
            return emptyList()
        }
        val out = dirty.map { it to states[it] }
        dirty.clear()
        return out
    }
}

object MenuSessionRegistry {
    private const val SESSION_TTL_MS = 45_000L

    data class CircleContext(val dimensionId: String, val impetusPos: BlockPos)


    data class DispatchContext(
        val hand: InteractionHand,
        val source: MenuPayload.DispatchSource,
        val circleContext: CircleContext?,
        val image: CompoundTag,
        val session: MenuSession
    )

    data class ResolveResult(
        val dispatch: DispatchContext?,
        val rejectMessage: Component?
    )

    private val byPlayer: MutableMap<UUID, MenuSession> = mutableMapOf()

    /** Sessions whose button cast is executing right now (a consumed submit session lives only here). */
    private val dispatching: MutableMap<UUID, MenuSession> = mutableMapOf()

    @JvmStatic
    fun clearForPlayer(playerId: UUID) {
        byPlayer.remove(playerId)
        dispatching.remove(playerId)
    }

    @JvmStatic
    fun attachSession(
        player: ServerPlayer,
        payload: MenuPayload,
        circleContext: CircleContext?,
        image: CompoundTag
    ): MenuPayload {
        val now = System.currentTimeMillis()
        pruneExpired(now)

        val token = UUID.randomUUID()
        val session = MenuSession(
            token = token,
            hand = payload.hand(),
            source = payload.dispatchSource(),
            expiresAtMs = now + SESSION_TTL_MS,
            circleContext = circleContext,
            image = image.copy(),
            menuEntries = payload.entries()
        )
        byPlayer[player.uuid] = session
        return payload.withSessionToken(token)
    }

    /** Submit-button path: validates the session and removes it, since the menu is closing. */
    @JvmStatic
    fun resolveAndConsume(
        player: ServerPlayer,
        token: UUID
    ): ResolveResult {
        val session = byPlayer.remove(player.uuid)
            ?: return expired()
        return validate(player, session, token)
    }

    /**
     * Keep-open-button path: validates the session but leaves it registered,
     * and pushes its expiry out because the player is still using the menu.
     */
    @JvmStatic
    fun resolveKeepOpen(
        player: ServerPlayer,
        token: UUID
    ): ResolveResult {
        val session = byPlayer[player.uuid]
            ?: return expired()
        val result = validate(player, session, token)
        if (result.dispatch == null) {
            byPlayer.remove(player.uuid)
        } else {
            session.expiresAtMs = System.currentTimeMillis() + SESSION_TTL_MS
        }
        return result
    }

    private fun validate(player: ServerPlayer, session: MenuSession, token: UUID): ResolveResult {
        if (session.expiresAtMs < System.currentTimeMillis() || session.token != token) {
            return expired()
        }

        if (session.source == MenuPayload.DispatchSource.CIRCLE && !isCircleContextValid(player, session.circleContext)) {
            return ResolveResult(null, Component.translatable("message.manifestation.circle_disrupted"))
        }

        return ResolveResult(
            DispatchContext(
                session.hand,
                session.source,
                session.circleContext,
                session.image.copy(),
                session
            ),
            null
        )
    }

    private fun expired(): ResolveResult =
        ResolveResult(null, Component.translatable("message.manifestation.menu_expired"))

    /**
     * Run a button's cast with [session] as the player's dispatching menu so
     * Read/Set Intent State can find it even after a submit consumed it.
     */
    fun <T> withDispatch(player: ServerPlayer, session: MenuSession, block: () -> T): T {
        val previous = dispatching.put(player.uuid, session)
        try {
            return block()
        } finally {
            if (previous == null) {
                dispatching.remove(player.uuid)
            } else {
                dispatching[player.uuid] = previous
            }
        }
    }

    /**
     * The menu whose state a cast by [player] reads and writes: the menu they
     * have open (which is a newer one if the running hex just opened it), or
     * else the menu whose button is being cast right now.
     */
    @JvmStatic
    fun stateSessionFor(player: ServerPlayer): MenuSession? {
        val open = byPlayer[player.uuid]
        if (open != null && open.expiresAtMs >= System.currentTimeMillis()) {
            return open
        }
        return dispatching[player.uuid]
    }

    /** Push hex-driven state changes to each player's open menu. Called at the end of every server tick. */
    @JvmStatic
    fun flushStateUpdates(server: MinecraftServer) {
        if (byPlayer.isEmpty()) {
            return
        }
        for ((playerId, session) in byPlayer) {
            val updates = session.drainDirty()
            if (updates.isEmpty()) {
                continue
            }
            val player = server.playerList.getPlayer(playerId) ?: continue
            val buf = PacketByteBufs.create()
            buf.writeUUID(session.token)
            buf.writeVarInt(updates.size)
            for ((index, state) in updates) {
                buf.writeVarInt(index)
                state.write(buf)
            }
            try {
                ServerPlayNetworking.send(player, ManifestationNetworking.MENU_STATE_S2C, buf)
            } catch (t: Throwable) {
                Manifestation.LOGGER.warn("MenuSessionRegistry: failed to send menu state update to {}", player.name.string, t)
            }
        }
    }

    @JvmStatic
    fun invalidateCircleAt(level: ServerLevel, pos: BlockPos) {
        val dimId = level.dimension().location().toString()
        val message = Component.translatable("message.manifestation.circle_disrupted")

        val toRemove = mutableListOf<UUID>()
        for ((playerId, session) in byPlayer) {
            val circle = session.circleContext ?: continue
            if (circle.dimensionId != dimId || circle.impetusPos != pos) {
                continue
            }

            val player = level.server.playerList.getPlayer(playerId)
            if (player != null) {
                sendMenuInvalidated(player, session.token, message)
            }
            toRemove.add(playerId)
        }

        for (playerId in toRemove) {
            byPlayer.remove(playerId)
        }
    }

    @Suppress("DEPRECATION")
    private fun isCircleContextValid(player: ServerPlayer, circleContext: CircleContext?): Boolean {
        if (circleContext == null) {
            return false
        }

        val dimLoc = net.minecraft.resources.ResourceLocation.tryParse(circleContext.dimensionId) ?: return false

        val level = player.server.getLevel(
            net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION,
                dimLoc
            )
        ) ?: return false

        if (!level.hasChunkAt(circleContext.impetusPos)) {
            return false
        }

        val blockEntity = level.getBlockEntity(circleContext.impetusPos)
        return blockEntity is BlockEntityAbstractImpetus
    }

    private fun sendMenuInvalidated(player: ServerPlayer, token: UUID, message: Component) {
        val buf = PacketByteBufs.create()
        buf.writeUUID(token)
        buf.writeComponent(message)
        ServerPlayNetworking.send(player, ManifestationNetworking.MENU_INVALIDATE_S2C, buf)
    }

    private fun pruneExpired(nowMs: Long) {
        val it = byPlayer.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (entry.value.expiresAtMs < nowMs) {
                it.remove()
            }
        }
    }
}
