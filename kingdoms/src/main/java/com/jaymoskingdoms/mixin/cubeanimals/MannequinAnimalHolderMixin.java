package com.jaymoskingdoms.mixin.cubeanimals;

import net.minecraft.world.entity.decoration.Mannequin;
import net.suprk.ufauna.entity.custom.ChameleonHolder;
import net.suprk.ufauna.entity.custom.ToucanHolder;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Cube Animals' {@code PlayerEntityRendererMixin} runs at the end of {@code AvatarRenderer.extractRenderState} and casts
 * every Avatar to {@link ToucanHolder} and {@link ChameleonHolder}, but only {@code Player} implements them. A mannequin
 * (the Mad Tinkerer's decoy, nanite decoys, Practice Dummies, sparring partners, placed vanilla ones) is an Avatar too,
 * so drawing one crashed the client with a ClassCastException. Mannequins (and {@code ClientMannequin}, which extends it)
 * now carry both interfaces and always report no toucan and no chameleon, so the cast holds and nothing extra is drawn.
 */
@Mixin(Mannequin.class)
abstract class MannequinAnimalHolderMixin implements ToucanHolder, ChameleonHolder {
	@Override
	public boolean cubeanimals$hasToucan() {
		return false;
	}

	@Override
	public void cubeanimals$setToucan(boolean hasToucan) {
	}

	@Override
	public String cubeanimals$getToucanName() {
		return "";
	}

	@Override
	public void cubeanimals$setToucanName(String name) {
	}

	@Override
	public void cubeanimals$setCooldown(int cooldown) {
	}

	@Override
	public void cubeanimals$setBabyToucan(boolean baby) {
	}

	@Override
	public boolean cubeanimals$isBabyToucan() {
		return false;
	}

	@Override
	public void cubeanimals$handleJoin() {
	}

	@Override
	public boolean cubeanimals$hasChameleonOnHead() {
		return false;
	}

	@Override
	public void cubeanimals$setChameleonOnHead(boolean onHead) {
	}

	@Override
	public String cubeanimals$getChameleonName() {
		return "";
	}

	@Override
	public void cubeanimals$setChameleonName(String name) {
	}

	@Override
	public void cubeanimals$setChameleonCooldown(int cooldown) {
	}

	@Override
	public boolean cubeanimals$isBabyChameleon() {
		return false;
	}

	@Override
	public void cubeanimals$setBabyChameleon(boolean baby) {
	}

	@Override
	public int cubeanimals$getChameleonVariant() {
		return 0;
	}

	@Override
	public void cubeanimals$setChameleonVariant(int variant) {
	}
}
