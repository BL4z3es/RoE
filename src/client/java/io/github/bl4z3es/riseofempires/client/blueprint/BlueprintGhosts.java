package io.github.bl4z3es.riseofempires.client.blueprint;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.bl4z3es.riseofempires.core.ledger.Place;
import io.github.bl4z3es.riseofempires.core.model.Blueprint;
import io.github.bl4z3es.riseofempires.core.model.BuildSite;
import io.github.bl4z3es.riseofempires.mc.RoeServer;
import io.github.bl4z3es.riseofempires.mc.blueprint.BlueprintGeometry;
import io.github.bl4z3es.riseofempires.mc.blueprint.BlueprintOutline;
import io.github.bl4z3es.riseofempires.mc.blueprint.SitesPayload;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Draws translucent ghosts of buildings: the whole building under the crosshair while a blueprint is held,
 * and what is still missing from every unfinished building nearby. Drawing only; the server decides
 * everything (rule E10).
 */
public final class BlueprintGhosts {
	/** How long a mesh is kept before it is checked against the world again. */
	private static final int REFRESH_TICKS = 10;

	/** The building that using the held blueprint would lay out right now. */
	public record Preview(BuildSite site, List<GhostBlock> blocks) {}

	private record SiteMesh(SitesPayload.Site site, long builtAt, GhostMesh mesh) {}

	private static final Map<Long, SiteMesh> SITES = new HashMap<>();
	private static Preview preview;
	private static GhostMesh previewMesh;
	private static long previewBuiltAt;
	private static long ticks;

	private BlueprintGhosts() {}

	public static void register() {
		ClientBlueprints.register();
		ClientTickEvents.END_CLIENT_TICK.register(client -> ticks++);
		LevelRenderEvents.COLLECT_SUBMITS.register(BlueprintGhosts::submit);
	}

	/** The preview drawn in the last frame, if any. */
	public static Optional<Preview> preview() { return Optional.ofNullable(preview); }

	static void clear() {
		SITES.clear();
		preview = null;
		previewMesh = null;
	}

	private static void submit(LevelRenderContext context) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		Vec3 camera = context.levelState().cameraRenderState.pos;
		updatePreview(mc);
		if (previewMesh != null) submit(context, camera, previewMesh);

		String dimension = mc.level.dimension().identifier().toString();
		SITES.keySet().removeIf(id -> ClientBlueprints.sites().stream().noneMatch(s -> s.id() == id));
		for (SitesPayload.Site site : ClientBlueprints.sites()) {
			Blueprint blueprint = ClientBlueprints.blueprints().get(site.blueprintId());
			if (blueprint == null || !site.origin().dimension().equals(dimension)) continue;
			BlockPos origin = RoeServer.pos(site.origin());
			if (mc.player.position().distanceTo(Vec3.atCenterOf(origin)) > BlueprintOutline.VIEW_DISTANCE) continue;
			SiteMesh cached = SITES.get(site.id());
			if (cached == null || !cached.site().equals(site) || ticks - cached.builtAt() >= REFRESH_TICKS) {
				BuildSite as = buildSite(site.id(), blueprint, site.origin(), site.rotation(), site.placed());
				// Blocks the world already has need no ghost.
				List<GhostBlock> missing = GhostBlock.of(mc.level, blueprint, as, site.placed()).stream()
						.filter(b -> !mc.level.getBlockState(b.pos()).is(b.state().getBlock())).toList();
				cached = new SiteMesh(site, ticks, GhostMesh.build(mc.level, origin, missing));
				SITES.put(site.id(), cached);
			}
			submit(context, camera, cached.mesh());
		}
	}

	private static void updatePreview(Minecraft mc) {
		Optional<Blueprint> held = BlueprintGeometry.blueprintOf(mc.player.getMainHandItem())
				.map(ClientBlueprints.blueprints()::get);
		if (held.isEmpty() || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
			preview = null;
			previewMesh = null;
			return;
		}
		Blueprint blueprint = held.get();
		BlockPos at = hit.getBlockPos();
		Place clicked = new Place(mc.level.dimension().identifier().toString(), at.getX(), at.getY(), at.getZ());
		BuildSite site = buildSite(0, blueprint, clicked,
				BlueprintGeometry.rotationFor(mc.player.getDirection()), 0);
		if (preview != null && preview.site().equals(site) && ticks - previewBuiltAt < REFRESH_TICKS) return;
		preview = new Preview(site, GhostBlock.of(mc.level, blueprint, site, 0));
		previewMesh = GhostMesh.build(mc.level, at, preview.blocks());
		previewBuiltAt = ticks;
	}

	private static BuildSite buildSite(long id, Blueprint blueprint, Place origin,
			int rotation, int placed) {
		return new BuildSite(id, 0, blueprint.id(), origin, rotation, placed, blueprint.blocks().size(), 0);
	}

	private static void submit(LevelRenderContext context, Vec3 camera, GhostMesh mesh) {
		if (mesh.isEmpty()) return;
		PoseStack pose = context.poseStack();
		pose.pushPose();
		BlockPos a = mesh.anchor();
		pose.translate(a.getX() - camera.x, a.getY() - camera.y, a.getZ() - camera.z);
		context.submitNodeCollector().submitCustomGeometry(pose, RenderTypes.translucentMovingBlock(), mesh::draw);
		pose.popPose();
	}
}
