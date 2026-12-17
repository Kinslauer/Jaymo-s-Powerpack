package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (am-fixer, medieval picks; Armed Mobs' fixer, an idea only) A speakeasy's fixer ({@link Underworld}: one of the den's
 * hands, by the bookie) knows whose palms to grease. Talk to him and he names the realms that think ill of you (or
 * hunt you), up to {@link #SHOWN}, and what he'd want to put it right with each: {@link #BASE} and one more for every
 * {@link #PER_POINTS} of ill will, for up to {@link #MOST} of it mended (and the hunt for you there called off). Once
 * a day for each realm (saved on you, {@link #FIXED}); he can't make a realm love you. (Andy's pick D9) He also has the
 * town's quiet work: the dark halves of paired board work ({@link PairedWork}), and pays for it when it's done. (Andy's
 * pick p5) And a banishment ({@link Banishments}): he gets you pardoned for {@link #PARDON_PRICE}.
 */
final class Fixers {
	static final String TAG = "jaymoskingdoms.fixer";
	/** The price (emeralds' worth): this, and one for every this much ill will he mends; at most this much mended at once. */
	static final int BASE = 5, PER_POINTS = 10, MOST = 150;
	/** He names at most this many realms; a realm's name is mended once in this long (ticks). */
	static final int SHOWN = 4;
	static final long GAP_TICKS = 24000L;
	static final int LINES = 2;
	/** (Andy's pick p5) Getting a banishment lifted (emeralds' worth): a pardon bought from the right clerk, never cheap. */
	static final int PARDON_PRICE = 30;

	/** On a player: realm → when he last mended their name there (game time). Saved. */
	static final AttachmentType<Map<String, Long>> FIXED = AttachmentRegistry.create(JaymosKingdoms.id("fixer_mended"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	private Fixers() {
	}

	private static long last(ServerPlayer p, int realm) {
		return p.getAttachedOrElse(FIXED, Map.of()).getOrDefault(Integer.toString(realm), -GAP_TICKS);
	}

	/** Where he stands, beside the bookie at the back of the room. */
	static Vec3 spot(BlockPos hatch) {
		Vec3 bookie = Speakeasy.bookieSpot(hatch);
		return new Vec3(bookie.x + 1.0, bookie.y, bookie.z);
	}

	/** (Underworld) {@code p} talks to the fixer {@code v}. */
	static void open(ServerLevel level, ServerPlayer p, Villager v) {
		MinecraftServer server = level.getServer();
		Faction here = Theft.lawAt(level, v.blockPosition());
		long now = level.getGameTime();
		List<Faction> ill = new ArrayList<>();
		for (Faction f : Factions.all(server)) {
			if (!f.fallen() && f.type().isRealm() && (Reputation.get(p, f.id()) < Reputation.WELCOME || Theft.wanted(p, f.id()))
				&& now - last(p, f.id()) >= GAP_TICKS) {
				ill.add(f);
			}
		}
		ill.sort(Comparator.comparingInt(f -> Reputation.get(p, f.id())));
		// (Andy's pick p5) realms that banished you for stolen goods: he can get you a pardon
		List<Faction> banished = new ArrayList<>();
		for (Faction f : Factions.all(server)) {
			if (!f.fallen() && Banishments.banished(p, f.id())) {
				banished.add(f);
			}
		}
		v.getLookControl().setLookAt(p, 30.0F, 30.0F);
		// (Andy's pick D9) quiet work done for him is paid for first, and the quiet work going is offered: PairedWork
		Faction den = PairedWork.denOf(level, v);
		Quest done = den == null ? null : PairedWork.ready(p, den);
		if (done != null) {
			Quests.handInAt(level, p, v, den, done);
			return;
		}
		// (Andy's pick b6) his men in the cells: work to get one out (or quiet one) is paid here when it's done, JailQuests
		Quest jailDone = JailQuests.readyAt(p, v);
		if (jailDone != null && den != null) {
			Quests.handInAt(level, p, v, den, jailDone);
			return;
		}
		List<Menus.Choice> jail = new ArrayList<>(den == null ? List.of() : JailQuests.fixerChoices(level, p, v, den));
		// (Andy's pick b5) a cut copy of a jailer's key, for any cells that hold someone
		jail.addAll(Breakouts.keyCopies(level, p, v, here));
		List<String> quiet = den == null ? List.of() : PairedWork.offered(level, den);
		if (ill.isEmpty() && quiet.isEmpty() && banished.isEmpty() && jail.isEmpty()) {
			Speech.tell(level, v, p, Component.translatable("speech.jaymoskingdoms.fixer.none." + level.getRandom().nextInt(LINES)), Speech.WHITE);
			return;
		}
		Component words = Component.translatable(ill.isEmpty() && banished.isEmpty() ? "speech.jaymoskingdoms.fixer.quiet.open" : "speech.jaymoskingdoms.fixer.open."
			+ level.getRandom().nextInt(LINES));
		List<Menus.Choice> choices = new ArrayList<>();
		for (String key : quiet) {
			choices.add(Menus.Choice.of(PairedWork.pitch(key), sp -> PairedWork.take(level, sp, v, den, key)));
		}
		choices.addAll(jail);
		for (Faction f : banished.subList(0, Math.min(SHOWN, banished.size()))) {
			long milli = Money.worth(PARDON_PRICE);
			choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.fixer.unbanish", f.name(), Money.text(here, milli)),
				Money.canPay(p, here, milli), sp -> pardon(level, sp, v, f, here)));
		}
		for (Faction f : ill.subList(0, Math.min(SHOWN, ill.size()))) {
			int mend = mend(p, f);
			long milli = Money.worth(price(mend));
			choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.fixer.mend", f.name(), Money.text(here, milli)),
				Money.canPay(p, here, milli), sp -> fix(level, sp, v, f, here)));
		}
		choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.fixer.leave"), sp -> {
		}));
		Speech.tell(level, v, p, words, Speech.WHITE);
		Menus.ask(p, v, words, choices);
	}

	/** How much of {@code p}'s ill will with {@code f} he'd mend. */
	private static int mend(ServerPlayer p, Faction f) {
		int rep = Reputation.get(p, f.id());
		return Math.max(0, Math.min(MOST, Reputation.WELCOME - rep));
	}

	private static int price(int mend) {
		return BASE + mend / PER_POINTS;
	}

	private static void fix(ServerLevel level, ServerPlayer p, Villager v, Faction f, @Nullable Faction here) {
		int mend = mend(p, f);
		long milli = Money.worth(price(mend));
		long now = level.getGameTime();
		if (now - last(p, f.id()) < GAP_TICKS || !Money.canPay(p, here, milli) || !Money.charge(p, here, milli)) {
			return;
		}
		Map<String, Long> fixed = new HashMap<>(p.getAttachedOrElse(FIXED, Map.of()));
		fixed.values().removeIf(t -> now - t >= GAP_TICKS);
		fixed.put(Integer.toString(f.id()), now);
		p.setAttached(FIXED, Map.copyOf(fixed));
		if (mend > 0) {
			Reputation.change(p, f, mend);
		}
		Theft.clearWanted(p, f.id());
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 1.0F, 0.9F);
		Speech.tell(level, v, p, Component.translatable("speech.jaymoskingdoms.fixer.done." + level.getRandom().nextInt(LINES), f.name()), Speech.GOLD);
	}

	/** (Andy's pick p5) {@code p} pays to have their banishment from {@code f} lifted: a pardon, and the hunt there called off. */
	private static void pardon(ServerLevel level, ServerPlayer p, Villager v, Faction f, @Nullable Faction here) {
		long milli = Money.worth(PARDON_PRICE);
		if (!Banishments.banished(p, f.id()) || !Money.canPay(p, here, milli) || !Money.charge(p, here, milli)) {
			return;
		}
		Banishments.lift(p, f);
		Theft.clearWanted(p, f.id());
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 1.0F, 0.9F);
		Speech.tell(level, v, p, Component.translatable("speech.jaymoskingdoms.fixer.pardoned." + level.getRandom().nextInt(LINES), f.name()), Speech.GOLD);
	}
}
