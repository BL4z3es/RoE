package io.github.bl4z3es.riseofempires.core.ledger;

/** Every event type the game writes. Player-facing text for each lives in the language file. */
public final class EventTypes {
	private EventTypes() {}

	public static final String WORLD_BEGAN = "world_began";
	public static final String SEASON_CHANGED = "season_changed";
	public static final String SETTLEMENT_FOUNDED = "settlement_founded";
	public static final String CHARACTER_CREATED = "character_created";
	public static final String SURVIVORS_SET_OUT = "survivors_set_out";
	public static final String SURVIVOR_ARRIVED = "survivor_arrived";
	public static final String SURVIVOR_JOINED = "survivor_joined";
	public static final String JOB_ASSIGNED = "job_assigned";
	public static final String GRANARY_SEALED = "granary_sealed";
	public static final String GRANARY_UNSEALED = "granary_unsealed";
	public static final String STOCKPILE_COUNTED = "stockpile_counted";
	public static final String CROP_HARVESTED = "crop_harvested";
	public static final String GOODS_DEPOSITED = "goods_deposited";
	public static final String GOODS_GATHERED = "goods_gathered";
	public static final String MEAL_EATEN = "meal_eaten";
	public static final String MEAL_MISSED = "meal_missed";
	public static final String SLEPT = "slept";
	public static final String SLEPT_ROUGH = "slept_rough";
	public static final String CONDITION_CHANGED = "condition_changed";
	public static final String CHARACTER_DIED = "character_died";
	public static final String CHARACTER_LEFT = "character_left";
	public static final String BLUEPRINT_PLACED = "blueprint_placed";
	public static final String BLUEPRINT_WITHDRAWN = "blueprint_withdrawn";
	public static final String BLOCK_BUILT = "block_built";
	public static final String BLUEPRINT_COMPLETED = "blueprint_completed";
	public static final String LEDGER_WORK = "ledger_work";
	public static final String RAID_PLANNED = "raid_planned";
	public static final String RAID_SIGHTED = "raid_sighted";
	public static final String RAID_ARRIVED = "raid_arrived";
	public static final String RAID_ENDED = "raid_ended";
	public static final String RAIDER_KILLED = "raider_killed";
	public static final String GOODS_STOLEN = "goods_stolen";
	public static final String WINTER_WARNING = "winter_warning";
	public static final String ACT_ONE_ENDED = "act_one_ended";
	public static final String CHARTER_TAKEN = "charter_taken";
	public static final String RUIN_PLACED = "ruin_placed";
}
