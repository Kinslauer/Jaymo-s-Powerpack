package com.jaymospowers.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.Flourish;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Mortality;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Riftstrider Overdrive: the Enderman-inspired tall form with folding portal wings.
 * <ul>
 * <li><b>Overdrive</b>: spends invisible Flourish meter while active; heals over time, boosts attack speed (+20%) and
 * damage (+25%), and lets Attendant Blades follow every stance (Swords Formation).</li>
 * <li><b>Quadruple S</b>: activating at 90%+ Flourish grants 4 seconds (80 ticks) of free burst without draining meter.</li>
 * <li><b>Luce</b> (C while active): sweeps beams of void light from the rift wings across the field.</li>
 * <li><b>Demolition</b> (Sneak + C while active): grabs a close foe, opens a rift inside them, and tears them apart
 * (bosses and players take one huge void hit instead).</li>
 * </ul>
 */
public final class Riftstrider {
	private static final Identifier FORM = JaymosPowers.id("arsenal_riftstrider");
	private static final Identifier SPEED_MOD = JaymosPowers.id("arsenal_riftstrider_speed");
	private static final Identifier DMG_MOD = JaymosPowers.id("arsenal_riftstrider_dmg");
	private static final float GROWTH = 1.6F;
	static final int END_SKY = 0x53CABF;
	private static final net.minecraft.core.particles.ParticleOptions STAR = MagicFx.mote(END_SKY, 0.8F);
	public static final float TALL = 2.15F;
	public static final int NONE = 0, VOID = 1, INFERNAL = 2, CONVERGENCE = 3;

	/** Minimum Flourish to burst into Riftstrider (unless creative). */
	static final int MIN_FLOURISH = 100;
	/** Free burst window (ticks) when activated at 90%+ Flourish (Quadruple S). */
	static final int FREE_TICKS = 80;
	/** Flourish drain per second once the free window ends. */
	static final int DRAIN_PER_SEC = 15;

	private static final class Run {
		long freeUntil;
		int drainAccum;
		int luceTicks;
		int demoTargetId = -1;
		int demoTicks;
	}

	private static final Map<UUID, Run> RUNS = new HashMap<>();

	private Riftstrider() {
	}

	public static boolean active(Player player) {
		var scale = player.getAttribute(Attributes.SCALE);
		return scale != null && scale.hasModifier(FORM);
	}

	public static int sovereign(Player player) {
		return player.getAttachedOrElse(ArsenalCannons.SOVEREIGN, NONE);
	}

	private static boolean linked(ServerPlayer player) {
		return ArsenalEmber.emberborn(player) && ArsenalEmber.escaped(player) && !ArsenalEmber.stranded(player);
	}

	private static int road(ServerPlayer player) {
		return (linked(player) ? ArsenalEmber.netherMode(player) : Stacked.in(player, Level.NETHER)) ? INFERNAL : VOID;
	}

	private static void tell(ServerPlayer player, String key, Object... args) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal." + key, args));
	}

	/** Holds the wings out for a cast, for this many ticks. */
	static void spread(ServerPlayer player, int ticks) {
		player.setAttached(ArsenalCannons.WINGS_CAST, player.level().getGameTime() + ticks);
	}

	private static int riftColor(ServerPlayer player) {
		if (sovereign(player) == CONVERGENCE) return END_SKY;
		return ArsenalVoid.isVoid(player) ? ArsenalLeaning.VOID_COLOR : ArsenalLeaning.PORTAL_COLOR;
	}

	private static void enter(ServerPlayer player, int form) {
		player.setAttached(ArsenalCannons.SOVEREIGN, form);
		tell(player, switch (form) {
			case INFERNAL -> "infernal_sovereign";
			case CONVERGENCE -> "convergence";
			default -> "void_sovereign";
		});
		var center = player.getBoundingBox().getCenter();
		if (form != INFERNAL) MagicFx.ring(player.level(), center, 2.2F, form == CONVERGENCE ? END_SKY : MagicFx.VOID_COLOR);
		if (form == INFERNAL) MagicFx.ring(player.level(), center, 1.8F, MagicFx.EMBER_COLOR);
	}

	static void toggle(ServerPlayer player) {
		boolean active = active(player);
		boolean awaken = ArsenalBlinks.voided(player) && player.getXRot() < -45;
		int form = sovereign(player);
		long now = player.level().getGameTime();
		// The furnace can answer before ascension. The End and the joined roads require it.
		if (awaken && !Fate.isAscended(player) && (form != NONE || road(player) != INFERNAL)) {
			tell(player, "sovereign_locked");
			return;
		}
		if (awaken && form != NONE) {
			if (form == CONVERGENCE) return;
			if (!ArsenalSeal.unlocked(player) || !(linked(player) || Stacked.in(player, Level.NETHER))) {
				tell(player, "convergence_locked");
				return;
			}
			long ready = player.getAttachedOrElse(ArsenalCannons.CONVERGENCE_READY, 0L);
			if (ready > now) {
				tell(player, "convergence_wait", (ready - now + 19) / 20);
				return;
			}
			player.setAttached(ArsenalCannons.CONVERGENCE_END, now + 400);
			player.setAttached(ArsenalCannons.CONVERGENCE_READY, now + 1800);
			enter(player, CONVERGENCE);
			return;
		}
		if (active && !awaken) {
			end(player);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT,
				SoundSource.PLAYERS, 0.75F, 1.3F);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.riftstrider_end"));
			return;
		}
		boolean peak = Flourish.atPeak(player);
		if (!active && !player.isCreative() && Flourish.points(player) < MIN_FLOURISH) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.riftstrider_low").withStyle(ChatFormatting.DARK_PURPLE));
			return;
		}
		float size = awaken ? TALL : GROWTH;
		var box = player.getDimensions(Pose.STANDING).scale(active ? size / GROWTH : size).makeBoundingBox(player.position());
		if (player.isPassenger() || player.isSleeping() || !player.level().noCollision(player, box.deflate(1.0E-6))) {
			tell(player, "riftstrider_space");
			return;
		}
		player.getAttribute(Attributes.SCALE).addOrUpdateTransientModifier(new AttributeModifier(FORM, size - 1.0,
			AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		if (active) {
			enter(player, road(player));
			return;
		}
		AttributeInstance spd = player.getAttribute(Attributes.ATTACK_SPEED);
		if (spd != null) {
			spd.addOrUpdateTransientModifier(new AttributeModifier(SPEED_MOD, 0.20, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		AttributeInstance dmg = player.getAttribute(Attributes.ATTACK_DAMAGE);
		if (dmg != null) {
			dmg.addOrUpdateTransientModifier(new AttributeModifier(DMG_MOD, 0.25, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		Run run = new Run();
		run.freeUntil = peak ? player.level().getGameTime() + FREE_TICKS : 0L;
		RUNS.put(player.getUUID(), run);
		ServerLevel level = player.level();
		int color = ArsenalVoid.isVoid(player) ? ArsenalLeaning.VOID_COLOR : ArsenalLeaning.PORTAL_COLOR;
		MagicFx.ring(level, player.position().add(0.0, 1.0, 0.0), null, 2.5F, color, 12);
		MagicFx.blast(level, player.position().add(0.0, 1.2, 0.0), 2.0F, color);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT,
			SoundSource.PLAYERS, 0.85F, 0.65F);
		Shakes.send(player, 0.9F, player.position());
		if (awaken) enter(player, road(player));
		else player.sendOverlayMessage(Component.translatable(peak ? "message.jaymospowers.arsenal.riftstrider_peak"
			: "message.jaymospowers.arsenal.riftstrider").withStyle(ChatFormatting.DARK_PURPLE));
	}

	/** C while Riftstrider is active: Luce (wing beams) or Sneak + C Demolition (internal rift finisher). */
	static boolean castUltimate(ServerPlayer player) {
		if (!active(player)) {
			return false;
		}
		Run run = RUNS.computeIfAbsent(player.getUUID(), id -> new Run());
		if (player.isShiftKeyDown()) {
			return startDemolition(player, run);
		}
		return startLuce(player, run);
	}

	private static boolean startLuce(ServerPlayer player, Run run) {
		if (run.luceTicks > 0 || run.demoTicks > 0) {
			return true;
		}
		if (!player.isCreative()) {
			Flourish.add(player, -100);
		}
		run.luceTicks = 40;
		spread(player, 46);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.0F, 0.6F);
		Shakes.send(player, 1.1F, player.position());
		return true;
	}

	private static boolean startDemolition(ServerPlayer player, Run run) {
		if (run.demoTicks > 0 || run.luceTicks > 0) {
			return true;
		}
		ServerLevel level = player.level();
		Vec3 look = player.getLookAngle();
		LivingEntity target = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().expandTowards(look.scale(6.0)).inflate(1.5),
			e -> e != player && e.isAlive() && !e.isSpectator() && !player.isAlliedTo(e)
				&& !(e instanceof TamableAnimal pet && pet.isOwnedBy(player))).stream().findFirst().orElse(null);
		if (target == null) {
			return startLuce(player, run);
		}
		if (!player.isCreative()) {
			Flourish.add(player, -140);
		}
		run.demoTargetId = target.getId();
		run.demoTicks = 16;
		spread(player, 26);
		int color = riftColor(player);
		MagicFx.ring(level, target.getBoundingBox().getCenter(), null, 1.8F, color, 14);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 0.8F, 0.5F);
		return true;
	}

	/** Per-tick Riftstrider Overdrive: heal, drain Flourish, Swords Formation stance effects, Luce, and Demolition. */
	static void tick(ServerPlayer player) {
		if (!active(player)) {
			RUNS.remove(player.getUUID());
			return;
		}
		int form = sovereign(player);
		if (form != NONE && !ArsenalBlinks.voided(player)
				|| (form == VOID || form == CONVERGENCE) && !Fate.isAscended(player)) {
			end(player);
			return;
		} else if (form == CONVERGENCE) {
			if (player.level().getGameTime() >= player.getAttachedOrElse(ArsenalCannons.CONVERGENCE_END, 0L)) {
				player.removeAttached(ArsenalCannons.CONVERGENCE_END);
				enter(player, road(player));
			}
		} else if (form != NONE && player.tickCount % 5 == 0) {
			int next = road(player);
			if (next == VOID && !Fate.isAscended(player)) {
				end(player);
				tell(player, "riftstrider_end");
				return;
			} else if (form != next) {
				enter(player, next);
			}
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Run run = RUNS.computeIfAbsent(player.getUUID(), id -> new Run());

		// Heal gently while in Overdrive
		if (now % 40 == 0 && player.getHealth() < player.getMaxHealth()) {
			player.heal(1.0F);
		}

		// Swords Formation in Far: Attendant Blades shoot down incoming hostile projectiles
		if (ArsenalLeaning.in(player, ArsenalLeaning.FAR) && player.getAttached(ArsenalWing.WING) != null && now % 3 == 0) {
			for (Projectile proj : level.getEntitiesOfClass(Projectile.class, player.getBoundingBox().inflate(4.5),
				p -> p.isAlive() && p.getOwner() != player)) {
				Vec3 at = proj.position();
				MagicFx.stroke(level, player.getEyePosition(), at, 0.1F, form == CONVERGENCE ? END_SKY : ArsenalLeaning.PORTAL_COLOR);
				proj.discard();
				level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.35F, 1.9F);
				break;
			}
		}

		// Luce: sweeping void wing beams
		if (run.luceTicks > 0) {
			run.luceTicks--;
			if (run.luceTicks % 5 == 0) {
				tickLuceBeam(level, player, run.luceTicks);
			}
		}

		// Demolition: suspend target then implode rift inside them
		if (run.demoTicks > 0) {
			run.demoTicks--;
			if (level.getEntity(run.demoTargetId) instanceof LivingEntity foe && foe.isAlive()) {
				Vec3 hold = player.getEyePosition().add(player.getLookAngle().scale(3.2));
				if (run.demoTicks > 0) {
					if (!Mortality.boss(foe) && !(foe instanceof Player)) {
						foe.setDeltaMovement(hold.subtract(foe.getBoundingBox().getCenter()).scale(0.35));
						foe.needsSync = true;
						foe.syncVelocity = true;
					}
					if (run.demoTicks % 4 == 0) {
						level.sendParticles(sovereign(player) == CONVERGENCE ? STAR : MagicFx.VOID, foe.getX(), foe.getY() + foe.getBbHeight() * 0.5, foe.getZ(), 10, 0.3, 0.4, 0.3, 0.05);
					}
				} else {
					detonateDemolition(level, player, foe);
					run.demoTargetId = -1;
				}
			} else {
				run.demoTicks = 0;
				run.demoTargetId = -1;
			}
		}

		// Flourish drain after Quadruple S free window
		if (!player.isCreative() && now >= run.freeUntil) {
			run.drainAccum += DRAIN_PER_SEC;
			if (run.drainAccum >= 20) {
				int step = run.drainAccum / 20;
				run.drainAccum %= 20;
				if (!Flourish.spend(player, step)) {
					end(player);
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.riftstrider_end").withStyle(ChatFormatting.GRAY));
				}
			}
		}
	}

	private static void tickLuceBeam(ServerLevel level, ServerPlayer player, int left) {
		int color = riftColor(player);
		Vec3 origin = player.position().add(0.0, player.getBbHeight() * 0.72, 0.0);
		Vec3 look = player.getLookAngle();
		Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
		if (right.lengthSqr() < 1.0E-4) {
			right = new Vec3(1.0, 0.0, 0.0);
		} else {
			right = right.normalize();
		}
		double sweep = Math.sin((40 - left) * 0.35) * 0.45;
		for (int wing = -1; wing <= 1; wing += 2) {
			Vec3 from = origin.add(right.scale(wing * 1.1)).subtract(look.scale(0.3));
			Vec3 dir = look.add(right.scale(sweep * wing)).normalize();
			Vec3 to = from.add(dir.scale(18.0));
			MagicFx.beam(level, from, to, 0.25F, color, 6);
			AABB area = new AABB(from, to).inflate(1.2);
			for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, area,
				e -> e != player && e.isAlive() && !e.isSpectator() && !player.isAlliedTo(e)
					&& !(e instanceof TamableAnimal pet && pet.isOwnedBy(player)))) {
				Vec3 rel = foe.getBoundingBox().getCenter().subtract(from);
				double proj = rel.dot(dir);
				if (proj > 0.0 && proj <= 18.0 && rel.subtract(dir.scale(proj)).lengthSqr() <= 2.25) {
					foe.damageCooldownTime = 0;
					foe.hurtServer(level, player.damageSources().playerAttack(player), 6.5F);
				}
			}
		}
		level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.55F, 1.5F);
	}

	private static void detonateDemolition(ServerLevel level, ServerPlayer player, LivingEntity foe) {
		Vec3 at = foe.getBoundingBox().getCenter();
		int color = riftColor(player);
		MagicFx.blast(level, at, 3.8F, color);
		MagicFx.ring(level, at, null, 3.5F, color, 14);
		level.sendParticles(sovereign(player) == CONVERGENCE ? STAR : MagicFx.VOID, at.x, at.y, at.z, 36, 0.6, 0.8, 0.6, 0.15);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.2F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_SCREAM, SoundSource.PLAYERS, 0.8F, 0.6F);
		Shakes.send(player, 1.6F, at);
		if (Mortality.boss(foe) || foe instanceof Player) {
			foe.hurtServer(level, player.damageSources().playerAttack(player), 36.0F);
			Vec3 away = foe.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? player.getLookAngle() : away.normalize();
			foe.setDeltaMovement(away.x * 1.4, 0.55, away.z * 1.4);
			foe.needsSync = true;
			if (foe instanceof ServerPlayer sp) {
				sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
			}
		} else {
			foe.hurtServer(level, player.damageSources().playerAttack(player), Math.max(80.0F, foe.getHealth() + 40.0F));
		}
	}

	static void end(ServerPlayer player) {
		player.removeAttached(ArsenalCannons.SOVEREIGN);
		player.removeAttached(ArsenalCannons.CONVERGENCE_END);
		RUNS.remove(player.getUUID());
		var scale = player.getAttribute(Attributes.SCALE);
		if (scale != null) {
			scale.removeModifier(FORM);
		}
		AttributeInstance spd = player.getAttribute(Attributes.ATTACK_SPEED);
		if (spd != null) {
			spd.removeModifier(SPEED_MOD);
		}
		AttributeInstance dmg = player.getAttribute(Attributes.ATTACK_DAMAGE);
		if (dmg != null) {
			dmg.removeModifier(DMG_MOD);
		}
	}
}
