package com.jaymoskingdoms.stars;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.jaymoskingdoms.bosses.StagedBoss;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import org.jspecify.annotations.Nullable;

/**
 * A dormant star core, the Sun Herald's drop ({@link SunHerald}): carried under the open night sky (night by the clock, the
 * sky over its bearer's head) it gathers starlight, and after a minute of it wakes as a {@link Stars#STAR_CORE star core},
 * one at a time. Celestial Ascent charged it on its Sky Altar at night (by lonitys, GNU GPL v3; see
 * {@code licenses/celestialascent/NOTICE}); here the bearer's own night sky does it.
 */
public class DormantStarCoreItem extends Item {
	/** Seconds of open night sky one core needs. */
	public static final int CHARGE_SECONDS = 60;

	public DormantStarCoreItem(Item.Properties properties) {
		super(properties);
	}

	/** Whether {@code e} stands under the open night sky. */
	static boolean underNightSky(Entity e) {
		return Vampires.night(e.level().getOverworldClockTime()) && e.level().canSeeSky(e.blockPosition().above());
	}

	@Override
	public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, @Nullable EquipmentSlot slot) {
		if (!(entity instanceof Player player) || level.getGameTime() % 20 != 0 || !underNightSky(player)) {
			return;
		}
		int charge = stack.getOrDefault(Stars.STAR_CHARGE, 0) + 1;
		if (charge < CHARGE_SECONDS) {
			stack.set(Stars.STAR_CHARGE, charge);
			if (charge % 10 == 0) {
				level.sendParticles(Fx.spark(SunHerald.COLOR, 0.8F), player.getX(), player.getY() + 1.2, player.getZ(), 6, 0.3, 0.4, 0.3, 0.02);
			}
			return;
		}
		stack.remove(Stars.STAR_CHARGE);
		stack.shrink(1);
		ItemStack woken = new ItemStack(Stars.STAR_CORE);
		if (!player.getInventory().add(woken) && player instanceof ServerPlayer sp) {
			StagedBoss.giveOwned(level, sp, woken);
		}
		Fx.blast(level, player.position().add(0, 1.2, 0), 1.2F, SunHerald.COLOR);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.6F);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
		int charge = stack.getOrDefault(Stars.STAR_CHARGE, 0);
		lines.accept(Component.translatable("item.jaymoskingdoms.dormant_star_core.charge", charge * 100 / CHARGE_SECONDS)
			.withStyle(ChatFormatting.GRAY));
	}
}
