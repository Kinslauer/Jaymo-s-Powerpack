package com.jaymoskitchen.brewing;

import com.jaymoskitchen.JaymosKitchen;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * Wine courage (k7, C5; Mythos and Mortals' idea, our own code): a cup of wine before a fight steadies the nerve. Drinking
 * any wine (grape, berry or black) gives {@link #WINE_TICKS} of boldness: while it lasts, nothing can frighten you (Kingdoms'
 * {@code Fear} looks for it by its id, {@code jaymoskitchen:boldness}, and lets a fright already on you go). It does
 * nothing else: the drunkenness the wine brings ({@link Drunk}) comes with it as before.
 */
public final class Boldness extends MobEffect {
	/** How long a drink of wine's boldness lasts (ticks): a minute, enough for one fight. */
	public static final int WINE_TICKS = 1200;

	public static Holder<MobEffect> BOLDNESS;

	private Boldness() {
		super(MobEffectCategory.BENEFICIAL, 0xB0303C);
	}

	static void register() {
		BOLDNESS = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, ResourceKey.create(Registries.MOB_EFFECT, JaymosKitchen.id("boldness")),
			new Boldness());
	}

	/** Whether a drink is wine, which gives boldness. */
	static boolean wine(Brew brew) {
		return brew == Brew.GRAPE_WINE || brew == Brew.BERRY_WINE || brew == Brew.BLACK_WINE;
	}
}
