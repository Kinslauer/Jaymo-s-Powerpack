package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.Hearing;
import com.mojang.serialization.Codec;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Horns and drums as the illagers' hit squad comes ({@link ZombieHordes.Kind#SQUAD}; Immersive Pillagers' pick p6, Andy:
 * "our own version: some raiders blow horns and beat drums as they come, using our sounds"). Conczin's squads came
 * with a tune of their own; ours come with the sounds of the field instead.
 * <ul>
 * <li><b>Which squads.</b> About half ({@link #LOUD_CHANCE}). The rest come quiet, as before.</li>
 * <li><b>The drummer.</b> One of its pillagers (not the leader) slings a drum at his waist ({@link #DRUM}, the camps'
 * drum, drawn by the client) and beats it with a bone in each hand: the camps' strokes ({@link Drummers#HEAVY},
 * {@link Drummers#LIGHT}), slow on the march, quick once the squad is on its quarry. While he drums he shoots at no one
 * (a pillager fights only with his crossbow). Struck, or with the quarry within {@link #CROWDED} blocks, he puts the bones
 * away and takes his crossbow up again until he has been let be for {@link #FIGHT_TICKS}. When the squad's night is over
 * he is a plain pillager again ({@link #leave}).</li>
 * <li><b>The horn.</b> Whoever leads (the first of the squad still standing) blows it once as the squad first comes into
 * its quarry's sight ({@link #HORN}), and blows the charge as it closes on them ({@link #CHARGE}).</li>
 * </ul>
 * The mobs about hear the horn and the heavy strokes ({@link Hearing}). No words in chat: the sound is the warning.
 * <p>
 * <b>Cost</b>: per loud squad a few sums a tick; a line-of-sight look twice a second until the horn has gone up. Its
 * drummer's own arms are held in {@link #ARMS} (weak keys) while he drums.
 */
public final class SquadCalls {
	// ---- tuning ----
	/** How often a squad comes loud. */
	static final float LOUD_CHANCE = 0.5F;
	/** How far the horn and the drum carry (blocks); how far the mobs about hear them. */
	static final double REACH = 112.0, HEARD = 48.0;
	/** The quarry is in sight from this near (blocks); the squad is on them, and charges, from this near. */
	static final double SIGHT = 96.0, CLOSE = 20.0;
	/** The drummer fights with his quarry this near (blocks), and for this long after he was last struck or crowded (ticks). */
	static final double CROWDED = 8.0;
	static final long FIGHT_TICKS = 20L * 5;
	/** A blow counts as fresh for this long (ticks). */
	static final int STRUCK_TICKS = 20 * 5;
	/** The drum's bars (ticks): on the march one heavy stroke and two light ones; on the quarry quicker. */
	static final int MARCH_BAR = 40, ON_BAR = 16;
	static final int[] MARCH_LIGHT = {12, 19}, ON_LIGHT = {8};

	/** A loud squad's horn: not yet blown, blown as it came into sight, the charge blown. */
	public static final int UNSEEN = 0, SEEN = 1, CHARGED = 2;

	static final Identifier HORN_ID = JaymosKingdoms.id("squad.horn"), CHARGE_ID = JaymosKingdoms.id("squad.charge");
	static final Holder<SoundEvent> HORN = Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, HORN_ID, SoundEvent.createVariableRangeEvent(HORN_ID));
	static final Holder<SoundEvent> CHARGE = Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, CHARGE_ID, SoundEvent.createVariableRangeEvent(CHARGE_ID));

	/** A squad's drummer (kept, and synced for the drum at his waist). */
	public static final AttachmentType<Boolean> DRUM = AttachmentRegistry.create(JaymosKingdoms.id("squad_drummer"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** A drumming drummer's own arms (main hand, off hand), and until when he fights. */
	private static final class Arms {
		ItemStack main = ItemStack.EMPTY, off = ItemStack.EMPTY;
		long fightUntil;
	}

	private static final Map<Mob, Arms> ARMS = new WeakHashMap<>();

	private SquadCalls() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("squad calls: {}, {}", HORN_ID, CHARGE_ID);
	}

	/** {@code e} is a squad's drummer. */
	public static boolean drummer(@Nullable Entity e) {
		return e != null && Boolean.TRUE.equals(e.getAttached(DRUM));
	}

	/**
	 * A squad has just mustered ({@code members}, its leader first): whether it comes loud. If so one of its pillagers
	 * (not the leader) takes the drum, where it has one to spare.
	 */
	public static boolean muster(List<Mob> members, RandomSource random) {
		if (random.nextFloat() >= LOUD_CHANCE) {
			return false;
		}
		for (int i = members.size() - 1; i > 0; i--) {
			if (members.get(i) instanceof Pillager p) {
				Arms arms = new Arms();
				arms.main = p.getMainHandItem().copy();
				arms.off = p.getOffhandItem().copy();
				ARMS.put(p, arms);
				p.setAttached(DRUM, true);
				bones(p);
				break;
			}
		}
		return true;
	}

	/**
	 * Every tick for a loud squad: its drummer minded and the drum beaten, and the horn blown as it should be. Returns the
	 * horn's state ({@link #UNSEEN}, {@link #SEEN}, {@link #CHARGED}) as it is now.
	 */
	public static int tick(ServerLevel level, List<Mob> members, @Nullable ServerPlayer quarry, int horn, long now) {
		if (members.isEmpty()) {
			return horn;
		}
		boolean on = quarry != null && near(members, quarry, CLOSE);
		for (Mob m : members) {
			if (drummer(m) && m.isAlive()) {
				drum(level, m, quarry, on, now);
			}
		}
		if (horn == CHARGED || quarry == null) {
			return horn;
		}
		Mob leader = null;
		for (Mob m : members) {
			if (m.isAlive() && !Downed.isDowned(m)) {
				leader = m;
				break;
			}
		}
		if (leader == null) {
			return horn;
		}
		if (horn == UNSEEN && now % 10 == 0 && inSight(members, quarry)) {
			blow(level, leader, HORN);
			return SEEN;
		}
		if (on) {
			blow(level, leader, CHARGE);
			return CHARGED;
		}
		return horn;
	}

	/** The squad's night is over: {@code m}, if its drummer, slings the drum off and takes up his own arms. */
	public static void leave(Mob m) {
		if (!drummer(m)) {
			return;
		}
		m.removeAttached(DRUM);
		arm(m);
		ARMS.remove(m);
	}

	// ---- the drummer ----------------------------------------------------------------------------------------------------

	private static void drum(ServerLevel level, Mob m, @Nullable ServerPlayer quarry, boolean on, long now) {
		Arms arms = ARMS.computeIfAbsent(m, k -> {
			// (a drummer from before a restart: his crossbow is lost with the squad's book, so one is found him)
			Arms a = new Arms();
			a.main = new ItemStack(Items.CROSSBOW);
			return a;
		});
		LivingEntity by = m.getLastHurtByMob();
		boolean struck = by != null && by.isAlive() && m.tickCount - m.getLastHurtByMobTimestamp() < STRUCK_TICKS;
		if (struck || quarry != null && quarry.distanceToSqr(m) < CROWDED * CROWDED) {
			arms.fightUntil = now + FIGHT_TICKS;
		}
		if (arms.fightUntil > now) {
			arm(m);
			return;
		}
		bones(m);
		if (m.getTarget() != null) {
			m.setTarget(null);
		}
		if (Downed.isDowned(m)) {
			return;
		}
		int bar = on ? ON_BAR : MARCH_BAR;
		// (each drummer's bar starts at his own place, so two squads don't beat as one)
		int phase = (int) Math.floorMod(now + m.getId(), (long) bar);
		boolean heavy = phase == 0;
		if (!heavy && !has(on ? ON_LIGHT : MARCH_LIGHT, phase)) {
			return;
		}
		Vec3 at = m.position().add(0.0, 1.0, 0.0);
		level.playSound(null, at.x, at.y, at.z, heavy ? Drummers.HEAVY : Drummers.LIGHT, SoundSource.HOSTILE, (float) (REACH / 16.0),
			0.96F + level.getRandom().nextFloat() * 0.08F);
		m.swing(heavy ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		if (heavy) {
			Hearing.noise(level, at, HEARD, null, Hearing.Kind.ACTION);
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

	/** A bone in each hand (worth nothing dropped). */
	private static void bones(Mob m) {
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
			if (!m.getItemBySlot(slot).is(Items.BONE)) {
				m.setItemSlot(slot, new ItemStack(Items.BONE));
				m.setDropChance(slot, 0.0F);
			}
		}
	}

	/** His own arms back in his hands. */
	private static void arm(Mob m) {
		Arms arms = ARMS.get(m);
		if (arms == null || !m.getMainHandItem().is(Items.BONE)) {
			return;
		}
		m.setItemSlot(EquipmentSlot.MAINHAND, arms.main.copy());
		m.setItemSlot(EquipmentSlot.OFFHAND, arms.off.copy());
	}

	// ---- the horn -------------------------------------------------------------------------------------------------------

	private static void blow(ServerLevel level, Mob by, Holder<SoundEvent> call) {
		Vec3 at = by.position().add(0.0, 1.5, 0.0);
		level.playSound(null, at.x, at.y, at.z, call, SoundSource.HOSTILE, (float) (REACH / 16.0), 0.97F + level.getRandom().nextFloat() * 0.06F);
		Hearing.noise(level, at, HEARD, null, Hearing.Kind.ACTION);
	}

	/** Any of {@code members} within {@code reach} of {@code quarry}. */
	private static boolean near(List<Mob> members, ServerPlayer quarry, double reach) {
		for (Mob m : members) {
			if (m.isAlive() && m.level() == quarry.level() && m.distanceToSqr(quarry) < reach * reach) {
				return true;
			}
		}
		return false;
	}

	/** {@code quarry} can see one of {@code members} (its first, middle and last are looked for) from near enough. */
	private static boolean inSight(List<Mob> members, ServerPlayer quarry) {
		for (int i = 0; i < 3; i++) {
			Mob m = members.get((members.size() - 1) * i / 2);
			if (m.isAlive() && m.level() == quarry.level() && quarry.distanceToSqr(m) <= SIGHT * SIGHT && quarry.hasLineOfSight(m)) {
				return true;
			}
		}
		return false;
	}
}
