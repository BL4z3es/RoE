package io.github.bl4z3es.riseofempires.client.blueprint;

import io.github.bl4z3es.riseofempires.core.model.Blueprint;
import io.github.bl4z3es.riseofempires.core.model.BlueprintBlock;
import io.github.bl4z3es.riseofempires.core.model.BuildSite;
import io.github.bl4z3es.riseofempires.core.sim.Building;
import io.github.bl4z3es.riseofempires.mc.RoeServer;
import io.github.bl4z3es.riseofempires.mc.world.WorldBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** One block a ghost shows, worked out with the same maths the server builds with. */
public record GhostBlock(BlockPos pos, BlockState state) {
	/** The blocks of a site from index {@code from} on. Air entries are dug, not built, so they show nothing. */
	public static List<GhostBlock> of(Level level, Blueprint blueprint, BuildSite site, int from) {
		List<GhostBlock> out = new ArrayList<>();
		for (int i = from; i < blueprint.blocks().size(); i++) {
			BlueprintBlock b = blueprint.blocks().get(i);
			// Most of a blueprint is air to be cleared; do not spend time reading it.
			if (b.blockState().equals("minecraft:air")) continue;
			BlockState state = WorldBlocks.parse(level, b.blockState(), site.rotation());
			if (!state.isAir()) out.add(new GhostBlock(RoeServer.pos(Building.worldPos(site, b)), state));
		}
		return out;
	}
}
