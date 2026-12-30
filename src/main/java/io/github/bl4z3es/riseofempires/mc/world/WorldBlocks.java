package io.github.bl4z3es.riseofempires.mc.world;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.bl4z3es.riseofempires.RiseOfEmpires;
import io.github.bl4z3es.riseofempires.core.Balance;
import io.github.bl4z3es.riseofempires.mc.stockpile.StockpileBlocks;
import java.util.Optional;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Helpers for turning blueprint text into blocks, and for "can a player see this spot". */
public final class WorldBlocks {
	private WorldBlocks() {}

	private static final Rotation[] TURNS = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90};

	/**
	 * Parses a block state such as {@code minecraft:oak_stairs[facing=north]}, turned clockwise. Air if unreadable.
	 * Takes any level, because the client's ghost must read a block the same way the server does.
	 */
	public static BlockState parse(Level level, String text, int quarterTurns) {
		try {
			BlockState state = BlockStateParser.parseForBlock(level.registryAccess().lookupOrThrow(Registries.BLOCK), text, false).blockState();
			return state.rotate(TURNS[Math.floorMod(quarterTurns, 4)]);
		} catch (CommandSyntaxException e) {
			RiseOfEmpires.LOGGER.warn("Unreadable block state '{}'", text);
			return Blocks.AIR.defaultBlockState();
		}
	}

	/** True for the land itself: not a plant, a tree, a giant mushroom or anything else that stands on it. */
	public static boolean isGround(BlockState s) {
		return s.isSolidRender() && !s.canBeReplaced() && !s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES)
				&& !s.is(Blocks.RED_MUSHROOM_BLOCK) && !s.is(Blocks.BROWN_MUSHROOM_BLOCK) && !s.is(Blocks.MUSHROOM_STEM);
	}

	/** Where a body can stand on the land in this column. Empty under water, or where a trunk or a wall is in the way. */
	public static Optional<BlockPos> standingGround(ServerLevel level, int x, int z) {
		BlockPos p = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
		while (p.getY() > level.getMinY() && !isGround(level.getBlockState(p.below()))) p = p.below();
		boolean clear = level.getFluidState(p).isEmpty()
				&& level.getBlockState(p).getCollisionShape(level, p).isEmpty()
				&& level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty();
		return clear ? Optional.of(p) : Optional.empty();
	}

	/** Deepest gap under a building that builders fill with earth. An engineering limit: past it, nobody could reach. */
	private static final int MAX_EARTH_DEPTH = 8;

	/**
	 * Things a builder will not knock down: chests and anything else that holds goods or has a use of its own,
	 * beds, and the Granary Seal. The ruler decides what happens to those.
	 */
	public static boolean leftForTheRuler(BlockState state) {
		return state.hasBlockEntity() || state.is(BlockTags.BEDS) || state.is(StockpileBlocks.GRANARY_SEAL);
	}

	/** Packs earth under a building's lowest block where the ground falls away, so nothing stands on air. */
	public static void packEarthUnder(ServerLevel level, BlockPos lowest) {
		boolean open = !level.getBlockState(lowest).isSolidRender();
		for (int d = 1; d <= MAX_EARTH_DEPTH; d++) {
			BlockPos p = lowest.below(d);
			if (!level.getBlockState(p).canBeReplaced()) return;
			level.setBlock(p, (d == 1 && open ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), Block.UPDATE_ALL);
		}
	}

	/** True if any player is within the Embodied radius: closer than that, things must not change unseen. */
	public static boolean playerNear(ServerLevel level, BlockPos pos) {
		return level.getNearestPlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, Balance.EMBODIED_RADIUS_BLOCKS, false) != null;
	}
}
