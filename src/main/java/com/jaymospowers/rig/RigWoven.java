package com.jaymospowers.rig;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.web.WebBlossom;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The Woven frame's weave (Black Panther port, row A1; the idea is the Black Panther Mod's kinetic suit, Riley, CC0 1.0,
 * {@code licenses/black-panther-mod/}; the numbers are ours):
 * <ul>
 * <li><b>Stored blows:</b> every hit the wearer takes fills the weave ({@link #KINETIC}, 0 to {@link #MAX}),
 * {@link #PER_DAMAGE} a point of damage. From {@link #RESIST_FROM} the weave holds and the wearer has Resistance. The suit's
 * seams glow brighter as it fills (client {@code RigSuit}).</li>
 * <li><b>The release</b> (Rig menu, {@link RigPicks#WOVEN_RELEASE}): from {@link #RELEASE_MIN}, it all goes out at once as a
 * shockwave round the wearer, wider and harder the fuller it was, and the weave is empty again.</li>
 * <li><b>Quiet:</b> a full Woven suit makes no footsteps and takes no fall damage.</li>
 * <li><b>The ambush:</b> the first blow out of the cloak ({@link RigCloak}, Woven only) is a crit that also strips the
 * foe's armour ({@link #SHRED_ARMOR}) for {@link #SHRED_TICKS}.</li>
 * </ul>
 * The weave drains slowly when nothing fills it ({@link #BLEED_EVERY}).
 */
public final class RigWoven {
	// ---- tuning ----
	/** The weave holds this much; a point of damage taken puts this much in. */
	static final int MAX = 100;
	static final float PER_DAMAGE = 5.0F;
	/** Resistance (level I) while the weave is at least this full. */
	static final int RESIST_FROM = 40;
	/** The least the weave lets out, and the shockwave: its radius and damage, from empty-ish to full. */
	static final int RELEASE_MIN = 20;
	static final double RELEASE_RADIUS_MIN = 3.0, RELEASE_RADIUS_MAX = 7.0;
	static final float RELEASE_DAMAGE_MIN = 4.0F, RELEASE_DAMAGE_MAX = 16.0F;
	static final double RELEASE_PUSH = 1.2;
	static final float RELEASE_SHAKE = 1.2F;
	static final double SHAKE_RANGE = 20.0;
	/** Out of a fight the weave loses a point this often (ticks). */
	static final int BLEED_EVERY = 40;
	/** How long after the last blow taken before it starts to bleed (ticks). */
	static final int BLEED_AFTER = 200;
	/** The ambush's armour strip: armour points off, and for how long (ticks). */
	static final double SHRED_ARMOR = 6.0;
	static final int SHRED_TICKS = 120;
	static final int WEAVE = 0xB070FF, WEAVE_HOT = 0xE6C8FF;

	/** How full the weave is, 0 to {@link #MAX} (synced to everyone: the seams' glow). */
	public static final AttachmentType<Integer> KINETIC = AttachmentRegistry.create(JaymosPowers.id("rig_woven_kinetic"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	private static final net.minecraft.resources.Identifier SHRED_ID = JaymosPowers.id("rig_woven_shred");

	/** A foe's armour strip: who, and the game time it ends. */
	private record Shred(LivingEntity target, long until) {
	}

	private static final List<Shred> SHREDS = new ArrayList<>();

	private RigWoven() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && taken > 0.0F && woven(player) && !source.is(DamageTypeTags.BYPASSES_ARMOR)) {
				fill(player, Math.round(taken * PER_DAMAGE));
			}
		});
		// the ambush: the first blow out of the cloak
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (source.getEntity() instanceof ServerPlayer player && source.getDirectEntity() == player && entity != player
				&& RigCloak.ambushReady(player) && RigCloak.tryAmbush(player, entity, source, amount)) {
				shred(player, player.level(), entity);
				return false;
			}
			return true;
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> SHREDS.clear());
	}

	/** Whether this player wears a whole Woven suit. */
	public static boolean woven(Player player) {
		return Rig.fullSet(player) && Rig.frame(player) == RigFrame.WOVEN;
	}

	/** How full this player's weave is (0 to 1). */
	public static float share(Player player) {
		return player.getAttachedOrElse(KINETIC, 0) / (float)MAX;
	}

	/** A Woven suit's fall: taken by the weave, no harm and no landing (true cancels the damage). */
	static boolean softFall(ServerPlayer player) {
		return woven(player);
	}

	private static void fill(ServerPlayer player, int amount) {
		int before = player.getAttachedOrElse(KINETIC, 0);
		int now = Math.min(MAX, before + Math.max(1, amount));
		if (now != before) {
			player.setAttached(KINETIC, now);
		}
		Vec3 chest = player.position().add(0.0, 1.1, 0.0);
		player.level().sendParticles(MagicFx.spark(RigFinish.fx(player, WEAVE), 0.6F), chest.x, chest.y, chest.z, 3 + now / 25, 0.3, 0.5, 0.3, 0.04);
		if (before < RESIST_FROM && now >= RESIST_FROM) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.9F, 0.8F);
		}
	}

	/** Every tick, for every player: the weave's Resistance and its slow bleed; a suit that isn't Woven holds none. */
	static void tick(ServerPlayer player) {
		int kinetic = player.getAttachedOrElse(KINETIC, 0);
		if (kinetic <= 0) {
			return;
		}
		if (!woven(player)) {
			player.removeAttached(KINETIC);
			return;
		}
		if (kinetic >= RESIST_FROM && player.tickCount % 20 == 0) {
			player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 40, 0, true, false, true));
		}
		if (player.tickCount % BLEED_EVERY == 0 && player.tickCount - player.getLastHurtByMobTimestamp() > BLEED_AFTER
			&& player.hurtTime == 0) {
			if (kinetic - 1 <= 0) {
				player.removeAttached(KINETIC);
			} else {
				player.setAttached(KINETIC, kinetic - 1);
			}
		}
	}

	/** The release: the weave lets out all it holds as a shockwave. */
	static void release(ServerPlayer player) {
		if (!woven(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig.woven.needs_frame"));
			return;
		}
		int kinetic = player.getAttachedOrElse(KINETIC, 0);
		if (kinetic < RELEASE_MIN) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig.woven.weak"));
			return;
		}
		player.removeAttached(KINETIC);
		float share = kinetic / (float)MAX;
		double radius = RELEASE_RADIUS_MIN + (RELEASE_RADIUS_MAX - RELEASE_RADIUS_MIN) * share;
		float damage = RELEASE_DAMAGE_MIN + (RELEASE_DAMAGE_MAX - RELEASE_DAMAGE_MIN) * share;
		ServerLevel level = player.level();
		Vec3 at = player.position();
		MagicFx.ring(level, at.add(0.0, 0.1, 0.0), (float)radius, RigFinish.fx(player, WEAVE));
		MagicFx.ring(level, at.add(0.0, 1.0, 0.0), (float)radius * 0.7F, RigFinish.fx(player, WEAVE_HOT));
		MagicFx.blast(level, at.add(0.0, 1.0, 0.0), 1.2F + share, RigFinish.fx(player, WEAVE_HOT));
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.6F + share * 0.6F, 1.4F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 1.0F, 0.6F);
		Shakes.heavy(player, at, SHAKE_RANGE, RELEASE_SHAKE * share);
		for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius),
			e -> e != player && e.isAlive() && e.distanceToSqr(player) <= radius * radius && WebBlossom.fight(player, e))) {
			near.hurtServer(level, level.damageSources().playerAttack(player), damage);
			Vec3 away = near.position().subtract(at);
			near.knockback(RELEASE_PUSH * (0.5 + share), -away.x, -away.z, level.damageSources().playerAttack(player), damage);
			near.syncVelocity = true;
		}
	}

	/** The ambush's crit strips the foe's armour a while. */
	private static void shred(ServerPlayer player, ServerLevel level, LivingEntity target) {
		AttributeInstance armour = target.getAttribute(Attributes.ARMOR);
		if (armour == null) {
			return;
		}
		armour.removeModifier(SHRED_ID);
		armour.addTransientModifier(new AttributeModifier(SHRED_ID, -SHRED_ARMOR, AttributeModifier.Operation.ADD_VALUE));
		SHREDS.removeIf(s -> s.target() == target);
		SHREDS.add(new Shred(target, level.getGameTime() + SHRED_TICKS));
		MagicFx.burst(level, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), RigFinish.fx(player, WEAVE), 0.4F, 10, 0.3, 0.4, 0.3);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 1.0F, 0.6F);
	}

	/** Every server tick: strips that have run out come off. */
	static void serverTick(MinecraftServer server) {
		if (SHREDS.isEmpty()) {
			return;
		}
		for (Iterator<Shred> it = SHREDS.iterator(); it.hasNext(); ) {
			Shred shred = it.next();
			LivingEntity target = shred.target();
			if (target.isRemoved() || target.level().getGameTime() >= shred.until()) {
				AttributeInstance armour = target.getAttribute(Attributes.ARMOR);
				if (armour != null) {
					armour.removeModifier(SHRED_ID);
				}
				it.remove();
			}
		}
	}
}
