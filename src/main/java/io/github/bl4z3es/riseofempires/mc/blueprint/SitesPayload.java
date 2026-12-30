package io.github.bl4z3es.riseofempires.mc.blueprint;

import io.github.bl4z3es.riseofempires.RiseOfEmpires;
import io.github.bl4z3es.riseofempires.core.ledger.Place;
import io.github.bl4z3es.riseofempires.core.model.BuildSite;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Every unfinished building, sent whole whenever any of them changes. The client draws what is left to build. */
public record SitesPayload(List<Site> sites) implements CustomPacketPayload {
	/** What a client needs to know about one unfinished {@link BuildSite}. */
	public record Site(long id, String blueprintId, Place origin, int rotation, int placed) {
		public static Site of(BuildSite s) {
			return new Site(s.id(), s.blueprintId(), s.origin(), s.rotation(), s.placed());
		}
	}

	public static final Type<SitesPayload> TYPE =
			new Type<>(Identifier.fromNamespaceAndPath(RiseOfEmpires.MOD_ID, "sites"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SitesPayload> CODEC =
			StreamCodec.of((buf, p) -> p.write(buf), SitesPayload::read);

	public SitesPayload {
		sites = List.copyOf(sites);
	}

	@Override
	public Type<SitesPayload> type() { return TYPE; }

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeVarInt(sites.size());
		for (Site s : sites) {
			buf.writeVarLong(s.id());
			buf.writeUtf(s.blueprintId());
			buf.writeUtf(s.origin().dimension());
			buf.writeInt(s.origin().x());
			buf.writeInt(s.origin().y());
			buf.writeInt(s.origin().z());
			buf.writeVarInt(s.rotation());
			buf.writeVarInt(s.placed());
		}
	}

	private static SitesPayload read(RegistryFriendlyByteBuf buf) {
		int count = buf.readVarInt();
		List<Site> sites = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			long id = buf.readVarLong();
			String blueprint = buf.readUtf();
			Place origin = new Place(buf.readUtf(), buf.readInt(), buf.readInt(), buf.readInt());
			sites.add(new Site(id, blueprint, origin, buf.readVarInt(), buf.readVarInt()));
		}
		return new SitesPayload(sites);
	}
}
