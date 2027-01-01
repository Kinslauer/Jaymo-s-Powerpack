package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.HitStreak;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.finisher.ExecutionPicks;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.finisher.Finishers.Kind;
import com.jaymospowers.core.finisher.scene.Scene;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Knockout;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.power.darktide.DarktideStatus;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The symbiote's tendrils' finishers, bare-handed with the suit or the armour on (Andy's picks, 2027-01-01), besides the
 * eighteen it had ({@link WebExecutions}): swung round through everybody near; wrapped, and leapt up with and driven into
 * the ground; run through from under the floor; held flat to it with whoever's by them; and another symbiote torn off
 * whoever it has taken, who lives. Acted out in {@code scene/SuitScenes}, the tendrils drawn by {@code client/power/web/SuitCords}.
 * <p>
 * On whom and when is {@link WebFinishers}': anyone down or with their guard broken, or, for a hit streak, on their feet.
 * The spot picks. On one already down the old ones still play much of the time ({@link #SHARE}). None is ever named on screen.
 */
public final class SuitFinishers {
	/** In the order they come. */
	public static final List<Kind> ALL = List.of(Kind.Y_WHIRL, Kind.Y_PIN, Kind.Y_TEAR, Kind.Y_CRASH, Kind.Y_SPIKES);
	/** On someone down, how often it's one of these and not one of the old ones: with a spot for one, and without. */
	static final float SHARE_SPOT = 0.65F, SHARE = 0.35F;
	/** How near the others are that it takes as well (blocks), and how many it has to spare for them. */
	static final double WHIRL_REACH = 3.6, CROWD = 4.0;
	static final int SPIKED = 4, PINNED = 2;
	/** What the spikes and the pinning do to the others, and how high the spikes hold them (blocks). */
	static final float SPIKE_DAMAGE = 7.0F, PIN_DAMAGE = 4.0F;
	static final double SPIKE_UP = 1.5;
	/** How much health somebody has at the least once it's torn off them (share of their most). */
	static final float TORN_HEALTH = 0.4F;
	/** How long the others stay held to the ground once it has them (ticks). */
	public static final int PIN_TICKS = 110;
	/** The ticks things happen on in the scenes: into the ground and up out of it; the wrap, the leap; the hold of it taken, and hauled at. */
	static final int SPIKES_IN = 10, SPIKES_OUT = 13, SPIKES_DOWN = 44, PIN_LANDS = 9, LEAPS = 12, HOLD = 6, HAUL_TO = 30;

	/**
	 * Who else {@code player}'s tendrils have just now: run through by {@code spikes}, or pinned down, since when. Synced to
	 * everyone, so they're drawn; not saved.
	 */
	public record Others(List<Integer> ids, boolean spikes, long since) {
		public static final StreamCodec<ByteBuf, Others> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(8)), Others::ids,
			ByteBufCodecs.BOOL, Others::spikes, ByteBufCodecs.VAR_LONG, Others::since, Others::new);
	}

	public static final AttachmentType<Others> OTHERS = AttachmentRegistry.create(JaymosPowers.id("web_suit_others"),
		builder -> builder.syncWith(Others.CODEC, AttachmentSyncPredicate.all()));

	private SuitFinishers() {
	}

	/** A symbiote of their own, whatever it's doing. Either side. */
	public static boolean host(Player player) {
		return WebSymbiote.isBonded(player);
	}

	/** Whether {@code player}'s empty hands finish people this way: the suit or the armour on, and tendrils to do it with. Either side. */
	public static boolean applies(Player player) {
		return com.jaymospowers.fight.FightModules.POWER_FINISHERS && player.getMainHandItem().isEmpty() && WebExecutions.applies(player)
			&& WebSymbiote.tendrilsUnlocked(player) && !player.isPassenger() && !player.isInWater();
	}

	/** Whether {@code kind} has come to {@code player} yet: the tendrils bring most, the living armour the two hardest. Either side. */
	public static boolean has(Player player, Kind kind) {
		return kind == Kind.Y_CRASH || kind == Kind.Y_SPIKES ? WebSymbiote.unlocked(player, WebSymbiote.ARMOR) : WebSymbiote.tendrilsUnlocked(player);
	}

	/** Whether what {@code player} would do to {@code body} is tear off them what has taken them. */
	public static boolean tears(ServerPlayer player, LivingEntity body) {
		return body instanceof Mob && WebInhabit.isHost(body) && applies(player) && WebFinishers.fits(body) && ExecutionPicks.web(player).contains(Kind.Y_TEAR);
	}

	/** {@code player}'s press on {@code body}, as {@link WebFinishers#begin}. */
	public static boolean begin(ServerLevel level, ServerPlayer player, LivingEntity body, boolean spare) {
		if (!applies(player) || !WebFinishers.fits(body) || spare && !(body instanceof Mob && Knockout.chokeable(body))) {
			return false;
		}
		List<Kind> mine = new ArrayList<>(), spot = new ArrayList<>();
		if (WebInhabit.isHost(body)) {
			if (!tears(player, body)) {
				return false;
			}
			mine.add(Kind.Y_TEAR);
		} else {
			for (Kind kind : ExecutionPicks.web(player)) {
				if (kind.suit() && kind != Kind.Y_TEAR && has(player, kind)) {
					mine.add(kind);
				}
			}
			if (!WebFinishers.others(player, body, CROWD).isEmpty()) {
				spot.addAll(List.of(Kind.Y_WHIRL, Kind.Y_SPIKES, Kind.Y_PIN));
			} else if (level.canSeeSky(body.blockPosition().above())) {
				spot.add(Kind.Y_CRASH);
			}
			if (!spare && Downed.isDowned(body) && level.getRandom().nextFloat() >= (spot.size() > 1 ? SHARE_SPOT : SHARE)) {
				return false;
			}
		}
		WebFinishers.Choice choice = WebFinishers.pick(player, body, spare, mine, spot);
		if (choice == null) {
			return false;
		}
		if (WebFinishers.standing(player, body)) {
			HitStreak.spend(player, HitStreak.READY);
		}
		WebTendrils.letGoAll(player);
		WebFinishers.play(level, player, body, choice);
		return true;
	}

	// ---- beat by beat ------------------------------------------------------------------------------------------------------

	public static void begun(ServerLevel level, ServerPlayer player, Kind kind) {
		free(player);
		WebFinishers.ended(player);
		player.removeAttached(WebCounter.ACTIVE);
		WebFinishers.sound(level, player.position(), SoundEvents.SLIME_JUMP, 0.9F, 0.6F);
		WebSymbiote.narrate(player, kind == Kind.Y_TEAR ? "grab" : "kill");
	}

	/** One tick of the move, {@code t}. */
	public static void tick(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind, int t) {
		Scene scene = Stage.scene(kind);
		Stage stage = Stage.of(player);
		if (scene == null || stage == null) {
			return;
		}
		switch (kind) {
			case Y_WHIRL -> {
				if (t == 4) {
					WebFinishers.sound(level, body.position(), SoundEvents.SLIME_SQUISH, 1.0F, 0.6F);
				}
				if (t >= 10 && t <= 36) {
					if (t % 6 == 0) {
						WebFinishers.sound(level, player.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.9F, 0.55F + 0.01F * t);
					}
					WebFinishers.whirl(level, player, body, stage, scene, t, WHIRL_REACH);
				}
			}
			case Y_CRASH -> {
				if (t == LEAPS) {
					WebFinishers.sound(level, player.position(), SoundEvents.SLIME_JUMP, 1.2F, 0.5F);
					WebFinishers.sound(level, player.position(), SoundEvents.PHANTOM_FLAP, 1.0F, 0.6F);
					dust(level, stage.at(0.0, 0.1, 0.0), 14);
				} else if (t == scene.kill - 7) {
					WebFinishers.sound(level, stage.spot(scene.me.sample(t, new float[Scene.CHANNELS])), SoundEvents.PHANTOM_SWOOP, 1.0F, 0.6F);
				}
			}
			case Y_SPIKES -> spikes(level, player, body, stage, t);
			case Y_PIN -> {
				if (t == PIN_LANDS) {
					pin(level, player, body);
				}
			}
			case Y_TEAR -> {
				if (t == HOLD) {
					WebFinishers.sound(level, body.position(), SoundEvents.SLIME_SQUISH, 1.0F, 0.7F);
				} else if (t > HOLD && t <= HAUL_TO && t % 6 == 0) {
					WebFinishers.sound(level, body.position(), SoundEvents.HONEY_BLOCK_SLIDE, 1.0F, 0.6F + 0.015F * t);
					Vec3 chest = stage.at(0.8, 1.2, 0.0);
					level.sendParticles(ParticleTypes.SQUID_INK, chest.x, chest.y, chest.z, 4, 0.15, 0.2, 0.15, 0.02);
				}
			}
			default -> {
			}
		}
	}

	/** Those near {@code body} the tendrils can take as well, the nearest {@code most}; nobody too big to lift. */
	private static List<LivingEntity> near(ServerPlayer player, LivingEntity body, int most) {
		return WebFinishers.others(player, body, CROWD).stream().filter(e -> !Mortality.boss(e) && e.getBbWidth() <= WebFinishers.WIDE_MOST && !e.isPassenger())
			.sorted(Comparator.comparingDouble(e -> e.distanceToSqr(body))).limit(most).toList();
	}

	private static void hold(ServerPlayer player, List<LivingEntity> others, boolean spikes) {
		if (!others.isEmpty()) {
			player.setAttached(OTHERS, new Others(others.stream().map(LivingEntity::getId).toList(), spikes, player.level().getGameTime()));
		}
	}

	/** Under the floor, and up out of it under everyone near; held there; and let down together. */
	private static void spikes(ServerLevel level, ServerPlayer player, LivingEntity body, Stage stage, int t) {
		if (t == SPIKES_IN) {
			Vec3 hands = stage.at(0.5, 0.05, 0.0);
			WebFinishers.sound(level, hands, SoundEvents.MACE_SMASH_GROUND, 0.9F, 0.7F);
			dust(level, hands, 12);
			hold(player, near(player, body, SPIKED), true);
			return;
		}
		Others others = player.getAttached(OTHERS);
		if (others == null || t > SPIKES_DOWN) {
			if (others != null) {
				free(player);
			}
			return;
		}
		for (int id : others.ids()) {
			if (!(level.getEntity(id) instanceof LivingEntity other) || !other.isAlive()) {
				continue;
			}
			if (t == SPIKES_OUT) {
				WebTendrils.weightless(other, true);
				other.hurtServer(level, player.damageSources().playerAttack(player), SPIKE_DAMAGE);
				WebFinishers.sound(level, other.position(), SoundEvents.TRIDENT_HIT, 0.8F, 0.7F);
				dust(level, other.position(), 8);
			}
			double floor = stage.y(), up = Math.min(1.0, (t - SPIKES_OUT + 1) / 3.0) * SPIKE_UP;
			if (other instanceof Player) {
				// (moved by their own game: pushed there)
				other.setDeltaMovement(0.0, Math.clamp(floor + up - other.getY(), -0.6, 0.8), 0.0);
				other.syncVelocity = true;
			} else {
				// (put there: one held as still as this hardly moves for a push)
				double y = Math.max(other.getY(), floor + up);
				other.setDeltaMovement(Vec3.ZERO);
				if (level.noCollision(other, other.getBoundingBox().move(0.0, y - other.getY(), 0.0))) {
					other.setPos(other.getX(), y, other.getZ());
				}
				other.needsSync = true;
			}
			other.resetFallDistance();
			DarktideStatus.stun(other, 10);
			if (other instanceof Mob mob) {
				mob.getNavigation().stop();
			}
		}
	}

	/** Two more with them, flat on their backs, and held there a good while after. */
	private static void pin(ServerLevel level, ServerPlayer player, LivingEntity body) {
		List<LivingEntity> others = near(player, body, PINNED);
		for (LivingEntity other : others) {
			other.hurtServer(level, player.damageSources().playerAttack(player), PIN_DAMAGE);
			if (!other.isAlive()) {
				continue;
			}
			if (!Tripped.lay(other, PIN_TICKS)) {
				// (nobody's shape to lie down in: held where it is)
				DarktideStatus.stun(other, PIN_TICKS);
			}
			WebFinishers.sound(level, other.position(), SoundEvents.SLIME_BLOCK_PLACE, 0.9F, 0.6F);
			dust(level, other.position(), 8);
		}
		hold(player, others.stream().filter(LivingEntity::isAlive).toList(), false);
	}

	/** One of its blows. {@code last}: the body coming down for good. */
	public static void blow(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind, int beat, boolean last) {
		Scene scene = Stage.scene(kind);
		Stage stage = Stage.of(player);
		if (scene == null || stage == null) {
			return;
		}
		float pitch = 0.9F + level.getRandom().nextFloat() * 0.2F;
		Vec3 at = last ? stage.landing(scene) : stage.spot(scene.foe.sample(beat, new float[Scene.CHANNELS])).add(0.0, Scene.MIDDLE, 0.0);
		if (kind == Kind.Y_TEAR) {
			if (last) {
				WebFinishers.sound(level, at, SoundEvents.PLAYER_SMALL_FALL, 1.0F, pitch);
			} else {
				rip(level, player, body, stage, at);
			}
			return;
		}
		if (!last) {
			if (kind == Kind.Y_SPIKES) {
				WebFinishers.sound(level, at, SoundEvents.TRIDENT_HIT, 1.0F, pitch * 0.7F);
				com.jaymospowers.core.BladeBlood.splash(body, 6.0F);
				dust(level, stage.at(1.4, 0.05, 0.0), 14);
				Shakes.send(player, 0.7F, at);
			} else {
				WebFinishers.struck(level, player, at, 1.0F, pitch);
			}
			return;
		}
		WebFinishers.landed(level, at, 1.0F, pitch);
		if (kind == Kind.Y_PIN) {
			// (run through where they lie)
			WebFinishers.sound(level, at, SoundEvents.TRIDENT_HIT, 1.0F, pitch * 0.7F);
		}
		if (kind == Kind.Y_CRASH || kind == Kind.Y_WHIRL) {
			WebExecutions.quake(level, player, at.x, at.y, at.z);
			WebFinishers.sound(level, at, SoundEvents.MACE_SMASH_GROUND_HEAVY, 1.0F, pitch * 0.8F);
		}
		Shakes.around(level, at, 10.0, kind == Kind.Y_CRASH ? 1.2F : 0.8F);
	}

	/** It comes away: whoever had it on is themselves, and it's thrown aside to burn, or to be caught, or to get away. */
	private static void rip(ServerLevel level, ServerPlayer player, LivingEntity body, Stage stage, Vec3 at) {
		if (!(body instanceof Mob mob) || !WebInhabit.isHost(mob)) {
			return;
		}
		Vec3 from = stage.at(0.45, 1.0, 0.0);
		WebSymbioteStrain strain = WebSymbioteStrains.of(mob);
		WebSymbioteBlob blob;
		if (Taken.is(mob)) {
			// (one of the Reef King's: it lets go as it does of anyone beaten down, and what had them is what's in your hands)
			boolean white = Taken.whiteOn(mob);
			Taken.free(level, mob, player);
			blob = white ? null : WebSymbioteStrains.mark(WebSymbioteBlob.release(level, from), strain).spurn(mob);
		} else {
			blob = WebInhabit.tornOff(level, mob, from);
			mob.setTarget(null);
		}
		// (they'd only been standing for the strength it lent them: left with enough of their own to get over it)
		com.jaymospowers.core.wounds.Bleeding.clearAll(mob);
		mob.setHealth(Math.max(mob.getHealth(), mob.getMaxHealth() * TORN_HEALTH));
		com.jaymospowers.core.wounds.Wounds.reconcile(mob);
		if (blob != null) {
			blob.daze(player);
			Vec3 side = stage.at(-0.25, 0.0, level.getRandom().nextBoolean() ? 0.55 : -0.55).subtract(stage.at(0.0, 0.0, 0.0));
			blob.setDeltaMovement(side.x, 0.35, side.z);
			blob.needsSync = true;
		}
		WebFinishers.sound(level, at, SoundEvents.SLIME_BLOCK_BREAK, 1.2F, 0.5F);
		WebFinishers.sound(level, at, SoundEvents.PLAYER_ATTACK_CRIT, 0.8F, 0.6F);
		Shakes.around(level, at, 8.0, 0.7F);
	}

	private static void dust(ServerLevel level, Vec3 at, int count) {
		var floor = level.getBlockState(net.minecraft.core.BlockPos.containing(at.x, at.y - 0.3, at.z));
		if (!floor.isAir()) {
			level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, floor), at.x, at.y + 0.1, at.z, count, 0.35, 0.05, 0.35, 0.12);
		}
	}

	/** It's over, played out or stopped: whoever was held up comes down; the pinned stay so till they're let up ({@link #tick(ServerPlayer)}). */
	public static void ended(ServerPlayer player) {
		Others others = player.getAttached(OTHERS);
		if (others != null && others.spikes()) {
			free(player);
		}
	}

	/** Every tick, for every host (from {@code WebPower}): the pinned let up once their time's out. A look at one attachment. */
	static void tick(ServerPlayer player) {
		Others others = player.getAttached(OTHERS);
		if (others != null && !others.spikes() && player.level().getGameTime() - others.since() >= PIN_TICKS) {
			free(player);
		}
	}

	/** Everyone else the tendrils had let go. */
	static void free(ServerPlayer player) {
		Others others = player.removeAttached(OTHERS);
		if (others == null || !others.spikes()) {
			return;
		}
		for (int id : others.ids()) {
			if (player.level().getEntity(id) instanceof LivingEntity other) {
				WebTendrils.weightless(other, false);
				other.resetFallDistance();
			}
		}
	}
}
