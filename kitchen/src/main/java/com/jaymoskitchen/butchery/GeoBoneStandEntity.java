package com.jaymoskitchen.butchery;

import com.geckolib.animatable.GeoBlockEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** A bone stand drawn with GeckoLib: made in place of a plain {@link BoneStandEntity} only when GeckoLib is loaded. */
public class GeoBoneStandEntity extends BoneStandEntity implements GeoBlockEntity {
	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

	public GeoBoneStandEntity(BlockPos pos, BlockState state) {
		super(pos, state);
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<GeoBoneStandEntity>("pose", 6, test -> {
			if (test.animatable().kind() == null) {
				return PlayState.STOP;
			}
			return test.setAndContinue(RawAnimation.begin().thenLoop(test.animatable().poseName()));
		}));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}
}
