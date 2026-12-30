package io.github.bl4z3es.riseofempires.gametest.client;

import io.github.bl4z3es.riseofempires.core.ledger.Place;
import io.github.bl4z3es.riseofempires.core.model.Blueprint;
import io.github.bl4z3es.riseofempires.core.model.BlueprintBlock;
import io.github.bl4z3es.riseofempires.core.model.BuildSite;
import io.github.bl4z3es.riseofempires.core.sim.Building;
import io.github.bl4z3es.riseofempires.mc.RoeServer;
import io.github.bl4z3es.riseofempires.mc.opening.Structure;
import io.github.bl4z3es.riseofempires.mc.opening.StructureBuilder;
import io.github.bl4z3es.riseofempires.mc.opening.StructureFiles;
import io.github.bl4z3es.riseofempires.mc.world.WorldBlocks;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Review pictures for the owner (tasks M1-10, M1-13, M1-24): a real client renders
 * the founder's tent and the three finished starter buildings at noon from two angles each, and
 * the mod's items in the hotbar. Not a pass/fail check of gameplay: the structures are placed whole
 * here, the way the ruin is placed off-camera, so they can be photographed. Pictures go to
 * {@code build/run/clientGameTest/screenshots/}; {@code tools/client_gametest.sh} runs it.
 */
public final class ReviewScreenshotsClientGameTest implements FabricClientGameTest {
	/** Blocks between subjects, so no picture shows the neighbour. */
	private static final int SPACING = 80;
	private static final int SHOT_WIDTH = 1280;
	private static final int SHOT_HEIGHT = 720;

	@Override
	public void runTest(ClientGameTestContext context) {
		context.getInput().resizeWindow(SHOT_WIDTH, SHOT_HEIGHT);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			var server = world.getServer();
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamemode spectator @a");

			List<ReviewCamera.Subject> subjects = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				List<ReviewCamera.Subject> out = new ArrayList<>();
				int x = SPACING;
				for (String name : List.of("founders_tent")) {
					Structure st = StructureFiles.load(s.getResourceManager(), name).orElseThrow();
					BlockPos origin = ground(level, x, 0);
					level.getChunkAt(origin);
					StructureBuilder.placeAll(level, origin, st, 0);
					List<BlockPos> placed = new ArrayList<>();
					for (Structure.Block b : st.blocks()) if (!b.isAir()) placed.add(StructureBuilder.worldPos(origin, b, 0));
					out.add(new ReviewCamera.Subject(name, placed, true));
					x += SPACING;
				}
				var blueprints = RoeServer.get().orElseThrow().content().blueprints();
				for (String id : List.of(Blueprint.FARM, Blueprint.STABLE, Blueprint.BUNKHOUSE)) {
					Blueprint bp = blueprints.get(id);
					BlockPos o = ground(level, x, 0).below(); // the clicked ground block, as BlueprintPlacement does
					Place origin = RoeServer.place(level, o);
					BuildSite site = new BuildSite(0, 0, id, origin, 0, 0, bp.blocks().size(), 0);
					List<BlockPos> placed = new ArrayList<>();
					for (BlueprintBlock b : bp.blocks()) {
						BlockPos p = RoeServer.pos(Building.worldPos(site, b));
						level.setBlock(p, WorldBlocks.parse(level, b.blockState(), 0), Block.UPDATE_CLIENTS);
						if (!b.blockState().equals("minecraft:air")) placed.add(p);
					}
					out.add(new ReviewCamera.Subject(id, placed));
					x += SPACING;
				}
				return out;
			});

			context.getInput().pressKey(o -> o.keyToggleGui); // F1: hide the HUD
			for (ReviewCamera.Subject subject : subjects) {
				ReviewCamera.shoot(context, world, subject, +1, "a");
				ReviewCamera.shoot(context, world, subject, -1, "b");
				ReviewCamera.eyeLevel(context, world, subject);
				if (subject.name().equals(Blueprint.BUNKHOUSE)) {
					// Subjects stand SPACING apart from x = SPACING; the bunkhouse is the fourth.
					BlockPos floor = server.computeOnServer(s -> ground(s.overworld(), SPACING * 4, 40).offset(0, 0, -40));
					ReviewCamera.inside(context, world, "bunkhouse", floor.offset(-3, 0, 1), floor.offset(3, 1, 0));
				}
			}

			// The mod's items, as the player sees them in the hotbar.
			context.getInput().pressKey(o -> o.keyToggleGui); // F1 again: show the HUD
			server.runCommand("gamemode creative @a");
			server.runCommand("clear @a");
			server.runCommand("give @a riseofempires:charter");
			server.runCommand("give @a riseofempires:granary_seal");
			server.runCommand("give @a riseofempires:farm_blueprint");
			server.runCommand("give @a riseofempires:stable_blueprint");
			server.runCommand("give @a riseofempires:bunkhouse_blueprint");
			server.runCommand("tp @a " + SPACING * 7 + " -60 0 0 0");
			world.getConnection().waitForChunksRender();
			context.waitTicks(10);
			context.takeScreenshot(TestScreenshotOptions.of("m1-items-hotbar"));
		}
	}

	private static BlockPos ground(ServerLevel level, int x, int z) {
		level.getChunkAt(new BlockPos(x, 0, z));
		return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
	}
}
