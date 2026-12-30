package io.github.bl4z3es.riseofempires.mc.blueprint;

import io.github.bl4z3es.riseofempires.core.ledger.Place;
import io.github.bl4z3es.riseofempires.core.model.Blueprint;
import io.github.bl4z3es.riseofempires.core.model.BlueprintBlock;
import io.github.bl4z3es.riseofempires.core.model.BuildSite;
import io.github.bl4z3es.riseofempires.core.sim.Building;
import io.github.bl4z3es.riseofempires.mc.RoeServer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;

/**
 * The next-block marker: once a second, every unfinished building within sight range of a player gets a
 * green spark on the block the builders will place next, so the player can see where they are up to.
 * The shape of the building itself is the client's translucent ghost. Nothing here changes the world.
 */
public final class BlueprintOutline implements RoeServer.Module {
	/** How close a player must be to see the marker, in blocks. */
	public static final double VIEW_DISTANCE = 64.0; // PROPOSED: not in Balance yet

	@Override
	public void tick(RoeServer roe, long now) {
		for (BuildSite site : roe.state().buildSites()) {
			if (site.complete()) continue;
			Blueprint bp = roe.content().blueprints().get(site.blueprintId());
			if (bp == null || bp.blocks().isEmpty()) continue;
			ServerLevel level = roe.level(site.origin());
			Place o = site.origin();
			if (level.getNearestPlayer(o.x() + 0.5, o.y() + 0.5, o.z() + 0.5, VIEW_DISTANCE, false) == null) continue;
			if (site.placed() < bp.blocks().size()) {
				Place next = Building.worldPos(site, bp.blocks().get(site.placed()));
				level.sendParticles(ParticleTypes.HAPPY_VILLAGER, next.x() + 0.5, next.y() + 0.5, next.z() + 0.5, 3, 0.25, 0.25, 0.25, 0.0);
			}
		}
	}
}
