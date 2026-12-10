package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.boxing.BoxingGear;
import com.jaymoskitchen.pw.core.HitReactions;
import com.jaymoskitchen.pw.core.HitStop;
import com.jaymoskitchen.pw.core.Shakes;
import com.jaymoskitchen.pw.core.wounds.BodyPart;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How hard a parry hits, by what the guard is made of. Andy (2026-11-29): "more hit reaction and impact on parry (dependent
 * on material)". Metal rings and throws the attacker furthest, wood cracks and gives a little, bare hands thud. Both
 * screens shake, both bodies hold for a moment ({@link HitStop}) and the attacker's chest snaps back
 * ({@link HitReactions#jolt}). {@link Guard#parried} and Darktide's parry call it; the sparks are {@link ClashFx}'s.
 */
public enum ParryImpact {
	METAL(1.5F, 0.2, 1.25F, 1.3F, 2, 0.8F),
	WOOD(1.2F, 0.17, 1.1F, 1.0F, 1, 0.6F),
	BARE(1.0F, 0.15, 1.0F, 0.7F, 1, 0.45F);

	/** A perfect parry's shake and flinch, times a plain one's, and the ticks it adds to the hold. */
	static final float PERFECT_SHAKE = 1.6F, PERFECT_FLINCH = 1.25F;
	static final int PERFECT_HOLD = 2;
	/** A great weapon's blow parried shakes this much harder. */
	static final float HEAVY_SHAKE = 1.25F;

	/** The shove and the stun, times the parry's own; the lift (blocks a tick); the shake (degrees); the hold (ticks); the flinch (0-1). */
	final float shove;
	final double lift;
	final float stun;
	private final float shake;
	private final int hold;
	private final float flinch;

	ParryImpact(float shove, double lift, float stun, float shake, int hold, float flinch) {
		this.shove = shove;
		this.lift = lift;
		this.stun = stun;
		this.shake = shake;
		this.hold = hold;
		this.flinch = flinch;
	}

	/** What a parry with {@code guard} feels like. */
	public static ParryImpact of(ItemStack guard) {
		if (!guard.has(DataComponents.BLOCKS_ATTACKS) && !guard.has(DataComponents.WEAPON) || BoxingGear.isGear(guard)) {
			return BARE;
		}
		return ClashFx.woodenGuard(guard) ? WOOD : METAL;
	}

	/**
	 * {@code player} parried {@code attacker} (null: a shot) with {@code guard}: the shakes, the hold, the flinch and the
	 * sound. The shove and the stun are the caller's, by what's returned.
	 */
	public static ParryImpact felt(ServerPlayer player, ItemStack guard, @Nullable LivingEntity attacker, @Nullable Vec3 from, boolean perfect) {
		ParryImpact impact = of(guard);
		ServerLevel level = player.level();
		boolean heavy = attacker != null && BladeSounds.weight(attacker.getMainHandItem()) == BladeSounds.HEAVY;
		float shake = impact.shake * (perfect ? PERFECT_SHAKE : 1.0F) * (heavy ? HEAVY_SHAKE : 1.0F);
		Shakes.send(player, shake, from);
		float pitch = (perfect ? 1.05F : 0.95F) + (player.getRandom().nextFloat() - 0.5F) * 0.1F;
		switch (impact) {
			case METAL -> level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS,
				perfect ? 0.4F : 0.28F, pitch + 0.6F);
			case WOOD -> level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.PLAYERS,
				perfect ? 0.6F : 0.45F, pitch + 0.2F);
			case BARE -> level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS,
				perfect ? 0.9F : 0.7F, pitch - 0.1F);
		}
		if (attacker != null && attacker.isAlive()) {
			HitReactions.jolt(attacker, BodyPart.BODY, impact.flinch * (perfect ? PERFECT_FLINCH : 1.0F), player.getEyePosition());
			if (attacker instanceof ServerPlayer foe) {
				Shakes.send(foe, shake, player.getEyePosition());
			}
			// (the shove waits for the hold: HitStop gives it back)
			HitStop.hit(player, attacker, impact.hold + (perfect ? PERFECT_HOLD : 0));
		}
		return impact;
	}
}
