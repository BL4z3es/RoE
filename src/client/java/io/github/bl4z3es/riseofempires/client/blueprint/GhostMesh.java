package io.github.bl4z3es.riseofempires.client.blueprint;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The geometry of one ghost, worked out once and then drawn every frame until something changes: only the
 * faces that can be seen, at about 45 percent opacity with a slight cool tint.
 *
 * <p>So that a ghost never flickers against the world, each block is drawn a hair smaller than a real one,
 * or a hair larger where it stands inside a solid block (farmland over grass), which would otherwise hide it.
 */
final class GhostMesh {
	private static final int ALPHA = 115;
	private static final float RED = 0.80F, GREEN = 0.90F, BLUE = 1.00F;
	private static final float SKIN = 0.004F;
	private static final int FULL_BRIGHT = 0xF000F0;
	/** How high a source block of water stands. */
	private static final float WATER_HEIGHT = 8.0F / 9.0F;

	/** A block's visible quads and where to draw them, relative to the mesh's anchor. */
	private record Cell(float x, float y, float z, float scale, List<BakedQuad> quads, int[] colors,
			TextureAtlasSprite water, int waterColor) {}

	private final BlockPos anchor;
	private final List<Cell> cells;

	private GhostMesh(BlockPos anchor, List<Cell> cells) {
		this.anchor = anchor;
		this.cells = cells;
	}

	BlockPos anchor() { return anchor; }

	boolean isEmpty() { return cells.isEmpty(); }

	static GhostMesh build(Level level, BlockPos anchor, List<GhostBlock> blocks) {
		Minecraft mc = Minecraft.getInstance();
		Map<BlockPos, BlockState> ghost = new HashMap<>();
		for (GhostBlock b : blocks) ghost.put(b.pos(), b.state());
		List<Cell> cells = new ArrayList<>(blocks.size());
		RandomSource random = RandomSource.create();
		List<BlockStateModelPart> parts = new ArrayList<>();
		for (GhostBlock b : blocks) {
			BlockState state = b.state();
			BlockState there = level.getBlockState(b.pos());
			boolean buried = !there.isAir() && !there.canBeReplaced();
			float scale = buried ? 1 + 2 * SKIN : 1 - 2 * SKIN;

			List<BakedQuad> quads = new ArrayList<>();
			random.setSeed(state.getSeed(b.pos()));
			parts.clear();
			mc.getModelManager().getBlockStateModelSet().get(state).collectParts(random, parts);
			for (BlockStateModelPart part : parts) {
				quads.addAll(part.getQuads(null));
				for (Direction side : Direction.values()) {
					BlockPos next = b.pos().relative(side);
					BlockState neighbour = ghost.containsKey(next) ? ghost.get(next) : level.getBlockState(next);
					if (Block.shouldRenderFace(state, neighbour, side)) quads.addAll(part.getQuads(side));
				}
			}
			int[] colors = new int[quads.size()];
			for (int i = 0; i < colors.length; i++) colors[i] = color(mc, state, quads.get(i));

			TextureAtlasSprite water = null;
			int waterColor = 0;
			if (!state.getFluidState().isEmpty() && state.getBlock().defaultBlockState().getFluidState().isSource()) {
				FluidModel fluid = mc.getModelManager().getFluidStateModelSet().get(state.getFluidState());
				water = fluid.stillMaterial().sprite();
				BlockTintSource tint = fluid.tintSource();
				waterColor = shade(tint == null ? -1 : tint.color(state), 1.0F);
			}

			// A low block standing in solid ground (farmland) is raised until its top shows on the surface.
			float lift = 0;
			if (buried && there.isSolidRender()) {
				var shape = state.getShape(level, b.pos());
				double top = water != null ? WATER_HEIGHT : shape.isEmpty() ? 1 : shape.max(Direction.Axis.Y);
				if (top < 1) lift = (float) (1 - top) + SKIN;
			}
			BlockPos rel = b.pos().subtract(anchor);
			cells.add(new Cell(rel.getX(), rel.getY() + lift, rel.getZ(), scale, quads, colors, water, waterColor));
		}
		return new GhostMesh(anchor, cells);
	}

	private static int color(Minecraft mc, BlockState state, BakedQuad quad) {
		int base = -1;
		if (quad.materialInfo().isTinted()) {
			BlockTintSource tint = mc.getBlockColors().getTintSource(state, quad.materialInfo().tintIndex());
			if (tint != null) base = tint.color(state);
		}
		// Fixed shading by face, as the world has, or a ghost reads as a flat smear.
		float light = switch (quad.direction()) {
			case UP -> 1.0F;
			case DOWN -> 0.55F;
			case NORTH, SOUTH -> 0.82F;
			case EAST, WEST -> 0.66F;
		};
		return shade(base, light);
	}

	private static int shade(int rgb, float light) {
		return ARGB.color(ALPHA, (int) (ARGB.red(rgb) * light * RED), (int) (ARGB.green(rgb) * light * GREEN),
				(int) (ARGB.blue(rgb) * light * BLUE));
	}

	/** Writes the ghost. {@code pose} places the anchor relative to the camera. */
	void draw(PoseStack.Pose pose, VertexConsumer buffer) {
		QuadInstance instance = new QuadInstance();
		instance.setLightCoords(FULL_BRIGHT);
		for (Cell cell : cells) {
			PoseStack.Pose at = pose.copy();
			float inset = (1 - cell.scale()) / 2;
			at.translate(cell.x() + inset, cell.y() + inset, cell.z() + inset);
			at.scale(cell.scale(), cell.scale(), cell.scale());
			for (int i = 0; i < cell.colors().length; i++) {
				instance.setColor(cell.colors()[i]);
				buffer.putBakedQuad(at, cell.quads().get(i), instance);
			}
			if (cell.water() != null) waterTop(at, buffer, cell.water(), cell.waterColor());
		}
	}

	/** Water has no block model, so its surface is drawn as one quad. */
	private static void waterTop(PoseStack.Pose pose, VertexConsumer buffer, TextureAtlasSprite sprite, int color) {
		float[][] corners = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};
		for (float[] c : corners) {
			buffer.addVertex(pose, c[0], WATER_HEIGHT, c[1]).setColor(color).setUv(sprite.getU(c[0]), sprite.getV(c[1]))
					.setLight(FULL_BRIGHT).setNormal(pose, 0, 1, 0);
		}
	}
}
