package com.jaymospowers.baubles;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * The shut eye (Andy's pick, 2026-12-29: "A charm that shuts your mind"): a closed silver eyelid worn in the charm slot.
 * While it is on, nobody can get into the wearer's head: Cortex ({@code xenoform.minds.CortexMind}) can neither read them
 * nor fill their eyes with visions, and Jaymo's Kingdoms asks {@link #closed} before its seeing spells and its charms and
 * songs. It keeps the wearer's own mind shut and nothing else: a shove, a lift or a bolt from the same caster still lands.
 * Taking it off is how you let somebody in.
 */
public final class MindWard extends BaubleItem {
	static final int COLOR = 0xC9D3E6;

	public static Item CHARM;

	private MindWard(Properties properties) {
		super(properties, Baubles.Kind.CHARM, List.of());
	}

	static void init() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("shut_eye"));
		CHARM = Baubles.add(Registry.register(BuiltInRegistries.ITEM, key, new MindWard(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.UNCOMMON))));
	}

	/** Whether {@code who}'s mind is shut to everybody else's (server). */
	public static boolean closed(LivingEntity who) {
		return who instanceof Player player && Baubles.wears(player, CHARM);
	}

	/** Somebody tried {@code who}'s mind and found it shut: a glint at the brow and a small click, for both of them to notice. */
	public static void refused(ServerLevel level, LivingEntity who) {
		level.sendParticles(MagicFx.rune(COLOR, 0.8F), who.getX(), who.getEyeY() + 0.3, who.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, who.getX(), who.getEyeY(), who.getZ(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.7F, 0.7F);
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(Component.translatable("tooltip.jaymospowers.shut_eye").withStyle(ChatFormatting.GOLD));
		super.appendHoverText(stack, context, display, builder, flag);
	}
}
