package io.github.bl4z3es.riseofempires.gametest.client;

import io.github.bl4z3es.riseofempires.client.blueprint.BlueprintGhosts;
import io.github.bl4z3es.riseofempires.client.blueprint.ClientBlueprints;
import io.github.bl4z3es.riseofempires.client.blueprint.GhostBlock;
import io.github.bl4z3es.riseofempires.core.model.Blueprint;
import io.github.bl4z3es.riseofempires.core.model.BlueprintBlock;
import io.github.bl4z3es.riseofempires.core.model.BuildSite;
import io.github.bl4z3es.riseofempires.core.sim.Building;
import io.github.bl4z3es.riseofempires.mc.RoeServer;
import io.github.bl4z3es.riseofempires.mc.block.CharterItem;
import io.github.bl4z3es.riseofempires.mc.block.CharterLectern;
import io.github.bl4z3es.riseofempires.mc.blueprint.BlueprintPlacement;
import io.github.bl4z3es.riseofempires.mc.world.WorldBlocks;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The translucent ghost with a real client (task M1-24). The client must receive the blueprints and the
 * building sites, and the preview under the crosshair must show exactly the blocks that using the item
 * there makes the server build, facing all four ways. Screenshots of the held preview, a fresh site and a
 * half-built site go to {@code build/run/clientGameTest/screenshots/}.
 */
public final class BlueprintGhostClientGameTest implements FabricClientGameTest {
	private static final int TIMEOUT = 200;

	@Override
	public void runTest(ClientGameTestContext context) {
		context.getInput().resizeWindow(1280, 720);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			TestServerContext server = world.getServer();
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamemode creative @a");

			// The join sends the blueprints.
			context.waitFor(mc -> ClientBlueprints.blueprints().keySet().containsAll(List.of(Blueprint.FARM, Blueprint.STABLE, Blueprint.BUNKHOUSE)), TIMEOUT);

			// A camp, so that the blueprint can be laid down.
			BlockPos lectern = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				var player = world.getConnection().getServerPlayer();
				BlockPos feet = player.blockPosition();
				BlockPos at = new BlockPos(feet.getX() + 2, level.getHeight(Heightmap.Types.MOTION_BLOCKING, feet.getX() + 2, feet.getZ()), feet.getZ());
				level.setBlockAndUpdate(at, Blocks.LECTERN.defaultBlockState());
				CharterLectern.found(level, player, new ItemStack(CharterItem.ITEM), at);
				return at;
			});
			// The flat test world's ground, and the spot the pictures are built on.
			BlockPos ground = lectern.below().north(14);

			context.getInput().pressKey(o -> o.keyToggleGui); // F1: no HUD in the pictures
			server.runCommand("item replace entity @a weapon.mainhand with riseofempires:bunkhouse_blueprint");

			// The held preview, seen from the player's own eyes. A longer arm than usual, so the whole
			// building fits in the picture.
			server.runCommand("attribute @p minecraft:block_interaction_range base set 20");
			aim(world, context, ground, 0.0, 13.0);
			context.waitFor(mc -> BlueprintGhosts.preview().isPresent(), TIMEOUT);
			context.waitTicks(20);
			context.takeScreenshot(TestScreenshotOptions.of("ghost-1-preview"));

			// A fresh site: place it where the preview stands, then look from about ten blocks away.
			server.runCommand("attribute @p minecraft:block_interaction_range base reset");
			server.runCommand("item replace entity @a weapon.mainhand with minecraft:air");
			long site = server.computeOnServer(s -> {
				var roe = RoeServer.get().orElseThrow();
				var player = world.getConnection().getServerPlayer();
				var result = BlueprintPlacement.place(roe, s.overworld(), ground, player.getStringUUID(), Blueprint.BUNKHOUSE, 0);
				if (result.outcome() != BlueprintPlacement.Outcome.PLACED) throw new AssertionError("not placed: " + result.outcome());
				return roe.state().buildSites().stream().mapToLong(BuildSite::id).max().orElseThrow();
			});
			context.waitFor(mc -> ClientBlueprints.sites().stream().anyMatch(x -> x.id() == site && x.placed() == 0), TIMEOUT);
			view(world, context, ground);
			context.takeScreenshot(TestScreenshotOptions.of("ghost-2-fresh-site"));

			// Half built: the first half stands in the world, the rest is still a ghost.
			int half = server.computeOnServer(s -> {
				var roe = RoeServer.get().orElseThrow();
				ServerLevel level = s.overworld();
				BuildSite b = roe.state().buildSite(site).orElseThrow();
				Blueprint bp = roe.content().blueprints().get(b.blueprintId());
				// Blueprints list the air to be cleared first, so count in solid blocks, not entries.
				List<Integer> solid = new ArrayList<>();
				for (int i = 0; i < bp.blocks().size(); i++) {
					if (!bp.blocks().get(i).blockState().equals("minecraft:air")) solid.add(i);
				}
				int count = solid.get(solid.size() / 2);
				for (BlueprintBlock block : bp.blocks().subList(0, count)) {
					level.setBlock(RoeServer.pos(Building.worldPos(b, block)), WorldBlocks.parse(level, block.blockState(), b.rotation()), Block.UPDATE_CLIENTS);
				}
				Building.blocksBuilt(roe.state(), site, count, 0, roe.now(), roe.content().blueprints());
				return count;
			});
			context.waitFor(mc -> ClientBlueprints.sites().stream().anyMatch(x -> x.id() == site && x.placed() == half), TIMEOUT);
			view(world, context, ground);
			context.takeScreenshot(TestScreenshotOptions.of("ghost-3-half-built"));

			// Using the item must build exactly what the preview shows, whichever way the player faces.
			Set<Integer> rotations = new HashSet<>();
			for (int quarter = 0; quarter < 4; quarter++) {
				server.runCommand("item replace entity @a weapon.mainhand with riseofempires:farm_blueprint");
				BlockPos clicked = lectern.below().south(12).east(quarter * 3);
				aim(world, context, clicked, quarter * 90.0, 2.5);
				context.waitFor(mc -> BlueprintGhosts.preview()
						.map(p -> p.site().blueprintId().equals(Blueprint.FARM) && RoeServer.pos(p.site().origin()).equals(clicked))
						.orElse(false), TIMEOUT);
				var preview = context.computeOnClient(mc -> BlueprintGhosts.preview().orElseThrow());
				if (quarter == 0) context.takeScreenshot(TestScreenshotOptions.of("ghost-4-farm-preview"));
				long before = server.computeOnServer(s -> (long) RoeServer.get().orElseThrow().state().buildSites().size());
				context.getInput().pressKey(o -> o.keyUse);
				server.waitFor(s -> RoeServer.get().orElseThrow().state().buildSites().size() > before, TIMEOUT);

				server.runOnServer(s -> {
					var roe = RoeServer.get().orElseThrow();
					BuildSite built = roe.state().buildSites().stream().reduce((a, b) -> b).orElseThrow();
					Blueprint bp = roe.content().blueprints().get(built.blueprintId());
					var wanted = GhostBlock.of(s.overworld(), bp, built, 0);
					if (!preview.blocks().equals(wanted)) {
						throw new AssertionError("preview " + preview.site() + " differs from the site the server made " + built);
					}
				});
				rotations.add(preview.site().rotation());
				context.waitTicks(10);
			}
			if (rotations.size() != 4) throw new AssertionError("expected all four rotations, saw " + rotations);
		}
	}

	/** Stands the player {@code back} blocks from a ground block, facing the given way, looking down at its top. */
	private static void aim(TestSingleplayerContext world, ClientGameTestContext context, BlockPos ground, double yaw, double back) {
		double radians = Math.toRadians(yaw);
		double x = ground.getX() + 0.5 + Math.sin(radians) * back;
		double z = ground.getZ() + 0.5 - Math.cos(radians) * back;
		double feet = ground.getY() + 1;
		double pitch = Math.toDegrees(Math.atan2(1.62, back));
		world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", x, feet, z, yaw, pitch));
		world.getConnection().waitForChunksRender();
		context.waitTicks(10);
	}

	/** About ten blocks from the building's near corner, eyes at a standing player's height. */
	private static void view(TestSingleplayerContext world, ClientGameTestContext context, BlockPos ground) {
		double x = ground.getX() + 0.5, z = ground.getZ() + 0.5, y = ground.getY() + 1;
		world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f facing %.2f %.2f %.2f",
				x + 6, y, z + 11, x, y + 1.0, z));
		world.getConnection().waitForChunksRender();
		context.waitTicks(30);
	}
}
