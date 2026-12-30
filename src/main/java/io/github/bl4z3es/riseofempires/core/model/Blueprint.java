package io.github.bl4z3es.riseofempires.core.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** A building that builders construct block by block, in list order (bottom up). Loaded from data packs. */
public record Blueprint(String id, String name, List<BlueprintBlock> blocks) {
	public static final String FARM = "riseofempires:farm";
	public static final String STABLE = "riseofempires:stable";
	public static final String BUNKHOUSE = "riseofempires:bunkhouse";

	public Blueprint {
		blocks = List.copyOf(blocks);
	}

	/** What the whole building takes from the store: item id to count, the most needed first. */
	public Map<String, Integer> materials() {
		Map<String, Integer> count = new TreeMap<>();
		for (BlueprintBlock b : blocks) if (!b.item().isEmpty()) count.merge(b.item(), 1, Integer::sum);
		Map<String, Integer> out = new LinkedHashMap<>();
		count.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
				.forEach(e -> out.put(e.getKey(), e.getValue()));
		return out;
	}

	/**
	 * True if this block is where the building meets the ground: the lowest of its column and no higher than
	 * the first course. An overhanging eave is the lowest of its column too, but rests on the walls.
	 */
	public boolean isFooting(BlueprintBlock b) {
		if (b.isAir() || b.dy() > 1) return false;
		for (BlueprintBlock o : blocks) {
			if (o.dx() == b.dx() && o.dz() == b.dz() && o.dy() < b.dy() && !o.isAir()) return false;
		}
		return true;
	}
}
