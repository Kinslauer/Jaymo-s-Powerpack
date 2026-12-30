package com.jaymoskingdoms;

import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Game tests for the cutscene engine ({@link Staging}): a scene ends with everyone on their marks at the tick it was laid
 * out to, whatever stands in the way; skipping it comes out the same; someone who isn't there is played by a stand-in; and
 * two who don't agree are asked again.
 */
public final class CutsceneTests {
	/** You and a man change places round whatever stands between, a blow is struck, and it comes out as "done". */
	private static final String SCENE = """
		{"start": "a", "marks": {"near": {"ahead": -3}, "far": {"ahead": 3}, "off": {"ahead": -3, "side": 3}},
		 "cast": {"you": {"at": "near"}, "man": {"at": "far"}},
		 "nodes": {
		  "a": {"play": [
		   {"do": "shot", "kind": "two", "on": "man", "with": "you"},
		   {"do": "walk", "who": "you", "to": "far"},
		   {"do": "walk", "who": "man", "to": "off", "together": true},
		   {"do": "strike", "who": "man", "at": "you"},
		   {"do": "hold", "who": "man", "item": "minecraft:stick"},
		   {"do": "pause", "ticks": 5}], "next": "b"},
		  "b": {"result": "done", "end": true}}}""";
	private static final String CHOICE = """
		{"start": "a", "cast": {"man": {"maybe": true}},
		 "nodes": {
		  "a": {"both": true, "torn": "torn", "replies": [{"text": "a", "to": "yes"}, {"text": "b", "to": "no"}]},
		  "torn": {"both": true, "torn": "torn", "replies": [{"text": "a", "to": "yes"}, {"text": "b", "to": "no"}]},
		  "yes": {"result": "yes", "end": true}, "no": {"result": "no", "end": true}}}""";

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static StoryScenes.Scene scene(final String json) {
		return StoryScenes.read(JaymosKingdoms.id("test"), JsonParser.parseString(json));
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	private static ServerPlayer player(final GameTestHelper helper, final int x, final int z) {
		// (one with their character made: a new one hangs high over the world till it is, StoryStasis)
		return SolmeriTests.visitor(helper, new Vec3(x + 0.5, 1.0, z + 0.5));
	}

	private static Vec3 middle(final GameTestHelper helper) {
		return helper.absoluteVec(new Vec3(4.5, 1.0, 4.5));
	}

	/** How it came out, and whether it was finished, once it's over. */
	private static final class Out implements StoryScenes.Ended {
		String result;
		boolean finished;

		@Override
		public void over(final ServerPlayer player, final String result, final boolean finished) {
			this.result = result;
			this.finished = finished;
		}
	}

	private static void ends(final GameTestHelper helper, final ServerPlayer you, final LivingEntity man, final Vec3 far, final Vec3 off) {
		check(helper, you.position().distanceTo(far) < 1.0, "you end on your mark, not %s off", you.position().distanceTo(far));
		check(helper, man.position().distanceTo(off) < 0.3, "and he on his, not %s off", man.position().distanceTo(off));
	}

	@GameTest(maxTicks = 400)
	public void everyoneEndsOnTheirMarks(final GameTestHelper helper) {
		floor(helper);
		// (a wall across the middle with a way round one end, and a step up on it)
		for (int x = 0; x < 7; x++) {
			helper.setBlock(new BlockPos(x, 1, 4), Blocks.STONE);
			helper.setBlock(new BlockPos(x, 2, 4), Blocks.STONE);
		}
		helper.setBlock(new BlockPos(7, 1, 4), Blocks.STONE);
		final ServerPlayer you = player(helper, 4, 1);
		final Villager man = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(1, 1, 6));
		final Out out = new Out();
		check(helper, StoryScenes.begin(scene(SCENE), List.of(you), middle(helper), 0.0F, Map.of("man", man), out), "the scene begins");
		final Staging stage = StoryScenes.now(you).stage;
		final Vec3 far = at(stage.endOf(Staging.YOU)), off = at(stage.endOf("man"));
		check(helper, Staging.held(man), "he does nothing of his own on the stage");
		check(helper, stage.total() < 360, "%s ticks is no short walk", stage.total());
		final int total = stage.total();
		helper.runAfterDelay(total - 3, () -> check(helper, out.result == null, "it isn't over before its time"));
		helper.runAfterDelay(total + 3, () -> {
			check(helper, out.finished && "done".equals(out.result), "it's over on time, and came out as %s", out.result);
			ends(helper, you, man, far, off);
			check(helper, !Staging.held(man) && !StoryScenes.playing(you), "and they're let go");
			check(helper, man.getMainHandItem().isEmpty(), "with nothing of the scene's left in his hand");
			helper.getLevel().getServer().getPlayerList().remove(you);
			man.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void skippingComesOutTheSame(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer you = player(helper, 4, 1);
		final Villager man = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(4, 1, 6));
		final Out out = new Out();
		check(helper, StoryScenes.begin(scene(SCENE), List.of(you), middle(helper), 0.0F, Map.of("man", man), out), "the scene begins");
		final Staging stage = StoryScenes.now(you).stage;
		final Vec3 far = at(stage.endOf(Staging.YOU)), off = at(stage.endOf("man"));
		helper.runAfterDelay(5, () -> {
			StoryScenes.answer(you, new StoryScenes.Answer("test", "a", StoryScenes.SKIP));
			check(helper, out.finished && "done".equals(out.result), "skipped, it came out as %s", out.result);
			ends(helper, you, man, far, off);
			helper.getLevel().getServer().getPlayerList().remove(you);
			man.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void aMissingManIsStoodInFor(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer you = player(helper, 4, 1);
		final Out out = new Out();
		check(helper, StoryScenes.begin(scene(SCENE), List.of(you), middle(helper), 0.0F, Map.of(), out), "the scene begins without him");
		final LivingEntity standIn = StoryScenes.now(you).body("man");
		check(helper, standIn != null && standIn.isAlive() && standIn.entityTags().contains(Staging.TAG), "somebody plays him");
		check(helper, !standIn.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 5.0F), "and can't be hurt");
		StoryScenes.stop(you);
		check(helper, standIn.isRemoved(), "and is gone when it's over");
		check(helper, out.result != null && !out.finished, "broken off isn't finished");
		helper.getLevel().getServer().getPlayerList().remove(you);
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void noWayThereIsADarkMoment(final GameTestHelper helper) {
		floor(helper);
		for (int x = 0; x < 8; x++) {
			for (int y = 1; y < 4; y++) {
				helper.setBlock(new BlockPos(x, y, 4), Blocks.STONE);
			}
		}
		final ServerPlayer you = player(helper, 4, 1);
		final Villager man = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(4, 1, 6));
		final Out out = new Out();
		check(helper, StoryScenes.begin(scene(SCENE), List.of(you), middle(helper), 0.0F, Map.of("man", man), out), "the scene begins");
		final Vec3 far = at(StoryScenes.now(you).stage.endOf(Staging.YOU)), off = at(StoryScenes.now(you).stage.endOf("man"));
		StoryScenes.answer(you, new StoryScenes.Answer("test", "a", StoryScenes.SKIP));
		check(helper, out.finished, "it plays on all the same");
		ends(helper, you, man, far, off);
		helper.getLevel().getServer().getPlayerList().remove(you);
		man.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void twoMustAgree(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer one = player(helper, 2, 2), two = player(helper, 5, 2);
		final Out out = new Out();
		check(helper, StoryScenes.begin(scene(CHOICE), new ArrayList<>(List.of(one, two)), middle(helper), 0.0F, Map.of(), out), "the scene begins");
		StoryScenes.answer(one, new StoryScenes.Answer("test", "a", 0));
		check(helper, StoryScenes.now(one).node.equals("a"), "one alone doesn't settle it");
		StoryScenes.answer(two, new StoryScenes.Answer("test", "a", 1));
		check(helper, StoryScenes.now(one).node.equals("torn"), "nor two who don't agree");
		StoryScenes.answer(two, new StoryScenes.Answer("test", "torn", 1));
		StoryScenes.answer(one, new StoryScenes.Answer("test", "torn", 1));
		check(helper, out.finished && "no".equals(out.result), "agreed, it came out as %s", out.result);
		check(helper, !StoryScenes.playing(one) && !StoryScenes.playing(two), "for both");
		helper.getLevel().getServer().getPlayerList().remove(one);
		helper.getLevel().getServer().getPlayerList().remove(two);
		helper.succeed();
	}

	/** Every acted scene in the game, played with nobody of its own there, down every road a choice can take, to an end. */
	@GameTest(maxTicks = 200)
	public void everySceneGetsToItsEnd(final GameTestHelper helper) {
		floor(helper);
		int acted = 0;
		for (final StoryScenes.Scene scene : StoryScenes.scenes().values()) {
			if (!scene.acted()) {
				continue;
			}
			acted++;
			for (final StoryScenes.Node choice : scene.nodes().values()) {
				for (int pick = 0; pick < Math.max(1, choice.replies().size()); pick++) {
					through(helper, scene, choice.id(), pick);
				}
			}
		}
		check(helper, acted > 0, "no acted scene was read");
		helper.succeed();
	}

	private static void through(final GameTestHelper helper, final StoryScenes.Scene scene, final String at, final int pick) {
		final ServerPlayer you = player(helper, 4, 4);
		final Out out = new Out();
		check(helper, StoryScenes.begin(scene, List.of(you), middle(helper), 0.0F, Map.of(), out), "%s begins", scene.id());
		for (int n = 0; n < 40 && StoryScenes.playing(you); n++) {
			final StoryScenes.Playing now = StoryScenes.now(you);
			final StoryScenes.Node node = scene.nodes().get(now.node);
			final int choice = now.stage != null && now.stage.playing() ? StoryScenes.SKIP
				: !node.replies().isEmpty() ? node.id().equals(at) ? pick : 0 : node.ask() != null ? StoryScenes.YES : node.rite() != null ? StoryScenes.SAID : StoryScenes.GO_ON;
			StoryScenes.answer(you, new StoryScenes.Answer(now.id(), now.node, choice));
		}
		check(helper, out.finished, "%s never ends by choice %s of %s", scene.id(), pick, at);
		helper.getLevel().getServer().getPlayerList().remove(you);
	}

	/** Somebody off a falling world, or a townsperson who's down, is nobody's neighbour: the scene is left for when real townsfolk are by. */
	@GameTest
	public void firstIncursionSceneWaitsForTownsfolk(final GameTestHelper helper) {
		floor(helper);
		final Villager stranger = (Villager)helper.spawn(EntitiesMCA.FEMALE_VILLAGER, new BlockPos(3, 1, 5));
		check(helper, FirstSkyScene.townsperson(stranger), "an ordinary villager should count as one of the townsfolk");
		stranger.addTag(FallingFolk.TAG);
		check(helper, !FirstSkyScene.townsperson(stranger), "one of a falling world's people shouldn't");
		stranger.removeTag(FallingFolk.TAG);
		stranger.addTag(Downed.DOWNED_TAG);
		check(helper, !FirstSkyScene.townsperson(stranger), "nor should somebody lying hurt");
		stranger.discard();
		helper.succeed();
	}

	/** One of the Unmarked may be struck in a town: it's no assault. */
	@GameTest
	public void strikingOneOfTheUnmarkedIsNoCrime(final GameTestHelper helper) {
		floor(helper);
		final Villager sister = (Villager)helper.spawn(EntitiesMCA.FEMALE_VILLAGER, new BlockPos(3, 1, 5));
		check(helper, !Crooks.fairGame(sister, null), "striking an ordinary villager is a crime");
		sister.addTag(FallingFolk.UNMARKED_TAG);
		check(helper, Crooks.fairGame(sister, null), "striking one of the Unmarked isn't");
		sister.discard();
		helper.succeed();
	}

	/** The first-incursion street scene aims toward the falling world, tilts upward, marks players seen on finish, and plays once. */
	@GameTest(maxTicks = 100)
	public void firstIncursionScenePlaysOnceAndLooksUp(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer you = player(helper, 4, 4);
		final Villager watcher = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 5));
		final Villager neighbour = (Villager)helper.spawn(EntitiesMCA.FEMALE_VILLAGER, new BlockPos(5, 1, 5));
		check(helper, Math.abs(FirstSkyScene.skyYaw(new double[] {0.0, 0.5, 1.0}, 90.0F)) < 1.0F, "due south sky vector should give yaw ~0");
		check(helper, !FirstSkyScene.seen(you), "player starts unseen");
		check(helper, FirstSkyScene.play(helper.getLevel(), you, new double[] {0.0, 0.5, 1.0}, true), "first incursion scene should start with nearby townsfolk");
		final StoryScenes.Playing playing = StoryScenes.now(you);
		check(helper, playing != null && FirstSkyScene.SCENE.equals(playing.id()) && playing.stage != null, "playing first_incursion with stage");
		final SceneTrack.Place endYou = playing.stage.endOf(Staging.YOU);
		check(helper, endYou.pitch() < -15.0F, "player should end looking up at the sky, pitch was %s", endYou.pitch());
		StoryScenes.answer(you, new StoryScenes.Answer(FirstSkyScene.SCENE, "open", StoryScenes.SKIP));
		check(helper, !StoryScenes.playing(you) && FirstSkyScene.seen(you), "finishing/skipping should mark the player seen");
		check(helper, !FirstSkyScene.play(helper.getLevel(), you, new double[] {0.0, 0.5, 1.0}, true), "scene must not replay once seen");
		helper.getLevel().getServer().getPlayerList().remove(you);
		watcher.discard();
		neighbour.discard();
		helper.succeed();
	}

	private static Vec3 at(final SceneTrack.Place place) {
		return new Vec3(place.x(), place.y(), place.z());
	}

	/**
	 * Longbone's own scene, laid out with a camp's worth of floor: it runs to its end by itself, and the ground gives in it when Powers'
	 * eye says it does ({@code LongboneDig.GIVES}: 133 ticks in, the dark moment and the shake's own tick).
	 */
	@GameTest(maxTicks = 700)
	public void longboneWakesPlaysToItsEnd(final GameTestHelper helper) {
		final StoryScenes.Scene scene = StoryScenes.scenes().get("longbone_wakes");
		check(helper, scene != null, "the scene is there");
		final int gives = scene.nodes().get("open").play().stream().filter(cue -> cue.get("do").getAsString().equals("shake")).findFirst().orElseThrow().get("at_tick").getAsInt();
		check(helper, Staging.DARK_SET - 6 + gives == 133, "the ground should give 133 ticks in, not %s", Staging.DARK_SET - 6 + gives);
		floor(helper);
		final ServerPlayer you = player(helper, 4, 4);
		final java.util.Map<String, LivingEntity> cast = new java.util.HashMap<>();
		int x = 1;
		for (final String role : new String[] {"wendle", "lathe", "tatter", "kerrec"}) {
			cast.put(role, (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(x++, 1, 6)));
		}
		final Out out = new Out();
		check(helper, StoryScenes.begin(scene, List.of(you), middle(helper), 0.0F, cast, out), "it begins");
		helper.succeedWhen(() -> check(helper, out.finished, "it should have played to its end"));
	}
}
