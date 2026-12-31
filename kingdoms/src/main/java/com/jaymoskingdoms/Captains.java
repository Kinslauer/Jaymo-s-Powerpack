package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Will;
import com.jaymoskingdoms.fight.stealth.Senses;
import com.jaymoskingdoms.night.undead.HollowCaptains;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.431) Havens patch 3, <b>captains</b> (ideas from Shadow of War, a commercial game, and King's Monsters, ARR: our own
 * names, code and lines; never called by that game's name). Under every goblin and orc king stands a ladder of named
 * captains ({@link #LADDER} a tribe, ranks 1 to {@link #RANK_MAX}): each with a byname, gear and size by rank, posted to one
 * of the tribe's camps (or leading a hunting band, {@link Tribes}), and 2 to 4 {@link Trait traits}: strengths, weaknesses
 * and fears, tied to our systems (wounds and bleeding, crippling blows, unaware blows, fire, beasts).
 * <ul>
 * <li><b>Learning their traits:</b> one you question ("What does your captain fear?", {@link Questioning}), a chief's orders
 * in a camp's store (a written page; read it and you know), or the pedlar's rumours ({@link #PEDLAR_ANSWER}). What you know
 * is in your journal.</li>
 * <li><b>They remember every meeting:</b> the first time each one sees you, a short letterbox film and his name; after
 * that, a line about how it went last time: you ran, you beat him and left him, you spared him, he killed you.</li>
 * <li><b>Kill a player, climb the ladder:</b> a captain who kills a player goes up a rank, gains a strength and wears their
 * head; one of the tribe's common folk who does it becomes a captain. Either way he's that player's <b>sworn foe</b>,
 * written in their journal until he falls.</li>
 * <li><b>When a king dies</b> (his camp falls, so another is the seat), the strongest captain takes the new seat: the
 * chief there is him from then on.</li>
 * </ul>
 * Captains who fall stay fallen for now (patch 4 brings some back); new ones rise, one a day, to fill the ladder.
 */
public final class Captains {
	// ================================================================================================================
	// Tuning
	/** Captains a tribe keeps under its king, the most it may have (kills make more), and their highest rank. */
	static final int LADDER = 4, LADDER_MAX = 7, RANK_MAX = 5;
	/** A new captain rises to fill the ladder at most this often (ticks). */
	static final long RISE_GAP = 24000L;
	/** How often captains are seen to (ticks); how near a player must be to a camp for its captain to be about. */
	static final int EVERY = 100;
	static final double POST_NEAR = 80.0, MUSTER_HIDE = 20.0;
	/** How far a posted captain keeps to his camp. */
	static final int HOME_RADIUS = 20;
	/** His build: size, health (times his kind's) and blows, each with more for every rank. */
	static final double SCALE_BASE = 1.1, SCALE_PER_RANK = 0.03, HEALTH_BASE = 1.6, HEALTH_PER_RANK = 0.3, DAMAGE_PER_RANK = 1.5;
	/**
	 * Meetings: how near he sees you, how long until it counts as another meeting (ticks), the first meeting's film. (0.7.584)
	 * Andy: "you dont get enough time or visibility on the orc cutscenes to view what they say": the film is Powers' speaker shot
	 * (in on his face, then up to his words) and runs about as long as his bubble stays (a first line is some 70-90 letters).
	 */
	public static final double MEET_RANGE = 14.0, SAY_RANGE = 24.0;
	static final long MEET_GAP = 6000L;
	static final int FILM_TICKS = 135;
	/**
	 * (0.7.584) Andy: "you should become invulnerable for the duration, and the orc should stop for a second when it is in
	 * view, so that you can read, before it would keep advancing on you and get a free hit". For the first meeting's film the
	 * player takes no harm and he stands where he is, eyes on them; both end early once the player strikes a blow.
	 */
	static final boolean FILM_SAFE = true;
	static final double FILM_WITNESSES = 20.0;
	/**
	 * (2026-11-19) Andy: "about 3 of them had an introduction. it should never fire off back to back like that, instead one
	 * should introduce themselves and the others join if nearby, if they miss the scene they can do it next time you
	 * encounter." One captain names himself; up to {@link #JOINERS} more within {@link #JOIN_RANGE} of him who haven't met
	 * you join the same scene, each with a shot of his own after him ({@link #JOIN_TICKS}). A captain who missed it names
	 * himself no sooner than {@link #INTRO_GAP} after the scene ends (ticks), the next time you come across him.
	 */
	static final double JOIN_RANGE = 12.0;
	static final int JOINERS = 2, JOIN_TICKS = 100;
	static final long INTRO_GAP = 3600L;
	/** A fight with him is over this long after the last blow (ticks); further off than this, you ran. */
	static final long FIGHT_COOLS = 200L, FIGHT_FORGOTTEN = 6000L;
	static final double FLED_RANGE = 40.0;
	/** Strengths: a thick hide's share of a melee blow, an arrow-proof hide's of a shot; heavy hands' chance to cripple. */
	static final float THICK_HIDE = 0.7F, ARROW_PROOF = 0.25F, HEAVY_HANDED = 0.4F;
	/** Hard to kill: below this share of his health, once, he's back up to this share. Blood rage below this share. */
	static final float HARD_AT = 0.25F, HARD_TO = 0.5F, RAGE_AT = 0.5F;
	/** Venom on his blows (ticks); his rally's reach and how long it lasts (ticks). */
	static final int VENOM_TICKS = 100, RALLY_TICKS = 600;
	static final double RALLY_RANGE = 24.0;
	/** Weaknesses: shots, blunt blows and fists (glass jaw), a blow he didn't see coming (blind side), fire: times as hard. */
	static final float ARROW_SOFT = 2.0F, GLASS_JAW = 1.75F, BLIND_SIDE = 2.5F, BURNS = 2.5F;
	/** Fears: how near the thing he fears, how long he runs (ticks), and how long before it can send him running again. */
	static final double FEAR_RANGE = 7.0, FLEE_DISTANCE = 12.0;
	static final int FEAR_TICKS = 100, FEAR_AGAIN = 400;
	/** Bleeding frightens one who fears blood only below this share of his health. */
	static final float BLOOD_AT = 0.75F;
	/** The pedlar's rumour of a captain ((0.7.490) in bent worth). */
	static final int RUMOUR_PRICE = 4;
	/**
	 * (Andy) The scene before you respawn: how long it runs, and when in it the killer's raised (ticks). (0.7.584) Longer, so his
	 * gloat and his line on being raised can both be read, on the speaker shot (FILM_TICKS).
	 */
	static final int SCENE_TICKS = 150, SCENE_RAISED = 70;
	/**
	 * Andy: a captain takes the head of a player he kills at this chance; orcs always do ("they see it as a trophy"). Taken,
	 * it's the real head if it was cut off and lies within HEAD_REACH blocks, else a copy of it.
	 */
	static final float HEAD_TAKING = 0.15F;
	static final double HEAD_REACH = 12.0;
	static final double CHEER_RANGE = 20.0;
	/** (Patch 4) A fallen captain not finished or burned comes back at this chance, after this many days. */
	static final float RETURN_CHANCE = 0.75F;
	/**
	 * (Andy) Raised: a captain who'd otherwise stay dead (finished, burned, or out of luck) comes back anyway at this
	 * chance, by corrupted magic or a necromancer, Deathless: a rank more, no fears, health times this, blows this much harder.
	 */
	static final float RAISED_CHANCE = 0.06F;
	static final double DEATHLESS_HEALTH = 1.5, DEATHLESS_DAMAGE = 3.0, DEATHLESS_SCALE = 1.06;
	static final int RETURN_DAYS_MIN = 1, RETURN_DAYS_MAX = 3;
	/**
	 * (0.7.614, Rivals) Temperament: a brave one runs from what he fears only below this share of his health, a proud one below
	 * this; how long a timid one keeps back once he's called his own (ticks); lines each for what a temper does.
	 */
	static final float BRAVE_AT = 0.25F, PROUD_AT = 0.5F;
	static final int TIMID_BACK = 60, TEMPER_LINES = 2;
	/** A captain's chance of a blood brother when he rises; without one, the chance another of his tribe avenges him. */
	static final float BROTHER_CHANCE = 0.25F, AVENGER_CHANCE = 0.3F;
	/** How far a blood brother comes to his brother's fight. */
	static final double BROTHER_REACH = 40.0;
	/** A day's chance of a doing in a tribe (a duel, an ambush, a feast) while a player is this near its seat; an ambush's odds. */
	static final float DOING_CHANCE = 0.5F, AMBUSH_WINS = 0.6F;
	static final double DOING_REACH = 2000.0;
	/** Lines for each (lang {@code talk.jaymoskingdoms.captain.<what>.<n>}). */
	static final int LINES = 3;
	// ================================================================================================================

	/** MCA's talk answer on a tribe's pedlar: what he's heard of its captains. */
	public static final String PEDLAR_ANSWER = "jaymoskingdoms_pedlar_captains";
	/** Tags: a captain's body; his id (after the {@code =}); each of his traits (after the last dot). */
	static final String TAG = "jaymoskingdoms.captain", ID_TAG = TAG + "=", TRAIT_TAG = TAG + ".trait.";
	/** Powers' (Kitchen's) tag on a body missing a part, before the part's name. */
	public static final String MISSING_TAG = "jaymoskitchen.missing.";
	/** A chief's orders: the captain and the trait they give away (custom data). */
	static final String ORDERS_CAPTAIN = "jaymoskingdoms_orders_captain", ORDERS_TRAIT = "jaymoskingdoms_orders_trait";

	enum Sort {
		/** (0.7.616) MOVE: a signature move of his own, from rank {@link CaptainWays#MOVE_RANK} ({@link CaptainWays}). */
		STRENGTH, WEAKNESS, FEAR, MOVE
	}

	/** What a captain is good at, bad at, or afraid of. */
	public enum Trait {
		/** Melee blows land at {@link #THICK_HIDE}. */
		THICK_HIDE(Sort.STRENGTH),
		/** Shots land at {@link #ARROW_PROOF}. */
		ARROW_PROOF(Sort.STRENGTH),
		/** Fire never hurts him. */
		FIRE_BORN(Sort.STRENGTH),
		/** His heavy blows cripple ({@link CripplingBlows}) at {@link #HEAVY_HANDED}. */
		HEAVY_HANDED(Sort.STRENGTH),
		/** Once, near death, he's back on his feet. */
		HARD_TO_KILL(Sort.STRENGTH),
		/** Badly hurt, he fights harder and faster. */
		BLOOD_RAGE(Sort.STRENGTH),
		/** His blows poison. */
		VENOMOUS(Sort.STRENGTH),
		/** In a fight he calls his own near to his foe, and they fight harder. */
		RALLYING(Sort.STRENGTH),
		/** Shots land at {@link #ARROW_SOFT} times. */
		SOFT_TO_ARROWS(Sort.WEAKNESS),
		/** Blunt blows and fists land at {@link #GLASS_JAW} times, and stagger him. */
		GLASS_JAW(Sort.WEAKNESS),
		/** A blow from anyone he isn't fighting lands at {@link #BLIND_SIDE} times. */
		BLIND_SIDE(Sort.WEAKNESS),
		/** Fire at {@link #BURNS} times. */
		BURNS_EASILY(Sort.WEAKNESS),
		/** On fire, or someone near him burning: he runs. */
		FEARS_FIRE(Sort.FEAR),
		/** A wolf, a bear, a ravager or a rider near: he runs. */
		FEARS_BEASTS(Sort.FEAR),
		/** Bleeding and hurt: he runs. */
		FEARS_BLOOD(Sort.FEAR),
		// ---- (0.7.616, Rivals patch 1) more to be: what each does is in CaptainWays ----
		/** Parry him twice and he's read your guard: his blows go past it a while. */
		PARRY_READER(Sort.STRENGTH),
		/** Smells out anyone bleeding near, and comes for them. */
		BLOOD_TRACKER(Sort.STRENGTH),
		/** Calls wolves to his fight. */
		PACK_LEADER(Sort.STRENGTH),
		/** Sees you sneaking, or unseen. */
		WATCHFUL(Sort.STRENGTH),
		/** Spells, ki and powers land at half. */
		WITCH_HUNTER(Sort.STRENGTH),
		/** Hits the downed twice as hard, and goes for them. */
		EXECUTIONER(Sort.STRENGTH),
		/** Once, badly hurt, a second wind. */
		PRAYERFUL(Sort.STRENGTH),
		/** Armoured in iron, and slower for it. */
		IRON_CLAD(Sort.STRENGTH),
		/** Throws rocks at you from afar. */
		ROCK_THROWER(Sort.STRENGTH),
		/** A shield that turns blows from the front. */
		SHIELD_BEARER(Sort.STRENGTH),
		/** Blunt blows and fists land at half. */
		IRON_JAW(Sort.STRENGTH),
		/** Slow on his feet. */
		HEAVY_FOOTED(Sort.WEAKNESS),
		/** Drunk: a quarter of his blows miss. */
		SOT(Sort.WEAKNESS),
		/** Near beaten, he buys his life with coin and runs. */
		BARGAINER(Sort.WEAKNESS),
		/** A shot at him, or near him: he runs. */
		GUN_SHY(Sort.FEAR),
		// ---- (Andy, 2026-11-12: "please add them all") the plan's five that had been folded into others ----
		/** Feels a ki user's energy from afar, through walls, hidden or not, and comes for them. */
		SENSES_KI(Sort.STRENGTH),
		/** Sworn to a patron god ({@link CaptainWays#patron}): harder on those of other gods, softer to his own god's faithful. */
		PATRON_SWORN(Sort.STRENGTH),
		/** Armoured in bog iron: as tough as iron, no slower, but it rusts soft while he's wet. */
		BOG_IRON(Sort.STRENGTH),
		/** Never sleeps: never caught abed, and keeps a watch all night. */
		NEVER_SLEEPS(Sort.STRENGTH),
		/** Hates fire mages: goes for one before anyone else, and hits them harder. */
		HATES_FIRE_MAGES(Sort.STRENGTH),
		/** Signature moves (rank 4 and up), each with a red glint first. */
		SHIELD_CHARGE(Sort.MOVE),
		GROUND_SLAM(Sort.MOVE),
		AXE_THROW(Sort.MOVE),
		CRUSHING_GRAB(Sort.MOVE),
		// ---- (GTNH patch 6, Andy: "give these to captains") the marked monsters' marks: what each does is in MarkedMonsters ----
		/** A share of every melee blow on him goes back to the striker. */
		VENGEANCE(Sort.STRENGTH),
		/** His wounds close as he fights. */
		REGEN(Sort.STRENGTH),
		/** His blows leave you hungry. */
		SAPPER(Sort.STRENGTH),
		/** His blows web you where you stand. */
		WEBBER(Sort.STRENGTH),
		/** Looses fireballs now and then. */
		GHASTLY(Sort.STRENGTH),
		/** His blows throw you up in the air. */
		BLASTOFF(Sort.STRENGTH),
		/** Now and then he's behind you. */
		NINJA(Sort.STRENGTH),
		/** His blows knock your weapon out of your hand. */
		STICKY(Sort.STRENGTH),
		/** His blows rust your armour. */
		RUST(Sort.STRENGTH),
		/** Calls lightning down near his foe, now and then. */
		STORM(Sort.STRENGTH),
		/**
		 * (Andy) Raised from a death nothing else comes back from, by corrupted magic or a necromancer: no fear left in
		 * him, tougher and harder-hitting ({@link #DEATHLESS_HEALTH}, {@link #DEATHLESS_DAMAGE}). Never rolled; only the raised have it.
		 */
		DEATHLESS(Sort.STRENGTH),
		/** One captain in the world drinks the gifts of the gifted he beats and fights with them: {@link GiftEaters}. Never rolled. */
		GIFT_EATER(Sort.STRENGTH);

		final Sort sort;

		Trait(Sort sort) {
			this.sort = sort;
		}

		String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		String tag() {
			return TRAIT_TAG + key();
		}

		/** The two can't go together in one captain. */
		boolean clashes(Trait other) {
			return pair(other, ARROW_PROOF, SOFT_TO_ARROWS) || pair(other, FIRE_BORN, BURNS_EASILY) || pair(other, FIRE_BORN, FEARS_FIRE)
				|| pair(other, WATCHFUL, BLIND_SIDE) || pair(other, IRON_JAW, GLASS_JAW) || pair(other, IRON_CLAD, HEAVY_FOOTED)
				|| pair(other, PACK_LEADER, FEARS_BEASTS) || pair(other, BOG_IRON, IRON_CLAD) || pair(other, HATES_FIRE_MAGES, FEARS_FIRE)
				|| pair(other, NEVER_SLEEPS, SOT)
				// a heavy one doesn't slip round behind you; one who fears fire doesn't throw it
				|| pair(other, NINJA, HEAVY_FOOTED) || pair(other, NINJA, IRON_CLAD) || pair(other, GHASTLY, FEARS_FIRE);
		}

		private boolean pair(Trait other, Trait a, Trait b) {
			return this == a && other == b || this == b && other == a;
		}

		static @Nullable Trait parse(String key) {
			for (Trait t : values()) {
				if (t.key().equals(key)) {
					return t;
				}
			}
			return null;
		}
	}

	/** One player's meetings with a captain: how many, how the last went ({@code met}, {@code fled}, {@code beaten}, {@code spared}, {@code killed}, {@code questioned}), and when. */
	record Meeting(int times, String last, long when) {
		static final Codec<Meeting> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("times").forGetter(Meeting::times),
				Codec.STRING.fieldOf("last").forGetter(Meeting::last),
				Codec.LONG.fieldOf("when").forGetter(Meeting::when))
			.apply(i, Meeting::new));
	}

	/**
	 * A captain: his id, tribe, name (with his byname), rank, traits, the camp he's posted to (−1 none), his body in the
	 * world, whether he's a camp's chief (his body is the chief's), whether he's fallen, the head he wears (a player's id,
	 * or empty), the players he's killed, and his meetings by player id; (patch 4) when a fallen captain comes back (game
	 * time, −1 never), the parts he came back without (Powers' part names), and his blood brother (a captain id, or empty).
	 */
	public record Captain(String id, String tribe, String name, int rank, List<String> traits, int post, Optional<UUID> body, boolean chief, boolean fallen,
		String trophy, List<String> slain, Map<String, Meeting> met, long back, List<String> scars, String brother) {
		static final Codec<Captain> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("id").forGetter(Captain::id),
				Codec.STRING.fieldOf("tribe").forGetter(Captain::tribe),
				Codec.STRING.fieldOf("name").forGetter(Captain::name),
				Codec.INT.fieldOf("rank").forGetter(Captain::rank),
				Codec.STRING.listOf().fieldOf("traits").forGetter(Captain::traits),
				Codec.INT.optionalFieldOf("post", -1).forGetter(Captain::post),
				UUIDUtil.STRING_CODEC.optionalFieldOf("body").forGetter(Captain::body),
				Codec.BOOL.optionalFieldOf("chief", false).forGetter(Captain::chief),
				Codec.BOOL.optionalFieldOf("fallen", false).forGetter(Captain::fallen),
				Codec.STRING.optionalFieldOf("trophy", "").forGetter(Captain::trophy),
				Codec.STRING.listOf().optionalFieldOf("slain", List.of()).forGetter(Captain::slain),
				Codec.unboundedMap(Codec.STRING, Meeting.CODEC).optionalFieldOf("met", Map.of()).forGetter(Captain::met),
				Codec.LONG.optionalFieldOf("back", -1L).forGetter(Captain::back),
				Codec.STRING.listOf().optionalFieldOf("scars", List.of()).forGetter(Captain::scars),
				Codec.STRING.optionalFieldOf("brother", "").forGetter(Captain::brother))
			.apply(i, Captain::new));

		/** A new captain, standing. */
		static Captain of(String id, String tribe, String name, int rank, List<String> traits, int post, @Nullable UUID body, boolean chief) {
			return new Captain(id, tribe, name, rank, traits, post, Optional.ofNullable(body), chief, false, "", List.of(), Map.of(), -1L, List.of(), "");
		}

		boolean has(Trait t) {
			return traits.contains(t.key());
		}

		Captain withBody(@Nullable UUID uuid) {
			return new Captain(id, tribe, name, rank, traits, post, Optional.ofNullable(uuid), chief, fallen, trophy, slain, met, back, scars, brother);
		}

		Captain withPost(int camp, boolean asChief) {
			return new Captain(id, tribe, name, rank, traits, camp, body, asChief, fallen, trophy, slain, met, back, scars, brother);
		}

		/** Fallen; back at {@code when} (−1: for good), without {@code lost} parts besides those he'd lost before. */
		Captain fell(long when, List<String> lost) {
			List<String> all = new ArrayList<>(scars);
			for (String part : lost) {
				if (!all.contains(part)) {
					all.add(part);
				}
			}
			return new Captain(id, tribe, name, rank, traits, post, Optional.empty(), chief && when < 0, true, trophy, slain, met, when, List.copyOf(all), brother);
		}

		/** Back from the dead, posted to {@code camp}. */
		Captain returned(int camp) {
			return new Captain(id, tribe, name, rank, traits, camp, Optional.empty(), false, false, trophy, slain, met, -1L, scars, brother);
		}

		Captain met(UUID player, Meeting m) {
			Map<String, Meeting> all = new HashMap<>(met);
			all.put(player.toString(), m);
			return new Captain(id, tribe, name, rank, traits, post, body, chief, fallen, trophy, slain, Map.copyOf(all), back, scars, brother);
		}

		Captain climbed(int newRank, List<String> newTraits, String head, List<String> newSlain) {
			return new Captain(id, tribe, name, newRank, newTraits, post, body, chief, fallen, head, newSlain, met, back, scars, brother);
		}

		Captain renamed(String newName) {
			return new Captain(id, tribe, newName, rank, traits, post, body, chief, fallen, trophy, slain, met, back, scars, brother);
		}

		/** (0.7.616) With {@code newScars} for the parts he's lost and the marks he carries. */
		Captain scarred(List<String> newScars) {
			return new Captain(id, tribe, name, rank, traits, post, body, chief, fallen, trophy, slain, met, back, newScars, brother);
		}

		Captain brothered(String other) {
			return new Captain(id, tribe, name, rank, traits, post, body, chief, fallen, trophy, slain, met, back, scars, other);
		}
	}

	/** On the Overworld: every captain by id. Saved. */
	static final AttachmentType<Map<String, Captain>> CAPTAINS = AttachmentRegistry.create(JaymosKingdoms.id("captains"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Captain.CODEC)));
	/** On the Overworld: tribe → when its last captain rose; tribe → the seat camp it last had. Saved. */
	static final AttachmentType<Map<String, Long>> RISEN = AttachmentRegistry.create(JaymosKingdoms.id("captains_risen"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	static final AttachmentType<Map<String, Integer>> SEATS = AttachmentRegistry.create(JaymosKingdoms.id("captains_seats"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));
	/** On the Overworld: camps whose store has been given a chief's orders. Saved. */
	static final AttachmentType<List<Integer>> ORDERED = AttachmentRegistry.create(JaymosKingdoms.id("captains_ordered"),
		builder -> builder.persistent(Codec.INT.listOf()));
	/** On a player: the captains sworn to kill them (ids). Saved, kept through death. */
	static final AttachmentType<List<String>> SWORN = AttachmentRegistry.create(JaymosKingdoms.id("sworn_foes"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());
	/** On a player: what they know of each captain (id → trait keys). Saved, kept through death. */
	static final AttachmentType<Map<String, List<String>>> KNOWN = AttachmentRegistry.create(JaymosKingdoms.id("captains_known"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING.listOf())).copyOnDeath());

	/** A fight between a captain and a player: its last blow, and whether the player had him down. */
	private static final class Fight {
		long last;
		boolean downed;
	}

	/** Captain id → player → their fight (kept in memory). */
	private static final Map<String, Map<UUID, Fight>> FIGHTS = new HashMap<>();
	/** A captain's body → until when he runs, where from, and when his fear can take him again. */
	private static final Map<UUID, Long> FEARED = new HashMap<>(), FEAR_READY = new HashMap<>();
	private static final Map<UUID, Vec3> FEARED_FROM = new HashMap<>();
	/** Bodies who've rallied in this fight, or got back up (hard to kill). */
	private static final Set<UUID> RALLIED = new HashSet<>(), GOT_UP = new HashSet<>();
	/** A killer in his scene over a player's body: until when (game time), and where the body lies. */
	private static final Map<UUID, Long> SCENE = new HashMap<>();
	private static final Map<UUID, Vec3> SCENE_AT = new HashMap<>();
	/** (0.7.584) A player in a captain's first-meeting film: until when (game time) no harm comes to them. */
	private static final Map<UUID, Long> FILMED = new HashMap<>();
	/** (2026-11-19) A player → when their last introduction scene ended (game time), and the captains' bodies standing in it. */
	private static final Map<UUID, Long> INTRODUCED = new HashMap<>();
	private static final Map<UUID, List<UUID>> CAST = new HashMap<>();

	/** Something to do a few ticks on (server tick count), kept in memory. */
	private record Later(int due, Runnable what) {
	}

	private static final List<Later> LATER = new ArrayList<>();

	/** (0.7.614, Rivals) Timid captains who've already called their own to this fight. */
	private static final Set<UUID> CALLED = new HashSet<>();
	/** (0.7.614, Rivals) Spiteful captains' grudges already sworn: captain id → players. */
	private static final Map<String, Set<UUID>> SPITE = new HashMap<>();

	private Captains() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY == 0) {
				tick(Factions.level(server));
			}
			if (!LATER.isEmpty()) {
				List<Later> due = new ArrayList<>();
				LATER.removeIf(l -> l.due() <= server.getTickCount() && due.add(l));
				due.forEach(l -> l.what().run());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FIGHTS.clear();
			SCENE.clear();
			SCENE_AT.clear();
			FILMED.clear();
			INTRODUCED.clear();
			CAST.clear();
			LATER.clear();
			FEARED.clear();
			FEAR_READY.clear();
			FEARED_FROM.clear();
			RALLIED.clear();
			GOT_UP.clear();
			CALLED.clear();
			SPITE.clear();
		});
		// (0.7.614, Rivals) captains who aren't one of a settlement's workers (camp illagers, the risen dead, the Hornkin) take
		// their step here, as workers take theirs from Workers.step
		ServerTickEvents.END_LEVEL_TICK.register(Captains::otherSteps);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			String id = idOf(entity);
			if (id == null) {
				// (one of a side that's short of stores carries poorer kit)
				Sides.kit(entity, level);
				// (0.7.614, Rivals) a monster that may rise as a captain from the land
				Rivals.loaded(entity, level);
				return;
			}
			Captain c = get(level.getServer(), id);
			if (c == null || c.fallen()) {
				// (a captain who fell, or a body left from before he moved on)
				if (!(entity instanceof Worker w && Greenskins.chief(w.role()))) {
					entity.discard();
				}
				return;
			}
			if (SwornCaptains.free(level.getServer(), id) && !c.body().map(entity.getUUID()::equals).orElse(false)) {
				// (4b) a sworn captain's old body, left behind (he's been sent for since, or is away on his lord's errand)
				entity.discard();
				return;
			}
			Entity other = c.body().map(level::getEntity).orElse(null);
			if (other != null && other != entity && other.isAlive()) {
				// (two of him: the one already about stays)
				entity.discard();
			} else if (other == null) {
				put(level.getServer(), c.withBody(entity.getUUID()));
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register(Captains::died);
		CaptainWays.register();
		GiftEaters.register();
		CaptainSchemes.register();
		CaptainGround.register();
		Ladders.register();
		Banes.register();
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(Captains::filmHarm);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> hurt(victim, source, taken, blocked));
		UseItemCallback.EVENT.register((player, level, hand) -> {
			ItemStack held = player.getItemInHand(hand);
			if (player instanceof ServerPlayer sp) {
				readOrders(sp, held);
			}
			return InteractionResult.PASS;
		});
	}

	// ---- who they are ------------------------------------------------------------------------------------------------------

	/** {@code e} is a captain's body. */
	public static boolean is(Entity e) {
		return e.entityTags().contains(TAG);
	}

	/** {@code e} is a captain with {@code t}. */
	public static boolean has(Entity e, Trait t) {
		return e.entityTags().contains(t.tag());
	}

	/** The captain id {@code e} carries, or null. */
	static @Nullable String idOf(Entity e) {
		for (String tag : e.entityTags()) {
			if (tag.startsWith(ID_TAG)) {
				return tag.substring(ID_TAG.length());
			}
		}
		return null;
	}

	static Map<String, Captain> all(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(CAPTAINS, Map.of());
	}

	public static @Nullable Captain get(MinecraftServer server, String id) {
		return all(server).get(id);
	}

	static void put(MinecraftServer server, Captain c) {
		Map<String, Captain> all = new HashMap<>(all(server));
		all.put(c.id(), c);
		Factions.level(server).setAttached(CAPTAINS, Map.copyOf(all));
	}

	/**
	 * {@code player} is born again: no captain remembers having met them — their meetings are forgotten in
	 * every captain's memory (captains_known on the player goes with Mortality's wipe). From LifeStory's
	 * reincarnation only.
	 */
	static void forgetPlayer(MinecraftServer server, ServerPlayer player) {
		String id = player.getUUID().toString();
		Map<String, Captain> all = new HashMap<>(all(server));
		boolean changed = false;
		for (java.util.Map.Entry<String, Captain> e : all.entrySet()) {
			Captain c = e.getValue();
			if (!c.met().containsKey(id)) {
				continue;
			}
			Map<String, Meeting> met = new HashMap<>(c.met());
			met.remove(id);
			all.put(c.id(), new Captain(c.id(), c.tribe(), c.name(), c.rank(), c.traits(), c.post(), c.body(), c.chief(),
					c.fallen(), c.trophy(), c.slain(), Map.copyOf(met), c.back(), c.scars(), c.brother()));
			changed = true;
		}
		if (changed) {
			Factions.level(server).setAttached(CAPTAINS, Map.copyOf(all));
		}
	}

	/** {@code tribe}'s captains still standing, strongest first. */
	static List<Captain> of(MinecraftServer server, String tribe) {
		List<Captain> out = new ArrayList<>();
		for (Captain c : all(server).values()) {
			if (!c.fallen() && c.tribe().equals(tribe) && !SwornCaptains.free(server, c.id())) {
				out.add(c);
			}
		}
		out.sort(Comparator.comparingInt(Captain::rank).thenComparingInt(c -> c.slain().size()).reversed());
		return out;
	}

	public static @Nullable Captain of(Entity e) {
		String id = idOf(e);
		MinecraftServer server = e.level().getServer();
		return id == null || server == null ? null : get(server, id);
	}

	static List<Trait> traits(Captain c) {
		List<Trait> out = new ArrayList<>();
		for (String key : c.traits()) {
			Trait t = Trait.parse(key);
			if (t != null) {
				out.add(t);
			}
		}
		return out;
	}

	/** 2 to 4 traits: one or two strengths (and {@code extra} more), one or two weaknesses or fears. */
	private static List<String> roll(RandomSource random, int extra) {
		List<Trait> picked = new ArrayList<>();
		int strengths = 1 + random.nextInt(2) + extra, flaws = 1 + random.nextInt(2);
		for (int n = 0; n < 40 && (strengths > 0 || flaws > 0); n++) {
			Trait t = Trait.values()[random.nextInt(Trait.values().length)];
			boolean strong = t.sort == Sort.STRENGTH;
			if (t == Trait.DEATHLESS || t == Trait.GIFT_EATER || t.sort == Sort.MOVE || (strong ? strengths : flaws) <= 0 || picked.contains(t) || picked.stream().anyMatch(t::clashes)) {
				continue;
			}
			picked.add(t);
			if (strong) {
				strengths--;
			} else {
				flaws--;
			}
		}
		return picked.stream().map(Trait::key).toList();
	}

	/** (0.7.614, Rivals) A new captain's traits on {@code server}: more strengths as the world's floor rises. */
	static List<String> roll(MinecraftServer server, RandomSource random) {
		return roll(random, Rivals.extraStrengths(server));
	}

	/** A strength {@code c} hasn't yet (and that doesn't clash with his traits), or null. */
	static @Nullable Trait newStrength(Captain c, RandomSource random) {
		List<Trait> have = traits(c), open = new ArrayList<>();
		for (Trait t : Trait.values()) {
			if (t.sort == Sort.STRENGTH && t != Trait.DEATHLESS && t != Trait.GIFT_EATER && !have.contains(t) && have.stream().noneMatch(t::clashes)) {
				open.add(t);
			}
		}
		return open.isEmpty() ? null : open.get(random.nextInt(open.size()));
	}

	/** A new captain's name: one of his kind's names and a byname ({@link Rivals#rollName}). */
	private static String rollName(String tribe, RandomSource random) {
		return Rivals.rollName(tribe, random);
	}

	static String newId(RandomSource random) {
		return Long.toString(random.nextLong() & Long.MAX_VALUE, 36);
	}

	// ---- every so often: the ladders filled, the posted shown, kings crowned, orders left -----------------------------

	private static void tick(ServerLevel level) {
		MinecraftServer server = level.getServer();
		Map<Integer, Faction> near = new HashMap<>();
		Set<String> tribes = new HashSet<>();
		for (Faction camp : Factions.all(server, FactionType.BARBARIAN)) {
			Camps.CampData data = camp.fallen() ? null : Camps.data(server, camp.id());
			String tribe = data == null || data.clearedAt() >= 0 ? null : Rivals.of(server, camp.id());
			BlockPos center = data == null ? null : data.center();
			if (tribe == null || level.getNearestPlayer(center.getX(), center.getY(), center.getZ(), POST_NEAR, false) == null) {
				continue;
			}
			near.put(camp.id(), camp);
			tribes.add(tribe);
		}
		for (String tribe : tribes) {
			fill(level, tribe);
		}
		returns(level);
		days(level);
		seats(level);
		GiftEaters.pick(level);
		// ((0.7.617, Rivals patch 2) bodyguards, plants)
		CaptainSchemes.tick(level);
		// ((0.7.618, Rivals patch 3) the ground they hold: tolls, robbed caravans)
		CaptainGround.tick(level);
		for (Captain c : List.copyOf(all(server).values())) {
			if (CaptainSchemes.away(server, c.id())) {
				// ((0.7.617) planted among a town's folk)
				continue;
			}
			if (SwornCaptains.free(server, c.id())) {
				// (4b) sworn to a player: at their side, or away on their business
				continue;
			}
			Faction camp = c.fallen() ? null : near.get(c.post());
			if (camp == null && !c.fallen() && tribes.contains(c.tribe()) && !standing(server, c.post())) {
				// (his camp is gone: he goes to another of the tribe's)
				repost(server, c);
			} else if (camp != null) {
				embody(level, c, camp);
			}
		}
		orders(level, near);
	}

	/** Camp {@code id} still stands (not fallen, not cleared). */
	private static boolean standing(MinecraftServer server, int id) {
		Faction f = id < 0 ? null : Factions.get(server, id);
		Camps.CampData data = f == null || f.fallen() ? null : Camps.data(server, id);
		return data != null && data.clearedAt() < 0;
	}

	/** {@code tribe}'s ladder filled: all at once the first time, then one new captain a day. */
	private static void fill(ServerLevel level, String tribe) {
		MinecraftServer server = level.getServer();
		List<Captain> standing = of(server, tribe);
		Map<String, Long> risen = level.getAttachedOrElse(RISEN, Map.of());
		long now = level.getGameTime();
		Long last = risen.get(tribe);
		int ladder = Rivals.ladder(server);
		if (standing.size() >= ladder || last != null && now - last < RISE_GAP) {
			return;
		}
		if (last != null && !Sides.hires(server, tribe)) {
			// (its strongbox is empty: nobody new takes its pay today)
			Map<String, Long> waited = new HashMap<>(risen);
			waited.put(tribe, now);
			level.setAttached(RISEN, Map.copyOf(waited));
			return;
		}
		List<Faction> camps = Rivals.camps(server, tribe);
		if (camps.isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		int count = last == null ? ladder - standing.size() : 1;
		for (int i = 0; i < count; i++) {
			Captain c = Captain.of(newId(random), tribe, rollName(tribe, random), Rivals.startRank(server, random), roll(server, random),
				quietest(server, tribe, camps), null, false);
			// (patch 4) now and then a blood brother among those already standing
			List<Captain> free = of(server, tribe).stream().filter(x -> x.brother().isEmpty() && !x.chief()).toList();
			if (!free.isEmpty() && random.nextFloat() < BROTHER_CHANCE) {
				Captain other = free.get(random.nextInt(free.size()));
				put(server, other.brothered(c.id()));
				c = c.brothered(other.id());
			}
			put(server, c);
		}
		Map<String, Long> fresh = new HashMap<>(risen);
		fresh.put(tribe, now);
		level.setAttached(RISEN, Map.copyOf(fresh));
	}

	/** The camp of {@code camps} with the fewest of {@code tribe}'s captains posted to it. */
	static int quietest(MinecraftServer server, String tribe, List<Faction> camps) {
		Map<Integer, Integer> posted = new HashMap<>();
		for (Captain c : of(server, tribe)) {
			posted.merge(c.post(), 1, Integer::sum);
		}
		Faction best = camps.getFirst();
		for (Faction f : camps) {
			if (posted.getOrDefault(f.id(), 0) < posted.getOrDefault(best.id(), 0)) {
				best = f;
			}
		}
		return best.id();
	}

	private static void repost(MinecraftServer server, Captain c) {
		List<Faction> camps = Rivals.camps(server, c.tribe());
		put(server, camps.isEmpty() ? c.withPost(-1, false).withBody(null) : c.withPost(quietest(server, c.tribe(), camps), false).withBody(null));
	}

	/** {@code c}, posted to {@code camp} with a player near: about in the world (mustered if he isn't). */
	private static void embody(ServerLevel level, Captain c, Faction camp) {
		MinecraftServer server = level.getServer();
		Camps.CampData data = Camps.data(server, camp.id());
		if (data == null) {
			return;
		}
		BlockPos center = data.center();
		Entity body = c.body().map(level::getEntity).orElse(null);
		if (body != null && body.isAlive()) {
			return;
		}
		AABB around = new AABB(center).inflate(96.0);
		if (c.chief()) {
			List<Worker> found = Workers.near(level, around, w -> w.factionId() == camp.id() && Greenskins.chief(w.role()) && w.mob().isAlive());
			if (!found.isEmpty()) {
				bind(level, c, found.getFirst().mob());
				return;
			}
		} else {
			// ((0.7.614) a camp illager is no worker: any body that carries his id)
			List<Mob> found = level.getEntitiesOfClass(Mob.class, around, m -> m.isAlive() && c.id().equals(idOf(m)));
			if (!found.isEmpty()) {
				bind(level, c, found.getFirst());
				return;
			}
		}
		if (c.chief() || !com.jaymoskingdoms.Loaded.made(level, center) || level.getNearestPlayer(center.getX(), center.getY(), center.getZ(), MUSTER_HIDE, false) != null) {
			return;
		}
		muster(level, c, camp, center, center, HOME_RADIUS);
	}

	/** {@code c} as one of {@code camp}'s, at it ({@link Rivals#muster}: his side's kind), dressed and built for his rank. */
	private static void muster(ServerLevel level, Captain c, Faction camp, BlockPos center, BlockPos home, int radius) {
		PathfinderMob mob = Rivals.muster(level, c, camp, center, home, radius);
		if (mob == null) {
			return;
		}
		build(mob, c.rank());
		if (c.has(Trait.DEATHLESS)) {
			deathless(mob);
		}
		mob.setPersistenceRequired();
		bind(level, c, mob);
	}

	/** His build for {@code rank}: bigger, tougher and harder-hitting than his kind. */
	static void build(PathfinderMob mob, int rank) {
		AttributeInstance size = mob.getAttribute(Attributes.SCALE);
		if (size != null) {
			size.setBaseValue(size.getBaseValue() * (SCALE_BASE + SCALE_PER_RANK * rank));
		}
		// ((0.7.614, Rivals) tougher and harder-hitting as the world's floor rises)
		MinecraftServer server = mob.level().getServer();
		AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(health.getBaseValue() * (HEALTH_BASE + HEALTH_PER_RANK * rank) * Rivals.tierHealth(server));
		}
		AttributeInstance damage = mob.getAttribute(Attributes.ATTACK_DAMAGE);
		if (damage != null) {
			damage.setBaseValue(damage.getBaseValue() + DAMAGE_PER_RANK * rank + Rivals.tierDamage(server));
		}
		mob.setHealth(mob.getMaxHealth());
	}

	/** (Andy) A raised captain's build: tougher, harder-hitting, a little bigger. */
	static void deathless(PathfinderMob mob) {
		AttributeInstance size = mob.getAttribute(Attributes.SCALE);
		if (size != null) {
			size.setBaseValue(size.getBaseValue() * DEATHLESS_SCALE);
		}
		AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(health.getBaseValue() * DEATHLESS_HEALTH);
		}
		AttributeInstance damage = mob.getAttribute(Attributes.ATTACK_DAMAGE);
		if (damage != null) {
			damage.setBaseValue(damage.getBaseValue() + DEATHLESS_DAMAGE);
		}
		AttributeInstance shove = mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
		if (shove != null) {
			shove.setBaseValue(Math.max(shove.getBaseValue(), 0.6));
		}
		mob.setHealth(mob.getMaxHealth());
	}

	/**
	 * (0.7.614, Rivals) The raised dead fear nothing: their captains are Deathless, every one. A new one fights as the dead he
	 * rose from (Andy: "they should fight the same as their counterparts at default only learning as they progress"): no
	 * strengths or moves yet, only what he gains as he climbs (one of the Hollow or of the dead who killed a player, {@link HollowCaptains}).
	 */
	static Captain raisedDead(Captain c) {
		List<String> traits = new ArrayList<>(c.traits());
		traits.removeIf(k -> {
			Trait t = Trait.parse(k);
			return t != null && (t.sort == Sort.FEAR || t.sort == Sort.STRENGTH || t.sort == Sort.MOVE);
		});
		if (!traits.contains(Trait.DEATHLESS.key())) {
			traits.add(Trait.DEATHLESS.key());
		}
		return c.climbed(c.rank(), List.copyOf(traits), c.trophy(), c.slain());
	}

	/** (0.7.614, Rivals) One of {@code ladder}'s standing, unsworn, with no body: a captain due back in the next of his kind. */
	static @Nullable Captain waiting(MinecraftServer server, String ladder) {
		for (Captain c : of(server, ladder)) {
			if (c.body().isEmpty() && c.post() < 0 && !c.chief()) {
				return c;
			}
		}
		return null;
	}

	/** (0.7.614, Rivals) {@code c} in {@code mob} from now on: built, dressed and bound. */
	public static void embodyIn(ServerLevel level, Captain c, PathfinderMob mob) {
		if (Rivals.side(c.tribe()).bane()) {
			// ((0.7.621) its own element weapon)
			Banes.gear(mob, c, c.rank(), Rivals.side(c.tribe()));
		} else {
			Rivals.gear(mob, c.rank(), Rivals.side(c.tribe()));
		}
		build(mob, c.rank());
		if (c.has(Trait.DEATHLESS)) {
			deathless(mob);
		}
		mob.setPersistenceRequired();
		bind(level, c, mob);
	}

	/** (0.7.614, Rivals) A new captain of {@code ladder} rises in {@code mob}, one of the kind that walks its land. */
	static void riseFrom(ServerLevel level, String ladder, PathfinderMob mob) {
		MinecraftServer server = level.getServer();
		Map<String, Long> risen = Factions.level(server).getAttachedOrElse(RISEN, Map.of());
		long now = Factions.level(server).getGameTime();
		Long last = risen.get(ladder);
		if (last != null && now - last < RISE_GAP) {
			return;
		}
		RandomSource random = level.getRandom();
		Captain c = Captain.of(newId(random), ladder, rollName(ladder, random), Rivals.startRank(server, random), roll(server, random), -1, null, false);
		if (Rivals.side(ladder) == Rivals.Side.RAISED) {
			c = raisedDead(c);
		}
		put(server, c);
		Map<String, Long> fresh = new HashMap<>(risen);
		fresh.put(ladder, now);
		Factions.level(server).setAttached(RISEN, Map.copyOf(fresh));
		embodyIn(level, c, mob);
	}

	/** One rank more on {@code mob}'s build. */
	private static void climb(LivingEntity mob) {
		AttributeInstance size = mob.getAttribute(Attributes.SCALE);
		if (size != null) {
			size.setBaseValue(size.getBaseValue() + SCALE_PER_RANK);
		}
		AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(health.getBaseValue() * (1.0 + HEALTH_PER_RANK / HEALTH_BASE));
		}
		AttributeInstance damage = mob.getAttribute(Attributes.ATTACK_DAMAGE);
		if (damage != null) {
			damage.setBaseValue(damage.getBaseValue() + DAMAGE_PER_RANK);
		}
		mob.heal(mob.getMaxHealth());
	}

	/** {@code mob} is {@code c} from now on: his name, his tags, the head he wears. */
	static void bind(ServerLevel level, Captain c, LivingEntity mob) {
		bind(level, c, mob, true);
	}

	/** As {@link #bind}; {@code dress}: the head he wears goes on now (else at his scene's height, {@link #slew}). */
	private static void bind(ServerLevel level, Captain c, LivingEntity mob, boolean dress) {
		// ((0.7.616) rank 4 and up: a move of his own)
		c = CaptainWays.withMove(c, mob.getRandom());
		McaCompat.rename(mob, c.name());
		for (String tag : List.copyOf(mob.entityTags())) {
			if (tag.startsWith(ID_TAG) || tag.startsWith(TRAIT_TAG)) {
				mob.removeTag(tag);
			}
		}
		mob.addTag(TAG);
		mob.addTag(ID_TAG + c.id());
		// ((0.7.614, Rivals) he keeps his temperament whatever body he's in)
		Rivals.temper(level, c, mob);
		for (Trait t : traits(c)) {
			mob.addTag(t.tag());
		}
		if (dress) {
			trophy(mob, c);
		}
		// (patch 4) back from the dead without what he lost
		for (String part : c.scars()) {
			int bit = switch (part) {
				case "right_arm" -> 2;
				case "left_arm" -> 4;
				case "right_leg" -> 8;
				case "left_leg" -> 16;
				default -> 0;
			};
			if (bit != 0 && !mob.entityTags().contains(MISSING_TAG + part)) {
				PowersCompat.bornWithout(mob, bit);
			}
		}
		// ((0.7.616) his iron, his shield, his marks)
		CaptainWays.dress(c, mob);
		put(level.getServer(), c.withBody(mob.getUUID()));
	}

	/** The head of the last player he killed, worn (it drops when he dies). */
	private static void trophy(LivingEntity mob, Captain c) {
		if (c.trophy().isEmpty() || mob.getItemBySlot(EquipmentSlot.HEAD).is(Items.PLAYER_HEAD)) {
			return;
		}
		ItemStack head = new ItemStack(Items.PLAYER_HEAD);
		try {
			head.set(DataComponents.PROFILE, ResolvableProfile.createUnresolved(UUID.fromString(c.trophy())));
		} catch (IllegalArgumentException e) {
			return;
		}
		mob.setItemSlot(EquipmentSlot.HEAD, head);
		if (mob instanceof Mob m) {
			m.setDropChance(EquipmentSlot.HEAD, 1.0F);
		}
	}

	/** A king fell (his tribe has another seat): the strongest of its captains takes it, as its chief from now on. */
	private static void seats(ServerLevel level) {
		MinecraftServer server = level.getServer();
		Set<String> tribes = new HashSet<>();
		for (Captain c : all(server).values()) {
			if (!c.fallen() && Rivals.tribe(c.tribe())) {
				tribes.add(c.tribe());
			}
		}
		Map<String, Integer> seats = level.getAttachedOrElse(SEATS, Map.of());
		Map<String, Integer> fresh = null;
		for (String tribe : tribes) {
			Faction seat = Rivals.seat(server, tribe);
			int now = seat == null ? -1 : seat.id();
			Integer was = seats.get(tribe);
			if (was != null && was == now) {
				continue;
			}
			if (fresh == null) {
				fresh = new HashMap<>(seats);
			}
			fresh.put(tribe, now);
			if (was != null && was >= 0 && now >= 0) {
				crown(level, tribe, seat);
			}
		}
		if (fresh != null) {
			level.setAttached(SEATS, Map.copyOf(fresh));
		}
	}

	private static void crown(ServerLevel level, String tribe, Faction seat) {
		MinecraftServer server = level.getServer();
		for (Captain c : of(server, tribe)) {
			if (c.chief() && c.post() == seat.id()) {
				// (the chief there is one of them already)
				return;
			}
		}
		Captain heir = of(server, tribe).stream().filter(c -> !c.chief()).findFirst().orElse(null);
		if (heir == null) {
			return;
		}
		Entity old = heir.body().map(level::getEntity).orElse(null);
		if (old != null) {
			level.sendParticles(ParticleTypes.POOF, old.getX(), old.getY() + 1.0, old.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
			old.discard();
		}
		put(server, heir.withPost(seat.id(), true).withBody(null));
		Post.news(server, Component.translatable("news.jaymoskingdoms.captain.crowned", heir.name(), Rivals.name(tribe)));
	}

	/** A chief's orders in every camp's store that hasn't had them: a page giving away one of a captain's traits. */
	private static void orders(ServerLevel level, Map<Integer, Faction> near) {
		MinecraftServer server = level.getServer();
		List<Integer> ordered = level.getAttachedOrElse(ORDERED, List.of());
		Set<Integer> fresh = null;
		for (Faction camp : near.values()) {
			String tribe = ordered.contains(camp.id()) ? null : Rivals.of(server, camp.id());
			List<Captain> captains = tribe == null ? List.of() : of(server, tribe);
			if (captains.isEmpty() || !Storage.loaded(level, camp)) {
				continue;
			}
			Captain c = captains.stream().filter(x -> x.post() == camp.id()).findFirst().orElse(captains.get(level.getRandom().nextInt(captains.size())));
			List<Trait> traits = traits(c);
			if (traits.isEmpty()) {
				continue;
			}
			Trait t = traits.get(level.getRandom().nextInt(traits.size()));
			if (Storage.put(level, camp, ordersBook(c, t)).isEmpty()) {
				if (fresh == null) {
					fresh = new HashSet<>(ordered);
				}
				fresh.add(camp.id());
			}
		}
		if (fresh != null) {
			level.setAttached(ORDERED, List.copyOf(fresh));
		}
	}

	private static ItemStack ordersBook(Captain c, Trait t) {
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		List<Filterable<Component>> pages = List.of(Filterable.passThrough(Dialects.trTribe(c.tribe(), "book.jaymoskingdoms.captain_orders.page",
			Component.literal(c.name()), told(c, t))));
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Orders"), "", 0, pages, true));
		book.set(DataComponents.CUSTOM_NAME, Component.translatable("item.jaymoskingdoms.captain_orders"));
		CompoundTag tag = new CompoundTag();
		tag.putString(ORDERS_CAPTAIN, c.id());
		tag.putString(ORDERS_TRAIT, t.key());
		// ((0.7.490) the Lore Codex files it, one of each)
		tag.putString(LoreBooks.KEY, "orders:" + c.id() + ":" + t.key());
		book.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return book;
	}

	// ---- his day -------------------------------------------------------------------------------------------------------

	/**
	 * (From {@code Workers.step}) a captain's step: his fears, rage and rally, the players he meets, the head he wears;
	 * on a hunting band, the trail. True if this was his step (his brain waits).
	 */
	public static boolean step(ServerLevel level, Worker w) {
		Captain c = of(w.mob());
		if (c == null || c.fallen()) {
			return false;
		}
		if (stepMob(level, w.mob(), c)) {
			return true;
		}
		return Tribes.hunter(w.mob()) && Tribes.hunterStep(level, w);
	}

	/** (0.7.614, Rivals) Every so often: the step of each captain whose body isn't one of a settlement's workers. */
	private static void otherSteps(ServerLevel level) {
		MinecraftServer server = level.getServer();
		Map<String, Captain> all = all(server);
		if (all.isEmpty()) {
			return;
		}
		for (Captain c : List.copyOf(all.values())) {
			if (c.fallen() || c.body().isEmpty() || SwornCaptains.free(server, c.id())) {
				continue;
			}
			if (level.getEntity(c.body().get()) instanceof PathfinderMob mob && !(mob instanceof Worker) && mob.isAlive()) {
				stepMob(level, mob, c);
			}
		}
	}

	/** A captain's own step, worker or not. True while it is his (his brain or goals wait). */
	private static boolean stepMob(ServerLevel level, PathfinderMob mob, Captain c) {
		if (Downed.isDowned(mob)) {
			Map<UUID, Fight> fights = FIGHTS.get(c.id());
			if (fights != null) {
				fights.values().forEach(f -> f.downed = true);
			}
			return false;
		}
		long now = level.getGameTime();
		Long scene = SCENE.get(mob.getUUID());
		if (scene != null && now < scene) {
			// (his scene over a player's body: he stands over it)
			mob.getNavigation().stop();
			Vec3 body = SCENE_AT.get(mob.getUUID());
			if (body != null) {
				mob.getLookControl().setLookAt(body.x, body.y, body.z);
			}
			return true;
		}
		if (scene != null) {
			SCENE.remove(mob.getUUID());
			SCENE_AT.remove(mob.getUUID());
		}
		if (afraid(level, mob, now)) {
			return true;
		}
		LivingEntity target = Rulers.target(mob);
		MinecraftServer server = level.getServer();
		if (has(mob, Trait.BLOOD_RAGE) && target != null && mob.getHealth() < mob.getMaxHealth() * RAGE_AT && mob.tickCount % 20 == 0) {
			mob.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 40, 1, false, true));
			mob.addEffect(new MobEffectInstance(MobEffects.SPEED, 40, 0, false, true));
		} else if (target != null && mob.tickCount % 20 == 0 && Rivals.is(server, c, Temperaments.Temperament.HOTHEADED)) {
			// ((0.7.614) a hothead fights in a rage from the first blow, if a lesser one)
			mob.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 40, 0, false, true));
		}
		if (has(mob, Trait.RALLYING) && target != null && RALLIED.add(mob.getUUID())) {
			rally(level, mob, target);
		} else if (target == null && mob.tickCount % 200 == 0) {
			RALLIED.remove(mob.getUUID());
			CALLED.remove(mob.getUUID());
		}
		if (target instanceof ServerPlayer && Rivals.is(server, c, Temperaments.Temperament.TIMID) && CALLED.add(mob.getUUID())) {
			// ((0.7.614) a timid one calls the rest and keeps back a while before he comes on)
			call(level, mob, target);
			return true;
		}
		GiftEaters.step(level, mob, target);
		// ((0.7.617) a bodyguard keeps by his boss)
		CaptainSchemes.step(level, mob, c, target);
		if (CaptainWays.step(level, mob, c, target)) {
			// ((0.7.616) his move holds him)
			return true;
		}
		if (has(mob, Trait.DEATHLESS) && mob.tickCount % 8 == 0) {
			// (raised: the corruption that holds him together)
			level.sendParticles(mob.getRandom().nextBoolean() ? ParticleTypes.SOUL : ParticleTypes.SMOKE, mob.getRandomX(0.6), mob.getRandomY(), mob.getRandomZ(0.6),
				1, 0.0, 0.03, 0.0, 0.01);
		}
		if (mob.tickCount % 20 == 0 && !SwornCaptains.sworn(level.getServer(), c.id())) {
			meet(level, c, mob, now);
			fights(level, c, mob, now);
			trophy(mob, c);
		}
		return false;
	}

	/** Whether {@code mob} runs from what he fears (and does). */
	private static boolean afraid(ServerLevel level, PathfinderMob mob, long now) {
		UUID id = mob.getUUID();
		Long until = FEARED.get(id);
		if (until != null && now < until) {
			flee(mob, FEARED_FROM.getOrDefault(id, mob.position()));
			return true;
		}
		if (until != null) {
			FEARED.remove(id);
			FEARED_FROM.remove(id);
		}
		if (mob.tickCount % 10 != 0 || now < FEAR_READY.getOrDefault(id, 0L)) {
			return false;
		}
		Captain c = of(mob);
		if (c != null) {
			// ((0.7.614) a brave one runs only when nearly done; a proud one not while he's above half)
			MinecraftServer server = level.getServer();
			float share = mob.getHealth() / mob.getMaxHealth();
			if (Rivals.is(server, c, Temperaments.Temperament.BRAVE) && share > BRAVE_AT || Rivals.is(server, c, Temperaments.Temperament.PROUD) && share > PROUD_AT) {
				return false;
			}
		}
		Trait fear = null;
		Vec3 from = null;
		if (has(mob, Trait.FEARS_FIRE)) {
			if (mob.isOnFire()) {
				fear = Trait.FEARS_FIRE;
				LivingEntity by = mob.getLastHurtByMob();
				from = by != null ? by.position() : mob.position();
			} else {
				LivingEntity burning = level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(FEAR_RANGE), e -> e != mob && e.isOnFire())
					.stream().findFirst().orElse(null);
				if (burning != null && burning.isOnFire()) {
					fear = Trait.FEARS_FIRE;
					from = burning.position();
				}
			}
		}
		if (fear == null && has(mob, Trait.FEARS_BEASTS)) {
			for (Entity e : level.getEntities(mob, mob.getBoundingBox().inflate(FEAR_RANGE), Captains::beast)) {
				fear = Trait.FEARS_BEASTS;
				from = e.position();
				break;
			}
		}
		if (fear == null && has(mob, Trait.FEARS_BLOOD) && mob.getHealth() < mob.getMaxHealth() * BLOOD_AT && PowersCompat.cuts(mob) > 0) {
			fear = Trait.FEARS_BLOOD;
			LivingEntity by = mob.getLastHurtByMob();
			from = by != null ? by.position() : mob.position();
		}
		if (fear == null && has(mob, Trait.GUN_SHY) && CaptainWays.gunShy(mob, now)) {
			// ((0.7.616) a shot at him or near him)
			fear = Trait.GUN_SHY;
			LivingEntity by = mob.getLastHurtByMob();
			from = by != null ? by.position() : mob.position();
		}
		if (fear == null) {
			return false;
		}
		FEARED.put(id, now + FEAR_TICKS);
		FEARED_FROM.put(id, from);
		FEAR_READY.put(id, now + FEAR_TICKS + FEAR_AGAIN);
		mob.setTarget(null);
		Speech.say(level, mob, Dialects.tr(mob, "talk.jaymoskingdoms.captain.afraid." + fear.key() + "." + mob.getRandom().nextInt(LINES)), Speech.RED, SAY_RANGE);
		flee(mob, from);
		return true;
	}

	/** What a captain who fears beasts runs from: a wolf, a bear, a ravager, or anyone on horseback. */
	private static boolean beast(Entity e) {
		if (!e.isAlive()) {
			return false;
		}
		EntityType<?> type = e.getType();
		return type == EntityTypes.WOLF || type == EntityTypes.POLAR_BEAR || type == EntityTypes.RAVAGER
			|| e instanceof AbstractHorse && e.isVehicle() || e.getVehicle() instanceof AbstractHorse;
	}

	private static void flee(PathfinderMob mob, Vec3 from) {
		mob.setTarget(null);
		if (mob.tickCount % 10 != 0 && !mob.getNavigation().isDone()) {
			return;
		}
		Vec3 away = mob.position().subtract(from);
		if (away.lengthSqr() < 0.01) {
			double angle = mob.getRandom().nextDouble() * Math.PI * 2.0;
			away = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
		}
		Vec3 to = mob.position().add(away.normalize().scale(FLEE_DISTANCE));
		mob.getNavigation().moveTo(to.x, to.y, to.z, 1.4);
	}

	/** His own near ({@link Rivals#allies}) come to his foe, fighting harder. */
	private static void rally(ServerLevel level, PathfinderMob mob, LivingEntity foe) {
		for (Mob own : Rivals.allies(level, mob, RALLY_RANGE)) {
			own.setTarget(foe);
			own.addEffect(new MobEffectInstance(MobEffects.STRENGTH, RALLY_TICKS, 0, false, true));
		}
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 1.2F, 1.1F);
		Speech.say(level, mob, Dialects.tr(mob, "talk.jaymoskingdoms.captain.rally." + mob.getRandom().nextInt(LINES)), Speech.RED, SAY_RANGE);
	}

	/** (0.7.616) {@code mob} runs from {@code from} for {@code ticks}. */
	static void scare(PathfinderMob mob, Vec3 from, int ticks) {
		long now = mob.level().getGameTime();
		FEARED.put(mob.getUUID(), now + ticks);
		FEARED_FROM.put(mob.getUUID(), from);
		FEAR_READY.put(mob.getUUID(), now + ticks + FEAR_AGAIN);
		mob.setTarget(null);
	}

	/** (0.7.614, Rivals) A timid captain calls his own near to his foe, and keeps back from it a while. */
	private static void call(ServerLevel level, PathfinderMob mob, LivingEntity foe) {
		for (Mob own : Rivals.allies(level, mob, RALLY_RANGE)) {
			own.setTarget(foe);
		}
		Speech.say(level, mob, Dialects.tr(mob, "talk.jaymoskingdoms.captain.timid.calls." + mob.getRandom().nextInt(TEMPER_LINES)), Speech.RED, SAY_RANGE);
		long now = level.getGameTime();
		FEARED.put(mob.getUUID(), now + TIMID_BACK);
		FEARED_FROM.put(mob.getUUID(), foe.position());
	}

	// ---- meetings ------------------------------------------------------------------------------------------------------

	/**
	 * Players he sees: the first time a film and his name, after that a word about last time. (2026-11-19) Andy: they saw him
	 * "from way farther than they should have realistically, it was dark and i was far above them": he only meets someone he has
	 * really noticed ({@link Senses#notices}: the light, his view cone, how far above him they are), and names himself in a scene
	 * of his own with the others near him ({@link #introduce}).
	 */
	private static void meet(ServerLevel level, Captain c, PathfinderMob mob, long now) {
		MinecraftServer server = level.getServer();
		for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, mob.getBoundingBox().inflate(MEET_RANGE),
			p -> p.isAlive() && !p.isSpectator() && !p.isCreative() && Senses.notices(mob, p, MEET_RANGE))) {
			Meeting m = c.met().get(p.getStringUUID());
			if (m != null && now - m.when() < MEET_GAP) {
				continue;
			}
			if (m == null) {
				introduce(level, c, mob, p, now);
				Captain after = get(server, c.id());
				c = after != null ? after : c;
				continue;
			}
			String last = "slain".equals(m.last()) && c.has(Trait.DEATHLESS) ? "raised" : m.last();
			Component line = Dialects.trTribe(c.tribe(), "talk.jaymoskingdoms.captain.again." + last + "." + mob.getRandom().nextInt(LINES),
				Recollections.nameTo(p, mob), Component.literal(c.name()));
			Speech.say(level, mob, line, Speech.RED, SAY_RANGE);
			c = c.met(p.getUUID(), new Meeting(m.times() + 1, m.last(), now));
			put(server, c);
		}
	}

	/**
	 * (2026-11-19) {@code mob} ({@code c}) names himself to {@code p} for the first time, with up to {@link #JOINERS} other
	 * captains near him who haven't met them either: one scene, his shot and line first and then each of theirs in turn
	 * ({@link #JOIN_TICKS}), all of them standing for it and the player unharmed till it ends or they strike a blow
	 * ({@link #filmHarm}). Nothing while the player is in another film, or within {@link #INTRO_GAP} of their last
	 * introduction: he waits for the next time (no meeting is counted).
	 */
	private static void introduce(ServerLevel level, Captain c, PathfinderMob mob, ServerPlayer p, long now) {
		MinecraftServer server = level.getServer();
		Long last = INTRODUCED.get(p.getUUID());
		if (last != null && now < last + INTRO_GAP || filming(p) || PowersCompat.filming(p)) {
			return;
		}
		List<PathfinderMob> joiners = new ArrayList<>();
		List<PathfinderMob> near = level.getEntitiesOfClass(PathfinderMob.class, mob.getBoundingBox().inflate(JOIN_RANGE),
			e -> e != mob && e.isAlive() && !Downed.isDowned(e));
		near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(mob)));
		for (PathfinderMob other : near) {
			if (joiners.size() >= JOINERS) {
				break;
			}
			Captain o = of(other);
			if (o != null && !o.fallen() && !o.id().equals(c.id()) && !o.met().containsKey(p.getStringUUID())
				&& !SwornCaptains.sworn(server, o.id()) && !SwornCaptains.free(server, o.id())) {
				joiners.add(other);
			}
		}
		int total = FILM_TICKS + joiners.size() * JOIN_TICKS;
		INTRODUCED.put(p.getUUID(), now + total);
		PowersCompat.film(mob, p, PowersCompat.FILM_SPEAKER, FILM_TICKS, mob.getEyePosition(), mob, FILM_WITNESSES);
		if (FILM_SAFE) {
			// (0.7.584) they stop to name themselves, and no one gets a free hit on the player while they read
			FILMED.put(p.getUUID(), now + total);
			List<UUID> cast = new ArrayList<>();
			for (PathfinderMob who : joiners) {
				cast.add(who.getUUID());
			}
			cast.add(mob.getUUID());
			for (UUID who : cast) {
				SCENE.put(who, now + total);
				SCENE_AT.put(who, p.getEyePosition());
			}
			CAST.put(p.getUUID(), cast);
		}
		Speech.say(level, mob, firstLine(server, c, mob, p), Speech.RED, SAY_RANGE);
		put(server, c.met(p.getUUID(), new Meeting(1, "met", now)));
		int due = server.getTickCount();
		for (int i = 0; i < joiners.size(); i++) {
			PathfinderMob other = joiners.get(i);
			// (a tick before the shot before ends, so the bars stay up between them)
			due += (i == 0 ? FILM_TICKS : JOIN_TICKS) - (i == 0 ? 1 : 0);
			UUID playerId = p.getUUID();
			LATER.add(new Later(due, () -> joins(level, other, playerId)));
		}
	}

	/** (2026-11-19) {@code mob} takes his turn in a player's introduction scene, unless it's over (they struck a blow) or he's gone. */
	private static void joins(ServerLevel level, PathfinderMob mob, UUID playerId) {
		ServerPlayer p = level.getServer().getPlayerList().getPlayer(playerId);
		Captain c = of(mob);
		if (p == null || !p.isAlive() || p.level() != level || !filming(p) || !mob.isAlive() || Downed.isDowned(mob) || c == null || c.fallen()
			|| c.met().containsKey(p.getStringUUID())) {
			return;
		}
		PowersCompat.film(mob, p, PowersCompat.FILM_SPEAKER, JOIN_TICKS, mob.getEyePosition(), mob, FILM_WITNESSES);
		Component line = Dialects.trTribe(c.tribe(), "talk.jaymoskingdoms.captain.join." + mob.getRandom().nextInt(LINES), Recollections.nameTo(p, mob),
			Component.literal(c.name()), Rivals.name(c.tribe()));
		Speech.say(level, mob, line, Speech.RED, SAY_RANGE);
		put(level.getServer(), c.met(p.getUUID(), new Meeting(1, "met", level.getGameTime())));
	}

	/** {@code c}'s first line to {@code p}: his name and his band's. */
	private static Component firstLine(MinecraftServer server, Captain c, PathfinderMob mob, ServerPlayer p) {
		return Dialects.trTribe(c.tribe(), Rivals.line(server, c, "first", mob.getRandom()), Recollections.nameTo(p, mob),
			Component.literal(c.name()), Rivals.name(c.tribe()));
	}

	/** (0.7.591) Whether {@code player} is in a captain's first-meeting film just now (nobody else walks up to talk then). */
	static boolean filming(net.minecraft.world.entity.player.Player player) {
		Long until = FILMED.get(player.getUUID());
		return until != null && player.level().getGameTime() < until;
	}

	/**
	 * (0.7.584) No harm to a player in a captain's first-meeting film. A blow they strike ends it, and the pause of whoever they
	 * hit, so the captain doesn't stand there taking free hits either.
	 */
	private static boolean filmHarm(LivingEntity victim, net.minecraft.world.damagesource.DamageSource source, float amount) {
		if (FILMED.isEmpty() && SCENE.isEmpty()) {
			return true;
		}
		long now = victim.level().getGameTime();
		if (source.getEntity() instanceof ServerPlayer striker && FILMED.remove(striker.getUUID()) != null) {
			SCENE.remove(victim.getUUID());
			SCENE_AT.remove(victim.getUUID());
			// ((2026-11-19) and the rest of an introduction scene: the others don't stand there either; who hadn't had his turn waits)
			List<UUID> cast = CAST.remove(striker.getUUID());
			if (cast != null) {
				for (UUID who : cast) {
					SCENE.remove(who);
					SCENE_AT.remove(who);
				}
			}
			return true;
		}
		Long until = FILMED.get(victim.getUUID());
		if (until != null) {
			if (now < until) {
				return false;
			}
			FILMED.remove(victim.getUUID());
		}
		return true;
	}

	/** Fights over: a player who got away ran, or beat him and left him. */
	private static void fights(ServerLevel level, Captain c, PathfinderMob mob, long now) {
		Map<UUID, Fight> fights = FIGHTS.get(c.id());
		if (fights == null) {
			return;
		}
		for (var it = fights.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Fight f = e.getValue();
			if (now - f.last > FIGHT_FORGOTTEN) {
				it.remove();
				continue;
			}
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(e.getKey());
			if (now - f.last < FIGHT_COOLS || p != null && p.isAlive() && p.level() == level && p.distanceTo(mob) < FLED_RANGE) {
				continue;
			}
			it.remove();
			if (p == null || p.isAlive()) {
				outcome(level.getServer(), c.id(), e.getKey(), f.downed ? "beaten" : "fled", now);
				if (p != null && Rivals.is(level.getServer(), c, Temperaments.Temperament.SPITEFUL) && SPITE.computeIfAbsent(c.id(), k -> new HashSet<>()).add(p.getUUID())) {
					// ((0.7.614) a spiteful one holds it against you: he's sworn on you now)
					swear(p, c.id());
					Speech.say(level, mob, Dialects.tr(mob, "talk.jaymoskingdoms.captain.spiteful.swears." + mob.getRandom().nextInt(TEMPER_LINES),
						Recollections.nameTo(p, mob)), Speech.RED, SAY_RANGE);
				}
			}
		}
		if (fights.isEmpty()) {
			FIGHTS.remove(c.id());
		}
	}

	/** {@code player}'s last meeting with captain {@code id} went as {@code how}. */
	static void outcome(MinecraftServer server, String id, UUID player, String how, long now) {
		Captain c = get(server, id);
		if (c == null) {
			return;
		}
		Meeting m = c.met().get(player.toString());
		put(server, c.met(player, new Meeting(m == null ? 1 : m.times(), how, m == null ? now : m.when())));
	}

	private static void fought(Captain c, UUID player, long now) {
		FIGHTS.computeIfAbsent(c.id(), k -> new HashMap<>()).computeIfAbsent(player, k -> new Fight()).last = now;
	}

	/** (From {@link Questioning#ended}) {@code player} let {@code body} go after holding them down. */
	static void spared(ServerPlayer player, LivingEntity body, boolean asked) {
		Captain c = of(body);
		if (c == null) {
			return;
		}
		Map<UUID, Fight> fights = FIGHTS.get(c.id());
		if (fights != null) {
			fights.remove(player.getUUID());
		}
		outcome(player.level().getServer(), c.id(), player.getUUID(), asked ? "questioned" : "spared", Factions.level(player.level().getServer()).getGameTime());
		if (Rivals.is(player.level().getServer(), c, Temperaments.Temperament.GREEDY)) {
			// ((0.7.614) let up, a greedy one buys his life twice over: he sells you one of the others)
			RandomSource random = body.getRandom();
			Map.Entry<Captain, Trait> e = unknown(player, c.tribe(), -1, EnumSet.allOf(Sort.class), random);
			if (e != null && !e.getKey().id().equals(c.id()) && player.level() instanceof ServerLevel level) {
				learn(player, e.getKey().id(), e.getValue());
				Speech.say(level, body, Dialects.trTribe(c.tribe(), "talk.jaymoskingdoms.captain.greedy.sells." + random.nextInt(TEMPER_LINES),
					Recollections.nameTo(player, body), told(e.getKey(), e.getValue())), Speech.RED, SAY_RANGE);
			}
		}
	}

	/** (0.7.614) {@code id} is sworn to kill {@code player}. */
	private static void swear(ServerPlayer player, String id) {
		List<String> sworn = new ArrayList<>(player.getAttachedOrElse(SWORN, List.of()));
		if (!sworn.contains(id)) {
			sworn.add(id);
			player.setAttached(SWORN, List.copyOf(sworn));
		}
	}

	// ---- blows and deaths ------------------------------------------------------------------------------------------------

	/** (From {@code LivingEntityHurtMixin}) a blow on a captain, as his traits take it. */
	public static float dealt(LivingEntity self, DamageSource source, float amount) {
		if (amount > 0.0F && source.getEntity() instanceof LivingEntity giver && giver != self && is(giver)) {
			// ((0.7.616) an executioner's blow on the downed)
			amount = CaptainWays.gives(giver, self, source, amount);
		}
		if (amount <= 0.0F || !is(self)) {
			return amount;
		}
		amount = CaptainWays.takes(self, source, amount);
		boolean fire = source.is(DamageTypeTags.IS_FIRE), shot = source.is(DamageTypeTags.IS_PROJECTILE);
		if (fire && has(self, Trait.FIRE_BORN)) {
			return 0.0F;
		}
		float out = amount;
		if (fire && has(self, Trait.BURNS_EASILY)) {
			out *= BURNS;
		}
		if (shot) {
			out *= has(self, Trait.ARROW_PROOF) ? ARROW_PROOF : has(self, Trait.SOFT_TO_ARROWS) ? ARROW_SOFT : 1.0F;
		}
		if (source.getEntity() instanceof LivingEntity by && source.getDirectEntity() == by) {
			if (has(self, Trait.THICK_HIDE)) {
				out *= THICK_HIDE;
			}
			ItemStack held = by.getMainHandItem();
			if (has(self, Trait.GLASS_JAW) && (held.isEmpty() || PowersCompat.blunt(held))) {
				out *= GLASS_JAW;
				self.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 2, false, true));
			}
		}
		if (has(self, Trait.BLIND_SIDE) && source.getEntity() instanceof LivingEntity by && self instanceof Mob mob && Rulers.target(mob) != by) {
			out *= BLIND_SIDE;
		}
		// ((0.7.619) a Bane has learned how its owner fights; (0.7.621) its hold's walls ward it)
		return out * Banes.resist(self, source) * BaneHolds.ward(self);
	}

	/** A blow landed: fights noted, venom, and one hard to kill back on his feet. */
	private static void hurt(LivingEntity victim, DamageSource source, float taken, boolean blocked) {
		if (!(victim.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		Entity by = source.getEntity();
		// ((0.7.616) tallied for what he learns; the gun-shy, the prayerful, the bargainer)
		CaptainWays.hurt(level, victim, source, taken);
		// ((0.7.619) a Bane: its owner's blows tallied, its owner downed)
		Banes.hurt(level, victim, source, taken);
		if (is(victim)) {
			Captain c = of(victim);
			if (c != null && by instanceof ServerPlayer player) {
				fought(c, player.getUUID(), now);
				brotherComes(level, c, victim, player);
				// ((0.7.617) a quick kill timed; a turned bodyguard or your plant turns on him)
				CaptainSchemes.struck(level, c, victim, player);
			}
			if (victim.isAlive() && has(victim, Trait.HARD_TO_KILL) && victim.getHealth() < victim.getMaxHealth() * HARD_AT && GOT_UP.add(victim.getUUID())) {
				victim.setHealth(victim.getMaxHealth() * HARD_TO);
				level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1.2F, 1.2F);
				Speech.say(level, victim, Dialects.tr(victim, "talk.jaymoskingdoms.captain.not_yet." + victim.getRandom().nextInt(LINES)), Speech.RED, SAY_RANGE);
			}
		}
		if (by instanceof LivingEntity attacker && is(attacker)) {
			Captain c = of(attacker);
			if (c != null && victim instanceof ServerPlayer player) {
				fought(c, player.getUUID(), now);
				CaptainSchemes.struckBack(c, player);
			}
			if (!blocked && taken > 0.0F && victim.isAlive() && has(attacker, Trait.VENOMOUS) && source.getDirectEntity() == attacker) {
				victim.addEffect(new MobEffectInstance(MobEffects.POISON, VENOM_TICKS, 0), attacker);
			}
		}
	}

	private static void died(LivingEntity entity, DamageSource source) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return;
		}
		if (entity instanceof ServerPlayer player && source.getEntity() instanceof LivingEntity killer && killer.isAlive()) {
			slew(level, killer, player);
			return;
		}
		// ((0.7.619) a branded foe finished by the one who sees the brand: their Bane, a day or two from now)
		Banes.foeDied(level, entity, source);
		Captain c = is(entity) ? of(entity) : null;
		if (c == null || c.fallen() || !c.body().map(entity.getUUID()::equals).orElse(true)) {
			return;
		}
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		RandomSource random = level.getRandom();
		// (patch 4) he comes back, scarred, unless he was finished (downed, or his head off) or burned
		List<String> lost = new ArrayList<>();
		for (String tag : entity.entityTags()) {
			if (tag.startsWith(MISSING_TAG)) {
				lost.add(tag.substring(MISSING_TAG.length()));
			}
		}
		boolean finished = Downed.isDowned(entity) || lost.contains("head");
		boolean burned = source.is(DamageTypeTags.IS_FIRE) || entity.isOnFire();
		// (4b) a sworn captain dies in his lord's service; one beaten in his own challenge stays dead (but for the raised)
		boolean wasSworn = SwornCaptains.fell(level, c);
		boolean honoured = SwornCaptains.challengeWon(level, c, source);
		// ((0.7.619) a Bane always comes back, unless (0.7.620) its own marks ended it or it was sworn to its owner)
		boolean ended = Banes.ending(c);
		boolean bane = Rivals.side(c.tribe()).bane() && !wasSworn && !ended;
		boolean returns = bane || !ended && !wasSworn && !honoured && !finished && !burned && !c.chief() && random.nextFloat() < RETURN_CHANCE;
		boolean raised = !bane && !ended && !returns && !c.chief() && !c.has(Trait.DEATHLESS) && random.nextFloat() < RAISED_CHANCE;
		if (raised) {
			// (Andy) back from anything, by corrupted magic or a necromancer: no fear left in him
			returns = true;
			List<String> traits = new ArrayList<>(c.traits());
			traits.removeIf(k -> {
				Trait t = Trait.parse(k);
				return t != null && t.sort == Sort.FEAR;
			});
			traits.add(Trait.DEATHLESS.key());
			c = c.climbed(Math.min(Rivals.rankMax(server), c.rank() + 1), List.copyOf(traits), c.trophy(), c.slain());
		}
		// ((0.7.616) one who comes back has learned from how he lost)
		Captain before = c;
		Captain learned = CaptainWays.adapt(c, server);
		if (returns) {
			c = learned;
			if (source.getEntity() instanceof ServerPlayer killer) {
				CaptainWays.killerLearns(killer, before, c);
			}
		}
		long back = returns ? now + 24000L * (RETURN_DAYS_MIN + random.nextInt(RETURN_DAYS_MAX - RETURN_DAYS_MIN + 1)) : -1L;
		if (bane) {
			back = Banes.back(now, random);
		}
		put(server, c.fell(back, lost));
		if (bane || ended) {
			Banes.fell(level, c, entity, source);
		}
		// ((0.7.617) a quick kill pinned on another; a price on his head paid)
		CaptainSchemes.died(level, c, source);
		FIGHTS.remove(c.id());
		if (!returns) {
			// (0.7.435) one who stays dead leaves his tusk to the player who felled him
			Spoils.captainFell(level, entity, c.rank(), source);
		}
		UUID id = entity.getUUID();
		CaptainWays.forget(id);
		FEARED.remove(id);
		FEAR_READY.remove(id);
		FEARED_FROM.remove(id);
		RALLIED.remove(id);
		GOT_UP.remove(id);
		SCENE.remove(id);
		SCENE_AT.remove(id);
		if (source.getEntity() instanceof ServerPlayer player) {
			// (he remembers who did it, if he comes back)
			outcome(server, c.id(), player.getUUID(), "slain", now);
			List<String> sworn = player.getAttachedOrElse(SWORN, List.of());
			if (sworn.contains(c.id())) {
				if (!returns) {
					List<String> left = new ArrayList<>(sworn);
					left.remove(c.id());
					player.setAttached(SWORN, List.copyOf(left));
				}
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.captain.sworn_fallen", c.name()));
			} else if (returns) {
				// (one who comes back comes back for you; you'll know when you meet him)
				List<String> more = new ArrayList<>(sworn);
				more.add(c.id());
				player.setAttached(SWORN, List.copyOf(more));
			}
			Post.news(server, Component.translatable("news.jaymoskingdoms.captain.fallen", c.name(), Rivals.name(c.tribe()), player.getDisplayName()));
			if (c.chief()) {
				// a rival tribe's chief: the one who felled him is told across the screen
				Fanfare.title(player, Component.translatable("message.jaymoskingdoms.captain.king_title", c.name()), Component.translatable("message.jaymoskingdoms.captain.king_felled", Rivals.name(c.tribe())));
			}
			avenge(level, c, player);
		}
	}

	/** {@code c} fell to {@code player}: his blood brother (or, now and then, another of his tribe) swears to avenge him. */
	private static void avenge(ServerLevel level, Captain c, ServerPlayer player) {
		MinecraftServer server = level.getServer();
		Captain avenger = c.brother().isEmpty() ? null : get(server, c.brother());
		boolean brother = avenger != null && !avenger.fallen();
		if (!brother) {
			List<Captain> others = of(server, c.tribe()).stream().filter(x -> !x.id().equals(c.id()) && !x.chief()).toList();
			avenger = others.isEmpty() || level.getRandom().nextFloat() >= AVENGER_CHANCE ? null : others.get(level.getRandom().nextInt(others.size()));
		}
		if (avenger == null) {
			return;
		}
		List<String> traits = new ArrayList<>(avenger.traits());
		Trait gained = brother ? newStrength(avenger, level.getRandom()) : null;
		if (gained != null) {
			traits.add(gained.key());
		}
		int rank = Math.min(Rivals.rankMax(server), avenger.rank() + (brother ? 1 : 0));
		Captain after = avenger.climbed(rank, List.copyOf(traits), avenger.trophy(), avenger.slain());
		after = after.met(player.getUUID(), new Meeting(1, brother ? "avenger_brother" : "avenger", level.getGameTime()));
		put(server, after);
		Entity body = after.body().map(level::getEntity).orElse(null);
		if (body instanceof LivingEntity living) {
			bind(level, after, living);
			if (rank > avenger.rank()) {
				climb(living);
			}
		}
		List<String> sworn = new ArrayList<>(player.getAttachedOrElse(SWORN, List.of()));
		if (!sworn.contains(after.id())) {
			sworn.add(after.id());
			player.setAttached(SWORN, List.copyOf(sworn));
		}
		Post.news(server, Component.translatable(brother ? "news.jaymoskingdoms.captain.avenger_brother" : "news.jaymoskingdoms.captain.avenger",
			after.name(), c.name(), player.getDisplayName()));
	}

	/** Fallen captains whose day has come: back, scarred, at one of the tribe's camps. */
	private static void returns(ServerLevel level) {
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		for (Captain c : List.copyOf(all(server).values())) {
			if (!c.fallen() || c.back() < 0 || now < c.back()) {
				continue;
			}
			List<Faction> camps = Rivals.camps(server, c.tribe());
			if (!Rivals.side(c.tribe()).camps) {
				// ((0.7.614, Rivals) the risen dead, the Hornkin: back with no post, in the next of his kind to walk his land)
				put(server, c.returned(-1));
			} else if (camps.isEmpty()) {
				// (his tribe is gone: so is he)
				put(server, c.fell(-1L, List.of()));
				continue;
			} else {
				put(server, c.returned(quietest(server, c.tribe(), camps)));
			}
			// ((0.7.616) word of what he learned)
			Captain back = get(server, c.id());
			if (back != null) {
				put(server, CaptainWays.learnedNews(server, back));
			}
			// (4b) his death threats for whoever killed him
			SwornCaptains.back(server, c);
			Post.news(server, Component.translatable(c.has(Trait.DEATHLESS) ? "news.jaymoskingdoms.captain.raised." + level.getRandom().nextInt(2)
				: "news.jaymoskingdoms.captain.returned", c.name(), Rivals.name(c.tribe())));
		}
	}

	/**
	 * {@code killer} killed {@code player}: a captain climbs a rank, gains a strength and wears their head; one of a tribe's
	 * common folk becomes a captain. Either way he's sworn to them now.
	 */
	private static void slew(ServerLevel level, LivingEntity killer, ServerPlayer player) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		long now = level.getGameTime();
		Captain c = is(killer) ? of(killer) : null;
		boolean risen = false;
		if (c == null || c.fallen()) {
			// ((0.7.614, Rivals) one of any side's own: a camp's, or a monster of a side that rises from the land)
			Rivals.Side roams = Rivals.roamer(killer);
			String tribe = roams != null ? Rivals.key(roams, killer.blockPosition()) : Rivals.of(killer);
			int camp = Rivals.faction(killer);
			if (tribe == null || roams == null && camp < 0 || of(server, tribe).size() >= Rivals.ladderMax(server)) {
				return;
			}
			boolean chief = killer instanceof Worker w && Greenskins.chief(w.role());
			String own = killer.hasCustomName() || killer instanceof Worker ? killer.getName().getString() : Rivals.rollName(tribe, random);
			String name = chief || roams != null && !killer.hasCustomName() ? own : own + " " + Rivals.byname(tribe, random);
			c = Captain.of(newId(random), tribe, name, 1, roll(server, random), roams != null ? -1 : camp, killer.getUUID(), chief);
			if (roams == Rivals.Side.RAISED) {
				c = raisedDead(c);
			}
			if (killer instanceof Mob m) {
				m.setPersistenceRequired();
			}
			risen = true;
		} else {
			List<String> traits = new ArrayList<>(c.traits());
			Trait gained = newStrength(c, random);
			if (gained != null) {
				traits.add(gained.key());
			}
			int rank = Math.min(rankMax(server, c), c.rank() + 1);
			if (rank > c.rank()) {
				climb(killer);
			}
			c = c.climbed(rank, List.copyOf(traits), c.trophy(), c.slain());
		}
		List<String> slain = new ArrayList<>(c.slain());
		slain.add(player.getDisplayName().getString());
		c = c.climbed(c.rank(), c.traits(), c.trophy(), List.copyOf(slain));
		Meeting m = c.met().get(player.getStringUUID());
		c = c.met(player.getUUID(), new Meeting(m == null ? 1 : m.times() + 1, "killed", now));
		bind(level, c, killer, false);
		if (risen && HollowCaptains.is(killer)) {
			// (one of the Hollow who walk with the dead, made a captain by the kill: his look kept, a Pallid's army called up)
			HollowCaptains.keep(server, c.id(), killer);
			HollowCaptains.muster(level, c, killer);
			// Add this captain to the player's ladder (intersecting allowed - a captain can be on multiple ladders)
			HollowCaptains.addToLadder(player, c.id());
		}
		// (his head, at the height of the scene: orcs always, anyone else now and then)
		boolean takes = Rivals.side(c.tribe()) == Rivals.Side.ORC || random.nextFloat() < HEAD_TAKING;
		scene(level, killer, player, c.id(), risen, takes ? player.getUUID() : null);
		// (a captain who has just risen has no fights yet: Map.of() would throw on remove and take the server down)
		Map<UUID, Fight> fights = FIGHTS.get(c.id());
		if (fights != null) {
			fights.remove(player.getUUID());
		}
		List<String> sworn = new ArrayList<>(player.getAttachedOrElse(SWORN, List.of()));
		if (!sworn.contains(c.id())) {
			sworn.add(c.id());
			player.setAttached(SWORN, List.copyOf(sworn));
		}
		Speech.say(level, killer, Dialects.tr(killer, Rivals.line(server, c, "gloat", random), player.getDisplayName()), Speech.RED, SAY_RANGE);
		Post.news(server, Component.translatable(risen ? "news.jaymoskingdoms.captain.risen" : "news.jaymoskingdoms.captain.slew", c.name(),
			player.getDisplayName(), Rivals.name(c.tribe())));
		// ((0.7.617) a price on his head, for the friends of the fallen)
		CaptainSchemes.priced(server, c, player);
		// ((0.7.619) a Bane's better arms and its note)
		Banes.slew(level, c, killer, player);
	}

	/** (0.7.619) The highest {@code c} may climb: a Bane's own top, else his ladder's. */
	static int rankMax(MinecraftServer server, Captain c) {
		return Rivals.side(c.tribe()).bane() ? Banes.RANK_MAX : Rivals.rankMax(server);
	}

	/** (0.7.619) {@code c} up a rank (to his top) with a new strength, on {@code body}; the captain as he is after. */
	static Captain promote(ServerLevel level, Captain c, LivingEntity body) {
		MinecraftServer server = level.getServer();
		List<String> traits = new ArrayList<>(c.traits());
		Trait gained = newStrength(c, level.getRandom());
		if (gained != null) {
			traits.add(gained.key());
		}
		int rank = Math.min(rankMax(server, c), c.rank() + 1);
		if (rank > c.rank()) {
			climb(body);
		}
		Captain after = c.climbed(rank, List.copyOf(traits), c.trophy(), c.slain());
		bind(level, after, body);
		return get(server, after.id()) == null ? after : get(server, after.id());
	}

	/** (0.7.619) {@code player} is held in {@code mob}'s film for {@code ticks}: no harm to them, and he stands for it ({@link #filmHarm}). */
	static void hold(ServerPlayer player, LivingEntity mob, int ticks) {
		long now = player.level().getGameTime();
		if (FILM_SAFE) {
			FILMED.put(player.getUUID(), now + ticks);
			SCENE.put(mob.getUUID(), now + ticks);
			SCENE_AT.put(mob.getUUID(), player.getEyePosition());
		}
	}

	/**
	 * (Andy: "a short scene before you respawn of the goblin getting promoted") {@code player}'s camera on {@code killer}
	 * before their death screen (Powers' film after death): he stands over the body and gloats, and halfway through he's
	 * raised (a roar, the head put on, his own cheering him by name). Without Powers' film it all still happens in the world.
	 */
	private static void scene(ServerLevel level, LivingEntity killer, ServerPlayer player, String id, boolean risen, @Nullable UUID head) {
		long now = level.getGameTime();
		SCENE.put(killer.getUUID(), now + SCENE_TICKS);
		SCENE_AT.put(killer.getUUID(), player.position());
		PowersCompat.deathFilm(player, PowersCompat.FILM_SPEAKER, SCENE_TICKS, killer);
		int due = level.getServer().getTickCount() + SCENE_RAISED;
		UUID killerId = killer.getUUID();
		LATER.add(new Later(due, () -> raised(level, killerId, id, risen, head)));
	}

	/**
	 * The height of his scene: the head goes on ({@code head}'s, the player he killed, if he takes it), a roar, and his own
	 * near cheer him by name.
	 */
	private static void raised(ServerLevel level, UUID killerId, String id, boolean risen, @Nullable UUID head) {
		Captain c = get(level.getServer(), id);
		if (!(level.getEntity(killerId) instanceof LivingEntity killer) || !killer.isAlive() || c == null || c.fallen()) {
			return;
		}
		// (Andy: "if they wear it, they have to cut it": the real head, lying cut off or cut from the body now; never a copy)
		if (head != null && (PowersCompat.takeHead(killer, head, HEAD_REACH)
			|| KitchenCompat.cutHead(level, killer.position(), HEAD_REACH, head.toString()))) {
			if (killer.getItemBySlot(EquipmentSlot.HEAD).is(Items.PLAYER_HEAD)) {
				// (the new head goes on in place of the old)
				killer.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			}
			c = c.climbed(c.rank(), c.traits(), head.toString(), c.slain());
			put(level.getServer(), c);
		}
		trophy(killer, c);
		level.playSound(null, killer.getX(), killer.getY(), killer.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1.4F, killer.getRandom().nextFloat() * 0.2F + 0.9F);
		level.sendParticles(ParticleTypes.ANGRY_VILLAGER, killer.getX(), killer.getY() + killer.getBbHeight(), killer.getZ(), 6, 0.4, 0.3, 0.4, 0.0);
		level.sendParticles(ParticleTypes.CRIT, killer.getX(), killer.getY() + killer.getBbHeight() * 0.6, killer.getZ(), 30, 0.6, 0.6, 0.6, 0.3);
		if (killer instanceof Mob mob) {
			mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		}
		Speech.say(level, killer, Dialects.tr(killer, "talk.jaymoskingdoms.captain." + (risen ? "risen" : "climbed") + "." + killer.getRandom().nextInt(LINES),
			Component.literal(c.name())), Speech.RED, SAY_RANGE);
		int cheers = 0;
		for (Mob own : killer instanceof Mob m ? Rivals.allies(level, m, CHEER_RANGE) : List.<Mob>of()) {
			if (cheers++ >= 3) {
				break;
			}
			Speech.say(level, own, Dialects.tr(own, "talk.jaymoskingdoms.captain.cheer." + own.getRandom().nextInt(LINES), Component.literal(c.name())),
				Speech.RED, SAY_RANGE);
		}
	}

	/** (Patch 4) {@code c} is in a fight with {@code player}: his blood brother, if he's near, comes for them. */
	private static void brotherComes(ServerLevel level, Captain c, LivingEntity victim, ServerPlayer player) {
		Captain b = c.brother().isEmpty() ? null : get(level.getServer(), c.brother());
		Entity body = b == null || b.fallen() ? null : b.body().map(level::getEntity).orElse(null);
		if (!(body instanceof Mob brother) || !brother.isAlive() || Downed.isDowned(brother) || brother.distanceTo(victim) > BROTHER_REACH
			|| Rulers.target(brother) == player) {
			return;
		}
		brother.setTarget(player);
		Speech.say(level, brother, Dialects.tr(brother, "talk.jaymoskingdoms.captain.brother." + brother.getRandom().nextInt(LINES), Component.literal(c.name())),
			Speech.RED, SAY_RANGE);
	}

	// ---- (patch 4) their days: duels, feasts, ambushes ------------------------------------------------------------------

	/** Something among a tribe's captains, settled at dawn ({@code until}): a duel (a calls out b), a feast (a's), an ambush (a on b). */
	record Doing(String kind, String a, String b, int camp, long until) {
		static final Codec<Doing> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("kind").forGetter(Doing::kind),
				Codec.STRING.fieldOf("a").forGetter(Doing::a),
				Codec.STRING.optionalFieldOf("b", "").forGetter(Doing::b),
				Codec.INT.optionalFieldOf("camp", -1).forGetter(Doing::camp),
				Codec.LONG.fieldOf("until").forGetter(Doing::until))
			.apply(i, Doing::new));
	}

	/** On the Overworld: what's under way among the captains; the last day they were seen to. Saved. */
	static final AttachmentType<List<Doing>> DOINGS = AttachmentRegistry.create(JaymosKingdoms.id("captains_doings"),
		builder -> builder.persistent(Doing.CODEC.listOf()));
	static final AttachmentType<Long> DOINGS_DAY = AttachmentRegistry.create(JaymosKingdoms.id("captains_doings_day"), builder -> builder.persistent(Codec.LONG));

	/** Once a day: yesterday's doings settled, and new ones set in tribes near players (you hear of both on the post). */
	private static void days(ServerLevel level) {
		long now = level.getGameTime(), day = now / 24000L;
		Long last = level.getAttached(DOINGS_DAY);
		if (last != null && last >= day) {
			return;
		}
		level.setAttached(DOINGS_DAY, day);
		MinecraftServer server = level.getServer();
		List<Doing> left = new ArrayList<>();
		for (Doing d : level.getAttachedOrElse(DOINGS, List.of())) {
			if (now >= d.until()) {
				settle(level, d);
			} else {
				left.add(d);
			}
		}
		RandomSource random = level.getRandom();
		Set<String> busy = new HashSet<>();
		for (Doing d : left) {
			Captain a = get(server, d.a());
			if (a != null) {
				busy.add(a.tribe());
			}
		}
		Set<String> tribes = new HashSet<>();
		for (Captain c : all(server).values()) {
			if (!c.fallen()) {
				tribes.add(c.tribe());
			}
		}
		for (String tribe : tribes) {
			if (busy.contains(tribe) || random.nextFloat() >= DOING_CHANCE || !watched(level, tribe)) {
				continue;
			}
			List<Captain> free = new ArrayList<>(of(server, tribe).stream().filter(c -> !c.chief() && c.post() >= 0).toList());
			if (free.isEmpty()) {
				continue;
			}
			java.util.Collections.shuffle(free, new java.util.Random(random.nextLong()));
			Captain a = free.get(0), b = free.size() > 1 ? free.get(1) : null;
			int roll = random.nextInt(3);
			Faction camp = Factions.get(server, a.post());
			Component where = Component.literal(camp == null ? "?" : camp.name());
			long until = (day + 1) * 24000L;
			if (roll == 0 && b != null) {
				left.add(new Doing("duel", a.id(), b.id(), a.post(), until));
				put(server, b.withPost(a.post(), false));
				Post.news(server, Component.translatable("news.jaymoskingdoms.captain.duel.set", a.name(), b.name(), where));
			} else if (roll == 1 && b != null) {
				left.add(new Doing("ambush", a.id(), b.id(), b.post(), until));
				Post.news(server, Component.translatable("news.jaymoskingdoms.captain.ambush.set", a.name(), b.name()));
			} else {
				left.add(new Doing("feast", a.id(), "", a.post(), until));
				Post.news(server, Component.translatable("news.jaymoskingdoms.captain.feast.set", a.name(), where));
			}
		}
		level.setAttached(DOINGS, List.copyOf(left));
	}

	/** A player is within {@link #DOING_REACH} of {@code tribe}'s king's seat. */
	private static boolean watched(ServerLevel level, String tribe) {
		Faction seat = Rivals.seat(level.getServer(), tribe);
		if (seat == null) {
			return false;
		}
		for (ServerPlayer p : level.players()) {
			if (seat.seat().distToCenterSqr(p.position()) < DOING_REACH * DOING_REACH) {
				return true;
			}
		}
		return false;
	}

	/** Dawn: how it went (if a player hasn't settled it first by killing one of them). */
	private static void settle(ServerLevel level, Doing d) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		Captain a = get(server, d.a()), b = d.b().isEmpty() ? null : get(server, d.b());
		if (a == null || a.fallen() || !d.b().isEmpty() && (b == null || b.fallen())) {
			return;
		}
		if (CaptainSchemes.settle(level, d, a, b)) {
			// ((0.7.617) a poisoned feast, a rigged duel)
			return;
		}
		switch (d.kind()) {
			case "feast" -> {
				raise(level, a, random);
				Post.news(server, Component.translatable("news.jaymoskingdoms.captain.feast.done", a.name()));
			}
			case "duel" -> {
				boolean aWins = random.nextInt(a.rank() + b.rank() + 2) < a.rank() + 1;
				Captain won = aWins ? a : b, lost = aWins ? b : a;
				raise(level, won, random);
				fall(level, lost, random.nextBoolean());
				Post.news(server, Component.translatable("news.jaymoskingdoms.captain.duel.won", won.name(), lost.name()));
			}
			case "ambush" -> {
				if (random.nextFloat() < AMBUSH_WINS) {
					raise(level, a, random);
					fall(level, b, random.nextFloat() < 0.3F);
					Post.news(server, Component.translatable("news.jaymoskingdoms.captain.ambush.won", a.name(), b.name()));
				} else {
					raise(level, b, random);
					fall(level, a, random.nextFloat() < 0.3F);
					Post.news(server, Component.translatable("news.jaymoskingdoms.captain.ambush.failed", a.name(), b.name()));
				}
			}
			default -> {
			}
		}
	}

	/** {@code c} up a rank, and maybe a strength more. */
	static void raise(ServerLevel level, Captain c, RandomSource random) {
		Captain now = get(level.getServer(), c.id());
		if (now == null || now.fallen()) {
			return;
		}
		List<String> traits = new ArrayList<>(now.traits());
		Trait gained = random.nextBoolean() ? newStrength(now, random) : null;
		if (gained != null) {
			traits.add(gained.key());
		}
		int rank = Math.min(Rivals.rankMax(level.getServer()), now.rank() + 1);
		Captain after = now.climbed(rank, List.copyOf(traits), now.trophy(), now.slain());
		put(level.getServer(), after);
		if (after.body().map(level::getEntity).orElse(null) instanceof LivingEntity body && body.isAlive()) {
			bind(level, after, body);
			if (rank > now.rank()) {
				climb(body);
			}
		}
	}

	/** {@code c} falls to one of his own ({@code returns}: he'll be back in a few days). */
	static void fall(ServerLevel level, Captain c, boolean returns) {
		Captain now = get(level.getServer(), c.id());
		if (now == null || now.fallen()) {
			return;
		}
		long back = returns ? level.getGameTime() + 24000L * (RETURN_DAYS_MIN + level.getRandom().nextInt(RETURN_DAYS_MAX - RETURN_DAYS_MIN + 1)) : -1L;
		Entity body = now.body().map(level::getEntity).orElse(null);
		put(level.getServer(), now.fell(back, List.of()));
		if (body instanceof LivingEntity living && living.isAlive()) {
			living.kill(level);
		}
	}

	// ---- (patch 4) shamed or spared --------------------------------------------------------------------------------------

	/** (Staredowns) {@code seen} is a downed captain {@code sp} may stare at: to spare (an empty hand) or to shame. */
	public static boolean starable(Mob seen) {
		return is(seen) && Downed.isDowned(seen);
	}

	/**
	 * (Staredowns) {@code sp}'s stare broke downed captain {@code seen}. An empty hand: spared, he's let up and runs. Anything
	 * in it: shamed, before his own: down a rank, a strength gone, a new fear, "the Shamed" for a byname; he's let up and runs.
	 */
	public static void stared(ServerLevel level, ServerPlayer sp, Mob seen, long now) {
		Captain c = of(seen);
		if (c == null) {
			return;
		}
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		if (SwornCaptains.byValor(level, sp, seen, c)) {
			// (4b) Valor's coating up: turned, or he refuses it
			return;
		}
		seen.addTag(Downed.REVIVE_TAG);
		Map<UUID, Fight> fights = FIGHTS.get(c.id());
		if (fights != null) {
			fights.remove(sp.getUUID());
		}
		if (sp.getMainHandItem().isEmpty()) {
			outcome(server, c.id(), sp.getUUID(), "spared", now);
			Speech.say(level, seen, Dialects.tr(seen, "talk.jaymoskingdoms.captain.let_up." + random.nextInt(LINES), Recollections.nameTo(sp, seen)), Speech.RED, SAY_RANGE);
			Will.flee(seen, sp, now, Will.FLEE_TICKS);
			return;
		}
		List<String> traits = new ArrayList<>(c.traits());
		List<Trait> strengths = traits(c).stream().filter(t -> t.sort == Sort.STRENGTH).toList();
		if (!strengths.isEmpty()) {
			traits.remove(strengths.get(random.nextInt(strengths.size())).key());
		}
		List<Trait> fears = new ArrayList<>();
		for (Trait t : Trait.values()) {
			if (t.sort == Sort.FEAR && !traits.contains(t.key()) && traits.stream().map(Trait::parse).noneMatch(x -> x != null && x.clashes(t))) {
				fears.add(t);
			}
		}
		if (!fears.isEmpty()) {
			traits.add(fears.get(random.nextInt(fears.size())).key());
		}
		String first = c.name().split(" ")[0];
		Captain after = c.climbed(Math.max(1, c.rank() - 1), List.copyOf(traits), c.trophy(), c.slain()).renamed(first + " the Shamed");
		put(server, after);
		bind(level, after, seen);
		outcome(server, c.id(), sp.getUUID(), "shamed", now);
		AttributeInstance damage = seen.getAttribute(Attributes.ATTACK_DAMAGE);
		if (damage != null && c.rank() > 1) {
			damage.setBaseValue(Math.max(1.0, damage.getBaseValue() - DAMAGE_PER_RANK));
		}
		level.playSound(null, seen.getX(), seen.getY(), seen.getZ(), SoundEvents.VILLAGER_NO, SoundSource.HOSTILE, 1.2F, 0.6F);
		Speech.say(level, seen, Dialects.tr(seen, "talk.jaymoskingdoms.captain.shamed." + random.nextInt(LINES), Recollections.nameTo(sp, seen)), Speech.RED, SAY_RANGE);
		Will.flee(seen, sp, now, Will.FLEE_TICKS * 2);
		Post.news(server, Component.translatable("news.jaymoskingdoms.captain.shamed", c.name(), sp.getDisplayName(), Rivals.name(c.tribe())));
	}

	// ---- what you know of them -------------------------------------------------------------------------------------------

	/** How {@code t} of {@code c} is told (hearsay). */
	static Component told(Captain c, Trait t) {
		return told(c, t, Dialects.ofTribe(c.tribe()));
	}

	/** (0.7.490) The same in the dialect of whoever tells it ({@link Dialects#ORC}, {@link Dialects#GOBLIN}). */
	static Component told(Captain c, Trait t, String brood) {
		return Dialects.trBrood(brood, "captain.jaymoskingdoms.trait." + t.key() + ".told", Component.literal(c.name()));
	}

	/** (0.7.490) If {@code stack} is a captain's orders, {@code player} has read them: they know what they told. Used on use, and as the codex files them. */
	static void readOrders(ServerPlayer player, ItemStack stack) {
		if (!stack.is(Items.WRITTEN_BOOK)) {
			return;
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data != null) {
			CompoundTag tag = data.copyTag();
			String captain = tag.getStringOr(ORDERS_CAPTAIN, "");
			Trait trait = Trait.parse(tag.getStringOr(ORDERS_TRAIT, ""));
			if (!captain.isEmpty() && trait != null) {
				// (a chief's orders, read: you know it now; the book opens as any)
				learn(player, captain, trait);
			}
		}
	}

	/** {@code player} knows {@code t} of captain {@code id} now. */
	static void learn(ServerPlayer player, String id, Trait t) {
		Map<String, List<String>> known = new HashMap<>(player.getAttachedOrElse(KNOWN, Map.of()));
		List<String> of = new ArrayList<>(known.getOrDefault(id, List.of()));
		if (of.contains(t.key())) {
			return;
		}
		of.add(t.key());
		known.put(id, List.copyOf(of));
		player.setAttached(KNOWN, Map.copyOf(known));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.captain.learned"));
	}

	private static List<String> known(ServerPlayer player, String id) {
		return player.getAttachedOrElse(KNOWN, Map.of()).getOrDefault(id, List.of());
	}

	/** A captain of {@code tribe} (those at {@code camp} first) with a trait {@code player} doesn't know of the {@code sorts}, and it; or null. */
	static Map.@Nullable Entry<Captain, Trait> unknown(ServerPlayer player, String tribe, int camp, Set<Sort> sorts, RandomSource random) {
		List<Captain> captains = new ArrayList<>(of(player.level().getServer(), tribe));
		captains.sort(Comparator.comparingInt(c -> c.post() == camp ? 0 : 1));
		for (Captain c : captains) {
			List<String> known = known(player, c.id());
			List<Trait> open = traits(c).stream().filter(t -> sorts.contains(t.sort) && !known.contains(t.key())).toList();
			if (!open.isEmpty()) {
				return Map.entry(c, open.get(random.nextInt(open.size())));
			}
		}
		return null;
	}

	/** (Questioning) {@code body}'s tribe has a captain with something {@code player} doesn't know. */
	static boolean asks(ServerPlayer player, LivingEntity body) {
		String tribe = Rivals.of(body);
		return tribe != null && unknown(player, tribe, Rulers.faction(body), EnumSet.allOf(Sort.class), body.getRandom()) != null;
	}

	/** (Questioning) "What does your captain fear?": a fear or weakness of one of their captains ({@code lies}: one he hasn't). */
	static Component questioned(ServerPlayer player, LivingEntity body, boolean lies) {
		String tribe = Rivals.of(body);
		RandomSource random = body.getRandom();
		Map.Entry<Captain, Trait> e = tribe == null ? null : unknown(player, tribe, Rulers.faction(body), EnumSet.of(Sort.WEAKNESS, Sort.FEAR), random);
		if (e == null && tribe != null) {
			e = unknown(player, tribe, Rulers.faction(body), EnumSet.allOf(Sort.class), random);
		}
		if (e == null) {
			return Dialects.tr(body, "dialogue.chat.jaymoskingdoms.captain.none." + random.nextInt(LINES), Recollections.nameTo(player, body));
		}
		Captain c = e.getKey();
		Trait t = e.getValue();
		if (lies) {
			List<Trait> false_ = new ArrayList<>();
			for (Trait x : Trait.values()) {
				if ((x.sort == Sort.WEAKNESS || x.sort == Sort.FEAR) && !c.has(x)) {
					false_.add(x);
				}
			}
			if (!false_.isEmpty()) {
				t = false_.get(random.nextInt(false_.size()));
			}
		} else {
			learn(player, c.id(), t);
		}
		return Dialects.tr(body, "dialogue.chat.jaymoskingdoms.captain.told." + random.nextInt(LINES), Recollections.nameTo(player, body),
			told(c, t, Dialects.ofTribe(tribe)));
	}

	/** (MCA's talk) a tribe's pedlar: what he's heard of its captains, for {@link #RUMOUR_PRICE} bent worth. */
	public static boolean pedlarHears(LivingEntity villager) {
		return Pedlars.pedlar(villager) && Tribes.of(villager) != null;
	}

	/** (MCA's talk) {@code player} asks the pedlar what he's heard of the captains: a rumour, paid for. */
	public static Component pedlarTells(ServerPlayer player, LivingEntity pedlar) {
		String tribe = Tribes.of(pedlar);
		RandomSource random = pedlar.getRandom();
		Map.Entry<Captain, Trait> e = tribe == null ? null : unknown(player, tribe, -1, EnumSet.allOf(Sort.class), random);
		if (e == null) {
			return Dialects.trBrood(Dialects.GOBLIN, "dialogue.chat.jaymoskingdoms.captain.pedlar.none." + random.nextInt(LINES), Recollections.nameTo(player, pedlar));
		}
		// ((0.7.490) paid in bent worth, into his tribe's seat's hoard)
		if (BentIngots.held(player) < RUMOUR_PRICE) {
			if (BentIngots.plainHeld(player) > 0) {
				BentIngots.refuse((net.minecraft.server.level.ServerLevel)player.level(), pedlar, player);
			}
			return Dialects.trBrood(Dialects.GOBLIN, "dialogue.chat.jaymoskingdoms.captain.pedlar.price." + random.nextInt(LINES), Recollections.nameTo(player, pedlar),
				Component.literal(Integer.toString(RUMOUR_PRICE)));
		}
		int paid = BentIngots.take(player, RUMOUR_PRICE);
		Faction keeper = HordeEconomy.treasury(player.level().getServer(), tribe);
		if (keeper != null) {
			HordeEconomy.deposit(player.level().getServer(), keeper.id(), paid);
		}
		learn(player, e.getKey().id(), e.getValue());
		return Dialects.trBrood(Dialects.GOBLIN, "dialogue.chat.jaymoskingdoms.captain.pedlar.told." + random.nextInt(LINES), Recollections.nameTo(player, pedlar),
			told(e.getKey(), e.getValue(), Dialects.GOBLIN));
	}

	/** (The journal) {@code player}'s sworn foes, then the other captains they know something of. */
	static List<Journal.Entry> journal(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		List<Journal.Entry> out = new ArrayList<>();
		List<String> sworn = player.getAttachedOrElse(SWORN, List.of());
		List<String> ids = new ArrayList<>(sworn);
		for (String id : player.getAttachedOrElse(KNOWN, Map.of()).keySet()) {
			if (!ids.contains(id)) {
				ids.add(id);
			}
		}
		for (String id : ids) {
			Captain c = get(server, id);
			if (c == null || c.fallen()) {
				continue;
			}
			boolean foe = sworn.contains(id);
			Faction post = c.post() < 0 ? null : Factions.get(server, c.post());
			MutableComponent text = Component.translatable("journal.jaymoskingdoms.captain.rank." + Math.max(1, Math.min(RANK_MAX, c.rank())));
			// ((0.7.616) what he's since lost isn't his any more)
			List<String> known = known(player, id).stream().filter(c.traits()::contains).toList();
			if (known.isEmpty()) {
				text.append(" ").append(Component.translatable("journal.jaymoskingdoms.captain.nothing_known"));
			} else {
				MutableComponent list = Component.empty();
				for (int i = 0; i < known.size(); i++) {
					if (i > 0) {
						list.append(", ");
					}
					list.append(Component.translatable("captain.jaymoskingdoms.trait." + known.get(i)));
				}
				text.append(" ").append(Component.translatable("journal.jaymoskingdoms.captain.known", list));
			}
			int ground = CaptainGround.held(server, c);
			if (ground > 0) {
				// ((0.7.618) the ground he holds, marked on the map with him)
				text.append(" ").append(Component.translatable("journal.jaymoskingdoms.captain.ground", ground));
			}
			out.add(new Journal.Entry(false, false,
				Component.translatable(foe ? "journal.jaymoskingdoms.captain.sworn" : "journal.jaymoskingdoms.captain.captain", c.name()),
				Rivals.name(c.tribe()), text, Component.translatable(foe ? "journal.jaymoskingdoms.captain.sworn.objective" : "journal.jaymoskingdoms.captain.objective"),
				post == null ? Optional.empty() : Optional.of(post.seat())));
		}
		return out;
	}

	/**
	 * (From {@link Tribes}' hunting bands) one of {@code tribe}'s captains not about now leads the band: mustered with it at
	 * {@code at}. Null if none is free.
	 */
	static @Nullable PathfinderMob leadBand(ServerLevel level, String tribe, Faction camp, BlockPos at, BlockPos home) {
		for (Captain c : of(level.getServer(), tribe)) {
			Entity body = c.body().map(level::getEntity).orElse(null);
			if (c.chief() || body != null && body.isAlive()) {
				continue;
			}
			muster(level, c, camp, at, home, Raids.RAID_HOME_RADIUS);
			Captain now = get(level.getServer(), c.id());
			Entity led = now == null ? null : now.body().map(level::getEntity).orElse(null);
			return led instanceof PathfinderMob mob ? mob : null;
		}
		return null;
	}

	/** (CripplingBlows) {@code attacker}'s chance to cripple, if his traits set one; else -1. */
	public static float cripples(LivingEntity attacker) {
		return has(attacker, Trait.HEAVY_HANDED) ? HEAVY_HANDED : -1.0F;
	}

}
