package io.github.bl4z3es.riseofempires.mc.blueprint;

import io.github.bl4z3es.riseofempires.core.model.Blueprint;
import io.github.bl4z3es.riseofempires.core.model.BuildSite;
import io.github.bl4z3es.riseofempires.mc.RoeServer;
import io.github.bl4z3es.riseofempires.mc.world.RoeContent;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * Tells clients what to draw as ghosts. The server stays in charge: it sends the blueprints when a player
 * joins or a data pack reload replaces them, and the unfinished sites when they change, looked at once a
 * second.
 */
public final class BlueprintSync implements RoeServer.Module {
	private RoeContent sentContent;
	private List<SitesPayload.Site> sentSites;

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(BlueprintPayload.TYPE, BlueprintPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SitesPayload.TYPE, SitesPayload.CODEC);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> RoeServer.get().ifPresent(roe -> {
			sendBlueprints(roe, handler.getPlayer());
			send(handler.getPlayer(), new SitesPayload(unfinished(roe)));
		}));
		RoeServer.addModule(new BlueprintSync());
	}

	@Override
	public void tick(RoeServer roe, long now) {
		List<ServerPlayer> players = roe.server().getPlayerList().getPlayers();
		if (roe.content() != sentContent) {
			sentContent = roe.content();
			players.forEach(p -> sendBlueprints(roe, p));
		}
		List<SitesPayload.Site> sites = unfinished(roe);
		if (!sites.equals(sentSites)) {
			sentSites = sites;
			SitesPayload payload = new SitesPayload(sites);
			players.forEach(p -> send(p, payload));
		}
	}

	private static List<SitesPayload.Site> unfinished(RoeServer roe) {
		return roe.state().buildSites().stream().filter(s -> !s.complete()).map(SitesPayload.Site::of).toList();
	}

	private static void sendBlueprints(RoeServer roe, ServerPlayer player) {
		boolean first = true;
		for (Blueprint bp : roe.content().blueprints().values()) {
			send(player, new BlueprintPayload(first, bp));
			first = false;
		}
	}

	/** A player without the mod's client has no use for these, and would be disconnected by some. */
	private static void send(ServerPlayer player, CustomPacketPayload payload) {
		if (ServerPlayNetworking.canSend(player, payload.type())) {
			ServerPlayNetworking.send(player, payload);
		}
	}
}
