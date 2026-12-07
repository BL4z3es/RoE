package io.github.bl4z3es.riseofempires.gametest.client;

import io.github.bl4z3es.riseofempires.RiseOfEmpires;
import io.github.bl4z3es.riseofempires.core.ledger.Effect;
import io.github.bl4z3es.riseofempires.core.ledger.Event;
import io.github.bl4z3es.riseofempires.core.ledger.EventTypes;
import io.github.bl4z3es.riseofempires.core.ledger.Ref;
import io.github.bl4z3es.riseofempires.core.model.Blueprint;
import io.github.bl4z3es.riseofempires.core.model.BlueprintBlock;
import io.github.bl4z3es.riseofempires.core.model.BuildSite;
import io.github.bl4z3es.riseofempires.core.model.Plot;
import io.github.bl4z3es.riseofempires.core.model.Profession;
import io.github.bl4z3es.riseofempires.core.sim.ActOne;
import io.github.bl4z3es.riseofempires.core.sim.Building;
import io.github.bl4z3es.riseofempires.core.sim.Calendar;
import io.github.bl4z3es.riseofempires.core.sim.GameTime;
import io.github.bl4z3es.riseofempires.core.sim.Jobs;
import io.github.bl4z3es.riseofempires.core.sim.Survivors;
import io.github.bl4z3es.riseofempires.core.Balance;
import io.github.bl4z3es.riseofempires.mc.RoeServer;
import io.github.bl4z3es.riseofempires.mc.block.CharterItem;
import io.github.bl4z3es.riseofempires.mc.block.CharterLectern;
import io.github.bl4z3es.riseofempires.mc.blueprint.BlueprintPlacement;
import io.github.bl4z3es.riseofempires.mc.stockpile.StockpileBlocks;
import io.github.bl4z3es.riseofempires.mc.stockpile.StockpileSync;
import io.github.bl4z3es.riseofempires.mc.world.WorldBlocks;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Task M1-21: prove both endings of the first winter with a real client.
 * Two scenarios in one test run:
 * 1) Survived: camp with enough food and at least one survivor reaches end of winter.
 * 2) Lost: camp with no food and every survivor dies or leaves.
 *
 * Each scenario runs in a fresh singleplayer world. The world clock is advanced in steps
 * (as AwayForADayClientGameTest does); the calendar, warning and ending come from the
 * mod's real logic, not from writing state directly.
 */
public final class FirstWinterClientGameTest implements FabricClientGameTest {

    private static final int SETTLE_TICKS = 200;
    private static final int TICKS_BETWEEN_HOURS = 25;
    private static final int HOURS_PER_SIM_STEP = 1;
    private static final int WINTER_START_DAY = 19;          // first winter season starts at world day 19 (spring=0..5, summer=6..11, autumn=12..17, winter=18..23)
    private static final int WINTER_END_DAY = 24;            // spring after winter starts at day 24
    private static final int FOOD_PER_PERSON_WINTER_QUARTERS = Balance.MEALS_PER_PERSON_PER_DAY * Balance.SEASON_LENGTH_DAYS
            * (int) Math.round(Balance.QUARTERS_PER_MEAL * Balance.WINTER_FOOD_MULTIPLIER); // 2*6*5 = 60
    private static final int BREAD_QUARTERS = 12;             // from food_values.json
    private static final int WHEAT_QUARTERS = 4;
    private static final int SURVIVORS_COUNT = 3;

    @Override
    public void runTest(ClientGameTestContext context) {
        // Scenario 1: Survived
        runScenario(context, true, "Survived");
        // Scenario 2: Lost
        runScenario(context, false, "Lost");
    }

    private void runScenario(ClientGameTestContext context, boolean survived, String label) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            var server = world.getServer();
            context.waitTicks(100);
            server.runCommand("gamerule spawn_mobs false");
            server.runCommand("gamerule advance_time true");
            server.runCommand("weather clear");
            server.runCommand("gamemode creative @a");
            // Founding day 0, spring. First winter begins at day 19.
            server.runCommand("time set " + (GameTime.TICKS_PER_DAY + 1_000));

            long[] setup = server.computeOnServer(s -> {
                ServerLevel level = s.overworld();
                var roe = RoeServer.get().orElseThrow();
                var state = roe.state();
                var player = world.getConnection().getServerPlayer();
                String uuid = player.getStringUUID();
                BlockPos feet = player.blockPosition();
                BlockPos lectern = new BlockPos(feet.getX() + 2, level.getHeight(Heightmap.Types.MOTION_BLOCKING, feet.getX() + 2, feet.getZ()), feet.getZ());
                level.setBlockAndUpdate(lectern, Blocks.LECTERN.defaultBlockState());
                CharterLectern.found(level, player, new ItemStack(CharterItem.ITEM), lectern);
                long sid = state.settlementFoundedBy(uuid).orElseThrow(() -> new AssertionError("the camp was not founded"));
                long now = roe.now();

                // Three survivors already arrived (their walk is NothingPopsInClientGameTest's business).
                Survivors.setOut(state, sid, now, roe.content().survivors());
                List<Long> people = Survivors.pending(state, sid);
                for (long id : people) Survivors.join(state, id, sid, now, RoeServer.place(level, lectern));

                // Granary with chests
                BlockPos seal = lectern.west(20);
                level.setBlockAndUpdate(seal, StockpileBlocks.GRANARY_SEAL.defaultBlockState());
                level.setBlockAndUpdate(seal.east(), Blocks.CHEST.defaultBlockState());
                level.setBlockAndUpdate(seal.west(), Blocks.CHEST.defaultBlockState());
                ((Container) level.getBlockEntity(seal.east())).setItem(0, new ItemStack(Items.BREAD, 64));
                ((Container) level.getBlockEntity(seal.west())).setItem(0, new ItemStack(Items.BREAD, 64));
                // Ledger will count chests on next sim step
                StockpileSync.recountNow(roe, state.settlement(sid).orElseThrow());

                // Farm, placed and standing complete with ripe wheat
                BlockPos ground = new BlockPos(lectern.getX() - 20, lectern.getY() - 1, lectern.getZ() + 10);
                var placed = BlueprintPlacement.place(roe, level, ground, uuid, Blueprint.FARM, 0);
                if (placed.outcome() != BlueprintPlacement.Outcome.PLACED) throw new AssertionError("farm not placed: " + placed.outcome());

                // Get the build site from the placed event's effects
                long siteId = -1;
                for (Effect eff : placed.event().get().effects()) {
                    if (eff.what().equals("site_id")) {
                        siteId = Long.parseLong(eff.detail());
                        break;
                    }
                }
                if (siteId < 0) throw new AssertionError("no site_id in blueprint_placed event");
                BuildSite site = state.buildSite(siteId).orElseThrow();

                Blueprint farm = roe.content().blueprints().get(Blueprint.FARM);
                for (BlueprintBlock b : farm.blocks()) {
                    BlockPos p = RoeServer.pos(Building.worldPos(site, b));
                    level.setBlock(p, WorldBlocks.parse(level, b.blockState(), 0), Block.UPDATE_ALL);
                }
                Building.blocksBuilt(state, site.id(), site.total(), people.get(0), now, roe.content().blueprints());

                // Every plot ripe
                for (Plot plot : state.farm(sid)) {
                    level.setBlock(RoeServer.pos(plot.pos()), Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, CropBlock.MAX_AGE), Block.UPDATE_ALL);
                }
                Jobs.assign(state, people.get(0), Profession.FARMER, uuid, now);

                if (!survived) {
                    // Remove all food for the LOST scenario
                    ((Container) level.getBlockEntity(seal.east())).clearContent();
                    ((Container) level.getBlockEntity(seal.west())).clearContent();
                    // Re-count after clearing
                    StockpileSync.recountNow(roe, state.settlement(sid).orElseThrow());
                }

                return new long[] {sid, seal.getX(), seal.getY(), seal.getZ(), state.farm(sid).size()};
            });

            long sid = setup[0];
            BlockPos seal = new BlockPos((int) setup[1], (int) setup[2], (int) setup[3]);
            if (setup[4] < 10) throw new AssertionError("the farm registered only " + setup[4] + " plots");

            // Let the camp settle
            context.waitTicks(SETTLE_TICKS);

            // Advance time in steps until end of winter (day 24 = spring after winter)
            long targetDay = WINTER_END_DAY;
            long targetTime = targetDay * GameTime.TICKS_PER_DAY + 1_000;

            // We'll step the clock by one in-game hour at a time and let the simulation process
            while (true) {
                long now = server.computeOnServer(s -> RoeServer.get().orElseThrow().now());
                if (now >= targetTime) break;
                long nextHour = ((now / GameTime.TICKS_PER_HOUR) + HOURS_PER_SIM_STEP) * GameTime.TICKS_PER_HOUR;
                server.runCommand("time set " + nextHour);
                context.waitTicks(TICKS_BETWEEN_HOURS);
            }

            // Wait a bit more for the ending event to fire
            context.waitTicks(200);

            // Verify
            try {
                server.computeOnServer(s -> {
                var state = RoeServer.get().orElseThrow().state();
                var ledger = state.ledger();

                // Find the ACT_ONE_ENDED event for our settlement
                List<Event> endings = ledger.all().stream()
                        .filter(e -> e.type().equals(EventTypes.ACT_ONE_ENDED))
                        .filter(e -> e.actors().stream().anyMatch(r -> r.kind().equals(Ref.SETTLEMENT) && Long.parseLong(r.id()) == sid))
                        .toList();

                if (endings.isEmpty()) {
                    throw new AssertionError(label + ": no ACT_ONE_ENDED event found for settlement " + sid);
                }
                Event ended = endings.get(0);
                String outcome = ended.effects().stream().filter(f -> f.what().equals("outcome")).map(Effect::detail).findFirst().orElse("");
                if (survived && !outcome.equals("SURVIVED")) {
                    throw new AssertionError(label + ": expected SURVIVED, got " + outcome);
                }
                if (!survived && !outcome.equals("LOST")) {
                    throw new AssertionError(label + ": expected LOST, got " + outcome);
                }

                // Verify winter warning event exists and is one season before winter
                List<Event> warnings = ledger.all().stream()
                        .filter(e -> e.type().equals(EventTypes.WINTER_WARNING))
                        .filter(e -> e.actors().stream().anyMatch(r -> r.kind().equals(Ref.SETTLEMENT) && Long.parseLong(r.id()) == sid))
                        .toList();
                if (warnings.isEmpty()) {
                    throw new AssertionError(label + ": no WINTER_WARNING event found");
                }
                Event warning = warnings.get(0);
                long warningSeason = Calendar.seasonIndex(warning.time());
                long winterSeason = ActOne.winterIndex(state.settlement(sid).orElseThrow().foundedEventId());
                if (warningSeason != winterSeason - 1) {
                    throw new AssertionError(label + ": winter warning season " + warningSeason + " is not one before winter " + winterSeason);
                }

                // Verify warning cites food_needed and food_stored
                if (warning.effects().stream().noneMatch(f -> f.what().equals("food_needed"))) {
                    throw new AssertionError(label + ": winter warning missing food_needed effect");
                }
                if (warning.effects().stream().noneMatch(f -> f.what().equals("food_stored"))) {
                    throw new AssertionError(label + ": winter warning missing food_stored effect");
                }

                // Verify the ending cites the warning and the founding
                List<Long> causes = ended.causes();
                long foundedId = state.settlement(sid).orElseThrow().foundedEventId();
                if (!causes.contains(foundedId)) {
                    throw new AssertionError(label + ": ending does not cite founding event " + foundedId);
                }
                if (!causes.contains(warning.id())) {
                    throw new AssertionError(label + ": ending does not cite winter warning " + warning.id());
                }

                // Verify explain() returns the chain
                List<Event> explained = ActOne.explain(state, sid);
                if (explained.isEmpty()) {
                    throw new AssertionError(label + ": ActOne.explain() returned empty list");
                }
                if (!explained.get(0).type().equals(EventTypes.ACT_ONE_ENDED)) {
                    throw new AssertionError(label + ": explain() first event is not ACT_ONE_ENDED");
                }
                // All explained events should be relevant types (character died/left, meal missed, winter warning, etc.)
                for (Event e : explained.subList(1, explained.size())) {
                    String type = e.type();
                    if (!type.equals(EventTypes.CHARACTER_DIED) && !type.equals(EventTypes.CHARACTER_LEFT)
                            && !type.equals(EventTypes.MEAL_MISSED) && !type.equals(EventTypes.CONDITION_CHANGED)
                            && !type.equals(EventTypes.GOODS_STOLEN) && !type.equals(EventTypes.RAID_ENDED)
                            && !type.equals(EventTypes.WINTER_WARNING) && !type.equals(EventTypes.SEASON_CHANGED)
                            && !type.equals(EventTypes.MEAL_EATEN) && !type.equals(EventTypes.SETTLEMENT_FOUNDED)) {
                        throw new AssertionError(label + ": explain() includes unexpected event type " + type);
                    }
                }

                // For LOST scenario, verify deaths/departures are cited
                if (!survived) {
                    long diedCount = explained.stream().filter(e -> e.type().equals(EventTypes.CHARACTER_DIED)).count();
                    long leftCount = explained.stream().filter(e -> e.type().equals(EventTypes.CHARACTER_LEFT)).count();
                    long mealMissed = explained.stream().filter(e -> e.type().equals(EventTypes.MEAL_MISSED)).count();
                    if (diedCount + leftCount == 0) {
                        throw new AssertionError(label + ": no CHARACTER_DIED or CHARACTER_LEFT events in explain()");
                    }
                    // The ending should cite at least one death/leave event as a cause
                    boolean hasGoneCause = explained.stream().skip(1)
                            .filter(e -> e.type().equals(EventTypes.CHARACTER_DIED) || e.type().equals(EventTypes.CHARACTER_LEFT))
                            .anyMatch(e -> causes.contains(e.id()));
                    if (!hasGoneCause) {
                        throw new AssertionError(label + ": ending causes do not include any death/leave event");
                    }
                }

                // For SURVIVED scenario, verify at least one resident is alive
                if (survived) {
                    int living = state.residents(sid).size();
                    if (living < 1) {
                        throw new AssertionError(label + ": no living residents but outcome is SURVIVED");
                    }
                }

                // Screenshot
                context.takeScreenshot("first-winter-" + label.toLowerCase());
                RiseOfEmpires.LOGGER.info("[FirstWinter] {} scenario passed: ending event {}, warning {}, explained {} events",
                        label, ended.id(), warning.id(), explained.size());

                // Save and reload to ensure ending fires only once
                var roe = RoeServer.get().orElseThrow();
                var reloaded = roe.saveAndReadBack();
                List<Event> endingsAfterReload = reloaded.ledger().all().stream()
                        .filter(e -> e.type().equals(EventTypes.ACT_ONE_ENDED))
                        .filter(e -> e.actors().stream().anyMatch(r -> r.kind().equals(Ref.SETTLEMENT) && Long.parseLong(r.id()) == sid))
                        .toList();
                if (endingsAfterReload.size() != 1) {
                    throw new AssertionError(label + ": after reload, ACT_ONE_ENDED count is " + endingsAfterReload.size() + " (expected 1)");
                }

                // Real-time minutes from founding to winter end at 20-minute days
                long foundedDay = Calendar.day(state.settlement(sid).orElseThrow().foundedEventId());
                long realMinutes = (WINTER_END_DAY - foundedDay) * 20L / 60L; // 20 min per day
                RiseOfEmpires.LOGGER.info("[FirstWinter] {} scenario: first winter from founding is {} real minutes at 20-min days",
                        label, realMinutes);

                return null;
                });
            } catch (java.io.IOException e) {
                throw new AssertionError(label + ": could not save and read back the world", e);
            }
        }
    }
}