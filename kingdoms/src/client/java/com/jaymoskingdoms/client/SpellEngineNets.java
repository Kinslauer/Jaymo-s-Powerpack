package com.jaymoskingdoms.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.spell_engine.api.effect.CustomModelStatusEffect;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.entity.SpellProjectile;
import org.jspecify.annotations.Nullable;

/**
 * Bridges Spell Engine's {@code rogues:throw_net} projectile and {@code rogues:net_trap} effect (Warlord and Ranger's
 * Throw Net ability) into {@link NetRender}. Only loaded when {@code spell_engine} is present.
 */
public final class SpellEngineNets {
	private static final Identifier THROW_NET_ID = Identifier.fromNamespaceAndPath("rogues", "throw_net");
	private static final Identifier NET_TRAP_ID = Identifier.fromNamespaceAndPath("rogues", "net_trap");

	private static @Nullable Holder<MobEffect> netTrap;

	private SpellEngineNets() {
	}

	static void register() {
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> BuiltInRegistries.MOB_EFFECT.get(NET_TRAP_ID).ifPresent(holder -> {
			netTrap = holder;
			// Suppress Rogues' static net_trap box so NetRender draws the animated draped rope net in its place
			CustomModelStatusEffect.register(holder.value(), (tickCount, amplifier, entity, tickDelta, matrices, collector, light) -> {
			});
		}));
	}

	static boolean hasNetTrap(LivingEntity entity) {
		return netTrap != null && entity.hasEffect(netTrap);
	}

	public static boolean isThrowNet(@Nullable SpellProjectile projectile) {
		if (projectile == null) {
			return false;
		}
		Holder<Spell> entry = projectile.getSpellEntry();
		return entry != null && entry.unwrapKey().map(k -> THROW_NET_ID.equals(k.identifier())).orElse(false);
	}
}
