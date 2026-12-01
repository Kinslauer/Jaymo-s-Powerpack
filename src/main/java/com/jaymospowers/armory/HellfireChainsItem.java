package com.jaymospowers.armory;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.fx.MagicFx;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The hellfire chains (Andy's Black Panther pick A9; the CC0 Black Panther Mod's item art): a whip of burning chain on the
 * leather whip's moves ({@link Lash}), shorter in reach ({@link #REACH}) and worse in temper.
 * <ul>
 * <li>What it lashes catches light ({@link #BURN_SECONDS}), and the chain burns while it's held (Lash#burning).</li>
 * <li>Held on, it binds what it caught: wound round in chain it can hardly move or strike ({@link #BIND_TICKS}).</li>
 * <li>Let go, it hauls a light catch over your head or yanks a heavy one in, as the whip does; and as it lets go the chain
 * bursts off the catch into burning shrapnel ({@link #burst}), striking everyone within {@link #SHRAPNEL_RADIUS}.</li>
 * <li>It is the demon pact's weapon: in the hands of a Warlock sworn to the Master of the Abyss who carries his fire
 * (Kingdoms' {@code DemonFire.fire}), it burns longer and bursts wider and harder ({@link #PACT_BOOST}); his hellfire burns
 * red, the blue flame won off him burns blue. It is the Master's own, left when he goes down on his throne.</li>
 * </ul>
 */
public class HellfireChainsItem extends LeatherWhipItem {
	// ---- tuning ----
	/** How long the chains last (lashes), and how far they lash (blocks). */
	static final int DURABILITY = 420;
	static final double REACH = 5.0;
	/** What it lashes burns this long (seconds). */
	static final float BURN_SECONDS = 5.0F;
	/** Bound: how long each binding lasts (ticks; laid again every second while held), how slow and how weak. */
	static final int BIND_TICKS = 30, BIND_SLOW = 3, BIND_WEAK = 1;
	/** The shrapnel: how far it flies (blocks), what it deals, its wear on the chains. */
	static final double SHRAPNEL_RADIUS = 3.5;
	static final float SHRAPNEL_DAMAGE = 5.0F;
	static final int BURST_WEAR = 2;
	/** With the Master's fire: everything above this much stronger. */
	static final float PACT_BOOST = 1.4F;
	static final int HELL_COLOR = 0xFF4A1A, SOUL_COLOR = 0x4FB8E0, PLAIN_COLOR = 0xFF8A2A;

	public HellfireChainsItem(Properties properties) {
		super(properties);
	}

	/** Kingdoms' word for {@code player}'s fire: "hell", "soul" or "" (none, or no Kingdoms). */
	static String fire(Player player) {
		Object f = KingdomsCompat.call("DemonFire", "fire", new Class<?>[] {Player.class}, "", player);
		return f instanceof String s ? s : "";
	}

	private static float boost(Player player) {
		return fire(player).isEmpty() ? 1.0F : PACT_BOOST;
	}

	private static int color(Player player) {
		return switch (fire(player)) {
			case "hell" -> HELL_COLOR;
			case "soul" -> SOUL_COLOR;
			default -> PLAIN_COLOR;
		};
	}

	/** A lash landed: it catches. */
	static void kindle(ServerPlayer player, LivingEntity target) {
		target.igniteForSeconds(BURN_SECONDS * boost(player));
		ServerLevel level = player.level();
		level.sendParticles("soul".equals(fire(player)) ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME,
			target.getX(), target.getY(0.6), target.getZ(), 10, 0.3, 0.4, 0.3, 0.02);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.6F, 1.3F);
	}

	/** Wound round in burning chain: bound where it stands. */
	static void bind(ServerPlayer player, LivingEntity target) {
		target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, BIND_TICKS, BIND_SLOW), player);
		target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, BIND_TICKS, BIND_WEAK), player);
		ServerLevel level = player.level();
		level.sendParticles(MagicFx.mote(color(player), 0.6F), target.getX(), target.getY(0.5), target.getZ(), 4, 0.3, 0.4, 0.3, 0.01);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.CHAIN_STEP, SoundSource.PLAYERS, 0.6F, 0.7F);
	}

	/** The chain lets go of {@code from} and bursts into burning shrapnel round it. */
	static void burst(ServerPlayer player, Entity from) {
		ServerLevel level = player.level();
		float boost = boost(player);
		double radius = SHRAPNEL_RADIUS * (boost > 1.0F ? 1.0 + (boost - 1.0F) : 1.0);
		Vec3 at = from.getBoundingBox().getCenter();
		int color = color(player);
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius),
			e -> Lash.struck(player, e) && !(e instanceof TamableAnimal pet && pet.isOwnedBy(player)) && e.distanceToSqr(at) <= radius * radius)) {
			other.setInvulnerableTime(0);
			if (other.hurtServer(level, level.damageSources().playerAttack(player), SHRAPNEL_DAMAGE * boost)) {
				other.igniteForSeconds(BURN_SECONDS * boost);
			}
		}
		MagicFx.blast(level, at, (float) radius * 0.6F, color);
		MagicFx.burst(level, at.x, at.y, at.z, color, 0.5F, 24, radius * 0.25, radius * 0.25, radius * 0.25);
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 20, 0.4, 0.4, 0.4, 0.6);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 1.0F, 0.8F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.0F, 0.7F);
		ItemStack held = player.getMainHandItem();
		if (held.getItem() instanceof HellfireChainsItem) {
			held.hurtAndBreak(BURST_WEAR, player, InteractionHand.MAIN_HAND);
		}
	}
}
