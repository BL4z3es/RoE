package io.github.bl4z3es.riseofempires.mc.blueprint;

import io.github.bl4z3es.riseofempires.RiseOfEmpires;
import io.github.bl4z3es.riseofempires.core.model.Blueprint;
import io.github.bl4z3es.riseofempires.core.model.BlueprintBlock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * One blueprint, sent to a client so it can draw it: blueprints are server data packs, so the client has
 * no copy of its own. One payload per blueprint, with each block state written once in a palette, keeps
 * the packets small. Items are left out; drawing needs none.
 *
 * @param first true for the first of a full set, so the client drops blueprints a reload has removed
 */
public record BlueprintPayload(boolean first, Blueprint blueprint) implements CustomPacketPayload {
	public static final Type<BlueprintPayload> TYPE =
			new Type<>(Identifier.fromNamespaceAndPath(RiseOfEmpires.MOD_ID, "blueprint"));
	public static final StreamCodec<RegistryFriendlyByteBuf, BlueprintPayload> CODEC =
			StreamCodec.of((buf, p) -> p.write(buf), BlueprintPayload::read);

	@Override
	public Type<BlueprintPayload> type() { return TYPE; }

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeBoolean(first);
		buf.writeUtf(blueprint.id());
		buf.writeUtf(blueprint.name());
		Map<String, Integer> palette = new LinkedHashMap<>();
		for (BlueprintBlock b : blueprint.blocks()) palette.putIfAbsent(b.blockState(), palette.size());
		buf.writeVarInt(palette.size());
		palette.keySet().forEach(buf::writeUtf);
		buf.writeVarInt(blueprint.blocks().size());
		for (BlueprintBlock b : blueprint.blocks()) {
			buf.writeVarInt(b.dx());
			buf.writeVarInt(b.dy());
			buf.writeVarInt(b.dz());
			buf.writeVarInt(palette.get(b.blockState()));
		}
	}

	private static BlueprintPayload read(RegistryFriendlyByteBuf buf) {
		boolean first = buf.readBoolean();
		String id = buf.readUtf();
		String name = buf.readUtf();
		String[] palette = new String[buf.readVarInt()];
		for (int i = 0; i < palette.length; i++) palette[i] = buf.readUtf();
		int count = buf.readVarInt();
		List<BlueprintBlock> blocks = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			int dx = buf.readVarInt(), dy = buf.readVarInt(), dz = buf.readVarInt();
			blocks.add(new BlueprintBlock(dx, dy, dz, palette[buf.readVarInt()], ""));
		}
		return new BlueprintPayload(first, new Blueprint(id, name, blocks));
	}
}
