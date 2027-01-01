package com.jaymoskingdoms.player.faith;

import com.jaymoskingdoms.CoinToss;
import com.jaymoskingdoms.Currency;
import com.jaymoskingdoms.Deeds;
import com.jaymoskingdoms.Karma;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

/**
 * Alms (Andy's pick A10, q69): every patron shrine and temple altar has an offering box. Use a dedicated shrine with
 * coins in hand and the whole stack goes in. Coin given is a little favour (with the shrine's patron, if you're sworn to
 * them) and a little light, more for the generous: up to {@link #LIGHT_MOST} light a day from alms, so a purse can't buy
 * a saint.
 */
public final class Alms {
	/** Worth (emeralds) at which a gift counts as generous, and as great. */
	static final long GENEROUS = 5, GREAT = 20;
	/** The most light alms give a player in a day. */
	static final float LIGHT_MOST = 6.0F;

	/** Light already given today, each player: the day and how much. */
	private record Given(long day, float light) {
	}

	private static final Map<UUID, Given> GIVEN = new HashMap<>();

	private Alms() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> GIVEN.clear());
	}

	/** Whether {@code stack} can go in an offering box: any realm's coin (not emeralds or gold). */
	static boolean coin(ItemStack stack) {
		return CoinToss.isCoin(stack);
	}

	/** (Shrine) {@code player} drops {@code stack} in the box of {@code patron}'s shrine at {@code pos}. */
	static void give(ServerPlayer player, ServerLevel level, BlockPos pos, Patron patron, ItemStack stack) {
		Currency c = Currency.byItem(stack.getItem());
		long milli = c == null ? 0L : stack.getCount() * (long)c.base;
		if (milli <= 0L) {
			return;
		}
		if (!player.isCreative()) {
			stack.setCount(0);
		}
		long worth = milli / 1000L;
		int favour = worth >= GREAT ? Patrons.DEED_GREAT : worth >= GENEROUS ? Patrons.DEED_MID : Patrons.DEED_SMALL;
		Patrons.deed(player, patron, favour, "alms");
		long day = Deeds.today(level.getServer());
		Given was = GIVEN.get(player.getUUID());
		float before = was != null && was.day() == day ? was.light() : 0.0F;
		float light = Math.min(LIGHT_MOST - before, 0.5F + (float)Math.sqrt(milli / 1000.0));
		if (light > 0.0F) {
			Karma.light(player, light, "alms");
			GIVEN.put(player.getUUID(), new Given(day, before + light));
		}
		level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.8F, 1.6F);
		level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.6F, 1.3F);
		level.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, worth >= GENEROUS ? 10 : 4, 0.2, 0.2, 0.2, 0.02);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.alms." + (worth >= GREAT ? "great" : worth >= GENEROUS ? "generous" : "small"),
			Patrons.coloured(patron)));
	}
}
