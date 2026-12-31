package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;

/**
 * The expelled alchemist's journal (Hunter's Road, T-F1): a book that teaches the craft <b>page by page</b>. Read it and the next
 * page teaches one formula of the hunter's alchemy ({@link HunterLink#DRAUGHTS}, in that order, passing any you already have); then it
 * will not turn another until a day has gone, however eager you are. Read through, it has nothing more. Only the paper and its
 * pages' reading are here; the formulas themselves are Jaymo's Powers'.
 */
public final class AlchemistJournal extends Item {
	/** Ticks between two pages (a day), and the sound a page makes. */
	static final long PAGE_TICKS = 24000L;
	static final int SPARKS = 0xE8D9A0;

	public static Item ITEM;

	/** On a player: how many pages they have turned, and when they turned the last. Saved, kept through death. */
	static final AttachmentType<Integer> PAGES = AttachmentRegistry.create(JaymosKingdoms.id("journal_pages"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());
	static final AttachmentType<Long> LAST = AttachmentRegistry.create(JaymosKingdoms.id("journal_read_at"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	private AlchemistJournal(Properties properties) {
		super(properties);
	}

	public static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("alchemist_journal"));
		ITEM = Registry.register(BuiltInRegistries.ITEM, key, new AlchemistJournal(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.UNCOMMON)));
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer sp && level instanceof ServerLevel server) {
			read(server, sp);
		}
		return InteractionResult.SUCCESS;
	}

	/** Turns the next page if a day has gone since the last: it teaches the next formula {@code player} does not have. */
	static void read(ServerLevel level, ServerPlayer player) {
		long now = level.getGameTime();
		int page = player.getAttachedOrElse(PAGES, 0);
		while (page < HunterLink.DRAUGHTS.size() && HunterLink.knows(player, HunterLink.formulaId(HunterLink.DRAUGHTS.get(page)))) {
			page++;
		}
		if (page >= HunterLink.DRAUGHTS.size()) {
			player.setAttached(PAGES, page);
			level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.5F, 0.6F);
			return;
		}
		Long last = player.getAttached(LAST);
		if (last != null && now - last < PAGE_TICKS && now >= last) {
			// (the page will not turn yet: the sound of one that sticks)
			level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PUT, SoundSource.PLAYERS, 0.6F, 0.8F);
			return;
		}
		HunterLink.learnFormula(player, HunterLink.DRAUGHTS.get(page));
		player.setAttached(PAGES, page + 1);
		player.setAttached(LAST, now);
		level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.9F, 0.9F);
		Fx.burst(level, player.getX(), player.getEyeY(), player.getZ(), SPARKS, 0.8F, 8, 0.3, 0.3, 0.3);
	}
}
