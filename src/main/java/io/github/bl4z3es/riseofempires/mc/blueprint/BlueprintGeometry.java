package io.github.bl4z3es.riseofempires.mc.blueprint;

import io.github.bl4z3es.riseofempires.core.model.Blueprint;
import java.util.Optional;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;

/** What the preview needs to know about using a blueprint, so that it agrees with {@link BlueprintItem}. */
public final class BlueprintGeometry {
	private BlueprintGeometry() {}

	/**
	 * The quarter turns a blueprint gets when used by someone facing this way: the building's front
	 * faces the player. Must match {@link BlueprintItem#useOn}.
	 */
	public static int rotationFor(Direction facing) {
		return facing.getOpposite().get2DDataValue();
	}

	/** The blueprint a stack would lay out, if it is a blueprint item. */
	public static Optional<String> blueprintOf(ItemStack stack) {
		if (stack.is(BlueprintItems.FARM)) return Optional.of(Blueprint.FARM);
		if (stack.is(BlueprintItems.STABLE)) return Optional.of(Blueprint.STABLE);
		if (stack.is(BlueprintItems.BUNKHOUSE)) return Optional.of(Blueprint.BUNKHOUSE);
		return Optional.empty();
	}
}
