package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Crew;
import com.jaymoskingdoms.sailing.Deck;
import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.sailing.Ships;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Life aboard. Andy (2026-12-23), of a pillagers' ship: "the illagers on it should be idling, eating speaking, and manning
 * the ship"; his picks give it to every crewed ship, under way, hove to and at anchor. While a player's near enough to
 * see it, and nobody aboard is fighting:
 * <ul>
 * <li><b>Manning her</b>: her captain at the wheel, facing her bow; a lookout at her bow, relieved now and then, who calls
 * out ships and land; hands hauling at her masts when she sets or takes in sail or comes about.</li>
 * <li><b>Meals</b>, at breakfast and at supper: those off duty sit together on her deck and eat; her captain and her
 * gunners eat where they stand.</li>
 * <li><b>Talk</b>, two at a time: of the voyage, the weather, the catch, the last fight, the food.</li>
 * <li><b>Idling</b>: leaning on her rail, sitting on a barrel or a step, swabbing her deck, mending; strolls and fishing
 * as before ({@link Corsairs}, {@link Provisions}).</li>
 * <li><b>Nights</b>: most turn in below; her captain, a lookout and one more keep the watch.</li>
 * </ul>
 * What each is at is {@link #DOING} (drawn by the client's {@code DeckPose}); where they stand, and how they get there, is
 * the {@link Stage}'s: aboard a ship under way ({@code Corsairs}), or on one lying in the world ({@link MooredLife}).
 */
public final class ShipLife {
	/** What a hand is at ({@link #DOING}), for the client to draw. */
	public static final int HELM = 1, LEAN = 2, SIT = 3, EAT = 4, EAT_STOOD = 5, SWAB = 6, MEND = 7, HAUL = 8, LOOKOUT = 9;
	/** At a job with nothing to draw: standing to talk. Asleep: drawn by {@link CampNights#ASLEEP}. */
	private static final int TALK = 0, SLEEP = 10;
	/** What one's at, sent to everyone who sees them. Not kept. */
	public static final AttachmentType<Integer> DOING = AttachmentRegistry.create(JaymosKingdoms.id("ship_doing"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** The hand holding something for a job (a loaf, a brush): 0 the main hand, 1 the off hand. Kept, so it's put away after a restart. */
	private static final AttachmentType<Integer> HOLDING = AttachmentRegistry.create(JaymosKingdoms.id("ship_holding"),
		builder -> builder.persistent(Codec.INT));

	/** Nobody this near (blocks) to see: they only stroll. Looked at this often (ticks). */
	static final double SEEN = 56.0;
	static final int LOOK = 20;
	/** How often (ticks) hands with nothing on are found something to do. */
	private static final int ASSIGN = 10;
	/** Meals and nights (ticks of the day): breakfast, supper, to bed, up again. */
	static final long BREAKFAST = 300L, BREAKFAST_END = 1800L, SUPPER = 11400L, SUPPER_END = 12900L, BED = 13400L, RISE = 23200L;
	/** How long (ticks) a meal takes, plus up to as much again of the second; between bites. */
	private static final int MEAL = 460, MEAL_MORE = 240, BITE = 30;
	/** How long (ticks) an idler stays at it, plus up to the second; a lookout's spell; a haul. */
	private static final int IDLE = 300, IDLE_MORE = 600, SPELL = 3600, HAULING = 120, TALKING = 240;
	/** How long (ticks) one tries to get to where a job is before giving it up. */
	private static final int GIVE_UP = 600;
	/** How long (ticks) before one who's stopped short sets off again, and before one who couldn't get there is sent anywhere. */
	private static final int AGAIN_AFTER = 40, STUCK = 400;
	/** One on his way who's got no further than this (blocks) in this many ticks is held up (hands jam on a ladder or a step), and gives it up. */
	private static final double HELD_UP = 1.0;
	private static final int HELD_UP_TICKS = 100;
	/** One idle hand in this many, each time he's free, finds something to be at rather than stroll. */
	private static final float AT_SOMETHING = 0.65F;
	/** How much more or less sail (a share) and how far round (degrees) she's to come before hands haul, how many, how often (ticks). */
	private static final double SAIL_CHANGE = 0.3;
	private static final float COMES_ABOUT = 50.0F;
	private static final int HAULERS = 3, HAUL_GAP = 900;
	/** Sat on a deck or a barrel, one's lowered this far (blocks) so their seat's on it; lying, raised. */
	static final double SIT_DROP = 0.55, LIE_RAISE = 0.25;
	/** How near (blocks) hands gather for a meal, and how near two must be to talk without one walking over. */
	private static final double MESS = 3.2, NEAR = 3.6;
	/** Talk: a player this near hears it, it carries this far (blocks); between talks and between lines (ticks, plus up to the second). */
	private static final double HEARD = 14.0, CARRY = 16.0;
	private static final int TALK_GAP = 260, TALK_GAP_MORE = 420, LINE_GAP = 70, LINE_GAP_MORE = 30;
	private static final int TINT = 0xBFD8E6;
	/** Each subject's talks, and the lines to a talk (lang keys {@code ship_life.jaymoskingdoms.<subject>.<n>.<line>}). */
	static final int TALKS = 3, LINES = 3;
	/** How long (ticks) a fight's the talk of the ship. */
	private static final int FIGHT_TALK = 12000;
	/** The lookout: how far he sights a ship and land (blocks), how often he looks (ticks), how long till the same is called again. */
	private static final double SHIP_SIGHT = 110.0;
	private static final int SCAN = 60, AGAIN = 9600, CRIES = 3;
	private static final double CRY = 40.0;
	private static final int[] LAND_SIGHT = {48, 72, 96};

	/** What they eat. */
	private static final Item[] FOOD = {Items.BREAD, Items.COOKED_COD, Items.BAKED_POTATO, Items.COOKED_MUTTON, Items.COOKED_BEEF, Items.APPLE};

	/** One hand's job: what, from which place on her deck, sat or lying where (null: standing there), facing (her frame, degrees), till when. */
	private static final class Job {
		final int doing;
		final Vec3 stand;
		final @Nullable Vec3 spot;
		float face;
		final int length;
		final long begun;
		long until;
		/** When they may set off for it (again). */
		long setOff;
		boolean there;
		/** Where they'd got to on the way, and when. */
		@Nullable Vec3 got;
		long gotAt;

		Job(int doing, Vec3 stand, @Nullable Vec3 spot, float face, int length, long now) {
			this.doing = doing;
			this.stand = stand;
			this.spot = spot;
			this.face = face;
			this.length = length;
			this.begun = now;
		}
	}

	/** Two talking: whose, about what, the line they're at and when it's said. */
	private static final class Talk {
		final UUID a, b;
		final String key;
		int line;
		long next;

		Talk(UUID a, UUID b, String key, long next) {
			this.a = a;
			this.b = b;
			this.key = key;
			this.next = next;
		}
	}

	/** A crew's life as it stands. Not kept. */
	static final class Life {
		private final Map<UUID, Job> jobs = new HashMap<>();
		private final Set<UUID> ate = new HashSet<>();
		/** Those who couldn't get to where they were wanted → when they're sent anywhere again. */
		private final Map<UUID, Long> stuck = new HashMap<>();
		private long meal = -1L;
		private boolean seen;
		private @Nullable Talk talk;
		private long nextTalk, nextHaul, captainNext, landCalled = Long.MIN_VALUE / 2, fought = Long.MIN_VALUE / 2;
		private double sail = Double.NaN;
		private float yaw;
		private boolean land = true;
		private final Map<UUID, Long> called = new HashMap<>();
		private @Nullable Deck messOf;
		private @Nullable Vec3 mess;

		/** Whether {@code hand} has something to be at. */
		boolean busy(LivingEntity hand) {
			return this.jobs.containsKey(hand.getUUID());
		}

		@Override
		public String toString() {
			return "seen " + this.seen + ", " + this.jobs.values().stream().map(j -> j.doing + (j.there ? " there" : " on the way to " + j.stand)).toList()
				+ (this.stuck.isEmpty() ? "" : ", " + this.stuck.size() + " couldn't get where they were wanted") + (this.talk == null ? "" : ", talking of " + this.talk.key);
		}

		/** Whether two of them are talking. */
		boolean talking() {
			return this.talk != null;
		}
	}

	/** Where a crew's life goes on: how they stand and walk there. Places are in her frame. */
	interface Stage {
		Deck deck();

		/** Where {@code hand} is. */
		Vec3 at(LivingEntity hand);

		/** Which way she lies (degrees). */
		float yaw();

		/** {@code hand} sets off for {@code to}; false if there's no way. */
		boolean send(LivingEntity hand, Vec3 to, double pace, long now);

		/** {@code hand} is still on the way. */
		boolean walking(LivingEntity hand);

		/** {@code hand} takes the very spot: sat, or lying. */
		void settle(LivingEntity hand, Vec3 spot, boolean lying, float face);

		/** Every tick they're at it: kept where they are. */
		default void hold(LivingEntity hand) {
		}

		/** Where her captain stands to the wheel; null: he's there. */
		default @Nullable Vec3 helm() {
			return null;
		}

		/** Where a gunner stands to his gun; null if he isn't there and someone else sends him. */
		@Nullable Vec3 gun(LivingEntity gunner);

		/** {@code hand} is on their feet again at {@code stand}. */
		void rise(LivingEntity hand, Vec3 stand);
	}

	/** What a crew's about, for what they do and say. */
	record Voyage(String kind, @Nullable UUID captain, Set<UUID> gunners, boolean hungry, boolean underWay, boolean flying) {
	}

	/** Each crew's life. */
	private static final Map<Object, Life> LIVES = new WeakHashMap<>();

	private ShipLife() {
	}

	static void register() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LIVES.clear();
			MooredLife.clear();
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof LivingEntity hand && hand.hasAttached(HOLDING)) {
				// (a loaf in hand when the world was last shut)
				putAway(hand);
			}
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(MooredLife::tick);
	}

	static Life of(Object crew) {
		return LIVES.computeIfAbsent(crew, k -> new Life());
	}

	// ---- the hours ----------------------------------------------------------------------------------------------------

	private static long hour(ServerLevel level) {
		return level.getOverworldClockTime() % 24000L;
	}

	static boolean night(ServerLevel level) {
		long hour = hour(level);
		return hour >= BED && hour < RISE;
	}

	/** Which meal is on (one number a meal), or -1. */
	private static long meal(ServerLevel level) {
		long hour = hour(level), day = level.getOverworldClockTime() / 24000L;
		return hour >= BREAKFAST && hour < BREAKFAST_END ? day * 2L : hour >= SUPPER && hour < SUPPER_END ? day * 2L + 1L : -1L;
	}

	/** Whether it's a meal or the night: no time for casting a line. */
	static boolean offDeck(ServerLevel level) {
		return night(level) || meal(level) >= 0L;
	}

	// ---- every tick ---------------------------------------------------------------------------------------------------

	/** One tick of a crew's life. {@code fighting}: everyone drops what they're at. */
	static void tick(ServerLevel level, Life life, Stage stage, List<LivingEntity> hands, Voyage voyage, boolean fighting, long now) {
		if (fighting) {
			life.fought = now;
		}
		if (now % LOOK == 0L || !life.seen && life.jobs.isEmpty()) {
			life.seen = !hands.isEmpty() && level.getNearestPlayer(hands.getFirst(), SEEN) != null;
		}
		if (fighting || !life.seen || stage.deck().places.isEmpty()) {
			breakOff(life, stage, hands);
			return;
		}
		long meal = meal(level);
		if (meal != life.meal) {
			life.meal = meal;
			life.ate.clear();
		}
		Map<UUID, LivingEntity> here = new HashMap<>();
		for (LivingEntity hand : hands) {
			here.put(hand.getUUID(), hand);
		}
		life.jobs.keySet().removeIf(id -> !here.containsKey(id));
		life.stuck.values().removeIf(until -> until <= now);
		for (LivingEntity hand : hands) {
			Job job = life.jobs.get(hand.getUUID());
			if (job != null && !work(level, life, stage, voyage, hand, job, now)) {
				end(life, stage, hand);
			}
		}
		if (now % ASSIGN == 0L) {
			assign(level, life, stage, hands, voyage, now);
		}
		talk(level, life, stage, hands, here, voyage, now);
	}

	/** Everyone leaves what they're at and is on their feet. */
	static void breakOff(Life life, Stage stage, List<LivingEntity> hands) {
		life.talk = null;
		if (life.jobs.isEmpty()) {
			return;
		}
		for (LivingEntity hand : hands) {
			end(life, stage, hand);
		}
		life.jobs.clear();
	}

	/** {@code hand} (gone from the ship, or taken) with nothing of ship's life left on them. */
	static void leave(LivingEntity hand) {
		hand.removeAttached(DOING);
		putAway(hand);
	}

	private static void end(Life life, Stage stage, LivingEntity hand) {
		Job job = life.jobs.remove(hand.getUUID());
		if (job == null) {
			return;
		}
		leave(hand);
		if (job.there && job.doing == SLEEP) {
			hand.removeAttached(CampNights.ASLEEP);
		}
		if (job.there && job.spot != null) {
			stage.rise(hand, job.stand);
		}
	}

	/** {@code hand} can't be at anything: down, tending someone, fishing, fighting. */
	private static boolean kept(LivingEntity hand) {
		return !hand.isAlive() || Downed.isDowned(hand) || Crewmen.caring(hand) || Anglers.angling(hand)
			|| hand instanceof Mob m && m.getTarget() != null;
	}

	/** One tick at a job. False once it's done with. */
	private static boolean work(ServerLevel level, Life life, Stage stage, Voyage voyage, LivingEntity hand, Job job, long now) {
		if (kept(hand)) {
			return false;
		}
		if (!job.there) {
			if (stage.walking(hand)) {
				Vec3 at = stage.at(hand);
				if (job.got == null || job.got.distanceToSqr(at) > HELD_UP * HELD_UP) {
					job.got = at;
					job.gotAt = now;
				}
				// (one after another, so that the rest get by)
				if (now - job.begun >= GIVE_UP || now - job.gotAt >= HELD_UP_TICKS + Math.floorMod(hand.getId(), 4) * 30) {
					life.stuck.put(hand.getUUID(), now + STUCK);
					return false;
				}
				return true;
			}
			Vec3 at = stage.at(hand);
			double dx = at.x - job.stand.x, dz = at.z - job.stand.z;
			if (dx * dx + dz * dz > 0.8 || Math.abs(at.y - job.stand.y) > 1.2) {
				if (now < job.setOff) {
					return true;
				}
				job.setOff = now + AGAIN_AFTER;
				if (now - job.begun >= GIVE_UP || !stage.send(hand, job.stand, Corsairs.WALK_PACE, now)) {
					life.stuck.put(hand.getUUID(), now + STUCK);
					return false;
				}
				return true;
			}
			job.there = true;
			job.until = now + job.length;
			if (job.spot != null) {
				stage.settle(hand, job.spot, job.doing == SLEEP, job.face);
			}
			if (job.doing == SLEEP) {
				hand.setAttached(CampNights.ASLEEP, CampNights.LIE);
			} else if (job.doing != TALK) {
				hand.setAttached(DOING, job.doing);
			}
			takeUp(hand, switch (job.doing) {
				case EAT, EAT_STOOD -> FOOD[Math.floorMod(hand.getId() + (int)life.meal, FOOD.length)];
				case SWAB -> Items.BRUSH;
				case MEND -> Items.STRING;
				default -> null;
			});
		}
		if (now >= job.until && job.doing != HELM || job.doing == SLEEP && !night(level)) {
			return false;
		}
		stage.hold(hand);
		boolean spoken = hand instanceof PathfinderMob mob && McaCompat.busy(mob);
		boolean talking = life.talk != null && (life.talk.a.equals(hand.getUUID()) || life.talk.b.equals(hand.getUUID()));
		if (!Float.isNaN(job.face) && !spoken) {
			face(hand, stage.yaw() + job.face, !talking);
		}
		long t = now + hand.getId() * 7L;
		RandomSource random = hand.getRandom();
		switch (job.doing) {
			case EAT, EAT_STOOD -> {
				if (t % BITE == 0L) {
					bite(level, hand);
				}
			}
			case SWAB -> {
				if (t % 24L == 0L) {
					hand.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
					Vec3 ahead = Vec3.directionFromRotation(0.0F, hand.getYRot());
					level.sendParticles(ParticleTypes.SPLASH, hand.getX() + ahead.x * 0.8, hand.getY() + 0.1, hand.getZ() + ahead.z * 0.8, 3, 0.2, 0.0, 0.2, 0.0);
					level.playSound(null, hand.getX(), hand.getY(), hand.getZ(), SoundEvents.BRUSH_GENERIC, SoundSource.NEUTRAL, 0.35F, 0.7F + random.nextFloat() * 0.2F);
				}
			}
			case HAUL -> {
				if (t % 20L == 0L) {
					hand.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
					level.playSound(null, hand.getX(), hand.getY() + 1.0, hand.getZ(), SoundEvents.LEAD_TIED, SoundSource.NEUTRAL, 0.5F, 0.7F + random.nextFloat() * 0.2F);
				}
			}
			case LOOKOUT -> {
				// (sweeping the sea ahead, from bow to beam and back)
				if (!spoken && !talking) {
					hand.setYHeadRot(stage.yaw() + Mth.sin(t * 0.015F) * 70.0F);
				}
				if (t % SCAN == 0L) {
					scan(level, life, stage, voyage, hand, now);
				}
			}
			case SLEEP -> {
				if (t % CampNights.SNORE_EVERY == 0L && random.nextFloat() < CampNights.SNORE_CHANCE) {
					if (hand instanceof Mob m) {
						CampNights.snore(m);
					}
				}
			}
			default -> {
			}
		}
		return true;
	}

	/** {@code hand} turned to {@code yaw} (degrees, the world's), head and all if {@code head}. */
	private static void face(LivingEntity hand, float yaw, boolean head) {
		hand.setYRot(yaw);
		hand.setYBodyRot(yaw);
		if (head) {
			hand.setYHeadRot(yaw);
		}
	}

	/** Which way (her frame, degrees) {@code to} lies from {@code from}. */
	private static float toward(Vec3 from, Vec3 to) {
		return (float)(Mth.atan2(to.z - from.z, to.x - from.x) * Mth.RAD_TO_DEG) - 90.0F;
	}

	/** A bite: the sound of it, crumbs, the hand to the mouth. */
	private static void bite(ServerLevel level, LivingEntity hand) {
		Integer slot = hand.getAttached(HOLDING);
		if (slot == null) {
			return;
		}
		ItemStack food = hand.getItemBySlot(slot(slot));
		hand.swing(slot == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, hand.getX(), hand.getEyeY(), hand.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.5F,
			0.9F + hand.getRandom().nextFloat() * 0.2F);
		if (!food.isEmpty()) {
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, food.getItem()), hand.getX(), hand.getEyeY() - 0.1, hand.getZ(), 4, 0.1, 0.1, 0.1, 0.05);
		}
	}

	private static EquipmentSlot slot(int held) {
		return held == 0 ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
	}

	/** {@code what} in {@code hand}'s free hand (the main one if it is); nothing if both are full. */
	private static void takeUp(LivingEntity hand, @Nullable Item what) {
		if (what == null || hand.hasAttached(HOLDING)) {
			return;
		}
		int held = hand.getMainHandItem().isEmpty() ? 0 : hand.getOffhandItem().isEmpty() ? 1 : -1;
		if (held < 0) {
			return;
		}
		hand.setAttached(HOLDING, held);
		hand.setItemSlot(slot(held), new ItemStack(what));
		if (hand instanceof Mob m) {
			// (it's the ship's: nothing to be had by killing them for it)
			m.setDropChance(slot(held), 0.0F);
		}
	}

	/** What {@code hand} took up for a job is put away (if they still have it: a weapon drawn since is left be). */
	private static void putAway(LivingEntity hand) {
		Integer held = hand.removeAttached(HOLDING);
		if (held == null) {
			return;
		}
		ItemStack there = hand.getItemBySlot(slot(held));
		boolean ours = there.is(Items.BRUSH) || there.is(Items.STRING);
		for (Item food : FOOD) {
			ours |= there.is(food);
		}
		if (ours) {
			hand.setItemSlot(slot(held), ItemStack.EMPTY);
		}
		if (hand instanceof Mob m) {
			m.setDropChance(slot(held), net.minecraft.world.entity.DropChances.DEFAULT_EQUIPMENT_DROP_CHANCE);
		}
	}

	// ---- who does what ------------------------------------------------------------------------------------------------

	private static void give(Life life, LivingEntity hand, Job job) {
		life.jobs.put(hand.getUUID(), job);
	}

	/** Those with nothing on found something to be at. */
	private static void assign(ServerLevel level, Life life, Stage stage, List<LivingEntity> hands, Voyage voyage, long now) {
		RandomSource random = level.getRandom();
		Deck deck = stage.deck();
		boolean night = night(level);
		List<LivingEntity> free = new ArrayList<>();
		LivingEntity captain = null;
		for (LivingEntity hand : hands) {
			if (hand.getUUID().equals(voyage.captain())) {
				captain = hand;
			} else if (!kept(hand) && !(hand instanceof PathfinderMob mob && McaCompat.busy(mob)) && !CampNights.asleep(hand)
				&& !life.stuck.containsKey(hand.getUUID())) {
				free.add(hand);
			}
		}
		if (captain != null) {
			captain(life, stage, captain, voyage, now);
		}
		// the watch: always the same few of them for the day (a lookout, and one more at night)
		long day = level.getOverworldClockTime() / 24000L;
		List<LivingEntity> watch = new ArrayList<>(free);
		watch.sort(Comparator.comparingLong(h -> h.getUUID().getLeastSignificantBits() * (day * 2L + 1L)));
		LivingEntity lookout = null;
		if (hands.size() >= 4) {
			// (relieved each spell by the next of them who isn't on her guns)
			List<LivingEntity> off = watch.stream().filter(h -> !voyage.gunners().contains(h.getUUID())).toList();
			List<LivingEntity> from = off.isEmpty() ? watch : off;
			lookout = from.isEmpty() ? null : from.get((int)Math.floorMod(now / SPELL, (long)Math.min(3, from.size())));
		}
		LivingEntity second = null;
		for (LivingEntity h : watch) {
			if (h != lookout) {
				second = h;
				break;
			}
		}
		boolean haul = hauling(life, voyage, stage, now);
		Set<Vec3> taken = taken(life, stage, hands);
		int hauling = 0;
		for (LivingEntity hand : free) {
			UUID id = hand.getUUID();
			Job had = life.jobs.get(id);
			boolean gunner = voyage.gunners().contains(id);
			boolean awake = hand == lookout || hand == second;
			if (had != null && (had.doing == SLEEP || had.doing == EAT || had.doing == EAT_STOOD || had.doing == HAUL)) {
				continue;
			}
			if (night && !awake) {
				// to bed, whatever they're at
				Job bed = bed(stage, hand, taken, now, level);
				if (bed != null) {
					end(life, stage, hand);
					give(life, hand, bed);
					taken.add(bed.stand);
				}
				continue;
			}
			if (life.meal >= 0L && !life.ate.contains(id) && !voyage.hungry()) {
				life.ate.add(id);
				Job eat = hand == lookout || gunner ? new Job(EAT_STOOD, stage.at(hand), null, Float.NaN, MEAL / 2 + random.nextInt(MEAL_MORE), now)
					: mess(life, stage, hand, taken, random, now);
				if (eat != null) {
					end(life, stage, hand);
					give(life, hand, eat);
					taken.add(eat.stand);
					continue;
				}
			}
			if (had != null) {
				continue;
			}
			if (hand == lookout) {
				Vec3 bow = bow(stage, hand);
				if (bow != null) {
					give(life, hand, new Job(LOOKOUT, bow, null, 0.0F, SPELL, now));
				}
				continue;
			}
			if (stage.walking(hand)) {
				continue;
			}
			if (gunner) {
				// by his gun, looking out over it, or sponging it down
				Vec3 by = stage.gun(hand);
				if (by != null) {
					give(life, hand, new Job(random.nextInt(4) == 0 ? SWAB : TALK, by, null, by.x > 0.0 ? -90.0F : 90.0F, IDLE, now));
				}
				continue;
			}
			if (haul && hauling < HAULERS) {
				Vec3 at = nearest(deck.masts(), stage.at(hand), taken);
				if (at != null) {
					give(life, hand, new Job(HAUL, at, null, mast(deck, at), HAULING, now));
					taken.add(at);
					if (hauling++ == 0) {
						Speech.say(level, hand, Component.translatable("ship_life.jaymoskingdoms.haul." + random.nextInt(CRIES)), Speech.WHITE, CARRY);
					}
					continue;
				}
			}
			if (random.nextInt(8) == 0) {
				// (looked at every half second: a hand idles a few seconds between one thing and the next)
				Job job = random.nextFloat() < AT_SOMETHING ? idle(stage, hand, taken, random, night, now) : null;
				if (job != null) {
					give(life, hand, job);
					taken.add(job.stand);
				}
			}
		}
	}

	/** Her captain at the wheel, facing her bow; a meal there, when it's on. */
	private static void captain(Life life, Stage stage, LivingEntity captain, Voyage voyage, long now) {
		if (kept(captain) || CampNights.asleep(captain) || now < life.captainNext || life.stuck.containsKey(captain.getUUID())) {
			return;
		}
		life.captainNext = now + LOOK * 5;
		Vec3 post = stage.helm() != null ? stage.helm() : stage.at(captain);
		Job had = life.jobs.get(captain.getUUID());
		if (life.meal >= 0L && !life.ate.contains(captain.getUUID()) && !voyage.hungry()) {
			life.ate.add(captain.getUUID());
			end(life, stage, captain);
			give(life, captain, new Job(EAT_STOOD, post, null, 0.0F, MEAL, now));
		} else if (had == null) {
			give(life, captain, new Job(HELM, post, null, 0.0F, IDLE, now));
		}
	}

	/** Every place someone's at or making for. */
	private static Set<Vec3> taken(Life life, Stage stage, List<LivingEntity> hands) {
		Deck deck = stage.deck();
		Set<Vec3> out = new HashSet<>(deck.guns.values());
		for (LivingEntity hand : hands) {
			Job job = life.jobs.get(hand.getUUID());
			Vec3 at = job != null ? job.stand : deck.nearest(stage.at(hand));
			if (at != null) {
				out.add(at);
			}
		}
		return out;
	}

	private static @Nullable Vec3 nearest(List<Vec3> places, Vec3 at, Set<Vec3> taken) {
		Vec3 best = null;
		for (Vec3 p : places) {
			if (!taken.contains(p) && (best == null || p.distanceToSqr(at) < best.distanceToSqr(at))) {
				best = p;
			}
		}
		return best;
	}

	/** Which way (her frame, degrees) the mast beside {@code at} stands: a hand hauling faces it. */
	private static float mast(Deck deck, Vec3 at) {
		Vec3 foot = deck.mast(at);
		return foot == null ? 0.0F : toward(at, foot);
	}

	/** The place on her open deck furthest forward that {@code hand} can walk to. */
	private static @Nullable Vec3 bow(Stage stage, LivingEntity hand) {
		Deck deck = stage.deck();
		Vec3 best = null;
		for (Vec3 p : deck.reachable(stage.at(hand))) {
			if (deck.open(p) && !deck.guns.containsValue(p) && (best == null || p.z - Math.abs(p.x) * 0.5 > best.z - Math.abs(best.x) * 0.5)) {
				best = p;
			}
		}
		return best;
	}

	/** Whether hands are wanted at her masts: she's setting or taking in sail, or coming about. */
	private static boolean hauling(Life life, Voyage voyage, Stage stage, long now) {
		if (!(stage instanceof Aboard aboard) || voyage.flying()) {
			return false;
		}
		Crew crew = aboard.crew;
		if (Double.isNaN(life.sail)) {
			life.sail = crew.wantSail;
			life.yaw = crew.wantYaw;
			return false;
		}
		boolean change = Math.abs(crew.wantSail - life.sail) >= SAIL_CHANGE || Math.abs(Mth.wrapDegrees(crew.wantYaw - life.yaw)) >= COMES_ABOUT;
		if (!change || now < life.nextHaul) {
			return false;
		}
		life.sail = crew.wantSail;
		life.yaw = crew.wantYaw;
		life.nextHaul = now + HAUL_GAP;
		return true;
	}

	/** Below, out of the way: where {@code hand} turns in. On deck if she has no below, or it's full. */
	private static @Nullable Job bed(Stage stage, LivingEntity hand, Set<Vec3> taken, long now, ServerLevel level) {
		Deck deck = stage.deck();
		Vec3 at = stage.at(hand);
		Vec3 best = null;
		double bestD = Double.MAX_VALUE;
		for (Vec3 p : deck.reachable(at)) {
			if (deck.climb(p) || taken.contains(p)) {
				continue;
			}
			boolean crowded = false;
			for (Vec3 t : taken) {
				crowded |= t.distanceToSqr(p) < 3.0;
			}
			double d = p.distanceToSqr(at) + (deck.open(p) ? 10000.0 : 0.0) + (deck.open(p) && !deck.rail(p) ? 5000.0 : 0.0) + (deck.room(p) < 2 ? 3000.0 : 0.0);
			if (!crowded && d < bestD) {
				best = p;
				bestD = d;
			}
		}
		return best == null ? null : new Job(SLEEP, best, best.add(0.0, LIE_RAISE, 0.0), hand.getRandom().nextInt(4) * 90.0F, (int)(RISE - BED), now);
	}

	/** A place at the mess: a deck place near where her hands gather, sat facing the rest. */
	private static @Nullable Job mess(Life life, Stage stage, LivingEntity hand, Set<Vec3> taken, RandomSource random, long now) {
		Deck deck = stage.deck();
		List<Vec3> can = deck.reachable(stage.at(hand)).stream().filter(p -> deck.open(p) && !deck.climb(p)).toList();
		if (life.messOf != deck || life.mess == null) {
			// the roomiest stretch of her deck near her middle
			life.messOf = deck;
			life.mess = null;
			double best = -Double.MAX_VALUE;
			for (Vec3 p : can) {
				int room = 0;
				for (Vec3 q : can) {
					if (q.distanceToSqr(p) <= MESS * MESS) {
						room++;
					}
				}
				double score = room - Math.abs(p.x) * 0.5 - Math.abs(p.z) * 0.15;
				if (score > best) {
					best = score;
					life.mess = p;
				}
			}
		}
		Vec3 mess = life.mess;
		if (mess == null) {
			return null;
		}
		List<Vec3> spots = new ArrayList<>();
		for (Vec3 p : can) {
			double d = p.distanceToSqr(mess);
			if (d <= MESS * MESS && d > 0.5 && !taken.contains(p)) {
				spots.add(p);
			}
		}
		if (spots.isEmpty()) {
			return new Job(EAT_STOOD, stage.at(hand), null, Float.NaN, MEAL / 2 + random.nextInt(MEAL_MORE), now);
		}
		Vec3 p = spots.get(random.nextInt(spots.size()));
		return new Job(EAT, p, p.add(0.0, -SIT_DROP, 0.0), toward(p, mess), MEAL + random.nextInt(MEAL_MORE), now);
	}

	/** Something for an idle hand near where he is: her rail, a seat, a brush, some mending. Null: nothing near. */
	private static @Nullable Job idle(Stage stage, LivingEntity hand, Set<Vec3> taken, RandomSource random, boolean night, long now) {
		Deck deck = stage.deck();
		Vec3 at = stage.at(hand);
		int length = IDLE + random.nextInt(IDLE_MORE);
		List<Vec3> near = deck.reachable(at).stream()
			.filter(p -> deck.open(p) && !deck.climb(p) && !taken.contains(p) && p.distanceToSqr(at) <= Corsairs.STROLL * Corsairs.STROLL * 2.0).toList();
		if (near.isEmpty()) {
			return null;
		}
		int what = random.nextInt(10);
		if (what < 4 || night) {
			List<Vec3> rails = near.stream().filter(deck::rail).toList();
			if (!rails.isEmpty()) {
				Vec3 p = rails.get(random.nextInt(rails.size()));
				return new Job(LEAN, p, null, p.x > 0.0 ? -90.0F : 90.0F, length, now);
			}
		}
		if (what < 8) {
			boolean mend = what >= 6;
			Set<Vec3> reach = new HashSet<>(near);
			List<Deck.Seat> seats = deck.seats().stream().filter(s -> reach.contains(s.from())).toList();
			if (!seats.isEmpty()) {
				Deck.Seat s = seats.get(random.nextInt(seats.size()));
				return new Job(mend ? MEND : SIT, s.from(), s.top().add(0.0, -SIT_DROP, 0.0), toward(s.top(), s.from()), length, now);
			}
			if (mend) {
				Vec3 p = near.get(random.nextInt(near.size()));
				return new Job(MEND, p, p.add(0.0, -SIT_DROP, 0.0), random.nextInt(4) * 90.0F, length, now);
			}
		}
		Vec3 p = near.get(random.nextInt(near.size()));
		return new Job(SWAB, p, null, random.nextInt(8) * 45.0F, length / 2, now);
	}

	// ---- the lookout --------------------------------------------------------------------------------------------------

	/** The lookout looks round: a ship not called lately, or land where there was none, is called out. */
	private static void scan(ServerLevel level, Life life, Stage stage, Voyage voyage, LivingEntity lookout, long now) {
		life.called.values().removeIf(at -> now - at > AGAIN);
		Ship own = lookout.getVehicle() instanceof Ship s ? s : null;
		for (Ship other : Ships.in(level)) {
			if (other == own || other.foundering() || life.called.containsKey(other.getUUID()) || other.distanceToSqr(lookout) > SHIP_SIGHT * SHIP_SIGHT) {
				continue;
			}
			life.called.put(other.getUUID(), now);
			cry(level, lookout, "sail", bearing(stage, other.position().subtract(lookout.position())));
			return;
		}
		if (!voyage.underWay() || voyage.flying()) {
			return;
		}
		boolean land = false;
		Vec3 where = null;
		int start = lookout.getRandom().nextInt(8);
		for (int i = 0; i < 8 && !land; i++) {
			double turn = (start + i) * Mth.HALF_PI / 2.0;
			for (int far : LAND_SIGHT) {
				Vec3 off = new Vec3(Math.cos(turn) * far, 0.0, Math.sin(turn) * far);
				BlockPos at = BlockPos.containing(lookout.position().add(off));
				if (Loaded.made(level, at) && level.getHeight(Heightmap.Types.OCEAN_FLOOR, at.getX(), at.getZ()) > Stacked.seaLevel(level) + 1) {
					land = true;
					where = off;
					break;
				}
			}
		}
		if (land && !life.land && now - life.landCalled > AGAIN / 4) {
			life.landCalled = now;
			cry(level, lookout, "land", bearing(stage, where));
		}
		life.land = land;
	}

	private static void cry(ServerLevel level, LivingEntity lookout, String what, String bearing) {
		Speech.say(level, lookout, Component.translatable("ship_life.jaymoskingdoms.cry." + what + "." + level.getRandom().nextInt(CRIES),
			Component.translatable("ship_life.jaymoskingdoms.bearing." + bearing)), Speech.YELLOW, CRY);
	}

	/** Where {@code off} (the world's) lies from her, as a sailor says it. */
	private static String bearing(Stage stage, Vec3 off) {
		return bearing(stage.yaw(), off);
	}

	/** As {@link #bearing(Stage, Vec3)}, of a ship lying {@code heading} (degrees). */
	static String bearing(float heading, Vec3 off) {
		float yaw = Mth.wrapDegrees((float)(Mth.atan2(off.z, off.x) * Mth.RAD_TO_DEG) - 90.0F - heading);
		float turn = Math.abs(yaw);
		// (a turn to the right, clockwise, is a greater yaw: starboard)
		String side = yaw > 0.0F ? "starboard" : "port";
		return turn < 22.5F ? "ahead" : turn > 157.5F ? "astern" : side + (turn < 67.5F ? "_bow" : turn < 112.5F ? "_beam" : "_quarter");
	}

	// ---- talk ---------------------------------------------------------------------------------------------------------

	private static void talk(ServerLevel level, Life life, Stage stage, List<LivingEntity> hands, Map<UUID, LivingEntity> here, Voyage voyage, long now) {
		RandomSource random = level.getRandom();
		Talk talk = life.talk;
		if (talk != null) {
			LivingEntity a = here.get(talk.a), b = here.get(talk.b);
			if (a == null || b == null || kept(a) || kept(b) || CampNights.asleep(a) || CampNights.asleep(b)) {
				life.talk = null;
				return;
			}
			look(a, b);
			look(b, a);
			if (now < talk.next) {
				return;
			}
			if (a.distanceToSqr(b) > NEAR * NEAR * 1.7) {
				// (one's still walking over; given up if it takes too long)
				talk.next = now + LOOK;
				if (!stage.walking(a) && !stage.walking(b) || !life.busy(a) && !life.busy(b)) {
					life.talk = null;
				}
				return;
			}
			if (talk.line >= LINES) {
				life.talk = null;
				for (UUID id : new UUID[] {talk.a, talk.b}) {
					Job job = life.jobs.get(id);
					if (job != null && job.doing == TALK) {
						job.until = now;
					}
				}
				return;
			}
			Speech.chat(level, talk.line % 2 == 0 ? a : b, Component.translatable(talk.key + "." + talk.line), TINT, CARRY);
			talk.line++;
			talk.next = now + LINE_GAP + random.nextInt(LINE_GAP_MORE);
			return;
		}
		if (now < life.nextTalk || now % LOOK != 0L) {
			return;
		}
		life.nextTalk = now + LOOK * 2;
		List<LivingEntity> can = new ArrayList<>();
		for (LivingEntity hand : hands) {
			if (!kept(hand) && !CampNights.asleep(hand) && !(hand instanceof PathfinderMob mob && McaCompat.busy(mob)) && !stage.walking(hand)
				&& level.getNearestPlayer(hand, HEARD) instanceof ServerPlayer p && !p.isSpectator()) {
				can.add(hand);
			}
		}
		if (can.size() < 2) {
			return;
		}
		LivingEntity a = can.get(random.nextInt(can.size()));
		LivingEntity b = can.stream().filter(h -> h != a).min(Comparator.comparingDouble(a::distanceToSqr)).orElseThrow();
		LivingEntity walker = !life.busy(a) ? a : !life.busy(b) ? b : null;
		LivingEntity still = walker == a ? b : a;
		if (a.distanceToSqr(b) > NEAR * NEAR) {
			if (walker == null || voyage.gunners().contains(walker.getUUID())) {
				return;
			}
			// one walks over to the other
			Deck deck = stage.deck();
			Vec3 to = stage.at(still);
			Vec3 by = nearest(deck.reachable(stage.at(walker)).stream().filter(p -> deck.open(p) && p.distanceToSqr(to) > 1.0).toList(), to,
				taken(life, stage, hands));
			if (by == null || by.distanceToSqr(to) > NEAR * NEAR) {
				return;
			}
			give(life, walker, new Job(TALK, by, null, toward(by, to), TALKING + LINE_GAP * LINES, now));
			stage.send(walker, by, Corsairs.WALK_PACE, now);
		}
		for (LivingEntity hand : new LivingEntity[] {a, b}) {
			if (!life.busy(hand) && !voyage.gunners().contains(hand.getUUID())) {
				give(life, hand, new Job(TALK, stage.at(hand), null, toward(stage.at(hand), stage.at(hand == a ? b : a)), TALKING, now));
			}
		}
		life.talk = new Talk(a.getUUID(), b.getUUID(), subject(level, life, stage, voyage, a, b, random, now), now + LOOK);
		life.nextTalk = now + TALK_GAP + random.nextInt(TALK_GAP_MORE);
	}

	private static void look(LivingEntity a, LivingEntity b) {
		if (a instanceof Mob m) {
			m.getLookControl().setLookAt(b, 30.0F, 30.0F);
		}
		float yaw = (float)(Mth.atan2(b.getZ() - a.getZ(), b.getX() - a.getX()) * Mth.RAD_TO_DEG) - 90.0F;
		// (no further round than a neck goes)
		a.setYHeadRot(a.yBodyRot + Mth.clamp(Mth.wrapDegrees(yaw - a.yBodyRot), -75.0F, 75.0F));
	}

	/** What two of them talk about (the talk's lang key): what's on their minds just now, or the voyage. */
	private static String subject(ServerLevel level, Life life, Stage stage, Voyage voyage, LivingEntity a, LivingEntity b, RandomSource random, long now) {
		List<String> about = new ArrayList<>();
		about.add("voyage." + voyage.kind());
		about.add("voyage." + voyage.kind());
		about.add(level.isThundering() ? "weather.storm" : level.isRaining() ? "weather.rain" : night(level) ? "weather.night" : "weather.fair");
		if (now - life.fought < FIGHT_TALK) {
			about.add("fight");
			about.add("fight");
		}
		if (voyage.hungry()) {
			about.add("hungry");
			about.add("hungry");
		} else if (at(life, a, EAT, EAT_STOOD) || at(life, b, EAT, EAT_STOOD)) {
			about.add("meal");
			about.add("meal");
			about.add("meal");
		}
		if (!voyage.flying()) {
			about.add("catch");
		}
		if (!voyage.underWay()) {
			about.add("anchor");
		}
		return "ship_life.jaymoskingdoms." + about.get(random.nextInt(about.size())) + "." + random.nextInt(TALKS);
	}

	private static boolean at(Life life, LivingEntity hand, int... doing) {
		Job job = life.jobs.get(hand.getUUID());
		if (job != null) {
			for (int d : doing) {
				if (job.doing == d) {
					return true;
				}
			}
		}
		return false;
	}

	// ---- aboard a ship under way --------------------------------------------------------------------------------------

	/** A crew aboard their ship cast off: they ride her at their stations ({@link Ship#SEAT}) and walk her by moving them. */
	static final class Aboard implements Stage {
		private final Ship ship;
		final Crew crew;
		private final Deck deck;

		Aboard(Ship ship, Crew crew, Deck deck) {
			this.ship = ship;
			this.crew = crew;
			this.deck = deck;
		}

		@Override
		public Deck deck() {
			return this.deck;
		}

		@Override
		public Vec3 at(LivingEntity hand) {
			Vec3 seat = hand.getAttached(Ship.SEAT);
			return seat != null ? seat : this.ship.toLocal(hand.position());
		}

		@Override
		public float yaw() {
			return this.ship.getYRot();
		}

		@Override
		public boolean send(LivingEntity hand, Vec3 to, double pace, long now) {
			List<Vec3> way = this.deck.path(this.at(hand), to);
			if (way == null || way.isEmpty()) {
				return false;
			}
			Crew.Walk walk = this.crew.walks.computeIfAbsent(hand.getUUID(), k -> new Crew.Walk());
			walk.way = new ArrayList<>(way);
			walk.pace = pace;
			walk.rest = now;
			return true;
		}

		@Override
		public boolean walking(LivingEntity hand) {
			Crew.Walk walk = this.crew.walks.get(hand.getUUID());
			return walk != null && !walk.way.isEmpty();
		}

		@Override
		public @Nullable Vec3 gun(LivingEntity gunner) {
			// (Corsairs walks him from gun to gun as they want loading)
			Vec3 at = this.at(gunner);
			for (Map.Entry<Long, UUID> e : this.crew.gunners.entrySet()) {
				Vec3 by = e.getValue().equals(gunner.getUUID()) ? this.deck.guns.get(e.getKey()) : null;
				if (by != null && by.distanceToSqr(at) <= Corsairs.AT_GUN * Corsairs.AT_GUN) {
					return by;
				}
			}
			return null;
		}

		@Override
		public void settle(LivingEntity hand, Vec3 spot, boolean lying, float face) {
			hand.setAttached(Ship.SEAT, spot);
		}

		@Override
		public void rise(LivingEntity hand, Vec3 stand) {
			if (hand.hasAttached(Ship.SEAT)) {
				hand.setAttached(Ship.SEAT, stand);
			}
		}
	}

	/** One tick of the life of {@code ship}'s crew ({@code Corsairs.deckwork}). */
	static Life aboard(ServerLevel level, Ship ship, Crew crew, Deck deck, List<LivingEntity> hands, boolean fighting, long now) {
		Life life = of(crew);
		boolean hungry = crew.stores != null && crew.stores.getOrDefault(Provisions.HUNGRY, 0L) != 0L;
		String kind = PillagerShips.FLAG.equals(crew.flag) ? "pillager" : ship.flying() ? "sky" : crew.side.id();
		tick(level, life, new Aboard(ship, crew, deck), hands, new Voyage(kind, crew.captain, Set.copyOf(crew.gunners.values()), hungry,
			Math.abs(ship.way()) > 0.03, ship.flying()), fighting, now);
		return life;
	}
}
