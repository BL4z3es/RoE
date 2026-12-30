package io.github.bl4z3es.riseofempires.gametest.client;

import io.github.bl4z3es.riseofempires.core.Balance;
import io.github.bl4z3es.riseofempires.mc.RoeServer;
import io.github.bl4z3es.riseofempires.mc.opening.Structure;
import io.github.bl4z3es.riseofempires.mc.opening.StructureBuilder;
import io.github.bl4z3es.riseofempires.mc.opening.StructureFiles;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Task M1-09: the game itself places the Hollow Ruin in fresh random-seed worlds. Each world is checked
 * for a dry ruin at the set distance from spawn; the first is photographed for the owner's review.
 */
public final class HollowRuinClientGameTest implements FabricClientGameTest {
	/** Fresh random-seed worlds checked for a dry, level ruin; only the first is photographed. */
	private static final int RUIN_WORLDS = 3;
	/** Where the camera waits for the ruin: farther than the Embodied radius (48), within the loaded area. */
	private static final int APPROACH_BLOCKS = 64;

	@Override
	public void runTest(ClientGameTestContext context) {
		context.getInput().resizeWindow(1280, 720);
		for (int i = 0; i < RUIN_WORLDS; i++) generatedRuin(context, i == 0);
	}

	/**
	 * Task M1-09 in a real, normal (not flat) fresh world: the game itself places the Hollow Ruin as the
	 * chunks around it generate. Checks it stands within the set distance of spawn and photographs it.
	 */
	private static void generatedRuin(ClientGameTestContext context, boolean photograph) {
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).create()) {
			var server = world.getServer();
			world.getConnection().waitForChunksRender();
			server.runCommand("gamerule advance_time false");
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamemode spectator @a");
			int[] where = server.computeOnServer(s -> {
				var state = RoeServer.get().orElseThrow().state();
				String[] xz = state.fact("ruin.place").orElseThrow(() -> new AssertionError("no Hollow Ruin was placed")).split(",");
				var spawn = s.overworld().getRespawnData().globalPos().pos();
				return new int[] {Integer.parseInt(xz[0]), Integer.parseInt(xz[1]), spawn.getX(), spawn.getZ()};
			});
			double dist = Math.hypot(where[0] - where[2], where[1] - where[3]);
			if (dist < Balance.RUIN_MIN_DISTANCE_BLOCKS - HollowRuinSlack.BLOCKS
					|| dist > Balance.RUIN_MAX_DISTANCE_BLOCKS + HollowRuinSlack.BLOCKS) {
				throw new AssertionError("Hollow Ruin is " + dist + " blocks from spawn");
			}
			// Approach as a player walking up does, stopping beyond the Embodied radius: chunks that were
			// generated before the spot was chosen get their part only while nobody is that close.
			server.runCommand("tp @a " + (where[0] + APPROACH_BLOCKS) + " 200 " + where[1]);
			world.getConnection().waitForChunksRender();
			server.waitFor(s -> RoeServer.get().orElseThrow().state().fact("ruin.built").isPresent(), 2400);
			int y = server.computeOnServer(s -> Integer.parseInt(RoeServer.get().orElseThrow().state().fact("ruin.y").orElseThrow()));
			world.getConnection().waitForChunksRender();
			// No water inside the ruin's walls, at or just below its floor, in the world as generated.
			int wet = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				int n = 0;
				for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) for (int dy = -2; dy <= 1; dy++) {
					if (!level.getFluidState(new BlockPos(where[0] + dx, y + dy, where[1] + dz)).isEmpty()) n++;
				}
				return n;
			});
			if (wet > 0) throw new AssertionError("the Hollow Ruin at " + where[0] + ", " + where[1] + " has " + wet + " water blocks inside it");
			if (!photograph) return;
			Structure st = server.computeOnServer(s -> StructureFiles.load(s.getResourceManager(), "hollow_ruin").orElseThrow());
			List<BlockPos> placed = new ArrayList<>();
			BlockPos origin = new BlockPos(where[0], y, where[1]);
			for (Structure.Block b : st.blocks()) if (!b.isAir()) placed.add(StructureBuilder.worldPos(origin, b, 0));
			context.getInput().pressKey(o -> o.keyToggleGui);
			ReviewCamera.Subject ruin = new ReviewCamera.Subject("hollow_ruin", placed);
			ReviewCamera.shoot(context, world, ruin, +1, "a");
			ReviewCamera.shoot(context, world, ruin, -1, "b");
			ReviewCamera.eyeLevel(context, world, ruin);
			context.getInput().pressKey(o -> o.keyToggleGui);
		}
	}

	/** Rounding of the ruin's spot to whole blocks. */
	private static final class HollowRuinSlack {
		static final int BLOCKS = 2;
	}
}
