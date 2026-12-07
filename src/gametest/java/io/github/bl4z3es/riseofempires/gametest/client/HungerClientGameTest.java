package io.github.bl4z3es.riseofempires.gametest.client;

import io.github.bl4z3es.riseofempires.RiseOfEmpires;
import io.github.bl4z3es.riseofempires.core.Balance;
import io.github.bl4z3es.riseofempires.core.ledger.Event;
import io.github.bl4z3es.riseofempires.core.ledger.EventTypes;
import io.github.bl4z3es.riseofempires.core.ledger.Ref;
import io.github.bl4z3es.riseofempires.core.model.Blueprint;
import io.github.bl4z3es.riseofempires.core.model.BuildSite;
import io.github.bl4z3es.riseofempires.core.model.Character;
import io.github.bl4z3es.riseofempires.core.model.Condition;
import io.github.bl4z3es.riseofempires.core.model.Profession;
import io.github.bl4z3es.riseofempires.core.model.SimState;
import io.github.bl4z3es.riseofempires.core.sim.Building;
import io.github.bl4z3es.riseofempires.core.sim.Founding;
import io.github.bl4z3es.riseofempires.core.sim.GameTime;
import io.github.bl4z3es.riseofempires.core.sim.Jobs;
import io.github.bl4z3es.riseofempires.core.sim.Stores;
import io.github.bl4z3es.riseofempires.core.sim.Survivors;
import io.github.bl4z3es.riseofempires.mc.RoeServer;
import io.github.bl4z3es.riseofempires.mc.entity.CharacterBodies;
import io.github.bl4z3es.riseofempires.mc.entity.CharacterEntity;
import io.github.bl4z3es.riseofempires.mc.job.JobModule;
import io.github.bl4z3es.riseofempires.mc.stockpile.StockpileBlocks;
import io.github.bl4z3es.riseofempires.mc.stockpile.StockpileSync;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Task M1-15 with a real player: a camp with no food and no beds, watched from inside it. Three people
 * miss meal after meal and sleep rough night after night. Each must step down through strained, weak and
 * ill, each step caused by a missed meal or a rough night; their bodies must slow as they weaken, the ill
 * builder must stop building; and each must end dead where they stand or walking away until out of sight,
 * never vanishing in view (law L1). {@code /roe why} on each ending must reach a missed meal and the founding.
 */
public final class HungerClientGameTest implements FabricClientGameTest {
	/** Real ticks between in-game hours: the simulation steps once a second, bodies refresh every 20 ticks. */
	private static final int TICKS_BETWEEN_HOURS = 25;
	/** Enough in-game hours for three meals and a night per day to take everyone to GONE_AT, with room. */
	private static final int MAX_HOURS = 24 * 5;
	/** Real ticks the ill builder is watched with materials in the store. */
	private static final int ILL_WATCH_TICKS = 600;
	/** Real ticks allowed for a departing body to walk out of sight. */
	private static final int LEAVE_WALK_TICKS = 4_000;
	private static final List<Condition> DECLINE = List.of(Condition.WELL, Condition.STRAINED, Condition.WEAK, Condition.ILL);

	/** Bodies watched each server tick, by character id. Filled on the server thread. */
	private static final Map<Long, CharacterEntity> WATCHED = new ConcurrentHashMap<>();
	private static final Map<Long, Vec3> LAST_POS = new ConcurrentHashMap<>();
	/** Whether any player's client held each watched body on its last tick in the world. */
	private static final Map<Long, Boolean> LAST_TRACKED = new ConcurrentHashMap<>();
	/** How each watched body left the world: removal reason, whether a player could see the spot, nearest player. */
	private static final Map<Long, String> ENDINGS = new ConcurrentHashMap<>();
	private static final List<String> VIOLATIONS = java.util.Collections.synchronizedList(new ArrayList<>());
	private static volatile boolean listening;

	@Override
	public void runTest(ClientGameTestContext context) {
		WATCHED.clear();
		LAST_POS.clear();
		LAST_TRACKED.clear();
		ENDINGS.clear();
		VIOLATIONS.clear();
		if (!listening) {
			listening = true;
			ServerTickEvents.END_SERVER_TICK.register(server -> watchBodies(server.overworld()));
		}
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			context.waitTicks(100);
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule advance_time true");
			server.runCommand("weather clear");
			server.runCommand("gamemode creative @a");
			// Day 1 morning, spring: far from the raid season and from winter.
			server.runCommand("time set " + (GameTime.TICKS_PER_DAY + 2_000));
			// Let the simulation catch its meal and night cursors up to the new time before anyone joins:
			// otherwise the newcomers would be charged for meals served before they arrived.
			context.waitTicks(60);

			long[] ids = server.computeOnServer(s -> setUp(world));
			long sid = ids[0];
			long builder = ids[1];
			BlockPos chest = new BlockPos((int) ids[2], (int) ids[3], (int) ids[4]);
			List<Long> people = List.of(ids[1], ids[5], ids[6]);
			context.waitTicks(40);

			// 1. While well, the builder builds: the four cobblestone blocks and the two cleared spots.
			server.waitFor(s -> placed(sid) >= 6, 3_000);
			context.takeScreenshot("m1-15-hunger-1-well");

			// 2. Hours pass with nothing to eat and nowhere to sleep. Record each body's speed per condition.
			Map<Long, Map<Condition, Double>> speeds = new LinkedHashMap<>();
			Map<Long, Condition> previous = new LinkedHashMap<>();
			for (long id : people) speeds.put(id, new EnumMap<>(Condition.class));
			// The first look, before any hour passes: everyone is still well.
			Map<Long, String> first = server.computeOnServer(s -> snapshot(s.overworld(), sid, people));
			for (long id : people) previous.put(id, Condition.valueOf(first.get(id).split(";", -1)[0]));
			boolean illWatched = false;
			boolean weakShot = false;
			int illPlacedBefore = -1, illPlacedAfter = -1;
			for (int hour = 0; hour < MAX_HOURS; hour++) {
				server.runCommand("time add " + GameTime.TICKS_PER_HOUR);
				context.waitTicks(TICKS_BETWEEN_HOURS);
				Map<Long, String> now = server.computeOnServer(s -> snapshot(s.overworld(), sid, people));
				for (long id : people) {
					String[] f = now.get(id).split(";", -1);
					Condition c = Condition.valueOf(f[0]);
					// A body takes up to a second to show a new condition, so a speed counts only once the
					// condition has held since the previous hour's look.
					if (!f[1].isEmpty() && DECLINE.contains(c) && c == previous.get(id)) speeds.get(id).putIfAbsent(c, Double.parseDouble(f[1]));
					previous.put(id, c);
				}
				RiseOfEmpires.LOGGER.info("[Hunger] hour {} time of day {}: {}", hour, server.computeOnServer(s -> GameTime.timeOfDay(RoeServer.get().orElseThrow().now())), now);
				Condition builderNow = Condition.valueOf(now.get(builder).split(";", -1)[0]);
				if (!weakShot && builderNow == Condition.WEAK) {
					weakShot = true;
					context.takeScreenshot("m1-15-hunger-2-weak");
				}
				// 3. The ill builder, in daylight with the materials in the store, builds nothing.
				if (!illWatched && builderNow == Condition.ILL && daytime(server)) {
					illWatched = true;
					server.runOnServer(s -> {
						Container c = (Container) s.overworld().getBlockEntity(chest);
						c.setItem(1, new ItemStack(Items.OAK_PLANKS, 4));
						StockpileSync.recountNow(RoeServer.get().orElseThrow(), RoeServer.get().orElseThrow().state().settlement(sid).orElseThrow());
					});
					illPlacedBefore = placed(server, sid);
					context.waitTicks(ILL_WATCH_TICKS);
					illPlacedAfter = placed(server, sid);
					Condition stillIll = Condition.valueOf(server.computeOnServer(s -> snapshot(s.overworld(), sid, people)).get(builder).split(";", -1)[0]);
					if (stillIll != Condition.ILL) throw new AssertionError("the builder's condition changed during the ill watch: " + stillIll);
					context.takeScreenshot("m1-15-hunger-3-ill");
				}
				boolean allGone = now.values().stream().allMatch(v -> Condition.valueOf(v.split(";", -1)[0]).isGone());
				if (allGone) break;
			}
			context.takeScreenshot("m1-15-hunger-4-gone");

			// 4. Every body that left must have walked out of sight; every body that died must have died.
			for (int waited = 0; ENDINGS.size() < people.size() && waited < LEAVE_WALK_TICKS; waited += 100) {
				context.waitTicks(100);
				String where = server.computeOnServer(s -> walking(s.overworld()));
				RiseOfEmpires.LOGGER.info("[Hunger] after {} ticks, still in the world: {}", waited + 100, where);
			}
			if (ENDINGS.size() < people.size())
				throw new AssertionError("a body is still in the world " + LEAVE_WALK_TICKS + " ticks after everyone was gone: "
						+ server.computeOnServer(s -> walking(s.overworld())));
			context.takeScreenshot("m1-15-hunger-5-after");

			String report = server.computeOnServer(s -> check(sid, people));
			RiseOfEmpires.LOGGER.info("[Hunger] {}", report);
			RiseOfEmpires.LOGGER.info("[Hunger] speeds {}; endings {}; ill builder placed {} -> {}", speeds, ENDINGS, illPlacedBefore, illPlacedAfter);

			if (!VIOLATIONS.isEmpty()) throw new AssertionError("bodies vanished in view: " + VIOLATIONS + "\n" + report);
			if (!illWatched) throw new AssertionError("the builder was never seen ill in daylight: " + report);
			if (illPlacedAfter != illPlacedBefore)
				throw new AssertionError("the ill builder kept building: " + illPlacedBefore + " -> " + illPlacedAfter);
			for (long id : people) {
				Map<Condition, Double> sp = speeds.get(id);
				if (!sp.keySet().containsAll(DECLINE)) throw new AssertionError("person " + id + " not seen in every condition: " + sp);
				for (int i = 1; i < DECLINE.size(); i++) {
					if (!(sp.get(DECLINE.get(i)) < sp.get(DECLINE.get(i - 1))))
						throw new AssertionError("person " + id + " did not slow from " + DECLINE.get(i - 1) + " to " + DECLINE.get(i) + ": " + sp);
				}
			}
			if (report.startsWith("FAIL")) throw new AssertionError(report);
		}
	}

	// ---- setup, on the server thread

	private static long[] setUp(TestSingleplayerContext world) {
		var roe = RoeServer.get().orElseThrow();
		SimState state = roe.state();
		var player = world.getConnection().getServerPlayer();
		ServerLevel level = (ServerLevel) player.level();
		String uuid = player.getStringUUID();
		BlockPos feet = player.blockPosition();
		BlockPos centre = surface(level, feet.getX() + 3, feet.getZ());
		long now = roe.now();
		// Founded without the Charter, so there is no founder's tent and no bedroll: everyone sleeps rough.
		Founding.found(state, uuid, "Hungerford", RoeServer.place(level, centre), now).orElseThrow();
		long sid = state.settlementFoundedBy(uuid).orElseThrow();
		Survivors.setOut(state, sid, now, List.of(
				new Survivors.Template("Ada", "steady", "a roof", "the fire at Elmford"),
				new Survivors.Template("Bram", "quick", "his brother", "the long road"),
				new Survivors.Template("Cora", "proud", "land", "the old empire")));
		List<Long> people = Survivors.pending(state, sid);
		for (long id : people) Survivors.join(state, id, sid, now, RoeServer.place(level, centre));
		// A granary with no food: four cobblestone for the hut's first course, no planks yet.
		BlockPos seal = surface(level, centre.getX() - 6, centre.getZ() + 4);
		BlockPos chest = seal.east();
		level.setBlockAndUpdate(seal, StockpileBlocks.GRANARY_SEAL.defaultBlockState());
		level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		((Container) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.COBBLESTONE, 4));
		Stores.sealGranary(state, sid, RoeServer.place(level, seal), uuid, now);
		StockpileSync.recountNow(roe, state.settlement(sid).orElseThrow());
		// A small hut to build, beside the camp.
		Blueprint hut = roe.content().blueprints().get("riseofempires:test_hut");
		if (hut == null) throw new AssertionError("the test blueprint did not load");
		Building.placeBlueprint(state, sid, hut, RoeServer.place(level, surface(level, centre.getX() + 6, centre.getZ() + 4)), 0, uuid, now);
		// The bodies stand in camp (their walk in is NothingPopsInClientGameTest's business).
		for (int i = 0; i < people.size(); i++) {
			CharacterEntity body = CharacterEntity.spawn(level, people.get(i), surface(level, centre.getX() + i, centre.getZ() + 2));
			if (body == null) throw new AssertionError("no body for " + people.get(i));
			WATCHED.put(people.get(i), body);
		}
		long builder = people.get(0);
		Jobs.assign(state, builder, Profession.BUILDER, uuid, now);
		JobModule.sync(roe, WATCHED.get(builder));
		return new long[] {sid, builder, chest.getX(), chest.getY(), chest.getZ(), people.get(1), people.get(2)};
	}

	private static BlockPos surface(ServerLevel level, int x, int z) {
		return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
	}

	// ---- watching, on the server thread

	/** Notes the moment each watched body leaves the world, and whether anyone could have seen it go. */
	private static void watchBodies(ServerLevel level) {
		for (Map.Entry<Long, CharacterEntity> e : WATCHED.entrySet()) {
			long id = e.getKey();
			CharacterEntity body = e.getValue();
			if (ENDINGS.containsKey(id)) continue;
			if (!body.isRemoved()) {
				LAST_POS.put(id, body.position());
				LAST_TRACKED.put(id, level.getChunkSource().chunkMap.isTrackedByAnyPlayer(body));
				continue;
			}
			Vec3 at = LAST_POS.getOrDefault(id, body.position());
			Entity.RemovalReason why = body.getRemovalReason();
			// In view means a clear line from a player within the sight limit, to a body their client holds.
			boolean seen = CharacterBodies.seen(level, BlockPos.containing(at)) && LAST_TRACKED.getOrDefault(id, true);
			double nearest = level.players().stream().mapToDouble(p -> p.position().distanceTo(at)).min().orElse(Double.MAX_VALUE);
			ENDINGS.put(id, why + (seen ? " seen" : " unseen") + String.format(" %.0f blocks from the player", nearest));
			Condition c = RoeServer.get().flatMap(r -> r.state().character(id)).map(Character::condition).orElse(null);
			// A body that did not die must not disappear where a player could see it (law L1).
			if (why != Entity.RemovalReason.KILLED && seen)
				VIOLATIONS.add("person " + id + " (" + c + ") removed as " + why + " in sight, " + String.format("%.0f", nearest) + " blocks from the player");
		}
	}

	/** Where each body not yet gone is, how far from the nearest player, and whether it can be seen. */
	private static String walking(ServerLevel level) {
		StringBuilder out = new StringBuilder();
		for (Map.Entry<Long, CharacterEntity> e : WATCHED.entrySet()) {
			if (ENDINGS.containsKey(e.getKey())) continue;
			CharacterEntity b = e.getValue();
			double nearest = level.players().stream().mapToDouble(p -> p.position().distanceTo(b.position())).min().orElse(-1);
			out.append(String.format("%d at %s, %.0f blocks from the player, %s, ticking %s, navigating %s; ", e.getKey(),
					b.blockPosition().toShortString(), nearest, CharacterBodies.seen(level, b.blockPosition()) ? "seen" : "unseen",
					level.isPositionEntityTicking(b.blockPosition()), !b.getNavigation().isDone()));
		}
		return out.toString();
	}

	/** Each person's condition and body speed, as "CONDITION;speed" (speed empty without a living body). */
	private static Map<Long, String> snapshot(ServerLevel level, long sid, List<Long> people) {
		SimState s = RoeServer.get().orElseThrow().state();
		Map<Long, String> out = new LinkedHashMap<>();
		for (long id : people) {
			Condition c = s.character(id).map(Character::condition).orElse(Condition.DEAD);
			CharacterEntity body = WATCHED.get(id);
			String speed = "";
			if (body != null && !body.isRemoved() && body.isAlive()) {
				var a = body.getAttribute(Attributes.MOVEMENT_SPEED);
				if (a != null) speed = Double.toString(a.getBaseValue());
			}
			out.put(id, c + ";" + speed);
		}
		return out;
	}

	private static int placed(long sid) {
		SimState s = RoeServer.get().orElseThrow().state();
		return s.buildSites().stream().filter(b -> b.settlementId() == sid).mapToInt(BuildSite::placed).max().orElse(0);
	}

	private static int placed(TestServerContext server, long sid) {
		return server.computeOnServer(s -> placed(sid));
	}

	private static boolean daytime(TestServerContext server) {
		return server.computeOnServer(s -> {
			long tod = GameTime.timeOfDay(RoeServer.get().orElseThrow().now());
			return tod >= 1_000 && tod < 11_000;
		});
	}

	// ---- the Ledger, on the server thread

	/** Checks each person's decline and ending in the Ledger; returns a report starting with FAIL on any fault. */
	private static String check(long sid, List<Long> people) {
		var roe = RoeServer.get().orElseThrow();
		SimState s = roe.state();
		List<String> faults = new ArrayList<>();
		StringBuilder log = new StringBuilder();
		for (long id : people) {
			Character c = s.character(id).orElseThrow();
			Ref me = Ref.character(id);
			List<Event> mine = s.ledger().all().stream().filter(e -> e.actors().contains(me)).toList();
			List<String> steps = new ArrayList<>();
			Event ending = null;
			boolean anyMealCause = false;
			for (Event e : mine) {
				if (e.type().equals(EventTypes.CONDITION_CHANGED) || e.type().equals(EventTypes.CHARACTER_DIED) || e.type().equals(EventTypes.CHARACTER_LEFT)) {
					e.effects().stream().filter(f -> f.what().equals("condition")).forEach(f -> steps.add(f.detail()));
					boolean caused = false;
					for (long cause : e.causes()) {
						String t = s.ledger().get(cause).map(Event::type).orElse("");
						if (t.equals(EventTypes.MEAL_MISSED)) { caused = true; anyMealCause = true; }
						if (t.equals(EventTypes.SLEPT_ROUGH)) caused = true;
					}
					if (!caused) faults.add("event " + e.id() + " (" + e.type() + ") for " + c.name() + " has no missed meal or rough night among its causes");
					if (!e.type().equals(EventTypes.CONDITION_CHANGED)) ending = e;
				}
			}
			String last = c.condition().toString();
			List<String> want = List.of("WELL->STRAINED", "STRAINED->WEAK", "WEAK->ILL", "ILL->" + last);
			if (!steps.equals(want)) faults.add(c.name() + " stepped " + steps + ", expected " + want);
			if (!anyMealCause) faults.add(c.name() + "'s decline names no missed meal");
			if (ending == null) {
				faults.add(c.name() + " has no death or departure event");
			} else {
				List<String> out = new ArrayList<>();
				var source = roe.server().createCommandSourceStack().withSource(capture(out));
				roe.server().getCommands().performPrefixedCommand(source, "roe why " + ending.id());
				String why = String.join("\n", out);
				if (!why.contains(EventTypes.MEAL_MISSED) || !why.contains(EventTypes.SETTLEMENT_FOUNDED))
					faults.add("/roe why " + ending.id() + " for " + c.name() + " does not reach a missed meal and the founding:\n" + why);
				String how = ENDINGS.get(id);
				if (how == null) {
					faults.add(c.name() + " (" + last + ") still has a body in the world");
				} else if (c.condition() == Condition.DEAD && !how.startsWith("KILLED")) {
					faults.add(c.name() + " is dead but the body went as " + how);
				} else if (c.condition() == Condition.LEFT && how.startsWith("KILLED")) {
					faults.add(c.name() + " left but the body was killed");
				}
			}
			log.append(c.name()).append(": ").append(steps).append(", ending ").append(ending == null ? "none" : ending.id()).append(", body ").append(ENDINGS.get(id)).append("; ");
		}
		return (faults.isEmpty() ? "OK " : "FAIL " + faults + " ") + log;
	}

	private static CommandSource capture(List<String> out) {
		return new CommandSource() {
			@Override public void sendSystemMessage(Component message) { out.add(message.getString()); }
			@Override public boolean acceptsSuccess() { return true; }
			@Override public boolean acceptsFailure() { return true; }
			@Override public boolean shouldInformAdmins() { return false; }
		};
	}
}
