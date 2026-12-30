package io.github.bl4z3es.riseofempires.mc.blueprint;

import io.github.bl4z3es.riseofempires.mc.RoeServer;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;

/** A rolled-up plan. Use it on the ground inside your camp to lay out the building's outline. */
public final class BlueprintItem extends Item {
	private final String blueprintId;
	private final String displayName;

	public BlueprintItem(Properties properties, String blueprintId, String displayName) {
		super(properties);
		this.blueprintId = blueprintId;
		this.displayName = displayName;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		if (!(context.getLevel() instanceof ServerLevel level) || !(context.getPlayer() instanceof ServerPlayer player)) {
			return InteractionResult.SUCCESS;
		}
		RoeServer roe = RoeServer.get().orElse(null);
		if (roe == null) {
			return InteractionResult.PASS;
		}
		if (player.isShiftKeyDown() && BlueprintPlacement.takeBack(roe, level, context.getClickedPos(), player.getUUID().toString(), blueprintId).isPresent()) {
			player.sendSystemMessage(Component.translatable("message.riseofempires.blueprint_taken_back", displayName));
			if (!player.hasInfiniteMaterials()) player.getInventory().placeItemBackInInventory(new ItemStack(this), Prediction.SERVER_ONLY);
			return InteractionResult.SUCCESS_SERVER;
		}
		// The front of the building faces the player, so the plan opens toward the person who laid it out.
		int rotation = BlueprintGeometry.rotationFor(context.getHorizontalDirection());
		BlueprintPlacement.Result result = BlueprintPlacement.place(roe, level, context.getClickedPos(), player.getUUID().toString(), blueprintId, rotation);
		switch (result.outcome()) {
			case PLACED -> {
				player.sendSystemMessage(Component.translatable("message.riseofempires.blueprint_placed", displayName, materials(roe)));
				if (!player.hasInfiniteMaterials()) {
					context.getItemInHand().shrink(1);
				}
			}
			case OUTSIDE_CAMP -> player.sendSystemMessage(Component.translatable("message.riseofempires.blueprint_outside_camp"));
			case UNKNOWN_BLUEPRINT -> player.sendSystemMessage(Component.translatable("message.riseofempires.blueprint_unknown"));
		}
		return InteractionResult.SUCCESS_SERVER;
	}

	/** "77 Oak Log, 61 Cobblestone, ...": what the builders will take from the store, the most needed first. */
	private Component materials(RoeServer roe) {
		MutableComponent out = Component.empty();
		String gap = "";
		for (Map.Entry<String, Integer> e : roe.content().blueprints().get(blueprintId).materials().entrySet()) {
			out.append(gap + e.getValue() + " ").append(BuiltInRegistries.ITEM.getOptional(Identifier.parse(e.getKey()))
					.map(i -> new ItemStack(i).getHoverName()).orElse(Component.literal(e.getKey())));
			gap = ", ";
		}
		return out;
	}
}
