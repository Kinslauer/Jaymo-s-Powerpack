package com.jaymospowers.soulslike;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.Scout;
import com.mojang.datafixers.util.Pair;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

/**
 * The Moonstone Compass (Soulslike Weaponry's Boss Compass): its needle points to the nearest Champion's Graves in the
 * Overworld, and to the nearest Decaying Kingdom in the Nether (Kingdoms' places; the structures in
 * {@code #jaymospowers:moonstone_compass/overworld} and {@code /nether}). The old one looked every two seconds, a whole
 * structure search each time; this one looks when it's used (the needle then holds, as a lodestone compass's does), by
 * {@link Scout}'s prediction so no land is made, and lets the needle spin again in another world.
 */
public class MoonstoneCompass extends Item {
	static final TagKey<Structure> OVERWORLD = TagKey.create(Registries.STRUCTURE, JaymosPowers.id("moonstone_compass/overworld"));
	static final TagKey<Structure> NETHER = TagKey.create(Registries.STRUCTURE, JaymosPowers.id("moonstone_compass/nether"));
	/** How many rings of the structures' spacing are looked through (theirs is 60 chunks), and the wait between looks (ticks). */
	static final int RINGS = 8, COOLDOWN = 60;
	/** The height the Nether's ground is read at (the Decaying Kingdom's fixed start height). */
	static final int NETHER_Y = 33;
	/** How often a held needle is checked against the world it's in (ticks). */
	static final int CHECK_EVERY = 20;

	public MoonstoneCompass(Item.Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) {
			boolean nether = Stacked.in(player, Level.NETHER);
			ResourceKey<Level> realm = nether ? Level.NETHER : Level.OVERWORLD;
			BlockPos found = null;
			if (nether || Stacked.in(player, Level.OVERWORLD)) {
				Optional<HolderSet.Named<Structure>> wanted = server.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(nether ? NETHER : OVERWORLD);
				if (wanted.isPresent()) {
					Pair<BlockPos, Holder<Structure>> pair = Scout.find(server, realm, wanted.get(), player.blockPosition(), RINGS, nether ? NETHER_Y : null);
					found = pair == null ? null : pair.getFirst();
				}
			}
			if (found == null) {
				stack.remove(DataComponents.LODESTONE_TRACKER);
				sp.sendOverlayMessage(Component.translatable("message.jaymospowers.moonstone_compass.none").withStyle(ChatFormatting.GRAY));
			} else {
				stack.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(Optional.of(GlobalPos.of(server.dimension(), found)), false));
				double dx = found.getX() + 0.5 - player.getX(), dz = found.getZ() + 0.5 - player.getZ();
				int away = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
				sp.sendOverlayMessage(Component.translatable("message.jaymospowers.moonstone_compass.found", away).withStyle(ChatFormatting.AQUA));
				server.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.0F);
			}
			player.getCooldowns().addCooldown(stack, COOLDOWN);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
		if (owner.tickCount % CHECK_EVERY != 0) {
			return;
		}
		LodestoneTracker tracker = stack.get(DataComponents.LODESTONE_TRACKER);
		if (tracker != null && tracker.target().isPresent() && tracker.target().get().dimension() != level.dimension()) {
			stack.remove(DataComponents.LODESTONE_TRACKER);
		}
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(Component.translatable("tooltip.jaymospowers.moonstone_compass.hint").withStyle(ChatFormatting.GRAY));
	}
}
