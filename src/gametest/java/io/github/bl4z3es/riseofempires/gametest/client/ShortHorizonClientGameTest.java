package io.github.bl4z3es.riseofempires.gametest.client;

/**
 * The same scene as {@link NothingPopsInClientGameTest} for a player on a slow machine, at render distance
 * 5: the world ends about 80 blocks out, nearer than survivors and raiders normally start. They must still
 * come on foot and unseen; before this was handled the raiders never came and the raid never ended.
 */
public final class ShortHorizonClientGameTest extends NothingPopsInClientGameTest {
	@Override
	protected int renderDistance() { return 5; }
}
