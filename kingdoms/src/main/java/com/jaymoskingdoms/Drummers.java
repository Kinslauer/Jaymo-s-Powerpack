package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.Hearing;
import com.jaymoskingdoms.fight.tactics.Arsenal;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The drummers. Andy, 2026-12-23: "Orc camps keep drummers as well, and they will play as they march and attack, and the
 * whole time a camp is threatened as well. they fight back only when directly threatened, with double axes."
 * <ul>
 * <li><b>Who.</b> An orc camp keeps {@link #PER_CAMP} of its own ({@link Orcs#DRUMMER}: a job of their own, raised in camps
 * that stood before there were any too, {@link OrcCamps}). A war band takes one along, two if it is {@link #BIG_BAND} strong
 * or more; a barbarian band takes a drummer the same way ({@link #join}). Each wears a drum slung at the waist (the mark
 * {@link #DRUM}, drawn by the client) and beats it with a bone in each hand.</li>
 * <li><b>The beat.</b> Stroke by stroke, so the pace can change ({@link Pace}): slow on the march, quicker once the band is
 * on the town, a steady pounding for a camp on alert that quickens when its foes are close. In a camp on alert the
 * drummers go to its two big war drums by the fire and play from there. Dead drummers beat nothing: a band whose
 * drummers have fallen comes on in silence.</li>
 * <li><b>What it does.</b> Their own within {@link #HEARTEN} blocks of a living, playing drummer hit a little harder
 * ({@link #HEARTEN_DAMAGE}) and don't break and run ({@link #heartened}; {@link Bloodshed}'s rout passes them by).</li>
 * <li><b>Fighting back.</b> A drummer goes for no one ({@link #holdsBack}) until someone strikes it or a foe comes within
 * {@link #CROWDED} blocks. Then the bones go away and the axes come out, one in each hand or (for about half of them, by
 * who they are) one double-headed axe, and it fights until it has been left alone for {@link #FIGHT_TICKS}.</li>
 * </ul>
 * Nothing but the mark is saved: a restart finds its drummers again as they next think ({@link #note}).
 */
public final class Drummers {
	// ---- tuning ----
	/** Drummers an orc camp keeps; a band takes one, two from this many strong. */
	static final int PER_CAMP = 2, BIG_BAND = 10;
	/** A drummer: health, blows (with its axes out), pace. */
	static final double HEALTH = 30.0, DAMAGE = 5.0, SPEED = 0.3;
	/** It fights back with a foe this near (blocks), and for this long after it was last struck or crowded (ticks). */
	static final double CROWDED = 4.0;
	static final long FIGHT_TICKS = 20L * 5;
	/** A blow counts as fresh for this long (ticks). */
	static final int STRUCK_TICKS = 20 * 5;
	/** Their own this near a playing drummer take heart (blocks): this much harder a blow, for this long after a heavy stroke (ticks). */
	static final double HEARTEN = 16.0, HEARTEN_DAMAGE = 1.5;
	static final long HEARTEN_TICKS = 20L * 4;
	/** How far a band's drums carry (blocks); how far the mobs about hear a heavy stroke. */
	static final double REACH = 112.0, HEARD = 48.0;
	/** A camp's pounding quickens with a foe this near one of its drummers (blocks). */
	static final double CLOSE = 16.0;
	/** A beat nobody has asked for in this long stops (ticks); drummers are minded this often. */
	static final long BEAT_HOLD = 25L;
	static final int MIND_EVERY = 5;
	/** A camp drummer plays from within this of its big drum (blocks, squared). */
	static final double AT_DRUM_SQR = 2.5 * 2.5;

	/** How the drums go: the bar's length (ticks), and when in it the heavy and the light strokes fall. */
	enum Pace {
		/** A band on the march: slow, one heavy stroke and two light ones answering. */
		MARCH(40, new int[] {0}, new int[] {12, 19}),
		/** The band is on the town. */
		ATTACK(16, new int[] {0}, new int[] {8}),
		/** A camp on alert: steady. */
		CAMP(20, new int[] {0}, new int[] {10}),
		/** A camp with its foes close. */
		CLOSE(12, new int[] {0}, new int[] {6});

		final int bar;
		final int[] heavy, light;

		Pace(int bar, int[] heavy, int[] light) {
			this.bar = bar;
			this.heavy = heavy;
			this.light = light;
		}
	}

	/** Wears a drum at the waist (kept, and synced for the look). */
	public static final AttachmentType<Boolean> DRUM = AttachmentRegistry.create(JaymosKingdoms.id("war_drummer"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	static final Identifier HEAVY_ID = JaymosKingdoms.id("war_drum.heavy"), LIGHT_ID = JaymosKingdoms.id("war_drum.light");
	static final Holder<SoundEvent> HEAVY = Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, HEAVY_ID, SoundEvent.createVariableRangeEvent(HEAVY_ID));
	static final Holder<SoundEvent> LIGHT = Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, LIGHT_ID, SoundEvent.createVariableRangeEvent(LIGHT_ID));
	private static final Identifier HEART = JaymosKingdoms.id("drummer_heart");

	/** A drummer being minded: until when it fights, and (a band's, who was something else before) what its hands held. */
	private static final class Mind {
		long fightUntil;
		@Nullable ItemStack main, off;
	}

	/** A camp's or a band's beat: its pace, when the bar began, who plays, how far it carries, and when it was last asked for. */
	private static final class Beat {
		Pace pace;
		long from, until;
		List<Mob> players = List.of();
		double reach;
		int turn;
	}

	private static final Map<Mob, Mind> MINDS = new WeakHashMap<>();
	private static final Map<Integer, Beat> BEATS = new HashMap<>();
	/** Who has taken heart, until when. */
	private static final Map<LivingEntity, Long> HEARTS = new WeakHashMap<>();

	private Drummers() {
	}

	static void register() {
		java.util.Objects.requireNonNull(DRUM);
		ServerTickEvents.END_SERVER_TICK.register(Drummers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MINDS.clear();
			BEATS.clear();
			HEARTS.clear();
		});
	}

	// ---- who they are ---------------------------------------------------------------------------------------------------

	/** {@code e} carries a drum. */
	public static boolean is(@Nullable Entity e) {
		return e != null && Boolean.TRUE.equals(e.getAttached(DRUM));
	}

	/** A camp's own drummer by its job (not one a band only took along). */
	private static boolean byJob(Mob m) {
		return m instanceof Worker w && w.role() == Orcs.DRUMMER;
	}

	/** {@code m} is a drummer with its bones in its hands: it goes for no one. */
	public static boolean holdsBack(Mob m) {
		if (!is(m)) {
			return false;
		}
		Mind mind = MINDS.get(m);
		return mind == null || mind.fightUntil <= m.level().getGameTime();
	}

	/** A drummer that is beating its drum just now (on its feet, not in a fight). */
	private static boolean playing(Mob m) {
		return m.isAlive() && !Downed.isDowned(m) && !m.isSleeping() && holdsBack(m);
	}

	/** {@code e} has a drummer's beat in its ears: it hits a little harder and won't break and run. */
	public static boolean heartened(LivingEntity e) {
		Long until = HEARTS.get(e);
		return until != null && until > e.level().getGameTime();
	}

	/** One of the drummers thinks (an orc's own tick, a raider's step): it is minded from here on, and a camp's own wears its drum. */
	static void note(Mob m) {
		if (byJob(m) && !is(m)) {
			m.setAttached(DRUM, true);
		}
		if (is(m)) {
			MINDS.computeIfAbsent(m, k -> new Mind());
		}
	}

	// ---- a band's -------------------------------------------------------------------------------------------------------

	/**
	 * {@code camp}'s band sets out ({@code party}): an orc or a barbarian band gives one of its fighters the drum, two if it is
	 * {@link #BIG_BAND} or more. They march in the middle of it.
	 */
	static void join(ServerLevel level, int camp, List<UUID> party) {
		String kind = Camps.kind(level.getServer(), camp);
		if (!OrcCamps.KIND.equals(kind) && !Camps.BARBARIAN.equals(kind)) {
			return;
		}
		List<Mob> able = new ArrayList<>();
		for (UUID id : party) {
			if (level.getEntity(id) instanceof Mob m && m instanceof Worker w && (w.role() == Orcs.GRUNT || w.role() == Folk.BARBARIAN) && !m.isPassenger()) {
				able.add(m);
			}
		}
		int want = party.size() >= BIG_BAND ? 2 : 1;
		for (int i = 0; i < want && !able.isEmpty(); i++) {
			Mob m = able.remove(able.size() / 2);
			Mind mind = new Mind();
			mind.main = m.getMainHandItem().copy();
			mind.off = m.getOffhandItem().copy();
			MINDS.put(m, mind);
			m.setAttached(DRUM, true);
			bones(m);
		}
	}

	/** A band's drummer is home ({@code m}): the drum comes off and its own arms go back in its hands. A camp's own keep theirs. */
	static void leave(Mob m) {
		if (!is(m) || byJob(m)) {
			return;
		}
		m.removeAttached(DRUM);
		Mind mind = MINDS.remove(m);
		if (mind != null && mind.main != null) {
			m.setItemSlot(EquipmentSlot.MAINHAND, mind.main);
			m.setItemSlot(EquipmentSlot.OFFHAND, mind.off == null ? ItemStack.EMPTY : mind.off);
		} else {
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
				if (m.getItemBySlot(slot).is(Items.BONE)) {
					m.setItemSlot(slot, ItemStack.EMPTY);
				}
			}
		}
	}

	/** The drummers of {@code party}. */
	static List<Mob> of(List<Mob> party) {
		List<Mob> out = new ArrayList<>();
		for (Mob m : party) {
			if (is(m)) {
				note(m);
				out.add(m);
			}
		}
		return out;
	}

	// ---- the beat -------------------------------------------------------------------------------------------------------

	/**
	 * {@code camp}'s {@code drummers} are to play at {@code pace}, heard {@code reach} blocks, for the next little while (ask
	 * again each step to keep it up). A change of pace starts a fresh bar.
	 */
	static void play(int camp, List<Mob> drummers, Pace pace, double reach, long now) {
		if (drummers.isEmpty()) {
			return;
		}
		Beat beat = BEATS.computeIfAbsent(camp, k -> new Beat());
		if (beat.pace != pace) {
			beat.pace = pace;
			beat.from = now + 1;
		}
		beat.players = drummers;
		beat.reach = reach;
		beat.until = now + BEAT_HOLD;
	}

	/**
	 * A camp on alert ({@link CampAlarm}): its {@code drummers} go to its big war drums by the fire and pound them, faster with
	 * a foe close. One that is fighting someone off is left to it.
	 */
	static void camp(ServerLevel level, Faction camp, BlockPos fire, List<Mob> drummers, List<LivingEntity> foes, double reach, long now) {
		Camps.CampData data = Camps.data(level.getServer(), camp.id());
		boolean close = false;
		int i = 0;
		for (Mob m : drummers) {
			note(m);
			int side = i++ % 2 == 0 ? -1 : 1;
			if (!playing(m)) {
				continue;
			}
			for (LivingEntity foe : foes) {
				close |= foe.distanceToSqr(m) <= CLOSE * CLOSE;
			}
			BlockPos stand = data == null ? fire : OrcBuildings.drumStand(fire, data.gate(), side);
			Vec3 at = Vec3.atBottomCenterOf(stand);
			if (m.distanceToSqr(at) > AT_DRUM_SQR) {
				if (m instanceof Villager v) {
					BehaviorUtils.setWalkAndLookTargetMemories(v, stand, CampAlarm.DEFEND_SPEED, 1);
				} else if (m.getNavigation().isDone()) {
					m.getNavigation().moveTo(at.x, at.y, at.z, CampAlarm.FOLK_DEFEND);
				}
			} else if (data != null) {
				BlockPos drum = OrcBuildings.drum(fire, data.gate(), side);
				m.getNavigation().stop();
				m.getLookControl().setLookAt(drum.getX() + 0.5, drum.getY() + 1.0, drum.getZ() + 0.5);
			}
		}
		play(camp.id(), drummers, close ? Pace.CLOSE : Pace.CAMP, reach, now);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Iterator<Beat> it = BEATS.values().iterator(); it.hasNext();) {
			Beat beat = it.next();
			if (beat.until < now) {
				it.remove();
			} else if (now >= beat.from) {
				int phase = (int)((now - beat.from) % beat.pace.bar);
				boolean heavy = has(beat.pace.heavy, phase);
				if (heavy || has(beat.pace.light, phase)) {
					stroke(level, beat, heavy, now);
				}
			}
		}
		if (server.getTickCount() % MIND_EVERY == 0) {
			for (Mob m : new ArrayList<>(MINDS.keySet())) {
				mind(level, m, now);
			}
			HEARTS.entrySet().removeIf(e -> {
				if (e.getValue() > now && e.getKey().isAlive()) {
					return false;
				}
				AttributeInstance damage = e.getKey().getAttribute(Attributes.ATTACK_DAMAGE);
				if (damage != null) {
					damage.removeModifier(HEART);
				}
				return true;
			});
		}
	}

	private static boolean has(int[] at, int phase) {
		for (int a : at) {
			if (a == phase) {
				return true;
			}
		}
		return false;
	}

	/** One stroke, from the next of the beat's drummers still playing (they pass it between them). */
	private static void stroke(ServerLevel level, Beat beat, boolean heavy, long now) {
		List<Mob> playing = new ArrayList<>();
		for (Mob m : beat.players) {
			if (playing(m) && m.level() == level) {
				playing.add(m);
			}
		}
		if (playing.isEmpty()) {
			return;
		}
		// (the heavy strokes turn about between them; the light ones come from the other)
		Mob m = playing.get(Math.floorMod(heavy ? beat.turn++ : beat.turn, playing.size()));
		Vec3 at = m.position().add(0.0, 1.0, 0.0);
		level.playSound(null, at.x, at.y, at.z, heavy ? HEAVY : LIGHT, SoundSource.HOSTILE, (float)(beat.reach / 16.0), 0.96F + level.getRandom().nextFloat() * 0.08F);
		m.swing(heavy ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		if (!heavy) {
			return;
		}
		Hearing.noise(level, at, HEARD, null, Hearing.Kind.ACTION);
		if (!(m instanceof Worker w)) {
			return;
		}
		int camp = w.factionId();
		for (Mob mate : level.getEntitiesOfClass(Mob.class, m.getBoundingBox().inflate(HEARTEN), e -> e != m && e.isAlive() && e instanceof Worker o
			&& o.factionId() == camp && !is(e))) {
			HEARTS.put(mate, now + HEARTEN_TICKS);
			AttributeInstance damage = mate.getAttribute(Attributes.ATTACK_DAMAGE);
			if (damage != null && damage.getModifier(HEART) == null) {
				damage.addTransientModifier(new AttributeModifier(HEART, HEARTEN_DAMAGE, AttributeModifier.Operation.ADD_VALUE));
			}
		}
	}

	// ---- minding one ----------------------------------------------------------------------------------------------------

	/** A drummer every few ticks: bones in hand and going for no one, unless it has been struck or crowded; then its axes, until left alone. */
	private static void mind(ServerLevel level, Mob m, long now) {
		Mind mind = MINDS.get(m);
		if (mind == null || !m.isAlive() || m.level() != level) {
			MINDS.remove(m);
			return;
		}
		if (!is(m)) {
			MINDS.remove(m);
			return;
		}
		if (!byJob(m) && m instanceof Worker w && !Raids.raiding(w.factionId())) {
			// (a band's drummer whose raid is over: no drummer any more)
			leave(m);
			return;
		}
		if (Downed.isDowned(m) || m.isSleeping() || CampAlarm.blowing(m)) {
			// (nor while it has the alarm horn up: the bones would take its place in the hand)
			return;
		}
		LivingEntity threat = threat(level, m);
		if (threat != null) {
			mind.fightUntil = now + FIGHT_TICKS;
			axes(m);
			if (Comrades.target(m) == null) {
				Comrades.aim(m, threat);
			}
			return;
		}
		if (mind.fightUntil > now) {
			return;
		}
		bones(m);
		// (its bones are no weapon: whoever its kind would go for is the others' to deal with)
		if (m.getTarget() != null) {
			m.setTarget(null);
		}
		if (m.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) {
			m.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
		}
		if (m instanceof Villager v) {
			McaCompat.clearGuardEnemy(v);
		}
	}

	/** Who is on {@code m}: whoever struck it lately, or the nearest foe within {@link #CROWDED}; null if it is let be. */
	private static @Nullable LivingEntity threat(ServerLevel level, Mob m) {
		int camp = m instanceof Worker w ? w.factionId() : -1;
		LivingEntity by = m.getLastHurtByMob();
		if (by != null && by.isAlive() && m.tickCount - m.getLastHurtByMobTimestamp() < STRUCK_TICKS && !(by instanceof Worker w && w.factionId() == camp)
			&& !idle(by)) {
			return by;
		}
		LivingEntity best = null;
		double bestD = CROWDED * CROWDED;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(CROWDED), e -> e != m && e.isAlive() && !idle(e)
			&& !Downed.isDowned(e) && enemy(m, camp, e))) {
			double d = e.distanceToSqr(m);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	/** A player nobody fights (creative, a spectator). */
	private static boolean idle(LivingEntity e) {
		return e instanceof Player p && (p.isCreative() || p.isSpectator());
	}

	/** {@code e} is a foe to {@code m} of {@code camp}: set on it, or one its kind goes for on sight. */
	private static boolean enemy(Mob m, int camp, LivingEntity e) {
		if (e instanceof Worker w && w.factionId() == camp || CaptiveConduct.heldBy(e, camp)) {
			return false;
		}
		if (e instanceof Mob other && Comrades.target(other) == m) {
			return true;
		}
		return Orcs.isOrc(m) ? Orcs.prey(camp, e) : Barbarians.prey(camp, e);
	}

	/** A bone in each hand. */
	private static void bones(Mob m) {
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
			if (!m.getItemBySlot(slot).is(Items.BONE)) {
				m.setItemSlot(slot, new ItemStack(Items.BONE));
				m.setDropChance(slot, 0.0F);
			}
		}
	}

	/**
	 * Its axes (Andy: "either randomly"): for about half of them, by who they are, one double-headed axe (Rogues', where that mod
	 * is in the pack); for the rest, and without it, an axe in each hand. Stone or iron, by who they are too.
	 */
	private static void axes(Mob m) {
		if (!m.getMainHandItem().is(Items.BONE)) {
			return;
		}
		long h = Arsenal.hash(m, 0xD2);
		boolean iron = (h & 2L) != 0L;
		ItemStack twin = (h & 1L) != 0L ? Arsenal.item(iron ? "rogues:iron_double_axe" : "rogues:stone_double_axe") : ItemStack.EMPTY;
		ItemStack axe = new ItemStack(iron ? Items.IRON_AXE : Items.STONE_AXE);
		m.setItemSlot(EquipmentSlot.MAINHAND, twin.isEmpty() ? axe : twin);
		m.setItemSlot(EquipmentSlot.OFFHAND, twin.isEmpty() ? axe.copy() : ItemStack.EMPTY);
		m.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		m.setDropChance(EquipmentSlot.OFFHAND, 0.0F);
	}
}
