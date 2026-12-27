package com.jaymospowers.power.gravity;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.GodTier;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.Training;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.heritage.HeritageMoves;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * <b>Stonewings</b> (Andy's pick, 2026-12-27, after the wings and the meteor dive of God Wand's Block Dominion): for an ascended Sylvan with
 * Gravity at the last rank, and a Mage's highest conjuration (Kingdoms' {@code MageSchools}, through {@link GodTier#spell}).
 * <ol>
 * <li>Stones tear out of the ground, spread into two great wings and carry them up. They fly for {@link #FLIGHT} ticks at most.</li>
 * <li>C again, or Jump twice (to stop flying), and they fold and dive where they look, faster than anything falls. When the time is up the
 * dive comes by itself.</li>
 * <li>Where they land it is a meteor: {@link #DAMAGE} at the middle, twice the Meteor, nothing {@link #RADIUS} blocks out, and a crater that stays.</li>
 * </ol>
 * They can be hurt while they fly, not while they rise or dive.
 *
 * <p>Cost: one record a caster, synced as each part begins; one look for foes, as they land. The wings are drawn by each client alone
 * ({@code GravityStonewingsRenderer}). The code is our own.
 */
public final class GravityStonewings {
	// ---- tuning ----
	/** Ticks: the wings spread; the longest flight, those among it; how long nothing hurts them once down; the longest dive. */
	public static final int SPREAD = 16, FLIGHT = 300, AFTER = 24;
	static final int DIVE_MOST = 60;
	static final double RANGE = 96.0, DIVE_SPEED = 2.6;
	static final float FLY_SPEED = 0.09F, NORMAL_FLY_SPEED = 0.05F;
	static final float DAMAGE = 120.0F;
	public static final double RADIUS = 28.0;
	private static final double CRATER = 14.0, THROW = 1.8;
	private static final int FIRES = 12, FILM_TICKS = 40;
	public static final int STONE = 0x9A8FB8;
	/** What they are doing. */
	public static final int FLYING = 0, DIVING = 1, LANDED = 2;

	/** One pair of them: since when they do {@code act}, and the seed the stones are laid out by. */
	public record Wings(long since, int act, int seed) {
		static final StreamCodec<ByteBuf, Wings> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Wings::since,
			ByteBufCodecs.VAR_INT, Wings::act,
			ByteBufCodecs.INT, Wings::seed,
			Wings::new);
	}

	public static final AttachmentType<Wings> WINGS = AttachmentRegistry.create(JaymosPowers.id("gravity_stonewings"),
		builder -> builder.syncWith(Wings.STREAM_CODEC, AttachmentSyncPredicate.all()));

	static final GodTier.Move MOVE = GodTier.register(new GodTier.Move("stonewings_sylvan", "power.jaymospowers.gravity.stonewings.name",
		player -> player.entityTags().contains(HeritageMoves.SYLVAN_TAG) && Fate.isAscended(player) && !Fate.isCorrupted(player) && Mastery.rank(player) >= Training.RANKS,
		GravityStonewings::untouched, STONE, 0.0, 5.0, GravityStonewings::spread));
	/** A Mage's: Kingdoms says who knows it. */
	static final GodTier.Move SPELL = GodTier.register(new GodTier.Move("stonewings", "power.jaymospowers.gravity.stonewings.name",
		player -> false, GravityStonewings::untouched, STONE, 0.0, 5.0, GravityStonewings::spread));

	/** Where each dives to. */
	private static final Map<UUID, Vec3> DIVES = new HashMap<>();

	/** Those who were flying a tick ago. */
	private static final Set<UUID> ALOFT = new HashSet<>();

	private GravityStonewings() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(GravityStonewings::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> lost(handler.player));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			DIVES.clear();
			ALOFT.clear();
		});
	}

	public static boolean out(Player player) {
		return player.hasAttached(WINGS);
	}

	/** Rising, diving, or only just down: nothing hurts them. */
	private static boolean untouched(Player player) {
		Wings wings = player.getAttached(WINGS);
		return wings != null && (wings.act() != FLYING || player.level().getGameTime() - wings.since() < SPREAD);
	}

	/** Sneak + C held, this; with the wings out, C is the dive. */
	static boolean key(ServerPlayer player, boolean down) {
		if (out(player)) {
			if (down) {
				dive(player);
			}
			return true;
		}
		return GodTier.key(player, down, MOVE, null);
	}

	private static void spread(ServerPlayer player, Vec3 at, boolean first) {
		ServerLevel level = player.level();
		// the stones they had about them go into the wings
		GravityRocks.dismiss(player, false);
		player.stopRiding();
		player.setAttached(WINGS, new Wings(level.getGameTime(), FLYING, player.getRandom().nextInt()));
		if (first) {
			UltimateFilm.play(player, UltimateFilm.CRANE, FILM_TICKS, at, null, 64.0);
		}
		MagicFx.ring(level, at.add(0.0, 0.3, 0.0), null, 6.0F, STONE, 14);
		Shakes.around(level, at, 32.0, 2.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 3.0F, 0.7F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 4.0F, 0.6F);
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Wings wings = player.getAttached(WINGS);
			if (wings != null) {
				tick(player, wings);
			}
		}
	}

	private static void tick(ServerPlayer player, Wings wings) {
		ServerLevel level = player.level();
		long t = level.getGameTime() - wings.since();
		if (!player.isAlive() || player.isSpectator() || Downed.isDowned(player) || t < 0) {
			lost(player);
			return;
		}
		player.resetFallDistance();
		switch (wings.act()) {
			case FLYING -> {
				if (t < SPREAD) {
					player.setDeltaMovement(player.getDeltaMovement().multiply(0.6, 0.0, 0.6).add(0.0, 0.75, 0.0));
					player.syncVelocity = true;
				} else if (t == SPREAD) {
					fly(player, true);
				} else if (t >= FLIGHT) {
					dive(player);
				} else if (player.getAbilities().flying) {
					ALOFT.add(player.getUUID());
				} else if (ALOFT.remove(player.getUUID()) && level.noCollision(player, player.getBoundingBox().expandTowards(0.0, -2.0, 0.0))) {
					// Jump twice in the air stops the flying: that is the dive. Set down on the ground they only stand there, and may take off again
					dive(player);
				}
				if (t % 24 == 0) {
					level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 1.5F, 0.6F);
				}
			}
			case DIVING -> {
				Vec3 to = DIVES.get(player.getUUID());
				if (to == null) {
					lost(player);
					return;
				}
				Vec3 way = to.subtract(player.position());
				if (t > 2 && (player.onGround() || player.horizontalCollision || way.lengthSqr() < 9.0) || t > DIVE_MOST) {
					land(player, level);
					return;
				}
				player.setDeltaMovement(way.normalize().scale(Math.min(DIVE_SPEED, way.length())));
				player.syncVelocity = true;
				level.sendParticles(ParticleTypes.FLAME, player.getX(), player.getY() + 1.0, player.getZ(), 10, 0.5, 0.5, 0.5, 0.03);
			}
			default -> {
				if (t >= AFTER) {
					lost(player);
				}
			}
		}
	}

	private static void fly(ServerPlayer player, boolean on) {
		var abilities = player.getAbilities();
		boolean own = player.isCreative() || player.isSpectator();
		abilities.setFlyingSpeed(on ? FLY_SPEED : NORMAL_FLY_SPEED);
		if (on || !own) {
			abilities.mayfly = on;
			abilities.flying = on;
		}
		player.onUpdateAbilities();
	}

	/** They fold and go where they look. With nothing under that to land on, they fly on. */
	static void dive(ServerPlayer player) {
		Wings wings = player.getAttached(WINGS);
		ServerLevel level = player.level();
		if (wings == null || wings.act() != FLYING || level.getGameTime() - wings.since() < SPREAD) {
			return;
		}
		Vec3 to = GodTier.ground(player, RANGE);
		if (to == null) {
			if (level.getGameTime() - wings.since() >= FLIGHT) {
				lost(player);
			} else {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.ultimate_nowhere").withStyle(ChatFormatting.GRAY));
				fly(player, true);
			}
			return;
		}
		fly(player, false);
		if (player.isCreative()) {
			player.getAbilities().flying = false;
			player.onUpdateAbilities();
		}
		DIVES.put(player.getUUID(), to);
		player.setAttached(WINGS, new Wings(level.getGameTime(), DIVING, wings.seed()));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.PLAYERS, 5.0F, 0.5F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 4.0F, 0.5F);
	}

	private static void land(ServerPlayer player, ServerLevel level) {
		DIVES.remove(player.getUUID());
		player.setAttached(WINGS, new Wings(level.getGameTime(), LANDED, player.getAttachedOrElse(WINGS, new Wings(0L, LANDED, 0)).seed()));
		player.setDeltaMovement(Vec3.ZERO);
		player.syncVelocity = true;
		Vec3 at = player.position();
		Map<UUID, Float> taken = new HashMap<>();
		for (LivingEntity foe : around(player, level, at)) {
			Vec3 away = foe.position().subtract(at);
			double distance = away.length();
			float damage = damage(distance);
			if (damage > 0.0F) {
				GodTier.harm(player, level, foe, damage, GodTier.PLAYER_MOST, taken, null);
			}
			double give = (1.0 - distance / RADIUS) * (1.0 - foe.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
			Vec3 flat = away.multiply(1.0, 0.0, 1.0), out = flat.lengthSqr() < 0.01 ? Vec3.ZERO : flat.normalize();
			foe.push(out.x * THROW * give, 0.8 * give, out.z * THROW * give);
			foe.syncVelocity = true;
		}
		GravityMeteorCrater.dig(level, player, at, CRATER, FIRES, true);
		MagicFx.blast(level, at.add(0.0, 1.0, 0.0), 7.0F, 0xFF9A3C, 12);
		MagicFx.ring(level, at.add(0.0, 0.8, 0.0), null, (float)RADIUS, STONE, 16);
		Shakes.around(level, at, 128.0, 8.0F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 10.0F, 0.4F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 8.0F, 0.5F);
	}

	private static List<LivingEntity> around(ServerPlayer player, ServerLevel level, Vec3 at) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(BlockPos.containing(at)).inflate(RADIUS),
			e -> e.distanceToSqr(at) <= RADIUS * RADIUS && !GodTier.spared(player, e));
	}

	/** What the landing does {@code distance} blocks out. */
	static float damage(double distance) {
		float share = (float)Math.clamp(1.0 - (distance - 4.0) / (RADIUS - 4.0), 0.0, 1.0);
		return DAMAGE * share * share;
	}

	/** Over, dead, gone, or the power went away. In the air still, they come down gently. */
	static void lost(ServerPlayer player) {
		Wings wings = player.getAttached(WINGS);
		DIVES.remove(player.getUUID());
		ALOFT.remove(player.getUUID());
		if (wings == null) {
			return;
		}
		player.removeAttached(WINGS);
		if (wings.act() == FLYING) {
			fly(player, false);
			if (!player.onGround() && player.isAlive()) {
				player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, false, false, true));
			}
		}
	}
}
