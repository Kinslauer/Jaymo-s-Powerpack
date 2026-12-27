package com.jaymospowers.fight;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.anim.BodyClips.Clip;
import com.jaymospowers.fight.anim.BodyClips.Motion;
import com.jaymospowers.fight.anim.BodyRig.Grip;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * How the people of the east fight with the arms of the east (Andy's pick k8: theblackchimera's attack animations on our own
 * core). A school is a few strings of strokes, each stroke running on from the one before it; someone who holds a katana, an
 * odachi, a yari or a naginata in both hands throws them in place of their weapon's {@link Style}. Players keep the style.
 *
 * <p>The strokes and their clips are written by {@code tools/bedrock_fight_clips.py}
 * ({@code assets/jaymospowers/fight/clips/school/<school>.json}). A stroke's {@link Move#index} is its own among every
 * school's, from {@link #FIRST} up, so the phase every client gets for a swing needs nothing more to say which it is.
 */
public enum School {
	/** A levy's few plain cuts. */
	ASHIGARU(0.5F),
	/** Wide, slow and untaught. */
	BANDIT(0.6F),
	RONIN(0.5F),
	SAMURAI(0.5F),
	/** A lord's: the longest strings, and a sweep to end them. */
	DAIMYO(0.5F),
	/** The great sword's, whoever holds one. */
	ODACHI(0.8F),
	/** The yari's and the naginata's, whoever holds one. */
	SPEAR(0.6F);

	/** The first school stroke's index: past every style's own. */
	static final int FIRST = 40;
	private static final Logger LOG = LoggerFactory.getLogger("jaymospowers/fight");
	private static final List<Stroke> STROKES = new ArrayList<>();

	/** One stroke: its move, where in its string it stands, what follows it, and its clips. */
	private record Stroke(School school, Move move, int place, boolean heavy, Clip clip, Clip back) {
	}

	/** An arm of the east: how it's held, and how far past the hand it's drawn (blocks at a player's size). */
	enum Arm {
		SWORD("katana", 1.43F, Grip.HILT), TACHI("tachi", 1.82F, Grip.HILT), NINJATO("ninjato", 1.52F, Grip.HILT),
		ODACHI("odachi", 1.8F, Grip.HILT), NAGINATA("naginata", 1.85F, Grip.HAFT), YARI("yari", 1.55F, Grip.HAFT);

		private static final Map<Item, Optional<Arm>> KNOWN = new ConcurrentHashMap<>();
		final String word;
		final float length;
		final Grip grip;

		Arm(String word, float length, Grip grip) {
			this.word = word;
			this.length = length;
			this.grip = grip;
		}

		static @Nullable Arm of(ItemStack stack) {
			return stack.isEmpty() ? null : KNOWN.computeIfAbsent(stack.getItem(), item -> {
				String path = BuiltInRegistries.ITEM.getKey(item).getPath();
				for (Arm arm : values()) {
					if (path.equals(arm.word) || path.endsWith("_" + arm.word)) {
						return Optional.of(arm);
					}
				}
				return Optional.empty();
			}).orElse(null);
		}
	}

	/** How much a stroke holds its fighter back, as {@link Style#drag}. */
	final float drag;
	/** Its strings, the plainest first. */
	final List<List<Move>> strings = new ArrayList<>();

	School(float drag) {
		this.drag = drag;
	}

	static {
		for (School school : values()) {
			school.load();
		}
	}

	private void load() {
		String file = "/assets/jaymospowers/fight/clips/school/" + name().toLowerCase(Locale.ROOT) + ".json";
		try (InputStream in = School.class.getResourceAsStream(file)) {
			if (in == null) {
				throw new IllegalStateException("missing");
			}
			JsonObject data = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), JsonObject.class);
			for (JsonElement one : data.getAsJsonArray("strings")) {
				JsonArray strokes = one.getAsJsonArray();
				List<Move> moves = new ArrayList<>();
				for (JsonElement each : strokes) {
					JsonObject s = each.getAsJsonObject();
					Move move = new Move(FIRST + STROKES.size(), Motion.ATTACK_01, Motion.RECOVERY_01, s.get("duration").getAsInt(), s.get("peak").getAsInt(),
						s.get("recovery").getAsInt(), s.get("before").getAsInt(), s.get("after").getAsInt(), s.get("damage").getAsFloat(), s.get("angle").getAsFloat(),
						s.get("push").getAsFloat(), false);
					STROKES.add(new Stroke(this, move, moves.size(), "sweep".equals(s.get("kind").getAsString()), BodyClips.clip(s.getAsJsonArray("clip")),
						BodyClips.clip(s.getAsJsonArray("back"))));
					moves.add(move);
				}
				this.strings.add(List.copyOf(moves));
			}
		} catch (Exception e) {
			LOG.error("Couldn't read the strokes at {}", file, e);
			this.strings.clear();
		}
	}

	private static @Nullable Stroke stroke(@Nullable Move move) {
		int at = move == null ? -1 : move.index() - FIRST;
		return at >= 0 && at < STROKES.size() ? STROKES.get(at) : null;
	}

	/** The stroke of that index, or null if it's no school's. */
	public static @Nullable Move move(int index) {
		int at = index - FIRST;
		return at >= 0 && at < STROKES.size() ? STROKES.get(at).move() : null;
	}

	/** The body's clip for {@code move} of {@code style}, thrown or coming back from: the school's own if it's one of theirs. */
	public static @Nullable Clip clip(Style style, Move move, boolean recovering) {
		Stroke stroke = stroke(move);
		return stroke == null ? style.clips.get(recovering ? move.recoveryClip() : move.clip()) : recovering ? stroke.back() : stroke.clip();
	}

	/** What follows {@code move} in its school's string, if anything. */
	static @Nullable Move after(@Nullable Move move) {
		Stroke stroke = stroke(move), next = stroke == null ? null : stroke(move(move.index() + 1));
		return next != null && next.school() == stroke.school() && next.place() == stroke.place() + 1 ? next.move() : null;
	}

	/** Which stroke of its string {@code move} is, from 0; -1 if it's no school's. */
	static int place(@Nullable Move move) {
		Stroke stroke = stroke(move);
		return stroke == null ? -1 : stroke.place();
	}

	/** Whether {@code move} is a school's great sweep: a red blow. */
	static boolean heavy(@Nullable Move move) {
		Stroke stroke = stroke(move);
		return stroke != null && stroke.heavy();
	}

	static float drag(Style style, @Nullable Move move) {
		Stroke stroke = stroke(move);
		return stroke == null ? style.drag : stroke.school().drag;
	}

	/** (Tests, which have no arms of the east) what everyone holds. */
	static @Nullable Arm testArm;

	/** The arm of the east {@code body} holds in both hands as its people do, or null: players, monsters, and full off hands have none. */
	static @Nullable Arm arm(LivingEntity body) {
		return !(body instanceof Mob mob) || ArmedHumanoids.supported(mob) || body instanceof com.jaymospowers.core.within.WithinShadow
			|| !body.getOffhandItem().isEmpty() ? null : testArm != null ? testArm : Arm.of(body.getMainHandItem());
	}

	/** How {@code body} holds a weapon of {@code style}. */
	public static Grip grip(LivingEntity body, Style style) {
		Arm arm = arm(body);
		return arm == null ? Wield.hold(body, style) : arm.grip;
	}

	/** How far from the grip {@code body}'s blow lands ({@link Style#edgeTo}): an eastern arm in its people's hands as far as it's drawn. */
	static float edgeTo(LivingEntity body, Style style, ItemStack weapon) {
		Arm arm = weapon == body.getMainHandItem() ? arm(body) : null;
		return arm == null ? style.edgeTo(weapon) : arm.length + Style.REACH;
	}

	/** The school {@code mob} fights in with what it holds, or null to fight in its weapon's style. Kingdoms knows whose sword school is whose. */
	static @Nullable School of(Mob mob) {
		Arm arm = arm(mob);
		if (arm == null) {
			return null;
		}
		School school = arm.grip == Grip.HAFT ? SPEAR : arm == Arm.ODACHI ? ODACHI : named((String) KingdomsCompat.call("EasternSchools", "of", new Class<?>[] {Entity.class}, "", mob));
		return school.strings.isEmpty() ? null : school;
	}

	private static School named(@Nullable String name) {
		for (School school : values()) {
			if (school.name().equalsIgnoreCase(name)) {
				return school;
			}
		}
		return SAMURAI;
	}
}
