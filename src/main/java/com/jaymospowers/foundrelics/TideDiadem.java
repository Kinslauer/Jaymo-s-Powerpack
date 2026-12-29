package com.jaymospowers.foundrelics;

import com.jaymospowers.baubles.BaubleItem;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Mending;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * The tide-caller's diadem, from the drowned ruins: a head bauble, bonded like any strong one. It needs no key. When a
 * friend within {@link #REACH} blocks is badly hurt, a tide goes out from its wearer and mends them, every other friend in
 * reach and the wearer; more if the wearer stands in rain or water. Then it is a long while filling again. Whoever isn't on
 * the wearer's side gets nothing from it.
 */
public final class TideDiadem extends BaubleItem {
	/** How far the tide goes (blocks), and the share of their health a friend must be under for it to come. */
	static final double REACH = 8.0;
	static final float HURT = 0.6F;
	/** What it mends each of them, dry, and from rain or water. */
	static final float DRY = 5.0F, WET = 10.0F;
	/** The wait after a tide, and how often it looks round (ticks). */
	static final int WAIT = 20 * 60, LOOK_EVERY = 20;
	static final int COLOR = 0x4FD4C4;

	TideDiadem(Properties properties) {
		super(properties, Baubles.Kind.HEAD, List.of());
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if ((server.getTickCount() + player.getId()) % LOOK_EVERY == 0) {
					look(player);
				}
			}
		});
	}

	/** Sends the tide out if {@code wearer} has the diadem on, ready, and a friend near who needs it. Whether it went. */
	static boolean look(ServerPlayer wearer) {
		if (!wearer.isAlive() || wearer.isSpectator() || Downed.isDowned(wearer) || !Baubles.wears(wearer, FoundRelics.TIDE_DIADEM)
			|| FoundRelics.left(wearer, FoundRelics.TIDE_DIADEM) > 0) {
			return false;
		}
		ServerLevel level = wearer.level();
		List<LivingEntity> friends = level.getEntitiesOfClass(LivingEntity.class, wearer.getBoundingBox().inflate(REACH),
			body -> body != wearer && body.isAlive() && !body.isSpectator() && !Downed.isDowned(body) && body.distanceToSqr(wearer) <= REACH * REACH
				&& body.getHealth() < body.getMaxHealth() && FoundRelics.friend(wearer, body));
		if (friends.stream().noneMatch(body -> body.getHealth() < body.getMaxHealth() * HURT)) {
			return false;
		}
		float amount = wearer.isInWaterOrRain() ? WET : DRY;
		boolean mended = false;
		for (LivingEntity friend : friends) {
			mended |= mend(level, friend, amount);
		}
		if (!mended) {
			// (broken or festering past what mending reaches: the tide waits for somebody it can help)
			return false;
		}
		mend(level, wearer, amount);
		MagicFx.ring(level, wearer.position().add(0.0, 0.1, 0.0), (float)REACH, COLOR);
		level.playSound(null, wearer.getX(), wearer.getY(), wearer.getZ(), SoundEvents.CONDUIT_ACTIVATE, SoundSource.PLAYERS, 0.8F, 1.3F);
		FoundRelics.spend(wearer, FoundRelics.TIDE_DIADEM, WAIT);
		return true;
	}

	private static boolean mend(ServerLevel level, LivingEntity body, float amount) {
		float before = body.getHealth();
		// the hurt parts first; those give back few hearts for what they take, so the hearts get whatever is still short
		boolean took = Mending.mend(body, amount) > 0.0F;
		float left = amount - (body.getHealth() - before);
		if (left > 0.0F) {
			body.heal(left);
		}
		if (!took && body.getHealth() <= before) {
			return false;
		}
		level.sendParticles(MagicFx.mote(COLOR, 0.8F), body.getX(), body.getY(0.6), body.getZ(), 8, 0.3, 0.4, 0.3, 0.02);
		return true;
	}

	@Override
	public boolean found() {
		return true;
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		if (!Bonds.hiddenInTooltip(stack)) {
			builder.accept(Component.translatable("tooltip.jaymospowers.tide_callers_diadem").withStyle(ChatFormatting.GOLD));
		}
		super.appendHoverText(stack, context, display, builder, flag);
	}
}
