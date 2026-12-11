package io.github.bl4z3es.riseofempires.gametest.client;

import io.github.bl4z3es.riseofempires.RiseOfEmpires;
import io.github.bl4z3es.riseofempires.core.ledger.Event;
import io.github.bl4z3es.riseofempires.core.ledger.EventTypes;
import io.github.bl4z3es.riseofempires.core.ledger.Ref;
import io.github.bl4z3es.riseofempires.core.model.ActOutcome;
import io.github.bl4z3es.riseofempires.core.model.Character;
import io.github.bl4z3es.riseofempires.core.model.SimState;
import io.github.bl4z3es.riseofempires.core.sim.ActOne;
import io.github.bl4z3es.riseofempires.core.sim.Calendar;
import io.github.bl4z3es.riseofempires.core.sim.Founding;
import io.github.bl4z3es.riseofempires.core.sim.GameTime;
import io.github.bl4z3es.riseofempires.core.sim.Season;
import io.github.bl4z3es.riseofempires.core.sim.Stores;
import io.github.bl4z3es.riseofempires.core.sim.Survivors;
import io.github.bl4z3es.riseofempires.mc.RoeServer;
import io.github.bl4z3es.riseofempires.mc.entity.CharacterEntity;
import io.github.bl4z3es.riseofempires.mc.stockpile.StockpileBlocks;
import io.github.bl4z3es.riseofempires.mc.stockpile.StockpileSync;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Task M1-21 with a real player: both endings of the first winter, each told to the player from the
 * Ledger. Two camps, one world each, founded late in summer so the first winter is a week away:
 * <ul>
 * <li>Survived: a full store and a roofed bed for everyone. The warning must come a season ahead, and
 * at the start of spring the "lived through its first winter" ending must reach the player's chat.</li>
 * <li>Lost: food for exactly the days before winter and none for it. The warning must come, winter must
 * empty the store, and the "is lost" ending must reach the player's chat with each death or departure,
 * each one's {@code /roe why} reaching the founding.</li>
 * </ul>
 * Each ending must fire once only, and still once after the world is saved and read back. The camps
 * defend themselves: the player kills any raider (the raid itself is RaidGameTest's business). Time
 * moves in three jumps a day, with a real wait at dusk so that bodies walk to their beds and sleep.
 */
public final class FirstWinterClientGameTest implements FabricClientGameTest {
	/** Late summer: the first winter (days 18 to 23 of the world) is a week away. */
	private static final int FOUNDING_DAY = 11;
	/** The first day of spring after the first winter. */
	private static final int SPRING_DAY = 24;
	/** Days past spring the test watches for a second ending. */
	private static final int AFTER_DAYS = 1;
	/** Bread for the survived camp: far more than three people eat in thirteen days. */
	private static final int PLENTY_BREAD = 64;
	/**
	 * Bread for the lost camp: three people, two meals a day of four quarters, from the noon meal of the
	 * founding day to the noon meal before winter (13 meals each), at 12 quarters a bread. Winter meals
	 * cost 5 quarters and find nothing.
	 */
	private static final int UNTIL_WINTER_BREAD = 13;
	/** Real ticks at dusk for bodies to walk to their beds and lie down. */
	private static final int DUSK_TICKS = 400;
	/** Real ticks after a jump for the simulation (once a second) and the bodies (every 20 ticks) to catch up. */
	private static final int STEP_TICKS = 40;
	/** Real ticks after a jump before looking for the ending: the simulation steps once a second. */
	private static final int SHOT_TICKS = 30;
	/** World minutes per in-game day at the normal day length. */
	private static final int MINUTES_PER_DAY = 20;

	private static final List<String> CHAT = Collections.synchronizedList(new ArrayList<>());
	private static volatile boolean listening;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!listening) {
			listening = true;
			// What the player's client actually received, as it would show in their chat.
			ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
				if (!overlay) CHAT.add(message.getString());
			});
		}
		scenario(context, true);
		scenario(context, false);
	}

	private static void scenario(ClientGameTestContext context, boolean survive) {
		String label = survive ? "survived" : "lost";
		CHAT.clear();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			context.waitTicks(100);
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule advance_time true");
			server.runCommand("weather clear");
			server.runCommand("gamemode creative @a");
			server.runCommand("time set " + (FOUNDING_DAY * GameTime.TICKS_PER_DAY + 2_000));
			// Let the meal and night cursors catch up before anyone joins (see HungerClientGameTest).
			context.waitTicks(60);
			long sid = server.computeOnServer(s -> setUp(world, survive ? PLENTY_BREAD : UNTIL_WINTER_BREAD));
			context.waitTicks(STEP_TICKS);

			int endedDay = -1;
			boolean shot = false;
			for (int day = FOUNDING_DAY; day < SPRING_DAY + AFTER_DAYS; day++) {
				long base = (long) day * GameTime.TICKS_PER_DAY;
				shot |= jump(context, server, sid, base + 12_600, DUSK_TICKS, survive, shot);
				shot |= jump(context, server, sid, base + 18_500, STEP_TICKS, survive, shot);
				shot |= jump(context, server, sid, base + GameTime.TICKS_PER_DAY + 1_500, STEP_TICKS, survive, shot);
				final int d = day + 1;
				String line = server.computeOnServer(s -> dayLine(sid, d));
				RiseOfEmpires.LOGGER.info("[FirstWinter] {} day {}: {}", label, d, line);
				if (endedDay < 0 && line.contains("act " + (survive ? ActOutcome.SURVIVED : ActOutcome.LOST))) endedDay = d;
				if (endedDay < 0 && line.contains("act " + (survive ? ActOutcome.LOST : ActOutcome.SURVIVED)))
					throw new AssertionError(label + ": the wrong ending on day " + d + ": " + line + "\nchat: " + CHAT);
				if (endedDay > 0 && d >= endedDay + AFTER_DAYS) break;
			}
			if (endedDay < 0) throw new AssertionError(label + ": no ending by day " + (SPRING_DAY + AFTER_DAYS) + "\nchat: " + CHAT);

			List<String> chat;
			synchronized (CHAT) { chat = List.copyOf(CHAT); }
			String report = server.computeOnServer(s -> check(sid, survive, chat));
			RiseOfEmpires.LOGGER.info("[FirstWinter] {}: {}", label, report);
			if (report.startsWith("FAIL")) throw new AssertionError(label + ": " + report + "\nchat: " + chat);

			int reloaded = server.computeOnServer(s -> {
				try {
					SimState back = RoeServer.get().orElseThrow().saveAndReadBack();
					return (int) endings(back, sid).size();
				} catch (IOException e) {
					throw new AssertionError(label + ": could not save and read back the world", e);
				}
			});
			if (reloaded != 1) throw new AssertionError(label + ": " + reloaded + " endings after the world was saved and read back");
			RiseOfEmpires.LOGGER.info("[FirstWinter] {}: ended on day {}; Act I ends at the start of day {} at the earliest, {} hours of play at {}-minute days",
					label, endedDay, SPRING_DAY + 1, SPRING_DAY * MINUTES_PER_DAY / 60.0, MINUTES_PER_DAY);
		}
	}

	/**
	 * Moves the clock, then waits. The first time the ending has come, takes the screenshot at once:
	 * chat fades after ten seconds. Returns true if it took the screenshot.
	 */
	private static boolean jump(ClientGameTestContext context, TestServerContext server, long sid, long time, int wait,
			boolean survive, boolean shot) {
		server.runCommand("time set " + time);
		// The player defends the camp; raids are RaidGameTest's business, not this test's.
		server.runCommand("kill @e[type=riseofempires:raider]");
		context.waitTicks(SHOT_TICKS);
		boolean took = false;
		if (!shot && server.computeOnServer(s -> RoeServer.get().orElseThrow().state().actOne(sid)) != ActOutcome.UNDECIDED) {
			context.takeScreenshot("m1-21-first-winter-" + (survive ? "survived" : "lost"));
			took = true;
		}
		context.waitTicks(Math.max(0, wait - SHOT_TICKS));
		return took;
	}

	// ---- setup, on the server thread

	private static long setUp(TestSingleplayerContext world, int bread) {
		var roe = RoeServer.get().orElseThrow();
		SimState state = roe.state();
		var player = world.getConnection().getServerPlayer();
		ServerLevel level = (ServerLevel) player.level();
		String uuid = player.getStringUUID();
		BlockPos feet = player.blockPosition();
		BlockPos centre = surface(level, feet.getX() + 3, feet.getZ());
		long now = roe.now();
		Founding.found(state, uuid, "Winterhold", RoeServer.place(level, centre), now).orElseThrow();
		long sid = state.settlementFoundedBy(uuid).orElseThrow();
		Survivors.setOut(state, sid, now, List.of(
				new Survivors.Template("Ada", "steady", "a roof", "the fire at Elmford"),
				new Survivors.Template("Bram", "quick", "his brother", "the long road"),
				new Survivors.Template("Cora", "proud", "land", "the old empire")));
		List<Long> people = Survivors.pending(state, sid);
		for (long id : people) Survivors.join(state, id, sid, now, RoeServer.place(level, centre));
		// The granary: bread in one chest.
		BlockPos seal = surface(level, centre.getX() - 6, centre.getZ() + 4);
		level.setBlockAndUpdate(seal, StockpileBlocks.GRANARY_SEAL.defaultBlockState());
		level.setBlockAndUpdate(seal.east(), Blocks.CHEST.defaultBlockState());
		((Container) level.getBlockEntity(seal.east())).setItem(0, new ItemStack(Items.BREAD, bread));
		Stores.sealGranary(state, sid, RoeServer.place(level, seal), uuid, now);
		StockpileSync.recountNow(roe, state.settlement(sid).orElseThrow());
		// A roofed room with a bed for each person, beside the camp.
		shelter(level, surface(level, centre.getX() + 6, centre.getZ() - 1), people.size());
		for (int i = 0; i < people.size(); i++) {
			if (CharacterEntity.spawn(level, people.get(i), surface(level, centre.getX() + i, centre.getZ() + 2)) == null)
				throw new AssertionError("no body for " + people.get(i));
		}
		return sid;
	}

	/** A plank room, 2n-1 wide and 3 deep inside, a doorway in front, a bed against the back wall every other block. */
	private static void shelter(ServerLevel level, BlockPos corner, int beds) {
		int width = 2 * beds - 1;
		for (int x = -1; x <= width; x++) {
			for (int z = -1; z <= 3; z++) {
				boolean wall = x == -1 || x == width || z == -1 || z == 3;
				level.setBlockAndUpdate(corner.offset(x, -1, z), Blocks.OAK_PLANKS.defaultBlockState());
				level.setBlockAndUpdate(corner.offset(x, 3, z), Blocks.OAK_PLANKS.defaultBlockState());
				for (int y = 0; y < 3; y++) {
					level.setBlockAndUpdate(corner.offset(x, y, z), wall ? Blocks.OAK_PLANKS.defaultBlockState() : Blocks.AIR.defaultBlockState());
				}
			}
		}
		// The doorway, in the middle of the front wall.
		level.setBlockAndUpdate(corner.offset(beds - 1, 0, -1), Blocks.AIR.defaultBlockState());
		level.setBlockAndUpdate(corner.offset(beds - 1, 1, -1), Blocks.AIR.defaultBlockState());
		for (int i = 0; i < beds; i++) {
			BlockPos foot = corner.offset(2 * i, 0, 1);
			var bed = Blocks.BED.red().defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
			level.setBlockAndUpdate(foot, bed.setValue(BedBlock.PART, BedPart.FOOT));
			level.setBlockAndUpdate(foot.south(), bed.setValue(BedBlock.PART, BedPart.HEAD));
		}
	}

	private static BlockPos surface(ServerLevel level, int x, int z) {
		return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
	}

	// ---- watching, on the server thread

	/** One line per day: season, store, act, and each person's condition and unmet needs. */
	private static String dayLine(long sid, int day) {
		SimState s = RoeServer.get().orElseThrow().state();
		StringBuilder out = new StringBuilder();
		out.append(Calendar.season(RoeServer.get().orElseThrow().now())).append(", store ").append(s.stockpile(sid).counted())
				.append(", act ").append(s.actOne(sid)).append(", people ");
		for (long id : s.settlement(sid).orElseThrow().population()) {
			Character c = s.character(id).orElseThrow();
			out.append(c.name()).append(':').append(c.condition()).append(" missed ").append(c.needs().missedMeals())
					.append(" rough ").append(c.needs().nightsRough()).append("; ");
		}
		return out.toString();
	}

	private static List<Event> endings(SimState s, long sid) {
		return s.ledger().all().stream()
				.filter(e -> e.type().equals(EventTypes.ACT_ONE_ENDED) && e.actors().contains(Ref.settlement(sid)))
				.toList();
	}

	// ---- the checks, on the server thread

	/** Checks the Ledger and what reached the player's chat; returns a report starting with FAIL on any fault. */
	private static String check(long sid, boolean survive, List<String> chat) {
		var roe = RoeServer.get().orElseThrow();
		SimState s = roe.state();
		List<String> faults = new ArrayList<>();
		long founded = s.settlement(sid).orElseThrow().foundedEventId();
		long foundedTime = s.ledger().get(founded).orElseThrow().time();
		long winter = ActOne.winterIndex(foundedTime);

		// The warning: one season ahead, in the Ledger and in the player's chat.
		List<Event> warnings = s.ledger().all().stream()
				.filter(e -> e.type().equals(EventTypes.WINTER_WARNING) && e.actors().contains(Ref.settlement(sid))).toList();
		if (warnings.size() != 1) faults.add(warnings.size() + " winter warnings, expected 1");
		Event warning = warnings.isEmpty() ? null : warnings.get(0);
		if (warning != null && Calendar.seasonIndex(warning.time()) != winter - 1)
			faults.add("the warning came in season " + Calendar.seasonIndex(warning.time()) + ", not " + (winter - 1) + " (the one before winter)");
		if (warning != null && Calendar.season(warning.time()) != Season.AUTUMN) faults.add("the warning did not come in autumn");
		if (warning != null && chat.stream().noneMatch(l -> l.contains("Winter is one season away") && l.contains("/roe why " + warning.id())))
			faults.add("the warning never reached the player's chat");
		if (chat.stream().noneMatch(l -> l.contains("Winter is here"))) faults.add("the start of winter never reached the player's chat");

		// The ending: once, the right one, told in chat with the reasons and their event ids.
		List<Event> ended = endings(s, sid);
		if (ended.size() != 1) faults.add(ended.size() + " Act I endings, expected 1");
		Event end = ended.isEmpty() ? null : ended.get(ended.size() - 1);
		String outcome = end == null ? "" : end.effects().stream().filter(f -> f.what().equals("outcome")).map(f -> f.detail()).findFirst().orElse("");
		if (!outcome.equals(survive ? "SURVIVED" : "LOST")) faults.add("outcome " + outcome);
		String headline = survive ? "lived through its first winter" : "is lost";
		long told = chat.stream().filter(l -> l.contains(headline)).count();
		if (told != 1) faults.add("the ending reached the player's chat " + told + " times, expected once");
		if (end != null && chat.stream().noneMatch(l -> l.contains("/roe why " + end.id())))
			faults.add("the ending did not tell the player how to ask why (/roe why " + end.id() + ")");
		if (end != null && end.time() < Calendar.seasonStart(winter) && !survive)
			faults.add("the camp was lost before winter, on day " + (Calendar.day(end.time()) + 1) + ": the store did not last until winter");
		if (end != null && survive && end.time() < Calendar.seasonStart(winter + 1))
			faults.add("the survived ending came before spring");
		if (warning != null && chat.stream().noneMatch(l -> l.contains("you were told winter needed") && l.contains("(#" + warning.id() + ")")))
			faults.add("the ending does not remind the player of the warning they were given (#" + warning.id() + ")");

		if (!survive) {
			// Every person's ending is named in chat with its id, and asking why reaches the founding.
			Pattern gone = Pattern.compile("- \\S+ (died|left) on day \\d+ \\(#(\\d+)\\)");
			int named = 0;
			for (String l : chat) {
				Matcher m = gone.matcher(l);
				if (!m.find()) continue;
				named++;
				long id = Long.parseLong(m.group(2));
				String why = why(roe, id);
				if (!why.contains(EventTypes.SETTLEMENT_FOUNDED) || !why.contains(EventTypes.MEAL_MISSED))
					faults.add("/roe why " + id + " does not reach a missed meal and the founding:\n" + why);
			}
			int population = s.settlement(sid).orElseThrow().population().size();
			if (named != population) faults.add("the ending named " + named + " of " + population + " people");
			if (chat.stream().noneMatch(l -> l.startsWith("- Hungry meals: "))) faults.add("the ending does not count the hungry meals");
		} else if (s.residents(sid).isEmpty()) {
			faults.add("nobody is alive in the camp that survived");
		}
		return (faults.isEmpty() ? "OK" : "FAIL " + faults) + "; ending " + (end == null ? "none" : end.id() + " on day " + (Calendar.day(end.time()) + 1))
				+ ", warning " + (warning == null ? "none" : warning.id() + " on day " + (Calendar.day(warning.time()) + 1));
	}

	private static String why(RoeServer roe, long id) {
		List<String> out = new ArrayList<>();
		CommandSource capture = new CommandSource() {
			@Override public void sendSystemMessage(Component message) { out.add(message.getString()); }
			@Override public boolean acceptsSuccess() { return true; }
			@Override public boolean acceptsFailure() { return true; }
			@Override public boolean shouldInformAdmins() { return false; }
		};
		roe.server().getCommands().performPrefixedCommand(roe.server().createCommandSourceStack().withSource(capture), "roe why " + id);
		return String.join("\n", out);
	}
}
