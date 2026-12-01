package com.jaymoskingdoms.creatures;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * A rock a troll ({@link Troll}) pried out of the ground and threw: the very block it took, so the hole it left is the cost of
 * the throw and nothing is made from nothing. It is drawn as that block. Whoever it hits is hurt and flung, and where it lands it
 * breaks into the block's item (a rock thrown is a rock to pick up again).
 */
public class TrollRock extends ThrowableItemProjectile {
	// ---- tuning ----
	/** Its harm (half hearts) and how hard it throws what it hits. */
	static final float DAMAGE = 9.0F;
	static final double KNOCK = 0.9;

	private ItemStack kept = ItemStack.EMPTY;

	public TrollRock(EntityType<? extends TrollRock> type, Level level) {
		super(type, level);
	}

	TrollRock(Level level, LivingEntity thrower, BlockState block) {
		super(Trolls.TROLL_ROCK, thrower, level, stackOf(block));
		this.kept = stackOf(block);
	}

	/** One of the block's item, or a plain stone's if it has none. */
	private static ItemStack stackOf(BlockState block) {
		Item item = block.getBlock().asItem();
		return new ItemStack(item == Items.AIR ? Items.COBBLESTONE : item);
	}

	@Override
	protected Item getDefaultItem() {
		return Items.COBBLESTONE;
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		super.onHitEntity(hit);
		Entity target = hit.getEntity();
		if (this.level() instanceof ServerLevel level && !(target instanceof Troll)) {
			Entity owner = this.getOwner();
			boolean hurt = target.hurtServer(level, owner instanceof LivingEntity living ? this.damageSources().mobProjectile(this, living)
				: this.damageSources().thrown(this, owner), DAMAGE);
			if (hurt && target instanceof LivingEntity struck) {
				struck.push(this.getDeltaMovement().x * KNOCK, 0.2, this.getDeltaMovement().z * KNOCK);
			}
		}
	}

	@Override
	protected void onHit(HitResult hit) {
		super.onHit(hit);
		if (this.level() instanceof ServerLevel level) {
			ItemStack stack = this.kept.isEmpty() ? new ItemStack(Items.COBBLESTONE) : this.kept.copy();
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Block.byItem(stack.getItem()).defaultBlockState()),
				this.getX(), this.getY(), this.getZ(), 16, 0.2, 0.2, 0.2, 0.1);
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.STONE_BREAK, SoundSource.HOSTILE, 1.2F, 0.7F);
			level.addFreshEntity(new ItemEntity(level, this.getX(), this.getY(), this.getZ(), stack));
			this.discard();
		}
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		if (!this.kept.isEmpty()) {
			output.store("Kept", ItemStack.CODEC, this.kept);
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.kept = input.read("Kept", ItemStack.CODEC).orElse(ItemStack.EMPTY);
	}
}
