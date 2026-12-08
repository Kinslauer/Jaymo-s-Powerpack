package com.jaymoskingdoms;

import com.jaymoskingdoms.Likes.Thing;
import com.jaymoskingdoms.Temperaments.Temperament;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Friends, feuds and couples among the wayfarers (Wayfarers part 7, Andy's picks f1-f7 and n1 of 2026-12-08; lore "Friends
 * and feuds on the road"). Each pair of the cast has a regard ({@link Bond#score}, -100 to 100), kept for the world:
 * <ul>
 * <li><b>What moves it</b> ({@link #together}): time near each other (at the same landmark or pastime), likes in common and
 * agreeing tempers bring them closer; clashing tempers and liking what the other can't stand push them apart; and a gift
 * from you to one of something the other hates ({@link #HATES}) sours them ({@link #gifted}).</li>
 * <li><b>Friends</b> ({@link #FRIEND} up): seek each other out on outings ({@link #prefer}), sit and eat together and have a
 * short scene, a line each about the other ({@link #near}). A friend at home keeps a wayfarer from leaving.</li>
 * <li><b>Feuds</b> ({@link #FEUD} down): barbed lines, backs turned, a shove now and then, and they won't share a landmark.
 * "Make it up with them" on the hail wheel ({@link #makeUp}), once a day, softens one, the more with a gift they like.</li>
 * <li><b>Couples</b> ({@link #daily}): two very close who suit each other in MCA's terms ({@code McaCompat.courtable}) have a
 * crush (shy lines, small gifts), then court (they go about together), then marry by MCA's own marriage and share a house;
 * children only as MCA's own rules allow. Rarely, two with a crush on the same one quarrel; a couple deep in a feud parts.</li>
 * <li><b>Unhappy wayfarers leave</b> ({@link #daily}): no bed, no food in the house (and no cook living there), or living
 * with someone they hate; after {@link #UNHAPPY_DAYS} unhappy days they walk on. A friend living there keeps them.</li>
 * <li><b>Mourning</b> ({@link #died}, Andy's n1: friends only): a wayfarer's friends mourn them {@link #MOURN_DAYS} days, no
 * pastimes, sad looks and words of them. Arrivals carry on as usual.</li>
 * </ul>
 */
public final class WayfarerBonds {
	// ===== the knobs ================================================================================================
	/** How often regard moves (ticks), how near two must be to count as together (blocks). */
	static final int EVERY = 2400;
	static final double TOGETHER = 8.0;
	/** Thresholds: friends, a feud, a crush, courting, married. */
	static final int FRIEND = 40, FEUD = -40, CRUSH = 70, COURT = 85, WED = 95;
	/** Days at a stage before the next: crush to courting, courting to married. */
	static final int CRUSH_DAYS = 2, COURT_DAYS = 3;
	/** A gift to one that the other hates, seen this near: how much it sours them. */
	static final double GIFT_SEEN = 12.0;
	static final int HATED_GIFT = 8;
	/** Making up: how much it mends a feud, with a gift they like as well; once a day each. */
	static final int MAKE_UP = 20, MAKE_UP_GIFT = 40;
	/** Jealousy: what two with a crush on the same one lose each day, and the chance of a quarrel when near. */
	static final int JEALOUS = 12;
	static final int QUARREL_ODDS = 3;
	/** Unhappy days before one walks on; how far round their bed the house is looked through for food. */
	static final int UNHAPPY_DAYS = 5, HOUSE = 6;
	/** Days a friend mourns. */
	static final int MOURN_DAYS = 3;
	/** The chance each second, two near, of a scene (friends), a barb or a shove (a feud), a shy word (a crush). */
	static final int SCENE_ODDS = 240, BARB_ODDS = 120, SHOVE_ODDS = 400, CRUSH_ODDS = 300, MOURN_ODDS = 200;
	static final double NEAR = 6.0, SPEECH_RANGE = Wayfarers.SPEECH_RANGE;
	/** Lines each moment has ({@code wayfarer.jaymoskingdoms.<voice>.<moment>.<n>}). */
	static final int TWO = 2, ONE = 1, THREE = 3;
	// ================================================================================================================

	/** What each of the cast can't stand to see given (a gift kind, {@link Likes#gift}). */
	static final Map<String, Thing> HATES = Map.ofEntries(Map.entry("bertrand", Thing.SWEETS), Map.entry("maud", Thing.DRINK),
		Map.entry("corwin", Thing.BOOKS), Map.entry("rosamund", Thing.TOYS), Map.entry("wren", Thing.FINERY), Map.entry("margery", Thing.FLOWERS),
		Map.entry("tansy", Thing.TOOLS), Map.entry("linnet", Thing.TOOLS), Map.entry("odo", Thing.GEMS), Map.entry("hazel", Thing.DRINK),
		Map.entry("gideon", Thing.TOYS), Map.entry("aldous", Thing.SWEETS), Map.entry("brennan", Thing.FINERY), Map.entry("agnes", Thing.FLOWERS),
		Map.entry("rowena", Thing.BOOKS), Map.entry("elspeth", Thing.DRINK), Map.entry("piers", Thing.GEMS), Map.entry("kit", Thing.FINERY),
		Map.entry("lambert", Thing.BOOKS), Map.entry("beatrix", Thing.TOYS), Map.entry("edmund", Thing.SWEETS), Map.entry("jory", Thing.BOOKS),
		Map.entry("mabel", Thing.TOOLS), Map.entry("silas", Thing.FLOWERS));

	static final int NONE = 0, CRUSHING = 1, COURTING = 2, MARRIED = 3;

	/** Two of the cast: their regard, how far along as a couple, since when (the day). */
	record Bond(int score, int stage, long since) {
		static final Codec<Bond> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("score").forGetter(Bond::score),
				Codec.INT.optionalFieldOf("stage", 0).forGetter(Bond::stage),
				Codec.LONG.optionalFieldOf("since", 0L).forGetter(Bond::since))
			.apply(i, Bond::new));

		Bond withScore(int s) {
			return new Bond(Math.max(-100, Math.min(100, s)), this.stage, this.since);
		}
	}

	/** "a|b" (ids in order) → their bond. Kept on the Overworld. */
	static final AttachmentType<Map<String, Bond>> BONDS = AttachmentRegistry.create(JaymosKingdoms.id("wayfarer_bonds"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Bond.CODEC)));
	/** Per wayfarer: unhappy days in a row; the day last weighed is under "@day". Kept on the Overworld. */
	static final AttachmentType<Map<String, Long>> UNHAPPY = AttachmentRegistry.create(JaymosKingdoms.id("wayfarer_unhappy"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	/** Per wayfarer in mourning: "id" → until (game time); "id@" → whom (the dead one's id, as its ordinal in the cast). */
	static final AttachmentType<Map<String, Long>> MOURNING = AttachmentRegistry.create(JaymosKingdoms.id("wayfarer_mourning"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** "player|wayfarer" → the day they last asked them to make it up. */
	private static final Map<String, Long> MADE_UP = new HashMap<>();

	private WayfarerBonds() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> MADE_UP.clear());
	}

	// ---- the bonds ------------------------------------------------------------------------------------------------------

	private static String key(String a, String b) {
		return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
	}

	static Bond bond(ServerLevel level, String a, String b) {
		Map<String, Bond> m = level.getAttached(BONDS);
		Bond bond = m == null ? null : m.get(key(a, b));
		return bond == null ? new Bond(0, NONE, 0L) : bond;
	}

	private static void set(ServerLevel level, String a, String b, Bond bond) {
		Map<String, Bond> m = new HashMap<>(level.getAttachedOrElse(BONDS, Map.of()));
		m.put(key(a, b), bond);
		level.setAttached(BONDS, Map.copyOf(m));
	}

	private static void add(ServerLevel level, String a, String b, int by) {
		Bond bond = bond(level, a, b);
		set(level, a, b, bond.withScore(bond.score() + by));
	}

	static boolean friends(ServerLevel level, String a, String b) {
		return bond(level, a, b).score() >= FRIEND;
	}

	static boolean feuding(ServerLevel level, String a, String b) {
		return bond(level, a, b).score() <= FEUD;
	}

	/** How well two suit each other, each spell together: tempers, likes in common, and one liking what the other can't stand. */
	static int suits(Wayfarers.Wayfarer a, Wayfarers.Wayfarer b) {
		int n = 0;
		Temperament ta = a.temperament(), tb = b.temperament();
		if (ta == tb) {
			n++;
		} else if (ta.warmth > 0 && tb.warmth < 0 || ta.warmth < 0 && tb.warmth > 0) {
			n--;
		}
		Likes.Profile pa = a.likes(), pb = b.likes();
		for (Thing t : new Thing[] {pa.like0(), pa.like1()}) {
			if (t == pb.like0() || t == pb.like1()) {
				n++;
			}
			if (pb.dislikes(t)) {
				n--;
			}
		}
		for (Thing t : new Thing[] {pb.like0(), pb.like1()}) {
			if (pa.dislikes(t)) {
				n--;
			}
		}
		return n;
	}

	// ---- who's about --------------------------------------------------------------------------------------------------

	/** A wayfarer about the world just now: who they are, their state, their body. */
	record About(Wayfarers.Wayfarer w, Wayfarers.Stay s, Villager v) {
	}

	private static List<About> about(ServerLevel level) {
		List<About> out = new ArrayList<>();
		for (Map.Entry<String, Wayfarers.Stay> e : Wayfarers.stays(level).entrySet()) {
			Wayfarers.Wayfarer w = Wayfarers.byId(e.getKey());
			Wayfarers.Stay s = e.getValue();
			UUID id = s.bodyId();
			if (w != null && id != null && (s.state() == Wayfarers.VISITING || s.state() == Wayfarers.STAYING)
				&& level.getEntity(id) instanceof Villager v && v.isAlive()) {
				out.add(new About(w, s, v));
			}
		}
		return out;
	}

	private static void say(ServerLevel level, Villager v, Wayfarers.Wayfarer w, String moment, int lines, Object... args) {
		Speech.say(level, v, Component.translatable(Wayfarers.voiceKey(w, moment, level.getRandom().nextInt(lines)), args),
			Speech.WHITE, SPEECH_RANGE);
	}

	private static Component name(Wayfarers.Wayfarer w) {
		return Component.literal(w.name().split(" ")[0]);
	}

	// ---- each second ----------------------------------------------------------------------------------------------------

	/** (each second, from {@link Wayfarers#register}'s tick) Regard moves, pairs near each other show it, and each day is weighed. */
	static void tick(ServerLevel level, int tick) {
		List<About> about = about(level);
		if (tick % EVERY == 0) {
			together(level, about);
		}
		near(level, about);
		long day = Deeds.today(level.getServer());
		Map<String, Long> unhappy = level.getAttachedOrElse(UNHAPPY, Map.of());
		Long weighed = unhappy.get("@day");
		if (weighed == null || weighed != day) {
			Map<String, Long> m = new HashMap<>(unhappy);
			m.put("@day", day);
			level.setAttached(UNHAPPY, Map.copyOf(m));
			if (weighed != null) {
				daily(level, about, day);
			}
		}
	}

	/** Every {@link #EVERY} ticks: each pair near each other comes closer (or drifts apart) by how they suit each other. */
	private static void together(ServerLevel level, List<About> about) {
		for (int i = 0; i < about.size(); i++) {
			for (int j = i + 1; j < about.size(); j++) {
				About a = about.get(i), b = about.get(j);
				if (a.v().distanceToSqr(b.v()) <= TOGETHER * TOGETHER) {
					add(level, a.w().id(), b.w().id(), Math.max(-2, Math.min(3, 1 + suits(a.w(), b.w()))));
				}
			}
		}
	}

	/** Pairs near each other show how they stand: friends' scenes, feuds' barbs and shoves, crushes' shy words, quarrels. */
	private static void near(ServerLevel level, List<About> about) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < about.size(); i++) {
			for (int j = i + 1; j < about.size(); j++) {
				About a = about.get(i), b = about.get(j);
				if (a.v().distanceToSqr(b.v()) > NEAR * NEAR || level.getNearestPlayer(a.v(), SPEECH_RANGE) == null) {
					continue;
				}
				About first = random.nextBoolean() ? a : b, second = first == a ? b : a;
				Bond bond = bond(level, a.w().id(), b.w().id());
				if (bond.score() <= FEUD) {
					feud(level, first, second, random);
				} else if (bond.stage() >= CRUSHING && random.nextInt(CRUSH_ODDS) == 0) {
					crush(level, first, second, bond.stage());
				} else if (bond.score() >= FRIEND && random.nextInt(SCENE_ODDS) == 0) {
					scene(level, first, second);
				} else if (rivals(level, a.w(), b.w()) && random.nextInt(SCENE_ODDS * QUARREL_ODDS) == 0) {
					face(first.v(), second.v());
					say(level, first.v(), first.w(), "jealous", ONE, name(second.w()));
				}
			}
		}
		// (the mourning: sad looks, and now and then a word of the one they lost)
		Map<String, Long> mourning = level.getAttachedOrElse(MOURNING, Map.of());
		for (About a : about) {
			if (mourns(level, a.w().id()) && random.nextInt(MOURN_ODDS) == 0 && level.getNearestPlayer(a.v(), SPEECH_RANGE) != null) {
				Long whom = mourning.get(a.w().id() + "@");
				Wayfarers.Wayfarer lost = whom == null || whom < 0 || whom >= Wayfarers.CAST.size() ? null : Wayfarers.CAST.get(whom.intValue());
				if (lost != null) {
					a.v().setXRot(30.0F);
					say(level, a.v(), a.w(), "mourn", TWO, name(lost));
				}
			}
		}
	}

	private static void face(Villager v, Villager to) {
		v.getLookControl().setLookAt(to);
	}

	/** Friends: they sit and eat together a moment, and say a line each about the other. */
	private static void scene(ServerLevel level, About a, About b) {
		face(a.v(), b.v());
		face(b.v(), a.v());
		for (Villager v : new Villager[] {a.v(), b.v()}) {
			v.getNavigation().stop();
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.BREAD), v.getX(), v.getEyeY() - 0.2, v.getZ(), 5, 0.1, 0.1, 0.1, 0.05);
		}
		level.playSound(null, a.v().blockPosition(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.5F, 1.0F);
		say(level, a.v(), a.w(), "friend.to", TWO, name(b.w()));
		say(level, b.v(), b.w(), "friend.reply", TWO, name(a.w()));
	}

	/** A feud: a barbed line with their back turned, or a shove. */
	private static void feud(ServerLevel level, About a, About b, RandomSource random) {
		if (random.nextInt(SHOVE_ODDS) == 0) {
			Vec3 push = b.v().position().subtract(a.v().position()).normalize().scale(0.6);
			b.v().setDeltaMovement(b.v().getDeltaMovement().add(push.x, 0.2, push.z));
			b.v().syncVelocity = true;
			a.v().swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			say(level, a.v(), a.w(), "feud.shove", ONE, name(b.w()));
		} else if (random.nextInt(BARB_ODDS) == 0) {
			// (they say it over their shoulder, back turned)
			Vec3 away = a.v().position().subtract(b.v().position());
			a.v().getLookControl().setLookAt(a.v().getX() + away.x, a.v().getEyeY(), a.v().getZ() + away.z);
			say(level, a.v(), a.w(), "feud.barb", THREE, name(b.w()));
		}
	}

	/** A crush or a couple: a shy word, and now and then a small gift (a flower). */
	private static void crush(ServerLevel level, About a, About b, int stage) {
		face(a.v(), b.v());
		if (stage == CRUSHING) {
			say(level, a.v(), a.w(), "crush", TWO, name(b.w()));
			a.v().swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.POPPY), b.v().getX(), b.v().getEyeY(), b.v().getZ(), 4, 0.1, 0.1, 0.1, 0.03);
		} else {
			say(level, a.v(), a.w(), "court", TWO, name(b.w()));
		}
		level.sendParticles(ParticleTypes.HEART, a.v().getX(), a.v().getEyeY() + 0.4, a.v().getZ(), 2, 0.2, 0.1, 0.2, 0.0);
	}

	/** {@code a} and {@code b} both have a crush on (or court) the same third. */
	private static boolean rivals(ServerLevel level, Wayfarers.Wayfarer a, Wayfarers.Wayfarer b) {
		for (Wayfarers.Wayfarer c : Wayfarers.CAST) {
			if (c != a && c != b && bond(level, a.id(), c.id()).stage() >= CRUSHING && bond(level, b.id(), c.id()).stage() >= CRUSHING) {
				return true;
			}
		}
		return false;
	}

	// ---- outings --------------------------------------------------------------------------------------------------------

	/**
	 * (from {@link Wayfarers}' outings) Of the landmarks {@code w} might go to: none where someone they feud with is; and, if a
	 * friend (or their sweetheart) is at one of them, that one, mostly. Null: pick as usual from what's left in {@code marks}.
	 */
	static Landmarks.@Nullable Mark prefer(ServerLevel level, Wayfarers.Wayfarer w, List<Landmarks.Mark> marks) {
		Landmarks.Mark best = null;
		int bestScore = FRIEND - 1;
		for (About o : about(level)) {
			if (o.w() == w) {
				continue;
			}
			BlockPos post = Wayfarers.outingPost(o.v());
			if (post == null) {
				continue;
			}
			Bond bond = bond(level, w.id(), o.w().id());
			if (bond.score() <= FEUD) {
				marks.removeIf(m -> m.pos().equals(post));
			} else {
				int score = bond.score() + (bond.stage() >= COURTING ? 100 : 0);
				for (Landmarks.Mark m : marks) {
					if (m.pos().equals(post) && score > bestScore) {
						best = m;
						bestScore = score;
					}
				}
			}
		}
		// (a friend's draw is strong but not certain; a sweetheart's is)
		return best != null && (bestScore >= 100 || level.getRandom().nextInt(10) < 6) ? best : null;
	}

	// ---- gifts ----------------------------------------------------------------------------------------------------------

	/** (from {@link Likes#gifted}) {@code player} gave {@code who} something: any wayfarer near who hates the kind is soured on them. */
	static void gifted(Villager who, ServerPlayer player, ItemStack stack) {
		if (!Wayfarers.is(who) || !(who.level() instanceof ServerLevel level)) {
			return;
		}
		Wayfarers.Wayfarer w = Wayfarers.cast(who);
		Thing kind = Likes.gift(stack);
		if (w == null || kind == null) {
			return;
		}
		for (About o : about(level)) {
			if (o.w() != w && HATES.get(o.w().id()) == kind && o.v().distanceToSqr(who) < GIFT_SEEN * GIFT_SEEN) {
				add(level, w.id(), o.w().id(), -HATED_GIFT);
				face(o.v(), who);
				say(level, o.v(), o.w(), "gift_scorn", ONE, name(w));
			}
		}
	}

	// ---- making it up ---------------------------------------------------------------------------------------------------

	/** The one {@code w} feuds with worst, or null. */
	private static Wayfarers.@Nullable Wayfarer worstFoe(ServerLevel level, Wayfarers.Wayfarer w) {
		Wayfarers.Wayfarer worst = null;
		int low = FEUD + 1;
		for (Wayfarers.Wayfarer o : Wayfarers.CAST) {
			if (o != w && Wayfarers.stays(level).containsKey(o.id())) {
				int score = bond(level, w.id(), o.id()).score();
				if (score < low) {
					low = score;
					worst = o;
				}
			}
		}
		return worst;
	}

	/** The hail wheel offers "Make it up with them" to a wayfarer living with {@code player} who's feuding with someone. */
	static boolean offered(ServerPlayer player, net.minecraft.world.entity.Mob mob) {
		if (!Wayfarers.is(mob) || !(mob.level() instanceof ServerLevel level) || level != Factions.level(level.getServer())) {
			return false;
		}
		Wayfarers.Wayfarer w = Wayfarers.cast(mob);
		Wayfarers.Stay s = w == null ? null : Wayfarers.stays(level).get(w.id());
		return s != null && s.state() == Wayfarers.STAYING && mob.getUUID().equals(s.bodyId()) && player.getUUID().equals(Wayfarers.hostId(s))
			&& worstFoe(level, w) != null;
	}

	/** {@code player} talks {@code mob} round about their worst feud: once a day, the more with a gift they like in hand. */
	static void makeUp(ServerLevel level, ServerPlayer player, net.minecraft.world.entity.Mob mob) {
		if (!offered(player, mob) || !(mob instanceof Villager v)) {
			return;
		}
		Wayfarers.Wayfarer w = Wayfarers.cast(v);
		Wayfarers.Wayfarer foe = w == null ? null : worstFoe(level, w);
		if (foe == null) {
			return;
		}
		long day = Deeds.today(level.getServer());
		String key = player.getUUID() + "|" + w.id();
		Long was = MADE_UP.get(key);
		if (was != null && was == day) {
			Wayfarers.sayTo(level, v, player, w, "again", Wayfarers.AGAIN);
			return;
		}
		MADE_UP.put(key, day);
		ItemStack hand = player.getMainHandItem();
		Thing kind = Likes.gift(hand);
		boolean sweetened = kind != null && (kind == w.likes().gift0() || kind == w.likes().gift1());
		if (sweetened) {
			hand.shrink(1);
			level.sendParticles(ParticleTypes.HEART, v.getX(), v.getEyeY() + 0.4, v.getZ(), 3, 0.3, 0.2, 0.3, 0.0);
		}
		add(level, w.id(), foe.id(), sweetened ? MAKE_UP_GIFT : MAKE_UP);
		v.getLookControl().setLookAt(player);
		Speech.sayTo(level, v, player, Component.translatable(Wayfarers.voiceKey(w, feuding(level, w.id(), foe.id())
			? "make_up.still" : "make_up.done", 0), name(foe)), Speech.WHITE);
	}

	// ---- each day -------------------------------------------------------------------------------------------------------

	/** Once a day: couples move on (or part), rivals sour, and each who lives with someone weighs whether they're happy there. */
	private static void daily(ServerLevel level, List<About> about, long day) {
		// couples
		for (int i = 0; i < Wayfarers.CAST.size(); i++) {
			for (int j = i + 1; j < Wayfarers.CAST.size(); j++) {
				Wayfarers.Wayfarer a = Wayfarers.CAST.get(i), b = Wayfarers.CAST.get(j);
				Bond bond = bond(level, a.id(), b.id());
				About va = find(about, a), vb = find(about, b);
				if (bond.stage() > NONE && bond.score() <= FEUD) {
					// (deep in a feud: they part)
					if (bond.stage() == MARRIED && va != null && vb != null) {
						McaCompat.part(va.v(), vb.v());
					}
					set(level, a.id(), b.id(), new Bond(bond.score(), NONE, day));
					if (va != null) {
						say(level, va.v(), a, "part", ONE, name(b));
					}
					continue;
				}
				if (va == null || vb == null) {
					continue;
				}
				if (bond.stage() == NONE && bond.score() >= CRUSH && McaCompat.courtable(va.v(), vb.v()) && !taken(level, a, b) && !taken(level, b, a)) {
					set(level, a.id(), b.id(), new Bond(bond.score(), CRUSHING, day));
				} else if (bond.stage() == CRUSHING && bond.score() >= COURT && day - bond.since() >= CRUSH_DAYS) {
					set(level, a.id(), b.id(), new Bond(bond.score(), COURTING, day));
				} else if (bond.stage() == COURTING && bond.score() >= WED && day - bond.since() >= COURT_DAYS
					&& va.s().state() == Wayfarers.STAYING && vb.s().state() == Wayfarers.STAYING && va.s().host().equals(vb.s().host())
					&& McaCompat.marry(va.v(), vb.v())) {
					set(level, a.id(), b.id(), new Bond(bond.score(), MARRIED, day));
					// (they share a house: hers moves in by his bed, or the other way about)
					McaCompat.home(va.v()).ifPresent(home -> McaCompat.homeAt(vb.v(), level, home.pos()));
					level.sendParticles(ParticleTypes.HEART, va.v().getX(), va.v().getEyeY() + 0.5, va.v().getZ(), 10, 0.6, 0.4, 0.6, 0.0);
					say(level, va.v(), a, "wed", ONE, name(b));
					JaymosKingdoms.LOGGER.info("The wayfarers {} and {} are married", a.name(), b.name());
				}
			}
		}
		// rivals for the same one sour on each other
		for (int i = 0; i < Wayfarers.CAST.size(); i++) {
			for (int j = i + 1; j < Wayfarers.CAST.size(); j++) {
				if (rivals(level, Wayfarers.CAST.get(i), Wayfarers.CAST.get(j))) {
					add(level, Wayfarers.CAST.get(i).id(), Wayfarers.CAST.get(j).id(), -JEALOUS);
				}
			}
		}
		// the unhappy
		Map<String, Long> unhappy = new HashMap<>(level.getAttachedOrElse(UNHAPPY, Map.of()));
		for (About a : about) {
			if (a.s().state() != Wayfarers.STAYING) {
				continue;
			}
			String why = unhappy(level, a, about);
			if (why == null) {
				unhappy.remove(a.w().id());
				continue;
			}
			long days = unhappy.getOrDefault(a.w().id(), 0L) + 1;
			if (days >= UNHAPPY_DAYS) {
				unhappy.remove(a.w().id());
				say(level, a.v(), a.w(), "leave", ONE);
				Wayfarers.walkOn(level, a.w(), a.s(), a.v());
			} else {
				unhappy.put(a.w().id(), days);
				Object foe = why.startsWith("feud:") ? name(Wayfarers.byId(why.substring(5))) : "";
				say(level, a.v(), a.w(), "unhappy." + (why.startsWith("feud:") ? "feud" : why), ONE, foe);
			}
		}
		level.setAttached(UNHAPPY, Map.copyOf(unhappy));
	}

	private static @Nullable About find(List<About> about, Wayfarers.Wayfarer w) {
		for (About a : about) {
			if (a.w() == w) {
				return a;
			}
		}
		return null;
	}

	/** {@code a} is courting or married to someone other than {@code b}. */
	private static boolean taken(ServerLevel level, Wayfarers.Wayfarer a, Wayfarers.Wayfarer b) {
		for (Wayfarers.Wayfarer c : Wayfarers.CAST) {
			if (c != a && c != b && bond(level, a.id(), c.id()).stage() >= COURTING) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Why {@code a} is unhappy where they live, or null if they aren't (or a friend lives there too): "bed" (none), "food" (no
	 * food in the house, and no cook living there), "feud:&lt;id&gt;" (living with someone they hate).
	 */
	private static @Nullable String unhappy(ServerLevel level, About a, List<About> about) {
		boolean cook = false;
		String feud = null;
		for (About o : about) {
			if (o == a || o.s().state() != Wayfarers.STAYING || !o.s().host().equals(a.s().host())) {
				continue;
			}
			Bond bond = bond(level, a.w().id(), o.w().id());
			if (bond.score() >= FRIEND) {
				// (friends keep each other)
				return null;
			}
			if (bond.score() <= FEUD) {
				feud = o.w().id();
			}
			cook |= "cook".equals(o.w().calling());
		}
		java.util.Optional<net.minecraft.core.GlobalPos> home = McaCompat.home(a.v());
		BlockPos bed = home.map(net.minecraft.core.GlobalPos::pos).orElse(null);
		if (bed == null || !(level.getBlockState(bed).getBlock() instanceof BedBlock)) {
			return "bed";
		}
		if (!cook && !foodIn(level, bed)) {
			return "food";
		}
		return feud == null ? null : "feud:" + feud;
	}

	/** Some food in a chest or barrel within {@link #HOUSE} of {@code bed}. */
	private static boolean foodIn(ServerLevel level, BlockPos bed) {
		for (BlockPos p : BlockPos.betweenClosed(bed.offset(-HOUSE, -2, -HOUSE), bed.offset(HOUSE, 3, HOUSE))) {
			BlockEntity be = level.getBlockEntity(p);
			if (be instanceof Container c) {
				for (int i = 0; i < c.getContainerSize(); i++) {
					if (c.getItem(i).has(DataComponents.FOOD)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	// ---- mourning -------------------------------------------------------------------------------------------------------

	/** (from {@link Wayfarers}' deaths) {@code dead} has died: their friends mourn them (Andy's n1: friends only). */
	static void died(ServerLevel level, Wayfarers.Wayfarer dead) {
		Map<String, Long> m = new HashMap<>(level.getAttachedOrElse(MOURNING, Map.of()));
		long until = level.getGameTime() + 24000L * MOURN_DAYS;
		boolean any = false;
		for (Wayfarers.Wayfarer w : Wayfarers.CAST) {
			if (w != dead && friends(level, w.id(), dead.id())) {
				m.put(w.id(), until);
				m.put(w.id() + "@", (long) Wayfarers.CAST.indexOf(dead));
				any = true;
			}
		}
		if (any) {
			level.setAttached(MOURNING, Map.copyOf(m));
		}
	}

	/** {@code id} is mourning a friend just now (no pastimes). */
	static boolean mourns(ServerLevel level, String id) {
		Long until = level.getAttachedOrElse(MOURNING, Map.of()).get(id);
		return until != null && level.getGameTime() < until;
	}
}
