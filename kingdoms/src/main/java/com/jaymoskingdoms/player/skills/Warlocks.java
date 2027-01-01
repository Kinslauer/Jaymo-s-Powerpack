package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Arcana;
import com.jaymoskingdoms.CastingFocus;
import com.jaymoskingdoms.Demon;
import com.jaymoskingdoms.DemonFire;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.MidnightBargain;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.night.undead.Reaper;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.faith.Patrons;
import com.jaymoskingdoms.player.faith.VowBook;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import org.jspecify.annotations.Nullable;

/**
 * The Warlock: a pact with a demon ({@link Demon}: picked with the class, sealed at midnight, {@link MidnightBargain}) buys their
 * magic in pact slots rather than mana. Every patron god despises it ({@link #despised}): a Warlock is sworn to none of them,
 * their shrines are cold and their offerings refused ({@link Patrons}), and their faithful mind one ({@link Faiths#minds}).
 *
 * <ul>
 * <li><b>Pact magic:</b> the pact seal in hand casts the spell it is turned to ({@link CastingFocus}), each cast spending one of
 * {@link #SLOTS} slots, and hits {@link #POWER} harder than a scroll. The slots come back after a short rest ({@link CatchBreath},
 * {@link Rests}).</li>
 * <li><b>The debt:</b> every {@link #CAST_PER_DEBT} casts, the demon asks something back, due within {@link #DEBT_DAYS} days: an
 * <i>errand</i> (a prayer at any shrine at midnight, where it takes its due through the stone), <i>blood</i> ({@link #BLOOD}
 * health, with the key), <i>coin</i> ({@link #COIN_SILVER} silver, with the key) or a <i>death</i> by their hand. While a debt is
 * open the slots are withheld after {@link #GRACE_CASTS} more casts; if it falls overdue, the demon collects: the slots spent, a
 * curse on the body.</li>
 * <li><b>The terms:</b> each demon forbids a few acts, and the pact binds: they're refused, and done again on purpose the
 * demon collects at once ({@link Vows#PACTS}).</li>
 * <li><b>Fire:</b> the Master of the Abyss alone gives it, hellfire or the blue flame ({@link DemonFire}).</li>
 * </ul>
 */
public final class Warlocks {
	public static Item SEAL;
	/** Slots, how much harder the magic hits (a share of a scroll's). */
	static final int SLOTS = 1;
	static final float POWER = 1.5F;
	/** Casts between debts, the casts allowed while one is open, the days it is due in. */
	public static final int CAST_PER_DEBT = 5, GRACE_CASTS = 3, DEBT_DAYS = 3;
	/** What each debt takes: health, silver, favour. */
	static final float BLOOD = 6.0F;
	static final int COIN_SILVER = 6, FAVOUR_COST = 10;
	/** How long a collection's curse lasts (ticks). */
	static final int CURSE_TICKS = 20 * 60 * 4;
	/** What a demon asks ("favour" was a patron's, and is only ever met in a debt from before the demon pacts). */
	static final String[] KINDS = {"errand", "blood", "coin", "death"};
	/** The hours an errand is paid in (day time: 18000 is midnight), the same as the bargain's. */
	static final long ERRAND_FROM = MidnightBargain.MIDNIGHT_FROM, ERRAND_TO = MidnightBargain.MIDNIGHT_TO;
	/** What the Reaper asks of those whose pact is with it (it has no favour to spend and no shrine): blood, or a death by their hand. */
	static final String[] REAPER_KINDS = {"blood", "death"};

	/** Casts since the last debt (or the open one's), the open debt's kind ("" for none) and the day it is due. */
	public record Pact(int casts, String kind, long due, boolean reneged) {
		static final Pact NONE = new Pact(0, "", -1L);
		static final Codec<Pact> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("casts", 0).forGetter(Pact::casts),
			Codec.STRING.optionalFieldOf("kind", "").forGetter(Pact::kind),
			Codec.LONG.optionalFieldOf("due", -1L).forGetter(Pact::due),
			// (class trees) Renege: the ask was swapped once already
			Codec.BOOL.optionalFieldOf("reneged", false).forGetter(Pact::reneged)
		).apply(i, Pact::new));

		Pact(int casts, String kind, long due) {
			this(casts, kind, due, false);
		}

		public boolean owing() {
			return !kind.isEmpty();
		}
	}

	static final AttachmentType<Pact> PACT = AttachmentRegistry.create(JaymosKingdoms.id("pact"), b -> b.persistent(Pact.CODEC).copyOnDeath());

	private Warlocks() {
	}

	static void register() {
		SEAL = Arcana.item("pact_seal", p -> new CastingFocus(p.stacksTo(1), false));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.accept(SEAL));
		ServerTickEvents.END_SERVER_TICK.register(Warlocks::tick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> server.execute(() -> settle(handler.player)));
		DemonFire.register();
	}

	/** The spell a demon gives their Warlock to begin with besides the arcane one. */
	static String patronSpell(String demon) {
		return Demon.fromPatron(demon).spell;
	}

	/** Whether {@code player} holds a demon's pact (first or second class), and so is despised by every patron god. */
	public static boolean despised(Player player) {
		return Classes.is(player, PlayerClass.WARLOCK);
	}

	/** The demon {@code player}'s pact is with, or null if they're no Warlock. */
	public static @Nullable Demon demon(Player player) {
		String option = Classes.optionOf(player, PlayerClass.WARLOCK);
		return despised(player) ? Demon.fromPatron(option) : null;
	}

	/**
	 * A Warlock's standing with the gods put right: one from before the demon pacts, pacted to a patron, is held to the demon
	 * {@link Demon#fromPatron} names; and a Warlock sworn to a patron is cast off by it.
	 */
	static void settle(ServerPlayer player) {
		if (!despised(player)) {
			return;
		}
		for (AttachmentType<Classes.Chosen> slot : List.of(Classes.CLASS, Classes.SECOND)) {
			Classes.Chosen chosen = player.getAttached(slot);
			if (chosen != null && chosen.cls().equals(PlayerClass.WARLOCK.key()) && !Demon.KEYS.contains(chosen.option())) {
				player.setAttached(slot, new Classes.Chosen(chosen.cls(), Demon.fromPatron(chosen.option()).key, chosen.spells(), chosen.selected()));
			}
		}
		Patron sworn = Patrons.of(player);
		if (sworn != null) {
			Patrons.forsake(player);
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.warlock.forsaken", Patrons.coloured(sworn)).withStyle(net.minecraft.ChatFormatting.DARK_RED));
		}
	}

	/** The pact slots {@code player} has (the second class has a share; the Tome path one more). */
	static int slots(ServerPlayer player) {
		return Classes.scaled(player, PlayerClass.WARLOCK, SLOTS) + Paths.extraSlots(player) + PactArts.slots(player);
	}

	/** A new Warlock: the pact is with the demon they picked, and the patron gods turn from them ({@link #settle}). */
	static void begin(ServerPlayer player, String option) {
		settle(player);
		player.removeAttached(PACT);
		// (the written pact) the book it's kept in
		VowBook.give(player);
	}

	static void unmake(ServerPlayer player) {
		player.removeAttached(PACT);
		VowBook.unmake(player);
	}

	public static Pact pact(ServerPlayer player) {
		return player.getAttachedOrElse(PACT, Pact.NONE);
	}

	/** Whether {@code player} can pay a slot for a cast now. */
	public static boolean afford(ServerPlayer player) {
		if (player.isCreative()) {
			return true;
		}
		Pact pact = pact(player);
		if (Rests.left(player, Rests.PACT, slots(player)) <= 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.warlock.no_slots"));
			return false;
		}
		if (pact.owing() && pact.casts() >= GRACE_CASTS) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.warlock.withheld", debtName(pact.kind())));
			return false;
		}
		return true;
	}

	/** A cast was made: a slot is spent and the patron's account grows. */
	public static void pay(ServerPlayer player, String spell) {
		Rests.spend(player, Rests.PACT, 1, slots(player));
		ClassTrees.give(player, PlayerClass.WARLOCK, ClassTrees.XP_PACT);
		Pact pact = pact(player);
		int casts = pact.casts() + 1;
		if (pact.owing()) {
			player.setAttached(PACT, new Pact(casts, pact.kind(), pact.due(), pact.reneged()));
			return;
		}
		// (class trees) under Usury the next debt comes a fifth sooner
		if (casts < ArcaneExtras.castsPerDebt(player, CAST_PER_DEBT)) {
			player.setAttached(PACT, new Pact(casts, "", -1L));
			return;
		}
		long today = Patrons.today(player.level().getServer());
		String[] kinds = Reaper.pact(player) ? REAPER_KINDS : KINDS;
		String kind = kinds[(int) Math.floorMod(today + player.getRandom().nextInt(kinds.length), kinds.length)];
		int days = Paths.debtDays(player, PactArts.days(player, DEBT_DAYS));
		player.setAttached(PACT, new Pact(0, kind, today + days));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.warlock.debt", debtName(kind), days).withStyle(net.minecraft.ChatFormatting.DARK_PURPLE));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.8F, 0.6F);
	}

	/**
	 * (class trees) Borrowed Time: the blow that would have put {@code player} down goes on the account. An open debt
	 * falls due sooner and eats into the grace; with none open, one is opened now.
	 */
	static void borrowed(ServerPlayer player) {
		Pact pact = pact(player);
		long today = Patrons.today(player.level().getServer());
		if (pact.owing()) {
			player.setAttached(PACT, new Pact(pact.casts() + ArcaneExtras.BORROWED_CASTS, pact.kind(), Math.max(today, pact.due() - ArcaneExtras.BORROWED_DAYS), pact.reneged()));
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.extras.borrowed_more", debtName(pact.kind())).withStyle(net.minecraft.ChatFormatting.DARK_PURPLE));
			return;
		}
		String[] kinds = Reaper.pact(player) ? REAPER_KINDS : KINDS;
		String kind = kinds[(int) Math.floorMod(today + player.getRandom().nextInt(kinds.length), kinds.length)];
		int days = Paths.debtDays(player, PactArts.days(player, DEBT_DAYS));
		player.setAttached(PACT, new Pact(0, kind, today + days));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.extras.borrowed", debtName(kind), days).withStyle(net.minecraft.ChatFormatting.DARK_PURPLE));
	}

	public static Component debtName(String kind) {
		return Component.translatable("message.jaymoskingdoms.warlock.kind." + kind, kind.equals("coin") ? COIN_SILVER : kind.equals("blood") ? (int) BLOOD : FAVOUR_COST);
	}

	/** The class key: settle the debt (favour, blood or coin); with nothing owed, or with sneak held, say how things stand. */
	static void key(ServerPlayer player, boolean sneak) {
		Pact pact = pact(player);
		// (class trees) Renege: sneak and the key while owing opens the menu to pick another ask, once a debt
		if (pact.owing() && sneak) {
			List<String> swaps = PactArts.renege(player, pact, Reaper.pact(player) ? REAPER_KINDS : KINDS);
			if (!swaps.isEmpty() && ServerPlayNetworking.canSend(player, PactArts.Offer.TYPE)) {
				ServerPlayNetworking.send(player, new PactArts.Offer(pact.kind(), swaps));
				return;
			}
		}
		// (class trees) Eldritch Bolt with nothing owed
		if (!pact.owing() && !sneak && PactArts.bolt(player)) {
			return;
		}
		if (!pact.owing() || sneak) {
			long days = pact.owing() ? Math.max(0L, pact.due() - Patrons.today(player.level().getServer())) : 0L;
			player.sendOverlayMessage(pact.owing() ? Component.translatable("message.jaymoskingdoms.warlock.owing", debtName(pact.kind()), days)
				: Component.translatable("message.jaymoskingdoms.warlock.clear", Rests.left(player, Rests.PACT, slots(player))));
			return;
		}
		// (class trees) In Kind: the patron's own offerings settle it
		if (PactArts.inKind(player)) {
			settled(player);
			return;
		}
		boolean paid = switch (pact.kind()) {
			// (a patron's ask from before the demon pacts: there is no favour to take now, so it is let go)
			case "favour" -> true;
			case "blood" -> {
				if (player.getHealth() <= BLOOD + 2.0F && !player.isCreative()) {
					player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.warlock.too_weak"));
					yield false;
				}
				if (!player.isCreative()) {
					player.hurt(player.damageSources().magic(), BLOOD);
				}
				yield true;
			}
			case "coin" -> {
				if (!com.jaymoskingdoms.money.Money.canPay(player, com.jaymoskingdoms.money.Money.worth(COIN_SILVER))) {
					player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.warlock.no_coin"));
					yield false;
				}
				yield com.jaymoskingdoms.money.Money.charge(player, com.jaymoskingdoms.money.Money.worth(COIN_SILVER));
			}
			case "death" -> {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.warlock.death"));
				yield false;
			}
			default -> {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.warlock.errand"));
				yield false;
			}
		};
		if (paid) {
			settled(player);
		}
	}

	/** (class trees) Renege: the ask is swapped for {@code kind}, picked on the menu ({@link PactArts.Pick}); once a debt. */
	static void renege(ServerPlayer player, String kind) {
		Pact pact = pact(player);
		if (!pact.owing() || !PactArts.renege(player, pact, Reaper.pact(player) ? REAPER_KINDS : KINDS).contains(kind)) {
			return;
		}
		player.setAttached(PACT, new Pact(pact.casts(), kind, pact.due(), true));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.warlock.reneged", debtName(kind)).withStyle(net.minecraft.ChatFormatting.DARK_PURPLE));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.6F, 0.8F);
	}

	static void settled(ServerPlayer player) {
		player.setAttached(PACT, Pact.NONE);
		// (class trees) the Hand of the Patron opens at the next rest
		ArcaneExtras.settled(player);
		ClassTrees.give(player, PlayerClass.WARLOCK, ClassTrees.XP_DEBT);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.warlock.settled"));
		if (player.level() instanceof ServerLevel level) {
			Fx.burst(level, player.getX(), player.getY() + 1.0, player.getZ(), 0x8A4FD0, 1.0F, 18, 0.4, 0.7, 0.4);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 0.6F);
		}
	}

	/**
	 * A prayer at any shrine: at midnight, an errand owed is paid, the demon taking its due through the stone. Called from
	 * {@link Shrine}. True if it was.
	 */
	public static boolean prayed(ServerPlayer player, BlockPos pos) {
		if (!despised(player)) {
			return false;
		}
		Pact pact = pact(player);
		long t = Math.floorMod(player.level().getOverworldClockTime(), 24000L);
		if (!pact.owing() || !pact.kind().equals("errand") || t < ERRAND_FROM || t > ERRAND_TO) {
			return false;
		}
		if (player.level() instanceof ServerLevel level) {
			Demon demon = demon(player);
			level.sendParticles(Fx.miasma(0x1A0F24, 1.4F), pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 30, 0.3, 0.6, 0.3, 0.01);
			Fx.sigil(level, Vec3.atBottomCenterOf(pos).add(0.0, 1.05, 0.0), 0.8F, demon == null ? MidnightBargain.COLOR : demon.colour, 40);
			level.playSound(null, pos, SoundEvents.CANDLE_EXTINGUISH, SoundSource.BLOCKS, 1.0F, 0.6F);
		}
		settled(player);
		return true;
	}

	/** {@code player} has killed: a death owed to the Reaper is paid ({@link Reaper}). */
	public static void killed(ServerPlayer player) {
		Pact pact = pact(player);
		if (pact.owing() && pact.kind().equals("death") && Classes.is(player, PlayerClass.WARLOCK)) {
			settled(player);
		}
	}

	/** A short rest: the slots are back (they are, by {@link Rests}); the patron is quiet for a while. */
	static void rested(ServerPlayer player) {
		if (Classes.is(player, PlayerClass.WARLOCK)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.warlock.rested", slots(player)));
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 200 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!Classes.is(player, PlayerClass.WARLOCK) || player.isSpectator()) {
				continue;
			}
			Pact pact = pact(player);
			if (pact.owing() && Patrons.today(server) > pact.due()) {
				collect(player);
			}
		}
	}

	/** The demon collects: the slots spent, a curse on the body (also when a pact's term is broken on purpose, {@link Vows}). */
	public static void collect(ServerPlayer player) {
		player.setAttached(PACT, Pact.NONE);
		Rests.spend(player, Rests.PACT, slots(player), slots(player));
		player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, CURSE_TICKS, 0));
		player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 20 * 20, 0));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.warlock.collected").withStyle(net.minecraft.ChatFormatting.DARK_RED));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 0.8F, 0.5F);
	}
}
