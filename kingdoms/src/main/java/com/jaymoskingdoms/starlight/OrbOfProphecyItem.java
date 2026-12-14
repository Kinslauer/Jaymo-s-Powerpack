package com.jaymoskingdoms.starlight;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * The Orb of Prophecy: used on a finished diamond of chiseled voidstone, it lights a Starlight Portal inside
 * ({@link StarlightPortalBlock#light}). It isn't used up. Crafted from glass and blue starlight crystal shards.
 */
public class OrbOfProphecyItem extends Item {
	public OrbOfProphecyItem(Item.Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Level level = context.getLevel();
		BlockPos pos = context.getClickedPos();
		if (!level.getBlockState(pos).is(Starlight.PORTAL_FRAME)) {
			return InteractionResult.PASS;
		}
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (!StarlightPortalBlock.light(level, pos)) {
			return InteractionResult.PASS;
		}
		level.playSound(null, pos, SoundEvents.PORTAL_TRIGGER, SoundSource.BLOCKS, 1.0F, 1.0F);
		return InteractionResult.SUCCESS;
	}
}
