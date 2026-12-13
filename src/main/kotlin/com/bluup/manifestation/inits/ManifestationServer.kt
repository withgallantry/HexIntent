package com.bluup.manifestation.server

import at.petrak.hexcasting.api.casting.ActionRegistryEntry
import at.petrak.hexcasting.api.HexAPI
import at.petrak.hexcasting.api.casting.castables.Action
import at.petrak.hexcasting.api.casting.iota.Iota
import at.petrak.hexcasting.api.casting.iota.IotaType
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment
import at.petrak.hexcasting.api.casting.eval.vm.CastingImage
import at.petrak.hexcasting.api.casting.math.HexDir
import at.petrak.hexcasting.api.casting.math.HexPattern
import at.petrak.hexcasting.api.pigment.FrozenPigment
import at.petrak.hexcasting.common.lib.hex.HexActions
import com.bluup.manifestation.Manifestation
import com.bluup.manifestation.common.equation.EquationEvaluator
import com.bluup.manifestation.common.equation.EquationParticleConfig
import com.bluup.manifestation.common.equation.EquationParticleGenerator
import com.bluup.manifestation.common.ManifestationNetworking
import com.bluup.manifestation.common.menu.MenuEntryState
import com.bluup.manifestation.common.menu.MenuPayload
import com.bluup.manifestation.client.menu.execution.MenuActionSender
import com.bluup.manifestation.server.action.OpCreateGridMenu
import com.bluup.manifestation.server.action.OpCreateListMenu
import com.bluup.manifestation.server.action.OpCreateRadialMenu
import com.bluup.manifestation.server.action.OpDestroyManifestation
import com.bluup.manifestation.server.action.OpDestroyCurrentSplinter
import com.bluup.manifestation.server.action.OpDestroySplinters
import com.bluup.manifestation.server.action.OpEquationHexCloud
import com.bluup.manifestation.server.action.OpGetSplinterLocation
import com.bluup.manifestation.server.action.OpHexTrail
import com.bluup.manifestation.server.action.OpManifestSplinter
import com.bluup.manifestation.server.action.OpRenewSplinter
import com.bluup.manifestation.server.action.OpSaturnsGambit
import com.bluup.manifestation.server.action.OpOpenCorridorPortal
import com.bluup.manifestation.server.action.OpOpenCastingScreen
import com.bluup.manifestation.server.action.OpPresenceIntent
import com.bluup.manifestation.server.action.OpClearStack
import com.bluup.manifestation.server.action.OpExitIfInteracting
import com.bluup.manifestation.server.action.OpSetCharmCastSound
import com.bluup.manifestation.server.action.OpSpellCircle
import com.bluup.manifestation.server.action.OpMemoryReflection
import com.bluup.manifestation.server.action.OpReplayMemory
import com.bluup.manifestation.server.action.OpStoreMemory
import com.bluup.manifestation.server.action.OpMindVaultCounts
import com.bluup.manifestation.server.action.OpAssignIntentId
import com.bluup.manifestation.server.action.OpReadIntentState
import com.bluup.manifestation.server.action.OpSetIntentState
import com.bluup.manifestation.server.action.OpUiButton
import com.bluup.manifestation.server.action.OpUiKeepOpenButton
import com.bluup.manifestation.server.action.OpUiCheckbox
import com.bluup.manifestation.server.action.OpUiDropdown
import com.bluup.manifestation.server.action.OpUiInput
import com.bluup.manifestation.server.action.OpUiNumericInput
import com.bluup.manifestation.server.action.OpUiSelectList
import com.bluup.manifestation.server.action.OpLinkIntentRelay
import com.bluup.manifestation.server.action.OpUiSection
import com.bluup.manifestation.server.action.OpUiSlider
import com.bluup.manifestation.server.action.MenuOpenLoopGuard
import com.bluup.manifestation.server.block.EquationSynthBlockEntity
import com.bluup.manifestation.server.block.ManifestationBlocks
import com.bluup.manifestation.server.sound.ManifestationSounds
import com.bluup.manifestation.server.item.ManifestationItems
import com.bluup.manifestation.server.item.ManifestationMenus
import com.bluup.manifestation.server.iota.EquationParticleIota
import com.bluup.manifestation.server.iota.ManifestationUiIotaTypes
import com.bluup.manifestation.server.recipe.ManifestationRecipes
import com.bluup.manifestation.server.splinter.ManifestationContinuationFrames
import com.bluup.manifestation.server.splinter.SplinterRuntime
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.Registry
import net.minecraft.network.chat.Component
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.phys.Vec3
import java.util.UUID

object ManifestationServer : ModInitializer {

    private const val MAX_INPUTS = 80
    private const val MAX_ACTION_IOTAS = 1024
    private const val MAX_INPUT_LIST_ITEMS = 128
    private const val MAX_INPUT_STRING_CHARS = 500
    private const val MAX_STATE_ENTRIES = 1024

    const val MAX_EQUATION_EVAL_BUDGET_SERVER: Int = 36_000

    override fun onInitialize() {
        Manifestation.LOGGER.info("Manifestation server initializing.")
        InteropFlags.logDetectedInterop()

        ManifestationConfig.load()
        ManifestationItems.register()
        ManifestationBlocks.register()
        ManifestationSounds.register()
        ManifestationRecipes.register()
        ManifestationMenus.register()

        registerIotaTypes()
        ManifestationContinuationFrames.register()
        registerActions()
        registerC2SReceivers()
        registerLifecycleCleanup()
        SplinterRuntime.register()
        MenuHexReader.register()
        ProjectionSync.register()

        Manifestation.LOGGER.info(
            "Manifestation: registered menu constructors, menu actions, ui iota types, and dispatch receiver."
        )
    }


    private fun registerLifecycleCleanup() {
        ServerPlayConnectionEvents.JOIN.register(ServerPlayConnectionEvents.Join { handler, _, _ ->
            val playerId = handler.player.uuid
            MenuSessionRegistry.clearForPlayer(playerId)
            MenuDispatchAbuseGuard.clearForPlayer(playerId)
            MenuOpenLoopGuard.clearForPlayer(playerId)
            StaffCastSoundController.clearForPlayer(playerId)
        })

        ServerPlayConnectionEvents.DISCONNECT.register(ServerPlayConnectionEvents.Disconnect { handler, _ ->
            val playerId = handler.player.uuid
            MenuSessionRegistry.clearForPlayer(playerId)
            MenuDispatchAbuseGuard.clearForPlayer(playerId)
            MenuOpenLoopGuard.clearForPlayer(playerId)
            StaffCastSoundController.clearForPlayer(playerId)
        })

        ServerPlayerEvents.AFTER_RESPAWN.register(ServerPlayerEvents.AfterRespawn { oldPlayer, newPlayer, _ ->
            MenuSessionRegistry.clearForPlayer(oldPlayer.uuid)
            MenuDispatchAbuseGuard.clearForPlayer(oldPlayer.uuid)
            MenuOpenLoopGuard.clearForPlayer(oldPlayer.uuid)

            MenuSessionRegistry.clearForPlayer(newPlayer.uuid)
            MenuDispatchAbuseGuard.clearForPlayer(newPlayer.uuid)
            MenuOpenLoopGuard.clearForPlayer(newPlayer.uuid)
            StaffCastSoundController.clearForPlayer(oldPlayer.uuid)
            StaffCastSoundController.clearForPlayer(newPlayer.uuid)
        })

        ServerTickEvents.END_SERVER_TICK.register(ServerTickEvents.EndTick { server ->
            MenuSessionRegistry.flushStateUpdates(server)
        })
    }

    private fun registerIotaTypes() {
        ManifestationUiIotaTypes.register()
    }

    private fun registerActions() {
        registerAction("create_list_menu", "awwaqwedwwd", HexDir.NORTH_EAST, OpCreateListMenu)
        registerAction("create_grid_menu", "awwaeawwaqwddad", HexDir.NORTH_EAST, OpCreateGridMenu)
        registerAction("create_radial_menu", "awwaeawwaqwddade", HexDir.NORTH_EAST, OpCreateRadialMenu)

        registerAction("intent_button", "awwaqwedwwdaa", HexDir.NORTH_EAST, OpUiButton)
        registerAction("intent_keep_open_button", "awwaqwedwwdaaw", HexDir.NORTH_EAST, OpUiKeepOpenButton)
        registerAction("intent_input", "awwaqwedwwdad", HexDir.NORTH_EAST, OpUiInput)
        registerAction("intent_numeric_input", "awwaqwedwwdadq", HexDir.NORTH_EAST, OpUiNumericInput)
        registerAction("intent_slider", "awwaqwedwwdaw", HexDir.NORTH_EAST, OpUiSlider)
        registerAction("intent_checkbox", "awwaqwedwwdaeedd", HexDir.NORTH_EAST, OpUiCheckbox)
        registerAction("intent_select_list", "awwaqwedwwdaaedd", HexDir.NORTH_EAST, OpUiSelectList)
        registerAction("intent_section", "awwaqwedwwdawde", HexDir.NORTH_EAST, OpUiSection)
        registerAction("intent_dropdown", "awwaqwedwwdawaq", HexDir.NORTH_EAST, OpUiDropdown)
        registerAction("assign_intent_id", "awwaqwedwwdaq", HexDir.NORTH_EAST, OpAssignIntentId)
        registerAction("read_intent_state", "awwaeawwawadaqada", HexDir.NORTH_EAST, OpReadIntentState)
        registerAction("set_intent_state", "awwaeawwadedd", HexDir.NORTH_EAST, OpSetIntentState)

        registerAction("link_intent_relay", "edeweqaq", HexDir.SOUTH_WEST, OpLinkIntentRelay)
        registerAction("open_corridor_portal", "edqqdeew", HexDir.NORTH_WEST, OpOpenCorridorPortal)

        registerAction("presence_intent", "edewqaqdeeeweee", HexDir.NORTH_WEST, OpPresenceIntent)
        registerAction("destroy_manifestation", "edeeedwwaq", HexDir.NORTH_WEST, OpDestroyManifestation)

        registerAction("manifest_splinter", "dedade", HexDir.SOUTH_WEST, OpManifestSplinter)
        registerAction("destroy_current_splinter", "dedadedq", HexDir.SOUTH_WEST, OpDestroyCurrentSplinter)
        registerAction("destroy_splinters", "dedadeaqaww", HexDir.SOUTH_WEST, OpDestroySplinters)
        registerAction("get_splinter_location", "dedadeeweewewewee", HexDir.SOUTH_WEST, OpGetSplinterLocation)
        registerAction("renew_splinter", "dedaded", HexDir.SOUTH_WEST, OpRenewSplinter)
        registerAction("saturns_gambit", "deaqqqded", HexDir.SOUTH_EAST, OpSaturnsGambit)
        registerAction("hex_trail", "qaqead", HexDir.NORTH_EAST, OpHexTrail)
        registerAction("equation_hex_cloud", "qaqeaddwe", HexDir.NORTH_EAST, OpEquationHexCloud)
        registerAction("spell_circle", "qqqqqeawqwqwqwqwqw", HexDir.SOUTH_WEST, OpSpellCircle)
        registerAction("set_charm_cast_sound", "wedwwdwee", HexDir.EAST, OpSetCharmCastSound)
        registerAction("memory_reflection", "qwawqwaqw", HexDir.SOUTH_WEST, OpMemoryReflection)
        registerAction("replay_memory", "qwawqwaa", HexDir.SOUTH_WEST, OpReplayMemory)
        registerAction("store_memory", "qwawqwaqa", HexDir.SOUTH_WEST, OpStoreMemory)
        registerAction("mind_vault_counts", "qqawddad", HexDir.SOUTH_EAST, OpMindVaultCounts)
        registerAction("exit_if_interacting", "qaqqqqe", HexDir.EAST, OpExitIfInteracting)
        registerAction("open_casting_screen", "aqaeawqqwqwqqw", HexDir.SOUTH_WEST, OpOpenCastingScreen)
        registerAction("clear_stack", "aqaeawqqwa", HexDir.SOUTH_WEST, OpClearStack)
    }

    private fun registerAction(idPath: String, signature: String, startDir: HexDir, action: Action) {
        val pattern = try {
            HexPattern.fromAngles(signature, startDir)
        } catch (e: IllegalStateException) {
            Manifestation.LOGGER.error(
                "Skipping action registration for {} because pattern '{}' from {} is invalid.",
                idPath,
                signature,
                startDir,
                e
            )
            return
        }

        Registry.register(
            HexActions.REGISTRY,
            Manifestation.id(idPath),
            ActionRegistryEntry(pattern, action)
        )
    }

    private fun registerC2SReceivers() {
        ServerPlayNetworking.registerGlobalReceiver(
            ManifestationNetworking.DISPATCH_ACTION_C2S
        ) { server, player, _, buf, _ ->
            val sessionToken = buf.readUUID()
            if (!MenuDispatchAbuseGuard.shouldAllow(player)) {
                return@registerGlobalReceiver
            }

            val inputCount = buf.readVarInt()
            if (inputCount < 0 || inputCount > MAX_INPUTS) {
                Manifestation.LOGGER.warn(
                    "Manifestation dispatch: rejecting packet from {} due to invalid inputCount {} (max {})",
                    player.name.string,
                    inputCount,
                    MAX_INPUTS
                )
                return@registerGlobalReceiver
            }

            val inputs = mutableListOf<MenuActionDispatcher.InputDatum>()
            repeat(inputCount) {
                val order = buf.readVarInt()
                when (buf.readEnum(MenuActionSender.InputKind::class.java)) {
                    MenuActionSender.InputKind.NULL -> {
                        inputs.add(MenuActionDispatcher.InputDatum.nullValue(order))
                    }

                    MenuActionSender.InputKind.STRING -> {
                        val value = buf.readUtf(MAX_INPUT_STRING_CHARS)
                        inputs.add(MenuActionDispatcher.InputDatum.string(order, value))
                    }

                    MenuActionSender.InputKind.DOUBLE -> {
                        val value = buf.readDouble()
                        inputs.add(MenuActionDispatcher.InputDatum.double(order, value))
                    }

                    MenuActionSender.InputKind.IOTA_LIST -> {
                        val selected = buf.readCollection(
                            { mutableListOf<net.minecraft.nbt.CompoundTag?>() },
                            { packetBuf -> packetBuf.readNbt() }
                        )
                        if (selected.size > MAX_INPUT_LIST_ITEMS) {
                            Manifestation.LOGGER.warn(
                                "Manifestation dispatch: rejecting packet from {} due to invalid selectedCount {} (max {})",
                                player.name.string,
                                selected.size,
                                MAX_INPUT_LIST_ITEMS
                            )
                            return@registerGlobalReceiver
                        }

                        val tags = mutableListOf<net.minecraft.nbt.CompoundTag>()
                        for (tag in selected) {
                            if (tag == null) {
                                Manifestation.LOGGER.warn(
                                    "Manifestation dispatch: rejecting packet from {} due to null selected iota tag",
                                    player.name.string
                                )
                                return@registerGlobalReceiver
                            }
                            tags.add(tag)
                        }
                        inputs.add(MenuActionDispatcher.InputDatum.iotaList(order, tags))
                    }

                    null -> {
                        Manifestation.LOGGER.warn(
                            "Manifestation dispatch: rejecting packet from {} due to null input kind",
                            player.name.string
                        )
                        return@registerGlobalReceiver
                    }
                }
            }

            val tags = buf.readCollection(
                { mutableListOf<net.minecraft.nbt.CompoundTag?>() },
                { packetBuf -> packetBuf.readNbt() }
            )
            if (tags.size > MAX_ACTION_IOTAS) {
                Manifestation.LOGGER.warn(
                    "Manifestation dispatch: rejecting packet from {} due to invalid iota count {} (max {})",
                    player.name.string,
                    tags.size,
                    MAX_ACTION_IOTAS
                )
                return@registerGlobalReceiver
            }

            val keepOpen: Boolean
            val clientStates = HashMap<Int, MenuEntryState>()
            try {
                keepOpen = buf.readBoolean()
                val stateCount = buf.readVarInt()
                if (stateCount < 0 || stateCount > MAX_STATE_ENTRIES) {
                    Manifestation.LOGGER.warn(
                        "Manifestation dispatch: rejecting packet from {} due to invalid state count {} (max {})",
                        player.name.string,
                        stateCount,
                        MAX_STATE_ENTRIES
                    )
                    return@registerGlobalReceiver
                }
                repeat(stateCount) {
                    val entryIndex = buf.readVarInt()
                    clientStates[entryIndex] = MenuEntryState.read(buf)
                }
            } catch (t: Throwable) {
                Manifestation.LOGGER.warn(
                    "Manifestation dispatch: rejecting packet from {} due to malformed intent state",
                    player.name.string,
                    t
                )
                return@registerGlobalReceiver
            }

            server.execute {
                val resolved = if (keepOpen) {
                    MenuSessionRegistry.resolveKeepOpen(player, sessionToken)
                } else {
                    MenuSessionRegistry.resolveAndConsume(player, sessionToken)
                }
                val dispatch = resolved.dispatch
                if (dispatch == null) {
                    val message = resolved.rejectMessage ?: Component.translatable("message.manifestation.menu_expired")
                    player.displayClientMessage(message, true)
                    return@execute
                }

                val world = player.serverLevel()
                val iotas: List<Iota> = tags.mapNotNull { tag ->
                    tag ?: return@mapNotNull null
                    try {
                        IotaType.deserialize(tag, world)
                    } catch (t: Throwable) {
                        Manifestation.LOGGER.warn(
                            "Manifestation dispatch: skipping iota that failed to deserialize",
                            t
                        )
                        null
                    }
                }
                val preservedImage = CastingImage.loadFromNbt(dispatch.image.copy(), world)
                dispatch.session.applyClientStates(clientStates)
                MenuActionDispatcher.dispatch(
                    player,
                    dispatch.hand,
                    dispatch.source,
                    dispatch.circleContext,
                    inputs,
                    iotas,
                    preservedImage,
                    dispatch.session
                )
            }
        }

        ServerPlayNetworking.registerGlobalReceiver(
            ManifestationNetworking.PROJECTOR_ACTION_C2S
        ) { server, player, _, buf, _ ->
            if (!MenuDispatchAbuseGuard.shouldAllow(player)) {
                return@registerGlobalReceiver
            }
            val pos: BlockPos
            val menuId: UUID
            val entryIndex: Int
            val inputOrder = mutableListOf<Int>()
            try {
                pos = buf.readBlockPos()
                menuId = buf.readUUID()
                entryIndex = buf.readVarInt()
                val orderCount = buf.readVarInt()
                if (orderCount < 0 || orderCount > MAX_INPUTS) {
                    return@registerGlobalReceiver
                }
                repeat(orderCount) {
                    inputOrder.add(buf.readVarInt())
                }
            } catch (t: Throwable) {
                Manifestation.LOGGER.warn(
                    "Manifestation dispatch: rejecting malformed projector click from {}",
                    player.name.string,
                    t
                )
                return@registerGlobalReceiver
            }

            server.execute {
                IntentProjection.handleClick(player, pos, menuId, entryIndex, inputOrder)
            }
        }

        ServerPlayNetworking.registerGlobalReceiver(
            ManifestationNetworking.PROJECTOR_EDIT_C2S
        ) { server, player, _, buf, _ ->
            val pos: BlockPos
            val menuId: UUID
            val edits = LinkedHashMap<Int, MenuEntryState>()
            try {
                pos = buf.readBlockPos()
                menuId = buf.readUUID()
                val count = buf.readVarInt()
                if (count < 0 || count > MAX_STATE_ENTRIES) {
                    return@registerGlobalReceiver
                }
                repeat(count) {
                    val index = buf.readVarInt()
                    edits[index] = MenuEntryState.read(buf)
                }
            } catch (t: Throwable) {
                Manifestation.LOGGER.warn(
                    "Manifestation dispatch: rejecting malformed projector edit from {}",
                    player.name.string,
                    t
                )
                return@registerGlobalReceiver
            }

            server.execute {
                IntentProjection.handleEdit(player, pos, menuId, edits)
            }
        }

        ServerPlayNetworking.registerGlobalReceiver(
            ManifestationNetworking.WRITE_EQUATION_PARTICLE_C2S
        ) { server, player, _, buf, _ ->
            val pos = buf.readBlockPos()
            val configTag = buf.readNbt()
            if (configTag == null) {
                return@registerGlobalReceiver
            }
            val animationPreset = buf.readUtf(32)
            val animationSpeed = buf.readDouble()
            val renderDensity = buf.readDouble()
            val durationTicks = buf.readVarInt()

            server.execute {
                val level = player.serverLevel()
                if (!player.isAlive || player.blockPosition().distSqr(pos) > 8.0 * 8.0) {
                    player.displayClientMessage(Component.literal("Equation write failed: too far from synthesizer."), false)
                    return@execute
                }

                val be = level.getBlockEntity(pos) as? EquationSynthBlockEntity
                if (be == null) {
                    player.displayClientMessage(Component.literal("Equation write failed: synthesizer missing."), false)
                    return@execute
                }
                if (!be.hasFocus()) {
                    player.displayClientMessage(Component.literal("Equation write failed: no focus in synthesizer."), false)
                    return@execute
                }

                val config = EquationParticleConfig.fromNbt(configTag)

                val normalized = try {
                    config.validateStrict()
                    val out = config.normalized()
                    val values = EquationEvaluator.parseValues(out.namedValues())
                    EquationEvaluator.compile(out.xExpr(), values)
                    EquationEvaluator.compile(out.yExpr(), values)
                    EquationEvaluator.compile(out.zExpr(), values)
                    if (out.colorMode() == "expression") {
                        EquationEvaluator.compile(out.colorExprR(), values)
                        EquationEvaluator.compile(out.colorExprG(), values)
                        EquationEvaluator.compile(out.colorExprB(), values)
                    }
                    val evalCost = EquationParticleGenerator.estimateEvalCost(out)
                    if (evalCost > MAX_EQUATION_EVAL_BUDGET_SERVER) {
                        throw IllegalArgumentException("equation_budget")
                    }
                    out
                } catch (e: IllegalArgumentException) {
                    player.displayClientMessage(Component.literal("Equation write failed: ${equationError(e.message)}."), false)
                    return@execute
                }

                val writeError = be.writeEquation(normalized, animationPreset, animationSpeed, durationTicks)
                if (writeError != null) {
                    player.displayClientMessage(Component.literal("Equation write failed: $writeError"), false)
                    return@execute
                }

                be.setAnimationPreset(animationPreset)
                be.setAnimationSpeed(animationSpeed)
                be.setRenderDensity(renderDensity)
                be.setCloudDurationTicks(durationTicks)

                player.displayClientMessage(
                    Component.literal("Equation write complete: ${normalized.pointCount()} points (${if (normalized.useU()) "surface" else "curve"} mode)."),
                    false
                )
            }
        }

    }

    @JvmStatic
    fun openEquationSynth(player: ServerPlayer, pos: BlockPos) {
        val buf = PacketByteBufs.create()
        buf.writeBlockPos(pos)
        ServerPlayNetworking.send(player, ManifestationNetworking.OPEN_EQUATION_SYNTH_S2C, buf)
    }

    private fun equationError(raw: String?): String {
        if (raw.isNullOrBlank()) {
            return "invalid equation"
        }
        return when {
            raw.startsWith("equation_too_long") -> "equation is too long"
            raw.startsWith("color_expression_too_long") -> "color expression is too long"
            raw.startsWith("invalid_color_mode") -> "invalid color mode"
            raw.startsWith("missing_color_expression") -> "color expressions are required for expression mode"
            raw.startsWith("invalid_point_count") -> "point count must be 1..${EquationParticleConfig.MAX_POINTS}"
            raw.startsWith("invalid_range") -> "ranges must be finite"
            raw.startsWith("equation_budget") -> "equation exceeds evaluation budget"
            raw.startsWith("empty_expression") -> "equations cannot be empty"
            raw.startsWith("unknown_function") -> "equation contains an unknown function"
            raw.startsWith("unknown_name") -> "equation uses a name that isn't defined"
            raw.startsWith("named_values_too_long") -> "named values are too long"
            raw.startsWith("too_many_values") -> "too many named values (max ${EquationEvaluator.MAX_VALUES})"
            raw.startsWith("value_") -> "a named value is invalid"
            raw.startsWith("bad_char") -> "equation contains invalid characters"
            raw.startsWith("invalid_arity") -> "function argument count is invalid"
            else -> "invalid equation"
        }
    }

    @JvmStatic
    fun sendMenuTo(
        player: ServerPlayer,
        payload: MenuPayload,
        circleContext: MenuSessionRegistry.CircleContext?,
        sessionImage: CastingImage,
        env: CastingEnvironment
    ) {
        val buf = PacketByteBufs.create()

        val payloadWithSession = MenuSessionRegistry.attachSession(
            player,
            payload,
            circleContext,
            sessionImage.serializeToNbt(),
            env
        )
        payloadWithSession.write(buf)
        ServerPlayNetworking.send(player, ManifestationNetworking.SHOW_MENU_S2C, buf)
    }

    @JvmStatic
    fun sendIntentShifterRunes(level: ServerLevel, pos: BlockPos, outward: Direction, durationTicks: Int) {
        for (player in level.players()) {
            if (player.blockPosition().distSqr(pos) > 64.0 * 64.0) {
                continue
            }

            val buf = PacketByteBufs.create()
            buf.writeBlockPos(pos)
            buf.writeEnum(outward)
            buf.writeVarInt(durationTicks)
            ServerPlayNetworking.send(player, ManifestationNetworking.INTENT_SHIFTER_RUNES_S2C, buf)
        }
    }

    @JvmStatic
    fun sendHexTrailTo(
        level: ServerLevel,
        sourceId: UUID,
        position: net.minecraft.world.phys.Vec3,
        colorStart: net.minecraft.world.phys.Vec3,
        colorEnd: net.minecraft.world.phys.Vec3,
        transitionTicks: Int,
        trailId: Long,
        particleType: Int
    ) {
        val radius = 128.0
        for (other in level.server.playerList.players) {
            if (other.serverLevel() == level && other.position().distanceTo(position) <= radius) {
                val buf = PacketByteBufs.create()
                buf.writeUtf(level.dimension().location().toString())
                buf.writeUUID(sourceId)
                buf.writeLong(trailId)
                buf.writeDouble(position.x)
                buf.writeDouble(position.y)
                buf.writeDouble(position.z)
                buf.writeFloat(colorStart.x.toFloat())
                buf.writeFloat(colorStart.y.toFloat())
                buf.writeFloat(colorStart.z.toFloat())
                buf.writeFloat(colorEnd.x.toFloat())
                buf.writeFloat(colorEnd.y.toFloat())
                buf.writeFloat(colorEnd.z.toFloat())
                buf.writeVarInt(transitionTicks.coerceAtLeast(1))
                buf.writeVarInt(particleType.coerceIn(0, 14))
                ServerPlayNetworking.send(other, ManifestationNetworking.HEX_TRAIL_S2C, buf)
            }
        }
    }

    @JvmStatic
    fun sendEquationCloudTo(
        level: ServerLevel,
        sourceId: UUID,
        origin: net.minecraft.world.phys.Vec3,
        cloudId: Long,
        equation: EquationParticleIota,
        followEntityId: Int? = null,
        followOffset: net.minecraft.world.phys.Vec3? = null
    ) {
        val radius = 128.0
        var recipients = 0
        for (other in level.server.playerList.players) {
            if (other.serverLevel() != level || other.position().distanceTo(origin) > radius) {
                continue
            }

            val buf = PacketByteBufs.create()
            buf.writeUtf(level.dimension().location().toString())
            buf.writeUUID(sourceId)
            buf.writeLong(cloudId)
            buf.writeDouble(origin.x)
            buf.writeDouble(origin.y)
            buf.writeDouble(origin.z)
            buf.writeBoolean(followEntityId != null)
            if (followEntityId != null) {
                val offset = followOffset ?: net.minecraft.world.phys.Vec3.ZERO
                buf.writeVarInt(followEntityId)
                buf.writeDouble(offset.x)
                buf.writeDouble(offset.y)
                buf.writeDouble(offset.z)
            }

            val config = EquationParticleConfig(
                equation.xExpr,
                equation.yExpr,
                equation.zExpr,
                equation.tMin,
                equation.tMax,
                equation.uMin,
                equation.uMax,
                equation.isUseU,
                equation.pointCount,
                equation.colorMode,
                equation.fixedR,
                equation.fixedG,
                equation.fixedB,
                equation.gradientStartR,
                equation.gradientStartG,
                equation.gradientStartB,
                equation.gradientEndR,
                equation.gradientEndG,
                equation.gradientEndB,
                equation.colorExprR,
                equation.colorExprG,
                equation.colorExprB,
                equation.namedValues
            )
            buf.writeNbt(config.serializeToNbt())
            buf.writeUtf(equation.animationPreset, 32)
            buf.writeDouble(equation.animationSpeed)
            buf.writeVarInt(equation.durationTicks)

            ServerPlayNetworking.send(other, ManifestationNetworking.EQUATION_CLOUD_S2C, buf)
            recipients++
        }

        if (ManifestationConfig.splinterDebugSliceTelemetry()) {
            if (recipients == 0) {
                Manifestation.LOGGER.warn(
                    "Equation cloud send had no recipients: source={}, dim={}, id={}, origin=({}, {}, {}), radius={}",
                    sourceId,
                    level.dimension().location(),
                    cloudId,
                    origin.x,
                    origin.y,
                    origin.z,
                    radius
                )
            } else {
                Manifestation.LOGGER.warn(
                    "Equation cloud sent: source={}, dim={}, id={}, recipients={}, points={}, anim={}, speed={}, duration={}",
                    sourceId,
                    level.dimension().location(),
                    cloudId,
                    recipients,
                    equation.pointCount,
                    equation.animationPreset,
                    equation.animationSpeed,
                    equation.durationTicks
                )
            }
        }
    }

    @JvmStatic
    fun sendSpellCircleTo(
        level: ServerLevel,
        origin: net.minecraft.world.phys.Vec3,
        facing: net.minecraft.world.phys.Vec3,
        openingAngle: net.minecraft.world.phys.Vec3,
        lifetimeTicks: Int,
        sizeTier: Int,
        patterns: List<HexPattern>,
        colorizer: FrozenPigment
    ) {
        if (patterns.isEmpty()) {
            return
        }

        val radius = 128.0
        val circleId = level.random.nextLong()
        val lifetime = lifetimeTicks.coerceIn(1, 1200)
        val clampedTier = sizeTier.coerceIn(1, 6)
        val limitedPatterns = patterns.take(48)

        for (other in level.server.playerList.players) {
            if (other.serverLevel() != level || other.position().distanceTo(origin) > radius) {
                continue
            }

            val buf = PacketByteBufs.create()
            buf.writeUtf(level.dimension().location().toString())
            buf.writeLong(circleId)
            buf.writeDouble(origin.x)
            buf.writeDouble(origin.y)
            buf.writeDouble(origin.z)
            buf.writeDouble(facing.x)
            buf.writeDouble(facing.y)
            buf.writeDouble(facing.z)
            buf.writeDouble(openingAngle.x)
            buf.writeDouble(openingAngle.y)
            buf.writeDouble(openingAngle.z)
            buf.writeVarInt(lifetime)
            buf.writeVarInt(clampedTier)
            buf.writeNbt(colorizer.serializeToNBT())
            buf.writeVarInt(limitedPatterns.size)
            for (pattern in limitedPatterns) {
                buf.writeNbt(pattern.serializeToNBT())
            }
            ServerPlayNetworking.send(other, ManifestationNetworking.SPELL_CIRCLE_S2C, buf)
        }
    }
}
