package com.jaymoskingdoms.primal;

import java.util.Locale;
import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.Potions;

/** What a log snake's bite does; each has one of the three for life, and a bottle held out to it is filled with the same. */
enum SnakeVenom implements StringRepresentable {
	POISON(MobEffects.POISON, Potions.POISON), WEAKNESS(MobEffects.WEAKNESS, Potions.WEAKNESS), SLOWNESS(MobEffects.SLOWNESS, Potions.SLOWNESS);

	static final Codec<SnakeVenom> CODEC = StringRepresentable.fromEnum(SnakeVenom::values);
	/** How long a bite lasts (ticks). */
	static final int LASTS = 200;
	private final Holder<MobEffect> effect;
	final Holder<Potion> bottled;

	SnakeVenom(Holder<MobEffect> effect, Holder<Potion> bottled) {
		this.effect = effect;
		this.bottled = bottled;
	}

	MobEffectInstance bite() {
		return new MobEffectInstance(this.effect, LASTS, 0);
	}

	@Override
	public String getSerializedName() {
		return this.name().toLowerCase(Locale.ROOT);
	}
}
