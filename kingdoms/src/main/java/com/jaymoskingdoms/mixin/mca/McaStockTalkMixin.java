package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.StockTalk;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.ai.DialogueType;
import net.conczin.mca.entity.ai.Messenger;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Andy's dialogue review (2026-12-21): every line of MCA's own a villager says is made by {@link Messenger#getTranslatable}.
 * Where the pack has words of its own for the topic ({@link StockTalk}), they say one of those, given the same names.
 */
@Mixin(VillagerEntityMCA.class)
abstract class McaStockTalkMixin implements Messenger {
	@Override
	public MutableComponent getTranslatable(Player target, String phrase, Object... params) {
		MutableComponent stock = Messenger.super.getTranslatable(target, phrase, params);
		if (!(target instanceof ServerPlayer player) || !(stock.getContents() instanceof TranslatableContents words)) {
			return stock;
		}
		VillagerEntityMCA villager = (VillagerEntityMCA) (Object) this;
		List<String> types = new ArrayList<>();
		for (DialogueType type = villager.getDialogueType(player); type != null; type = type.fallback) {
			types.add(type.name().toLowerCase(Locale.ROOT));
		}
		String trade = villager.isBaby() ? null : BuiltInRegistries.VILLAGER_PROFESSION.getKey(villager.getProfession()).getPath();
		String ours = StockTalk.line(player, villager.getRandom(), phrase, types, trade,
			villager.getVillagerBrain().getPersonality().getId().getPath());
		return ours == null ? stock : Component.translatable(ours, words.getArgs());
	}
}
