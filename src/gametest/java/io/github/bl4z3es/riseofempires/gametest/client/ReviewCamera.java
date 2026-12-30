package io.github.bl4z3es.riseofempires.gametest.client;

import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;

/** Frames structures for the review pictures: from two high corners and at a player's eye level. */
final class ReviewCamera {
	private ReviewCamera() {}

	/** Something to photograph: its name in the file name, and where its blocks stand. */
	record Subject(String name, List<BlockPos> world) {}

	/** Frames a subject from a corner, high enough to see its roof and footprint. */
	static void shoot(ClientGameTestContext context, TestSingleplayerContext world, Subject s, int side, String tag) {
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (BlockPos p : s.world()) {
			minX = Math.min(minX, p.getX()); maxX = Math.max(maxX, p.getX());
			minY = Math.min(minY, p.getY()); maxY = Math.max(maxY, p.getY());
			minZ = Math.min(minZ, p.getZ()); maxZ = Math.max(maxZ, p.getZ());
		}
		double cx = (minX + maxX + 1) / 2.0, cy = (minY + maxY + 1) / 2.0, cz = (minZ + maxZ + 1) / 2.0;
		double size = Math.max(maxX - minX, Math.max(maxZ - minZ, maxY - minY)) + 1;
		double d = size * 0.55 + 4;
		double ex = cx + side * d, ez = cz + d, ey = maxY + size * 0.35 + 3;
		world.getServer().runCommand(String.format(Locale.ROOT,
				"tp @a %.2f %.2f %.2f facing %.2f %.2f %.2f", ex, ey, ez, cx, cy, cz));
		world.getConnection().waitForChunksRender();
		context.waitTicks(10);
		context.takeScreenshot(TestScreenshotOptions.of("m1-" + s.name() + "-" + tag));
	}

	/** As a player standing in front of it sees it: eyes 1.6 above the ground, a few blocks off the front corner. */
	static void eyeLevel(ClientGameTestContext context, TestSingleplayerContext world, Subject s) {
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (BlockPos p : s.world()) {
			minX = Math.min(minX, p.getX()); maxX = Math.max(maxX, p.getX());
			minY = Math.min(minY, p.getY()); maxY = Math.max(maxY, p.getY());
			minZ = Math.min(minZ, p.getZ()); maxZ = Math.max(maxZ, p.getZ());
		}
		double cx = (minX + maxX + 1) / 2.0, cz = (minZ + maxZ + 1) / 2.0;
		double size = Math.max(maxX - minX, maxZ - minZ) + 1;
		double d = size * 0.9 + 3;
		double feet = minY + 1;
		world.getServer().runCommand(String.format(Locale.ROOT,
				"tp @a %.2f %.2f %.2f facing %.2f %.2f %.2f", cx + d * 0.45, feet, cz + d, cx, feet + (maxY - minY) * 0.35, cz));
		world.getConnection().waitForChunksRender();
		context.waitTicks(10);
		context.takeScreenshot(TestScreenshotOptions.of("m1-" + s.name() + "-eye"));
	}
}
