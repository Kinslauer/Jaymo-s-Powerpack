package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.compat.KingdomsCompat;
import com.jaymoskitchen.pw.core.Fractures;
import com.jaymoskitchen.pw.core.HitReactions;
import com.jaymoskitchen.pw.core.wounds.BodyPlan;
import com.jaymoskitchen.pw.core.wounds.Downed;
import com.jaymoskitchen.pw.power.darktide.DarktideStatus;
import io.netty.buffer.ByteBuf;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.golem.AbstractGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01, after a Dying Light clip of a hammer fight): "a hit hard enough to stagger should have the enemy react
 * based on their temperament. some may keep fighting despite the pain and injury, or take off running either to heal or
 * die alone in a hole."
 * <ul>
 * <li><b>The stagger:</b> a blow that lands hard for the body's size ({@link HitReactions#strength} at least
 * {@link #STAGGER_AT}; a blunt weapon's counts {@link #BLUNT} times) knocks the one struck a step back ({@link #STEP}, under
 * Kitchen's ragdoll carry cap) and leaves it reeling {@link #LEAST_TICKS}-{@link #MOST_TICKS} ticks: the body tips back and
 * the arms fly ({@link #REEL}, drawn by the client's {@code StaggerPose}). A mob's swing is spoiled and its mind stops for
 * the reel; a player can't start a swing and is slowed. Not again for {@link #AGAIN_TICKS}; never a boss, the downed, or
 * something that can't be moved ({@link Stances#immovable}).</li>
 * <li><b>What it does next</b> (mobs, as the reel ends): its {@link Way}. A temperament (Kingdoms' humanoids) or a nature
 * decides when it breaks ({@link #breaksAt}: the share of its health it must be under) and how. Unbroken, it keeps
 * fighting, straight back at whoever hit it if they were its foe ({@link Way#FIGHT}). Broken, it runs off to tend itself ({@link Way#HEAL}), or, hurt past
 * {@link #MORTAL_SHARE} and of a nature that would, crawls away to die alone in a hole ({@link Way#HOLE}). Both are
 * {@link StaggerFlight}'s.</li>
 * </ul>
 */
public final class Stagger {
	/** How hard a blow must land on a body that size (HitReactions' flinch strength, 0-1) to stagger it. */
	public static final float STAGGER_AT = 0.55F;
	/** A blunt weapon's blow counts this many times as hard for staggering. */
	public static final float BLUNT = 1.4F;
	/** The reel's length (ticks): the least, at the threshold, and the most, from the hardest blows. */
	public static final int LEAST_TICKS = 10, MOST_TICKS = 20;
	/** A heavy blow's stagger reels this long (ticks): longer than the hardest plain one ({@link #MOST_TICKS}). */
	public static final int HEAVY_TICKS = 24;
	/** The same body isn't staggered again for this long (ticks), so a flurry can't hold it. */
	public static final int AGAIN_TICKS = 40;
	/** The step back (blocks/tick, flat and up): under Kitchen's ragdoll caps (0.45 carry, 0.1 lift). */
	public static final double STEP = 0.28, STEP_LIFT = 0.06;
	/** Under this share of its health, one whose nature would goes off to die alone instead of to heal. */
	public static final float MORTAL_SHARE = 0.25F;
	/** The chance a temperament acts against its nature this once (the brave one breaks, the timid one stands). */
	public static final float AGAINST_NATURE = 0.15F;
	/** Of the monsters with no temperament, the share that never break (by their UUID, so always the same one). */
	public static final float BOLD_SHARE = 0.6F;
	/** How long a reeling player is slowed for, beyond the reel, and how much (amplifier). */
	public static final int PLAYER_SLOW = 2;

	/** A body reeling: when it began (game time), how long it lasts (ticks), and which side the blow came from (0 unknown, 1 left, 2 right). */
	public record Reel(long start, int ticks, int side) {
		public static final StreamCodec<ByteBuf, Reel> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Reel::start,
			ByteBufCodecs.VAR_INT, Reel::ticks, ByteBufCodecs.VAR_INT, Reel::side, Reel::new);
	}

	/** On a body reeling from a stagger (synced, for the pose). */
	public static final AttachmentType<Reel> REEL = AttachmentRegistry.create(JaymosPowers.id("stagger_reel"),
		builder -> builder.syncWith(Reel.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** What a staggered mob does when the reel ends. */
	public enum Way {
		/** Keeps fighting despite the pain and injury: straight back at whoever hit it. */
		FIGHT,
		/** Runs off to tend itself, and comes back to itself once healed. */
		HEAL,
		/** Crawls off to a dark hole and dies there alone. */
		HOLE
	}

	/** Who's reeling, and who staggered them (for what comes after). */
	private static final Map<LivingEntity, UUID> REELING = new WeakHashMap<>();
	/** Who began to reel this tick, and how everyone near is to see it ({@link #seen}). */
	private static final Map<LivingEntity, Seen> SEEN = new WeakHashMap<>();

	/** The push a reel is seen to step after (blocks a tick, flat), how hard it lurches (0 to 1) and for how long (ticks). */
	private record Seen(double x, double z, float strength, int ticks) {
	}

	/** When each body last staggered (game time). */
	private static final Map<LivingEntity, Long> LAST = new WeakHashMap<>();

	private Stagger() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(Stagger::tick);
		StaggerFlight.init();
	}

	/** Whether {@code body} is reeling now. */
	public static boolean reeling(LivingEntity body) {
		Reel reel = body.getAttached(REEL);
		return reel != null && body.level().getGameTime() < reel.start() + reel.ticks();
	}

	/**
	 * From {@link HitReactions#onHit}: {@code victim} lives through {@code source}'s blow of flinch {@code strength} (0-1),
	 * from the {@code side} it came (0 unknown, 1 left, 2 right). Staggers it if the blow was hard enough.
	 */
	public static void onHit(LivingEntity victim, DamageSource source, float strength, int side) {
		if (!(victim.level() instanceof ServerLevel level) || strength <= 0.0F || !victim.isAlive()) {
			return;
		}
		ItemStack weapon = weapon(source);
		float hard = strength * (weapon != null && Fractures.blunt(weapon) ? BLUNT : 1.0F);
		if (hard < STAGGER_AT) {
			return;
		}
		stagger(level, victim, source.getEntity() instanceof LivingEntity by ? by : null, source.getSourcePosition(), hard, side);
	}

	/**
	 * Staggers {@code victim} as a blow of {@code hard} (flinch strength, 1 a full one; past {@link #STAGGER_AT} to count)
	 * would, from {@code from} (null: nowhere known) by {@code by}. True if it reels. A blunt weapon thrown (ThrownWeapon)
	 * comes here whatever its strength.
	 */
	public static boolean stagger(ServerLevel level, LivingEntity victim, @Nullable LivingEntity by, @Nullable Vec3 from, float hard, int side) {
		// (Vanilla+) nobody out of combat mode reels, and a mob's fight with a mob is vanilla's
		if (!staggerable(victim) || !Fights.lands(victim, by)) {
			return false;
		}
		long now = level.getGameTime();
		Long last = LAST.get(victim);
		if (last != null && now - last < AGAIN_TICKS) {
			return false;
		}
		LAST.put(victim, now);
		float over = Mth.clamp((hard - STAGGER_AT) / (1.0F - STAGGER_AT), 0.0F, 1.0F);
		int ticks = LEAST_TICKS + Math.round(over * (MOST_TICKS - LEAST_TICKS));
		victim.setAttached(REEL, new Reel(now, ticks, side));
		REELING.put(victim, by == null ? null : by.getUUID());
		step(victim, from);
		seen(victim, from, 0.5F + 0.4F * over, ticks);
		if (victim instanceof ServerPlayer player) {
			com.jaymoskitchen.pw.combat.CombatMode.daze(player, ticks);
			player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, PLAYER_SLOW, false, false));
		} else if (victim instanceof Mob mob) {
			Tempo.spoil(mob);
			DarktideStatus.stun(mob, ticks);
		}
		level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 0.7F,
			0.8F + level.getRandom().nextFloat() * 0.2F);
		return true;
	}

	/**
	 * A player's heavy blow landed on {@code victim} and didn't floor it ({@code HeavyBlows}). Andy (2026-12-12): "otherwise
	 * it should be a stronger stagger if landed". The longest reel ({@link #HEAVY_TICKS}), however hard the blow, and no
	 * step back here: the heavy pushes it back itself. One staggered by an earlier blow under {@link #AGAIN_TICKS} ago doesn't
	 * reel again; one this same blow has just staggered reels the longer reel instead. True if it reels.
	 */
	public static boolean heavy(ServerLevel level, LivingEntity victim, @Nullable LivingEntity by, int side) {
		// (Vanilla+) nobody out of combat mode reels, and a mob's fight with a mob is vanilla's
		if (!staggerable(victim) || !Fights.lands(victim, by)) {
			return false;
		}
		long now = level.getGameTime();
		Long last = LAST.get(victim);
		if (last != null && last != now && now - last < AGAIN_TICKS) {
			return false;
		}
		Reel was = victim.getAttached(REEL);
		int from = side == 0 && was != null && was.start() == now ? was.side() : side;
		LAST.put(victim, now);
		victim.setAttached(REEL, new Reel(now, HEAVY_TICKS, from));
		REELING.put(victim, by == null ? null : by.getUUID());
		seen(victim, by == null ? null : by.position(), 0.9F, HEAVY_TICKS);
		if (victim instanceof ServerPlayer player) {
			com.jaymoskitchen.pw.combat.CombatMode.daze(player, HEAVY_TICKS);
			player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, HEAVY_TICKS, PLAYER_SLOW, false, false));
		} else if (victim instanceof Mob mob) {
			Tempo.spoil(mob);
			DarktideStatus.stun(mob, HEAVY_TICKS);
		}
		level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 0.9F,
			0.7F + level.getRandom().nextFloat() * 0.15F);
		return true;
	}

	/** Whether {@code body} can be staggered at all. */
	static boolean staggerable(LivingEntity body) {
		if (!body.isAlive() || Downed.isDowned(body) || body.isPassenger() || Stances.immovable(body)
			|| body.getType().builtInRegistryHolder().is(BodyPlan.BOSSES)) {
			return false;
		}
		if (body instanceof Player player) {
			return !player.isCreative() && !player.isSpectator();
		}
		return body instanceof Mob mob && !mob.isNoAi();
	}

	/** The weapon behind {@code source}: what struck in hand, or the weapon thrown. */
	static @Nullable ItemStack weapon(DamageSource source) {
		ItemStack held = source.getWeaponItem();
		return held == null || held.isEmpty() ? null : held;
	}

	/** The step back, away from {@code from}. */
	private static void step(LivingEntity victim, @Nullable Vec3 from) {
		if (from == null) {
			return;
		}
		double dx = victim.getX() - from.x, dz = victim.getZ() - from.z;
		double flat = Math.hypot(dx, dz);
		if (flat < 1.0E-4) {
			return;
		}
		Vec3 motion = victim.getDeltaMovement();
		victim.setDeltaMovement(motion.x + dx / flat * STEP, victim.onGround() ? Math.max(motion.y, STEP_LIFT) : motion.y, motion.z + dz / flat * STEP);
		victim.syncVelocity = true;
	}

	/**
	 * Everyone near is to see it catch its balance for the reel, stepping after its own push ({@code BalanceShoves}), and not
	 * slide along with its feet still. Only the look: a body it can't be for reels as {@code StaggerPose} has it. Told as the
	 * tick ends, once it's known whether the same blow threw it down, and only once however many things staggered it.
	 */
	private static void seen(LivingEntity victim, @Nullable Vec3 from, float strength, int ticks) {
		double dx = from == null ? 0.0 : victim.getX() - from.x, dz = from == null ? 0.0 : victim.getZ() - from.z;
		double flat = Math.hypot(dx, dz), speed = flat < 1.0E-4 ? 0.0 : STEP / flat;
		SEEN.put(victim, new Seen(dx * speed, dz * speed, strength, ticks));
	}

	/** What pushed {@code body} has told of it itself (a shove, a bash, a kick): it isn't told again for the stagger. */
	static void told(LivingEntity body) {
		SEEN.remove(body);
	}

	private static void tick(MinecraftServer server) {
		if (!SEEN.isEmpty()) {
			SEEN.forEach((body, seen) -> com.jaymoskitchen.ragdoll.BalanceShoves.shove(body, seen.x(), STEP_LIFT, seen.z(), 0.6,
				seen.strength(), seen.ticks()));
			SEEN.clear();
		}
		if (REELING.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<LivingEntity, UUID>> it = REELING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<LivingEntity, UUID> e = it.next();
			LivingEntity body = e.getKey();
			Reel reel = body.getAttached(REEL);
			if (!body.isAlive() || body.isRemoved() || reel == null) {
				it.remove();
				if (reel != null) {
					body.removeAttached(REEL);
				}
				continue;
			}
			if (body.level().getGameTime() < reel.start() + reel.ticks()) {
				continue;
			}
			it.remove();
			body.removeAttached(REEL);
			if (body instanceof Mob mob && body.level() instanceof ServerLevel level && !Downed.isDowned(mob)) {
				LivingEntity by = e.getValue() == null ? null : level.getEntity(e.getValue()) instanceof LivingEntity l ? l : null;
				after(level, mob, by);
			}
		}
	}

	/** The reel is over: {@code mob} does what its nature says. */
	private static void after(ServerLevel level, Mob mob, @Nullable LivingEntity by) {
		Way way = way(mob);
		if (way != Way.FIGHT && StaggerFlight.start(level, mob, by, way == Way.HOLE)) {
			return;
		}
		// it keeps fighting: if it was fighting whoever hit it, straight back at them with a swing (a stagger alone starts no
		// fight: a pet its owner struck, a villager a stray blow caught)
		if (by != null && by.isAlive() && mob.getTarget() == by && !StaggerFlight.fleeing(mob)) {
			Tempo.answer(mob, by);
		}
	}

	/** What {@code mob} does after a stagger, by its temperament or nature and how hurt it is. */
	public static Way way(Mob mob) {
		float share = mob.getMaxHealth() <= 0.0F ? 1.0F : mob.getHealth() / mob.getMaxHealth();
		String temperament = null; // (Kitchen's port: no Kingdoms temperaments, so each mob goes by its nature)
		float breaksAt = breaksAt(mob, temperament);
		boolean holeKind = holeKind(mob, temperament);
		if (temperament != null && mob.getRandom().nextFloat() < AGAINST_NATURE) {
			// against its nature this once: the one that would stand breaks (only when badly hurt), the one that would run stands
			breaksAt = breaksAt <= 0.0F ? MORTAL_SHARE : 0.0F;
		}
		if (share > breaksAt || !(mob instanceof PathfinderMob)) {
			return Way.FIGHT;
		}
		return share <= MORTAL_SHARE && holeKind ? Way.HOLE : Way.HEAL;
	}

	/**
	 * The share of its health {@code mob} must be at or under for a stagger to break it (0: never; 1: always). A
	 * temperament decides for Kingdoms' humanoids; the undead, golems and the tame-and-loyal never break by nature (a tame
	 * one only when nearly done); a wild animal always; other monsters by a nature drawn from their UUID.
	 */
	static float breaksAt(Mob mob, @Nullable String temperament) {
		if (mob.getType().builtInRegistryHolder().is(EntityTypeTags.UNDEAD) || mob instanceof AbstractGolem) {
			return 0.0F;
		}
		if (temperament != null) {
			return switch (temperament) {
				case "timid" -> 1.0F;
				case "greedy" -> 0.7F;
				case "suspicious" -> 0.6F;
				case "cheerful", "kindhearted", "gloomy" -> 0.5F;
				case "devout" -> 0.35F;
				case "dutiful" -> 0.3F;
				case "proud" -> MORTAL_SHARE;
				// brave, hotheaded, spiteful: they fight on whatever it costs them
				default -> 0.0F;
			};
		}
		if (mob instanceof TamableAnimal tame && tame.isTame()) {
			return MORTAL_SHARE;
		}
		if (mob instanceof Animal) {
			return 1.0F;
		}
		return bold(mob) ? 0.0F : 0.5F;
	}

	/** Whether {@code mob}, broken and near the end, goes off to die alone rather than to heal. */
	static boolean holeKind(Mob mob, @Nullable String temperament) {
		if (temperament != null) {
			// the proud won't be seen beaten; the gloomy, the devout and the kindhearted go quietly, to trouble nobody
			return switch (temperament) {
				case "proud", "gloomy", "devout", "kindhearted" -> true;
				default -> false;
			};
		}
		// a wild animal or a wary monster crawls off to die; a tame one goes to heal
		return !(mob instanceof TamableAnimal tame && tame.isTame());
	}

	/** A monster with no temperament that never breaks: {@link #BOLD_SHARE} of them, always the same ones. */
	static boolean bold(Mob mob) {
		long bits = mob.getUUID().getLeastSignificantBits();
		return ((bits >>> 8) & 0xFF) / 255.0F < BOLD_SHARE;
	}
}
