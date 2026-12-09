package com.jaymoskingdoms.powder;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Mercenaries &amp; Artificers' 'Brick' mine (its sprite, CC0), stuck on the ground or a wall ({@link Explosives}): it goes
 * off when stepped on or at its setter's remote detonator, and craters the ground a little.
 */
public class PowderMine extends PlacedCharge implements ItemSupplier {
	public PowderMine(EntityType<? extends PowderMine> type, Level level) {
		super(type, level);
	}

	@Override
	ItemStack asItem() {
		ItemStack stack = new ItemStack(Explosives.MINE);
		if (this.spell() != null) {
			stack.set(Explosives.SPELL, this.spell());
		}
		return stack;
	}

	@Override
	public ItemStack getItem() {
		return new ItemStack(Explosives.MINE);
	}

	@Override
	void explode() {
		if (!(this.level() instanceof ServerLevel level) || this.isRemoved()) {
			return;
		}
		this.spent();
		Explosives.blast(level, this.position(), this, this.owner() == null ? null : level.getEntity(this.owner()), Explosives.MINE_DAMAGE,
			Explosives.MINE_RADIUS, Explosives.SMALL_CRATER, this.spell());
	}
}
