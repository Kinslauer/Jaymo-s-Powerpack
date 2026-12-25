package com.jaymospowers.power.nanite.gadget;

import com.jaymospowers.power.nanite.Txt;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import com.jaymospowers.power.nanite.seed.SeedPayloads;
import com.jaymospowers.power.nanite.seed.SeedServer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * Medical Nanites: capsules of nanites that fix you from the inside. Swallow one (any time, hungry or not): it clears
 * every harmful effect (poison, wither, hunger, slowness, weakness, nausea, blindness and the rest), heals two hearts at
 * once and two more over the next ten seconds.
 */
public class MedicalNanitesItem extends Item {
	public MedicalNanitesItem(final Properties properties) {
		super(properties);
	}

	/** Effects the capsule leaves be (as their mods would have them, a curse or a wound is no poison): see {@link #kept}. */
	public static final net.minecraft.tags.TagKey<MobEffect> KEEPS = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.MOB_EFFECT,
		net.minecraft.resources.Identifier.fromNamespaceAndPath(com.jaymospowers.power.nanite.NaniteBody.MOD_ID, "medical_keeps"));

	/**
	 * Left alone (Andy's nanite pick H7): the pack's own effects (curses such as the werewolf's, the vampire's, the Hollow
	 * blight and the living nightmare, and our wounds and bleeding) and any other mod's put in {@link #KEEPS}.
	 */
	static boolean kept(final Holder<MobEffect> effect) {
		return effect.is(KEEPS) || effect.unwrapKey().map(key -> key.identifier().getNamespace().startsWith("jaymos")).orElse(false);
	}

	@Override
	public ItemStack finishUsingItem(final ItemStack stack, final Level level, final LivingEntity entity) {
		if (level instanceof ServerLevel server) {
			final List<Holder<MobEffect>> harmful = new ArrayList<>();
			for (MobEffectInstance effect : entity.getActiveEffects()) {
				if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL && !kept(effect.getEffect())) {
					harmful.add(effect.getEffect());
				}
			}
			harmful.forEach(entity::removeEffect);
			entity.heal(4.0F);
			if (entity instanceof net.minecraft.server.level.ServerPlayer player) {
				com.jaymospowers.power.nanite.server.ChillServer.warm(player, "Medical Nanites"); // (a chilled body warms up)
			}
			entity.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 0));
			server.playSound(null, entity.getX(), entity.getY() + 1.0, entity.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.8F);
			server.playSound(null, entity.getX(), entity.getY() + 1.0, entity.getZ(), com.jaymospowers.power.nanite.NanoSounds.ABSORB, SoundSource.PLAYERS, 0.4F, 1.7F);
			SeedServer.effect(server, entity.blockPosition(), SeedPayloads.Effect.HEALED, entity.getId());
		}
		return super.finishUsingItem(stack, level, entity);
	}

	@Override
	public void appendHoverText(final ItemStack stack, final Item.TooltipContext context, final TooltipDisplay display, final Consumer<Component> builder,
		final TooltipFlag flag) {
		builder.accept(Txt.t("medical_nanites_item.swallow_one_it_clears_poison", "Swallow one: it clears poison, wither and").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("medical_nanites_item.every_other_harmful_effect_and", "every other harmful effect, and heals you").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("medical_nanites_item.2_hearts_at_once_2", "(2 hearts at once, 2 more over 10 seconds).").withStyle(ChatFormatting.GRAY));
	}
}
