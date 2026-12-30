package io.github.bl4z3es.riseofempires.client.blueprint;

import io.github.bl4z3es.riseofempires.core.model.Blueprint;
import io.github.bl4z3es.riseofempires.mc.blueprint.BlueprintPayload;
import io.github.bl4z3es.riseofempires.mc.blueprint.SitesPayload;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** What the server has told this client: the blueprints and the unfinished buildings. Forgotten on disconnect. */
public final class ClientBlueprints {
	private static final Map<String, Blueprint> BLUEPRINTS = new TreeMap<>();
	private static List<SitesPayload.Site> sites = List.of();

	private ClientBlueprints() {}

	public static Map<String, Blueprint> blueprints() { return BLUEPRINTS; }
	public static List<SitesPayload.Site> sites() { return sites; }

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(BlueprintPayload.TYPE, (payload, context) -> {
			if (payload.first()) BLUEPRINTS.clear();
			BLUEPRINTS.put(payload.blueprint().id(), payload.blueprint());
		});
		ClientPlayNetworking.registerGlobalReceiver(SitesPayload.TYPE, (payload, context) -> sites = payload.sites());
		// Disconnect can arrive on the network thread; the caches belong to the client thread.
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
			BLUEPRINTS.clear();
			sites = List.of();
			BlueprintGhosts.clear();
		}));
	}
}
