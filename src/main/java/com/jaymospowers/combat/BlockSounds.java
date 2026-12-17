package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * What a blocked blow sounds like (Andy, 2026-12-17: "I have a raised guard most of this fight but im still hearing hit
 * impacts instead of blocks. same for swords and all weapon combat"). A block never sounds like a hit landing:
 * <ul>
 * <li>a metal weapon held up rings with our steel guard clang ({@code fiery.metal_guard}), louder and lower the harder the
 * blow (it used to be vanilla's trident hit, a stab's thunk);</li>
 * <li>a wooden one (a staff, a club, a wooden sword or spear) knocks like a shield (vanilla's shield block);</li>
 * <li>bare forearms take it with a dull, short leathery thud;</li>
 * <li>a shield keeps vanilla's own knock, which its item plays.</li>
 * </ul>
 * The same for everyone: players, and NPCs catching a player's blows (Kingdoms' {@code MobBlocks}, by reflection). A blow
 * that still gets past the guard plays this first, then its hit, softer ({@code FieryCombat}).
 */
public final class BlockSounds {
	public static final SoundEvent STEEL = SoundEvent.createVariableRangeEvent(JaymosPowers.id("fiery.metal_guard"));
	/** The steel clang: volume at least, per point of the blow, at most; pitch at no damage, lost per point, at least. */
	static final float STEEL_VOLUME = 0.5F, STEEL_PER_DAMAGE = 0.04F, STEEL_VOLUME_MAX = 1.0F;
	static final float STEEL_PITCH = 1.2F, STEEL_PITCH_PER_DAMAGE = 0.03F, STEEL_PITCH_MIN = 0.75F;
	/** The wooden knock (vanilla's shield block), and the forearm thud: volume at least, per point, at most. */
	static final float KNOCK_VOLUME = 0.55F, KNOCK_PER_DAMAGE = 0.03F, KNOCK_VOLUME_MAX = 0.9F;
	static final float THUD_VOLUME = 0.5F, THUD_PER_DAMAGE = 0.03F, THUD_VOLUME_MAX = 0.85F;
	/** How far any of their pitches wanders either way. */
	static final float SPREAD = 0.06F;

	private BlockSounds() {
	}

	/**
	 * {@code defender} took a blow of {@code damage} on {@code guard} held up: its block sound. An empty guard is bare
	 * forearms; a shield sounds only if {@code shieldToo} (a real block's shield plays its own).
	 */
	public static void guard(LivingEntity defender, ItemStack guard, float damage, boolean shieldToo) {
		if (!(defender.level() instanceof ServerLevel level)) {
			return;
		}
		if (guard.isEmpty()) {
			fists(defender, damage);
			return;
		}
		boolean shield = guard.has(DataComponents.BLOCKS_ATTACKS) && !guard.has(DataComponents.WEAPON);
		if (shield) {
			if (shieldToo) {
				play(level, defender, SoundEvents.SHIELD_BLOCK.value(), volume(KNOCK_VOLUME, KNOCK_PER_DAMAGE, KNOCK_VOLUME_MAX, damage), 1.0F);
			}
			return;
		}
		net.minecraft.world.item.component.BlocksAttacks own = guard.get(DataComponents.BLOCKS_ATTACKS);
		if (own != null && own.blockSound().isPresent()) {
			// (a weapon with a block sound of its own, the quarterstaff's knock, plays that)
			return;
		}
		if (ClashFx.woodenWeapon(guard)) {
			play(level, defender, SoundEvents.SHIELD_BLOCK.value(), volume(KNOCK_VOLUME, KNOCK_PER_DAMAGE, KNOCK_VOLUME_MAX, damage), 0.9F);
			return;
		}
		play(level, defender, STEEL, volume(STEEL_VOLUME, STEEL_PER_DAMAGE, STEEL_VOLUME_MAX, damage),
			Math.max(STEEL_PITCH_MIN, STEEL_PITCH - damage * STEEL_PITCH_PER_DAMAGE));
	}

	/** {@code defender}'s raised bare forearms took a blow of {@code damage}: a dull, short, leathery thud, no punch. */
	public static void fists(LivingEntity defender, float damage) {
		if (!(defender.level() instanceof ServerLevel level)) {
			return;
		}
		float volume = volume(THUD_VOLUME, THUD_PER_DAMAGE, THUD_VOLUME_MAX, damage);
		play(level, defender, SoundEvents.WOOL_HIT, volume, 0.55F);
		play(level, defender, SoundEvents.ARMOR_EQUIP_LEATHER.value(), volume * 0.8F, 0.75F);
	}

	private static float volume(float base, float perDamage, float max, float damage) {
		return Mth.clamp(base + Math.max(0.0F, damage) * perDamage, base, max);
	}

	private static void play(ServerLevel level, LivingEntity at, SoundEvent sound, float volume, float pitch) {
		float bend = (level.getRandom().nextFloat() - 0.5F) * 2.0F * SPREAD;
		level.playSound(null, at.getX(), at.getEyeY() - 0.4, at.getZ(), sound, SoundSource.PLAYERS, volume, Mth.clamp(pitch + bend, 0.5F, 2.0F));
	}
}
