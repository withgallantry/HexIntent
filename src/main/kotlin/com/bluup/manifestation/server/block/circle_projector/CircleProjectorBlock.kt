package com.bluup.manifestation.server.block

import at.petrak.hexcasting.api.block.circle.BlockCircleComponent
import at.petrak.hexcasting.api.casting.circles.BlockEntityAbstractImpetus
import at.petrak.hexcasting.api.casting.circles.ICircleComponent.ControlFlow
import at.petrak.hexcasting.api.casting.eval.env.CircleCastEnv
import at.petrak.hexcasting.api.casting.eval.vm.CastingImage
import at.petrak.hexcasting.api.casting.iota.NullIota
import at.petrak.hexcasting.api.casting.mishaps.Mishap
import at.petrak.hexcasting.api.casting.mishaps.MishapBadBlock
import at.petrak.hexcasting.api.casting.mishaps.MishapNotEnoughArgs
import com.bluup.manifestation.common.menu.ProjectedMenu
import com.bluup.manifestation.server.IntentProjection
import com.bluup.manifestation.server.MenuHexReader
import com.mojang.datafixers.util.Pair
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.Mirror
import net.minecraft.world.level.block.RenderShape
import net.minecraft.world.level.block.Rotation
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.block.state.properties.DirectionProperty
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import java.util.EnumSet

class CircleProjectorBlock(properties: Properties) : BlockCircleComponent(properties), EntityBlock {

    init {
        registerDefaultState(
            stateDefinition.any()
                .setValue(ENERGIZED, false)
                .setValue(FACING, Direction.NORTH)
        )
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(builder)
        builder.add(FACING)
    }

    override fun getStateForPlacement(ctx: BlockPlaceContext): BlockState {
        return defaultBlockState().setValue(FACING, ctx.horizontalDirection.opposite)
    }

    override fun rotate(state: BlockState, rotation: Rotation): BlockState {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)))
    }

    override fun mirror(state: BlockState, mirror: Mirror): BlockState {
        return state.rotate(mirror.getRotation(state.getValue(FACING)))
    }

    override fun getRenderShape(state: BlockState): RenderShape = RenderShape.MODEL

    override fun getShape(
        state: BlockState,
        level: BlockGetter,
        pos: BlockPos,
        context: CollisionContext
    ): VoxelShape = SHAPE

    override fun normalDir(pos: BlockPos, bs: BlockState, world: Level, recursionLeft: Int): Direction = Direction.UP

    override fun particleHeight(pos: BlockPos, bs: BlockState, world: Level): Float = 0.45f

    override fun canEnterFromDirection(
        enterDir: Direction,
        pos: BlockPos,
        bs: BlockState,
        world: ServerLevel
    ): Boolean = true

    override fun possibleExitDirections(pos: BlockPos, bs: BlockState, world: Level): EnumSet<Direction> {
        val exits = EnumSet.allOf(Direction::class.java)
        exits.remove(Direction.UP)
        return exits
    }

    override fun acceptControlFlow(
        imageIn: CastingImage,
        env: CircleCastEnv,
        enterDir: Direction,
        pos: BlockPos,
        bs: BlockState,
        world: ServerLevel
    ): ControlFlow {
        val be = world.getBlockEntity(pos) as? CircleProjectorBlockEntity ?: return ControlFlow.Stop()
        val impetus = env.impetus ?: return ControlFlow.Stop()
        val impetusPos = impetus.blockPos

        if (be.isWaitingFor(impetusPos)) {
            if (!be.hasChoice() && world.gameTime < be.deadline()) {
                return ControlFlow.Continue(imageIn, listOf(Pair.of(pos, enterDir)))
            }
            val choice = be.finishWait()
            impetus.clearDisplay()
            val exits = exitsFrom(enterDir, pos, bs, world)
            if (choice == null) {
                world.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.BLOCKS, 0.8f, 0.8f)
                return ControlFlow.Continue(imageIn.copy(stack = imageIn.stack + NullIota()), exits)
            }
            val image = IntentProjection.runChoice(choice, imageIn, env) ?: return ControlFlow.Stop()
            return ControlFlow.Continue(image, exits)
        }

        if (be.isWaiting()) {
            return refuse(MishapBadBlock.of(pos, "idle_circle_projector"), imageIn, env, impetus, pos, bs)
        }

        val hex = imageIn.stack.lastOrNull()
            ?: return refuse(MishapNotEnoughArgs(1, 0), imageIn, env, impetus, pos, bs)
        val menu = when (val reading = MenuHexReader.read(hex, world, env::isVecInRange, env::extractMedia)) {
            is MenuHexReader.NoMenu -> return refuse(reading.mishap, imageIn, env, impetus, pos, bs)
            is MenuHexReader.Menu -> reading
        }

        be.beginWait(ProjectedMenu.create(menu.payload, menu.image), impetusPos, world.gameTime + WAIT_TICKS)
        world.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.0f, 1.5f)
        impetus.postDisplay(
            Component.translatable("hexcasting.tooltip.manifestation.circle_projector.waiting", pos.toShortString()),
            ItemStack(this)
        )
        return ControlFlow.Continue(imageIn.copy(stack = imageIn.stack.dropLast(1)), listOf(Pair.of(pos, enterDir)))
    }

    private fun refuse(
        mishap: Mishap,
        image: CastingImage,
        env: CircleCastEnv,
        impetus: BlockEntityAbstractImpetus,
        pos: BlockPos,
        bs: BlockState
    ): ControlFlow {
        fakeThrowMishap(pos, bs, image, env, mishap)
        val where = name.append(" (${pos.toShortString()})")
        mishap.errorMessageWithName(env, Mishap.Context(null, where))?.let { impetus.postMishap(it) }
        return ControlFlow.Stop()
    }

    private fun exitsFrom(enterDir: Direction, pos: BlockPos, bs: BlockState, world: ServerLevel): List<Pair<BlockPos, Direction>> {
        val exits = possibleExitDirections(pos, bs, world)
        exits.remove(enterDir.opposite)
        return exits.map { dir -> exitPositionFromDirection(pos, dir) }
    }

    override fun newBlockEntity(pos: BlockPos, state: BlockState): BlockEntity {
        return CircleProjectorBlockEntity(pos, state)
    }

    override fun <T : BlockEntity> getTicker(
        level: Level,
        state: BlockState,
        type: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (level.isClientSide || type != ManifestationBlocks.CIRCLE_PROJECTOR_BLOCK_ENTITY) {
            return null
        }
        return BlockEntityTicker { world, _, _, be ->
            (be as CircleProjectorBlockEntity).tickServer(world as ServerLevel)
        }
    }

    companion object {
        @JvmField
        val FACING: DirectionProperty = BlockStateProperties.HORIZONTAL_FACING

        const val WAIT_TICKS: Long = 20L * 120L

        private val SHAPE: VoxelShape = Shapes.or(
            box(0.0, 0.0, 0.0, 16.0, 3.0, 16.0),
            box(3.0, 3.0, 3.0, 13.0, 11.0, 13.0),
            box(1.0, 11.0, 1.0, 15.0, 14.0, 15.0),
            box(5.0, 14.0, 5.0, 11.0, 15.0, 11.0)
        )
    }
}
