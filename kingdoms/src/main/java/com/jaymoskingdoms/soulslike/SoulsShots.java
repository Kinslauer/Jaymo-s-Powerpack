package com.jaymoskingdoms.soulslike;

import com.jaymoskingdoms.night.undead.Thralls;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The magic Powers' Soulslike arms loose (their moonlight swords' blades), made of the bosses' own: one door for Powers,
 * which reaches it by reflection ({@code com.jaymospowers.soulslike.SoulsMagic}) and has already paid the shot's mana.
 */
public final class SoulsShots {
	/** How long the small blade flies (ticks) and the sparks it bursts into, as the old mod's swords had it. */
	static final int SMALL_LIFE = 15, SMALL_BURST = 30;
	/** The sparks the swords' big blade bursts into (more than the bosses' own). */
	static final int SWORD_BURST = 150;
	/** How far below the eyes the blade starts. */
	static final double BELOW_EYES = 0.1;

	private SoulsShots() {
	}

	/**
	 * Looses {@code shot} ("moonlight_small", "moonlight" or "moonlight_wave") from {@code player}'s eyes, {@code yawOffset}
	 * degrees off where they look, at {@code speed} blocks a tick, dealing {@code damage}; whether it flew.
	 */
	public static boolean shoot(ServerPlayer player, String shot, float damage, float yawOffset, float speed) {
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		Moonlight blade = switch (shot) {
			case "moonlight_small" -> new Moonlight(Souls.MOONLIGHT_SMALL, level, player, damage, SMALL_LIFE, SMALL_BURST);
			case "moonlight" -> new Moonlight(Souls.MOONLIGHT, level, player, damage, Moonlight.BIG_LIFE, SWORD_BURST);
			case "moonlight_wave" -> new Moonlight(Souls.MOONLIGHT_WAVE, level, player, damage, Moonlight.WAVE_LIFE, Moonlight.WAVE_BURST);
			default -> null;
		};
		if (blade == null) {
			return false;
		}
		Vec3 dir = Vec3.directionFromRotation(player.getXRot(), player.getYRot() + yawOffset);
		blade.setPos(player.getX(), player.getEyeY() - BELOW_EYES, player.getZ());
		blade.shoot(dir, speed);
		if (!level.addFreshEntity(blade)) {
			return false;
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), shot.equals("moonlight_small") ? Souls.MOONLIGHT_SMALL_SOUND
			: Souls.MOONLIGHT_BIG, SoundSource.PLAYERS, 1.0F, 1.0F);
		return true;
	}

	/**
	 * (Powers' Empowered Daybringer's Chaos Storm) a flame pillar of the Day Stalker's, raised from the ground at
	 * {@code x, y, z} by {@code player} after {@code warmup} ticks: it burns everything there but {@code player} and their
	 * allies. Whether it rose.
	 */
	public static boolean flamePillar(ServerPlayer player, double x, double y, double z, float damage, float radius, int warmup) {
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		FlamePillar pillar = FlamePillar.of(level, player, damage, radius, warmup);
		pillar.snapTo(x, y, z, 0.0F, 0.0F);
		return level.addFreshEntity(pillar);
	}

	/**
	 * (Powers' Hallowed Moon Greatsword's Moonfall) a pillar of moonlight of the Fallen Icon's, risen at {@code x, y, z} by
	 * {@code player} after {@code warmup} ticks; it spares {@code player} and their allies. Whether it rose.
	 */
	public static boolean moonPillar(ServerPlayer player, double x, double y, double z, float damage, float radius, int warmup) {
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		MoonlightPillar pillar = MoonlightPillar.of(level, player, damage, radius, warmup);
		pillar.snapTo(x, y, z, 0.0F, 0.0F);
		return level.addFreshEntity(pillar);
	}

	/**
	 * (Powers' Mistveil) a moonveil wave from {@code player}'s eyes where they look, of {@code damage}, lasting {@code life}
	 * ticks; {@code vertical} stands it on its edge. Whether it flew.
	 */
	public static boolean moonveil(ServerPlayer player, float damage, int life, boolean vertical) {
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		Moonveil wave = Moonveil.of(level, player, player.getLookAngle(), 1.0, damage, life).sparks(vertical ? 10 : 15, 40);
		if (vertical) {
			wave.roll(90.0F);
		}
		return level.addFreshEntity(wave);
	}

	/** (Powers' Duskedge) a Night's Edge blade rising at {@code x, y, z} for {@code player} after {@code warmup} ticks. */
	public static boolean nightsEdge(ServerPlayer player, double x, double y, double z, float damage, int warmup) {
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		NightsEdge edge = NightsEdge.of(level, player, damage, warmup);
		edge.snapTo(x, y, z, player.getYRot(), 0.0F);
		return level.addFreshEntity(edge);
	}

	/**
	 * (Powers' Soul Reaper and Nightfall) one of the old mod's soul summons, raised at {@code x, y, z} as {@code player}'s
	 * thrall for {@code life} ticks: "familiar_ghost", "forlorn", "soulmass" or "remnant", with {@code bonusHealth} more
	 * health and {@code bonusAttack} more attack. The summon, or null if none rose.
	 */
	public static @Nullable Entity summon(ServerPlayer player, String kind, double x, double y, double z, float bonusHealth, float bonusAttack,
		int life) {
		if (!(player.level() instanceof ServerLevel level)) {
			return null;
		}
		EntityType<? extends Mob> type = switch (kind) {
			case "familiar_ghost" -> Souls.SOUL_REAPER_GHOST;
			case "forlorn" -> Souls.FORLORN;
			case "soulmass" -> Souls.SOULMASS;
			case "remnant" -> Souls.REMNANT;
			default -> null;
		};
		if (type == null) {
			return null;
		}
		Mob mob = Thralls.raise(level, type, new Vec3(x, y, z), -1, player.getUUID(), true, life, null);
		if (mob == null) {
			return null;
		}
		// (a soul needs no thrall's rag on its head)
		mob.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
		boost(mob, Attributes.MAX_HEALTH, bonusHealth);
		boost(mob, Attributes.ATTACK_DAMAGE, bonusAttack);
		mob.setHealth(mob.getMaxHealth());
		return mob;
	}

	private static void boost(Mob mob, Holder<Attribute> attribute, float by) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null && by > 0.0F) {
			instance.setBaseValue(instance.getBaseValue() + by);
		}
	}
}
