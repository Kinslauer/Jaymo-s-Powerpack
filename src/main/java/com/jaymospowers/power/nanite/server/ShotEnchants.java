package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.nanite.form.SuitEnchants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.enchantment.Enchantments;

/**
 * The bow's enchantments in the suit, on what else the nanites send flying: blocks you throw (as Nanotech Body has them) and
 * the long punch (Andy's pick u4). The kinetic blast reads its own.
 */
public record ShotEnchants(int power, int punch, boolean flame, int piercing) {
	public static final ShotEnchants NONE = new ShotEnchants(0, 0, false, 0);
	/** How long Flame burns what's hit (seconds), as a burning arrow does. */
	static final float BURNS = 5.0F;

	/** The ones switched on in {@code player}'s suit. */
	public static ShotEnchants of(final ServerPlayer player) {
		final SuitEnchants.Part shot = SuitEnchants.Part.BLAST;
		return new ShotEnchants(SuitEnchants.level(player, shot, Enchantments.POWER), SuitEnchants.level(player, shot, Enchantments.PUNCH),
			SuitEnchants.level(player, shot, Enchantments.FLAME) > 0, SuitEnchants.level(player, shot, Enchantments.PIERCING));
	}

	/** How much harder thrown blocks hit: a quarter more a level, and a quarter more (as a bow's arrow). */
	public float thrownPower() {
		return this.power <= 0 ? 1.0F : 1.0F + 0.25F * (this.power + 1);
	}

	/** How much harder the long punch hits (a share added): a tenth a level. It's free and quick, so less than a throw. */
	public double punchPower() {
		return 0.1 * this.power;
	}

	/** How much farther thrown blocks knock what they hit: half a block's push more a level. */
	public double thrownPush() {
		return 0.5 * this.punch;
	}

	/** What the long punch adds to its push: a quarter of a block's a level. */
	public double punchPush() {
		return 0.25 * this.punch;
	}

	/** Before a hit lands: Piercing knocks a raised shield aside, the way an axe does (1.5 seconds a level, 5 at most). */
	public void pierce(final ServerLevel level, final LivingEntity hit) {
		if (this.piercing <= 0 || !hit.isBlocking()) {
			return;
		}
		final ItemStack shield = hit.getItemBlockingWith();
		final BlocksAttacks guard = shield == null ? null : shield.get(DataComponents.BLOCKS_ATTACKS);
		if (guard != null) {
			guard.disable(level, hit, Math.min(5.0F, 1.5F * this.piercing), shield);
		}
	}

	/** After a hit lands: Flame sets it burning. */
	public void burn(final LivingEntity hit) {
		if (this.flame) {
			hit.igniteForSeconds(BURNS);
		}
	}
}
