package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.player.skills.AttributePractice;
import com.jaymoskingdoms.player.skills.FeatsTrade;
import com.jaymoskingdoms.player.skills.Presence;
import com.jaymoskingdoms.player.skills.Sparks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03, the captive-escape picks): a captive in a camp's chains talking to their captors, on the hail wheel
 * ({@link Hails}).
 * <ul>
 * <li><b>Beg</b> for water or a bite. How a captor answers is his nature ({@link Temperaments}): the kindhearted come over
 * with water or scraps (a bite only to one hungry, or kept from the fire's food for stealing, which he sneaks them; else
 * "wait for supper"), the greedy want a coin for it, the spiteful and hotheaded laugh or kick dirt at you, and the rest
 * shrug. Each captor hears you once a day; begging the same one again is acting up ({@link CaptiveConduct}, "begged":
 * gagged).</li>
 * <li><b>Bargain</b>: a slack chain for a day, his look turned away at your next try at the stake or the shackle, or an extra
 * meal, for coins you kept, a tip of a rich caravan on the road (true, if one is, or made up), or a ransom your family
 * would pay (made up). The greedy take it, the dutiful and the devout tell (acting up), the spiteful pocket what you give
 * and do nothing, and the rest weigh what it's worth. A lie is a roll on your way with words ({@link Presence}), your
 * nature and theirs; your spark ({@link Sparks}) makes it land, and a lie earns one as lies do elsewhere. Caught in it is
 * acting up. A caravan tip they believe sends some of the band to look ({@link HuntingParties#lookFor}); there's nothing
 * there if you made it up, and the one you told deals with you when they're back as for a blow struck at him. (Andy,
 * 2026-12-03) A ransom they believe goes sour after {@link #RANSOM_SOURS} with nothing paid: the one you told comes for you
 * as for a blow struck at him ("ransom"), and it's a lie he caught you in. Gone from the camp before then, it's forgotten
 * ({@link #RANSOMS}).</li>
 * </ul>
 */
final class CaptorTalk {
	/** Lines of each kind. */
	static final int LINES = 3;
	/** How near (blocks) a captor comes to hand something over, and how long he tries to get there (ticks). */
	static final double HAND_REACH = 2.0;
	static final int HAND_WALK = 300;
	/** A begged bite only to one this hungry (food level) or kept from food. */
	static final int HUNGRY = 14;
	/** What the greedy ask for water or a bite (coins). */
	static final int BEG_PRICE = 1;
	/** Offers: the coins, and what each is worth to a captor weighing it. */
	static final int FEW = 2, MANY = 5, TIP_WORTH = 5, RANSOM_WORTH = 4;
	/** How likely one who weighs it takes it, per point it's worth. */
	static final float WEIGH_PER = 0.15F;
	/** A slack chain: this much longer (blocks) for a day. */
	static final double SLACK = 4.0;
	/** Looking away: kept for a day till your next try, then for this long (ticks) once you're at it. */
	static final long LOOK_KEPT = 24000L, LOOK_TRY = 600L;
	/** How far (blocks) a real caravan may be from the camp for a captive to have heard of it. */
	static final double TIP_RANGE = 640.0;
	/** A lie: its chance before leans, the least and most. */
	static final float LIE_BASE = 0.35F, LIE_LEAST = 0.05F, LIE_MOST = 0.9F;

	private enum Want {
		SLACK, LOOK, MEAL
	}

	private enum Pay {
		FEW, MANY, TIP_TRUE, TIP_FALSE, RANSOM
	}

	/** A captor bringing a captive something: who, to whom, what, since when. */
	private record Bring(Mob captor, UUID player, ItemStack stack, String line, long since) {
	}

	/** A captor paid to look the other way: who, till when, and when the try he's looking away from began (-1: not yet). */
	private static final class Look {
		final UUID captor;
		final long until;
		long started = -1L;

		Look(UUID captor, long until) {
			this.captor = captor;
			this.until = until;
		}
	}

	/** A ransom promised to one captor (his UUID), due by a game time. */
	record Ransom(String captor, long due) {
		static final com.mojang.serialization.Codec<Ransom> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
			com.mojang.serialization.Codec.STRING.fieldOf("captor").forGetter(Ransom::captor),
			com.mojang.serialization.Codec.LONG.fieldOf("due").forGetter(Ransom::due)
		).apply(i, Ransom::new));
	}

	/** On a captive: the ransoms they promised that captors believed, still to sour. Saved, kept through death. */
	static final net.fabricmc.fabric.api.attachment.v1.AttachmentType<List<Ransom>> RANSOMS = net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry.create(
		JaymosKingdoms.id("captive_ransoms"), builder -> builder.persistent(Ransom.CODEC.listOf()).copyOnDeath());
	/** How long a believed ransom holds before he sees none is coming (ticks: three days); how long after that he's still looked for. */
	static final long RANSOM_SOURS = 3L * 24000L, RANSOM_FORGOTTEN = 24000L;
	/** How far (blocks) the one lied to may be to come for them. */
	static final double RANSOM_REACH = 48.0;

	/** Captor → captive → the day they were last begged of. */
	private static final Map<UUID, Map<UUID, Long>> BEGGED = new HashMap<>();
	/** Captive → the captor looking away for them. */
	private static final Map<UUID, Look> LOOKING = new HashMap<>();
	/** Captor → captive → lies they've caught them in. */
	private static final Map<UUID, Map<UUID, Integer>> CAUGHT_LYING = new HashMap<>();
	private static final List<Bring> BRINGING = new ArrayList<>();

	private CaptorTalk() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CaptorTalk::tick);
		// Take the click before a camp guard can open MCA's introductions, gifts and trade.
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (!(player instanceof ServerPlayer sp) || sp.isSpectator() || !(entity instanceof Mob mob)) {
				return InteractionResult.PASS;
			}
			boolean held = holds(sp, mob);
			if (held && !Temperaments.humanoid(mob) && !RaisedPeoples.hailable(mob)) {
				return InteractionResult.PASS;
			}
			if (!held && (!(mob instanceof ScalebaneArcher) || !sp.getMainHandItem().isEmpty() || Captives.bound(mob))) {
				return InteractionResult.PASS;
			}
			if (hand == InteractionHand.MAIN_HAND && !TalkBusy.armed(sp) && !Engaged.with(mob, sp) && !Downed.isDowned(sp)) {
				List<Menus.Choice> choices = new ArrayList<>();
				long[] can = Hails.sayable(sp, mob);
				if (can != null) {
					for (Hails.Act act : Hails.Act.values()) {
						if (act.in(can[0], can[1]) && (held || act == Hails.Act.GREET || act == Hails.Act.DEFUSE)) {
							choices.add(Menus.Choice.of(Component.translatable("hail.jaymoskingdoms.act." + act.key()),
								p -> {
									if (held == holds(p, mob) && !Engaged.with(mob, p)) {
										Hails.fromMenu(p, mob, act);
									}
								}));
						}
					}
				}
				if (!choices.isEmpty()) {
					Menus.ask(sp, mob, words(sp.level(), mob, held ? "guard" : "sellsword"), choices);
				}
			}
			return InteractionResult.SUCCESS;
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			BEGGED.clear();
			LOOKING.clear();
			CAUGHT_LYING.clear();
			BRINGING.clear();
		});
	}

	// ---- what can be said -------------------------------------------------------------------------------------------

	/** A hired bow answers for the camp paying them, never for another camp or after going rogue. */
	static boolean holds(ServerPlayer player, Mob mob) {
		if (!StoryHard.shackled(player) || Captives.bound(mob)) {
			return false;
		}
		int camp = StoryHard.shackleCamp(player);
		return mob instanceof ScalebaneArcher bow ? camp >= 0 && bow.camp() == camp : CaptiveConduct.captor(mob, camp);
	}

	static long[] options(ServerPlayer player, Mob mob) {
		long requests = acts(player, mob);
		long questions = requests == 0 ? 0 : Hails.Act.ASK_RULES.hiBit() | Hails.Act.ASK_GEAR.hiBit();
		return new long[] { requests | (Gags.gagged(player) ? 0 : Hails.Act.HELP.bit()), questions };
	}

	/** What a captive {@code player} can say to {@code mob} as one of those holding them ({@link Hails.Act#bit}s); 0 if not. */
	static long acts(ServerPlayer player, Mob mob) {
		if (!holds(player, mob) || Gags.gagged(player) || mob.isBaby() || CaptiveConduct.doomed(player)) {
			return 0;
		}
		return Hails.Act.BEG_WATER.bit() | Hails.Act.BEG_FOOD.bit() | Hails.Act.BRIBE.bit();
	}

	/** {@code captor} answers {@code act} from his captive {@code player}. */
	static void answer(ServerLevel level, ServerPlayer player, Mob captor, Hails.Act act) {
		if (acts(player, captor) == 0) {
			return;
		}
		captor.getLookControl().setLookAt(player);
		switch (act) {
			case BEG_WATER -> beg(level, player, captor, false);
			case BEG_FOOD -> beg(level, player, captor, true);
			case BRIBE -> bargain(level, player, captor);
			case ASK_RULES, ASK_GEAR -> say(level, captor, player,
				(captor instanceof ScalebaneArcher ? "bow." : "") + act.key(), Speech.WHITE);
			default -> {
			}
		}
	}

	// ---- begging ----------------------------------------------------------------------------------------------------

	private static void beg(ServerLevel level, ServerPlayer player, Mob captor, boolean food) {
		RandomSource random = level.getRandom();
		long day = level.getGameTime() / 24000L;
		Map<UUID, Long> begged = BEGGED.computeIfAbsent(captor.getUUID(), k -> new HashMap<>());
		Long last = begged.put(player.getUUID(), day);
		if (last != null && last == day) {
			// (the same one again today: that's noise, and he deals with it)
			CaptiveConduct.actUpTo(player, "begged", captor);
			return;
		}
		Temperaments.Temperament t = Temperaments.of(captor);
		if (t == Temperaments.Temperament.KINDHEARTED) {
			if (!food) {
				bring(level, player, captor, water(), "beg.kind.water");
			} else if (CaptiveConduct.starved(player)) {
				// kept from the fire's food for stealing: he sneaks them a bite all the same
				bring(level, player, captor, new ItemStack(Items.BREAD), "beg.kind.sneak");
			} else if (player.getFoodData().getFoodLevel() < HUNGRY) {
				bring(level, player, captor, new ItemStack(Items.BREAD), "beg.kind.food");
			} else {
				say(level, captor, player, "beg.kind.supper", Speech.WHITE);
			}
			return;
		}
		if (t == Temperaments.Temperament.GREEDY) {
			if (Money.count(player) >= Money.worth(BEG_PRICE) && Money.charge(player, Money.worth(BEG_PRICE))) {
				bring(level, player, captor, food ? new ItemStack(Items.BREAD) : water(), "beg.greedy.paid");
			} else {
				say(level, captor, player, "beg.greedy.price", Speech.YELLOW);
			}
			return;
		}
		if (t == Temperaments.Temperament.SPITEFUL || t == Temperaments.Temperament.HOTHEADED) {
			say(level, captor, player, "beg.cruel", Speech.RED);
			if (captor.distanceTo(player) <= 4.0F && random.nextBoolean()) {
				// a kick of dirt in their face
				captor.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DIRT.defaultBlockState()), player.getX(), player.getEyeY() - 0.2,
					player.getZ(), 14, 0.2, 0.15, 0.2, 0.05);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GRAVEL_HIT, SoundSource.NEUTRAL, 1.0F, 0.8F);
			} else {
				level.playSound(null, captor.getX(), captor.getY(), captor.getZ(), SoundEvents.PILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.6F, 1.1F);
			}
			return;
		}
		say(level, captor, player, "beg.shrug", Speech.WHITE);
	}

	private static ItemStack water() {
		return PotionContents.createItemStack(Items.POTION, Potions.WATER);
	}

	/** {@code captor} comes over and hands {@code player} {@code stack}, saying one of his {@code line} lines. */
	private static void bring(ServerLevel level, ServerPlayer player, Mob captor, ItemStack stack, String line) {
		BRINGING.removeIf(b -> b.captor() == captor);
		BRINGING.add(new Bring(captor, player.getUUID(), stack, line, level.getGameTime()));
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 100 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.hasAttached(RANSOMS)) {
					sour(player);
				}
			}
		}
		if (BRINGING.isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Iterator<Bring> it = BRINGING.iterator(); it.hasNext();) {
			Bring b = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(b.player());
			Mob captor = b.captor();
			if (player == null || !StoryHard.shackled(player) || !captor.isAlive() || captor.isRemoved() || Downed.isDowned(captor)
				|| captor.level() != player.level() || captor.getTarget() != null || now - b.since() > HAND_WALK) {
				it.remove();
				continue;
			}
			if (captor.distanceTo(player) > HAND_REACH) {
				if ((now - b.since()) % 10L == 0L) {
					captor.getNavigation().moveTo(player, 1.0);
				}
				continue;
			}
			it.remove();
			captor.getNavigation().stop();
			captor.getLookControl().setLookAt(player);
			captor.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			say(player.level(), captor, player, b.line(), Speech.WHITE);
			ItemStack stack = b.stack().copy();
			if (!player.getInventory().add(stack) && !stack.isEmpty()) {
				player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
	}

	/**
	 * (Andy, 2026-12-03) {@code player}'s believed ransoms, looked over: one come due, the captor told it (about, up, and
	 * nobody else at them just now) comes for them angry, and it's a lie he caught them in. Out of the camp's hands, they're
	 * forgotten; a captor not seen for {@link #RANSOM_FORGOTTEN} after it's due (dead, or gone) is too.
	 */
	private static void sour(ServerPlayer player) {
		if (!StoryHard.shackled(player)) {
			player.removeAttached(RANSOMS);
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		List<Ransom> owed = new ArrayList<>(player.getAttachedOrElse(RANSOMS, List.of()));
		boolean changed = false;
		for (Iterator<Ransom> it = owed.iterator(); it.hasNext();) {
			Ransom r = it.next();
			if (now < r.due()) {
				continue;
			}
			net.minecraft.world.entity.Entity found = null;
			try {
				found = level.getEntity(UUID.fromString(r.captor()));
			} catch (IllegalArgumentException e) {
				// (not a UUID: forgotten below)
			}
			if (found instanceof Mob captor && captor.isAlive() && !Downed.isDowned(captor) && captor.distanceTo(player) <= RANSOM_REACH) {
				if (!CaptiveConduct.behaving(player) || !CaptiveConduct.settled(player) || captor.getTarget() != null) {
					continue;
				}
				CAUGHT_LYING.computeIfAbsent(captor.getUUID(), k -> new HashMap<>()).merge(player.getUUID(), 1, Integer::sum);
				say(level, captor, player, "ransom.sour", Speech.RED);
				CaptiveConduct.actUpTo(player, "ransom", captor);
				it.remove();
				changed = true;
			} else if (now - r.due() > RANSOM_FORGOTTEN) {
				it.remove();
				changed = true;
			}
		}
		if (!changed) {
			return;
		}
		if (owed.isEmpty()) {
			player.removeAttached(RANSOMS);
		} else {
			player.setAttached(RANSOMS, List.copyOf(owed));
		}
	}

	// ---- a bargain --------------------------------------------------------------------------------------------------

	/** What he'd want of it, then what's in it for him. */
	private static void bargain(ServerLevel level, ServerPlayer player, Mob captor) {
		List<Menus.Choice> wants = new ArrayList<>();
		for (Want w : Want.values()) {
			wants.add(Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.captor.want." + key(w)), p -> offer(p, captor, w)));
		}
		Menus.ask(player, captor, words(level, captor, "bribe.what"), wants);
	}

	private static void offer(ServerPlayer player, Mob captor, Want want) {
		if (!(player.level() instanceof ServerLevel level) || acts(player, captor) == 0) {
			return;
		}
		long held = Money.count(player);
		boolean caravan = caravanNear(level, player) != null;
		List<Menus.Choice> pays = new ArrayList<>();
		for (Pay pay : Pay.values()) {
			boolean can = switch (pay) {
				case FEW -> held >= Money.worth(FEW);
				case MANY -> held >= Money.worth(MANY);
				case TIP_TRUE -> caravan;
				default -> true;
			};
			pays.add(Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.captor.pay." + key(pay)), can, p -> settle(p, captor, want, pay)));
		}
		Menus.ask(player, captor, words(level, captor, "bribe.price"), pays);
	}

	/** {@code player} offers {@code pay} for {@code want}: told on, caught lying, turned down, pocketed, or done. */
	private static void settle(ServerPlayer player, Mob captor, Want want, Pay pay) {
		if (!(player.level() instanceof ServerLevel level) || acts(player, captor) == 0) {
			return;
		}
		RandomSource random = level.getRandom();
		Temperaments.Temperament t = Temperaments.of(captor);
		Speech.say(level, player, Component.translatable("hail.jaymoskingdoms.you.pay." + key(pay) + "." + random.nextInt(LINES)), Speech.WHITE,
			Hails.SPEECH_RANGE);
		if (t == Temperaments.Temperament.DUTIFUL || t == Temperaments.Temperament.DEVOUT) {
			// he'll have none of it, and the camp hears of it
			say(level, captor, player, "bribe.report", Speech.RED);
			CaptiveConduct.actUpTo(player, "bribed", captor);
			return;
		}
		boolean lie = pay == Pay.TIP_FALSE || pay == Pay.RANSOM;
		if (lie) {
			Karma.malice(player, Karma.LIE, "lie");
			boolean believed = random.nextFloat() < lieChance(player, captor);
			if (!believed && Sparks.rescue(player)) {
				// (a spark spent: the lie lands after all)
				believed = true;
			}
			Sparks.act(player, Sparks.Act.LIED, !believed);
			if (believed) {
				AttributePractice.talked(player);
			}
			if (!believed) {
				CAUGHT_LYING.computeIfAbsent(captor.getUUID(), k -> new HashMap<>()).merge(player.getUUID(), 1, Integer::sum);
				say(level, captor, player, "bribe.liar", Speech.RED);
				CaptiveConduct.actUpTo(player, "lied", captor);
				return;
			}
		}
		int worth = switch (pay) {
			case FEW -> FEW;
			case MANY -> MANY;
			case TIP_TRUE, TIP_FALSE -> TIP_WORTH;
			case RANSOM -> RANSOM_WORTH;
		};
		boolean coins = pay == Pay.FEW || pay == Pay.MANY;
		if (coins && !Money.canPay(player, Money.worth(worth))) {
			return;
		}
		if (t == Temperaments.Temperament.SPITEFUL) {
			// takes what you give, and does nothing for it
			if (coins) {
				Money.charge(player, Money.worth(worth));
			}
			say(level, captor, player, "bribe.pocket", Speech.YELLOW);
			return;
		}
		boolean takes = t == Temperaments.Temperament.GREEDY || random.nextFloat() < Math.min(0.9F, worth * WEIGH_PER);
		if (!takes) {
			say(level, captor, player, "bribe.no", Speech.YELLOW);
			return;
		}
		if (coins) {
			Money.charge(player, Money.worth(worth));
		}
		if (pay == Pay.TIP_TRUE || pay == Pay.TIP_FALSE) {
			// some of the band go to look for it
			BlockPos toward = pay == Pay.TIP_TRUE ? caravanNear(level, player) : null;
			if (toward == null) {
				double a = random.nextDouble() * Math.PI * 2.0;
				toward = player.blockPosition().offset((int)(Math.cos(a) * 100.0), 0, (int)(Math.sin(a) * 100.0));
			}
			HuntingParties.lookFor(level, StoryHard.shackleCamp(player), toward, pay == Pay.TIP_TRUE ? HuntingParties.TIP_TRUE : HuntingParties.TIP_FALSE,
				player.getUUID(), captor.getUUID());
		}
		say(level, captor, player, "bribe.yes", Speech.GOLD);
		if (pay == Pay.RANSOM) {
			// (Andy, 2026-12-03) a ransom nobody will pay: he'll see it soon enough
			List<Ransom> owed = new ArrayList<>(player.getAttachedOrElse(RANSOMS, List.of()));
			owed.add(new Ransom(captor.getStringUUID(), level.getGameTime() + RANSOM_SOURS));
			player.setAttached(RANSOMS, List.copyOf(owed));
		}
		level.playSound(null, captor.getX(), captor.getY(), captor.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.6F, 0.8F);
		long now = level.getGameTime();
		switch (want) {
			case SLACK -> {
				player.setAttached(CaptiveConduct.CUT, new CaptiveConduct.Cut(now + CaptiveConduct.DAY, StoryHard.CHAIN_REACH + SLACK));
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.8F, 1.2F);
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.captor.slack", (int)Math.ceil(StoryHard.CHAIN_REACH + SLACK))
					.withStyle(ChatFormatting.GRAY));
			}
			case LOOK -> {
				LOOKING.put(player.getUUID(), new Look(captor.getUUID(), now + LOOK_KEPT));
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.captor.look", captor.getDisplayName()).withStyle(ChatFormatting.GRAY));
			}
			case MEAL -> bring(level, player, captor, new ItemStack(Items.COOKED_MUTTON, 2), "bribe.meal");
		}
	}

	/** The chance a lie to {@code captor} is believed: your way with words, an actor's tongue, his nature, and lies he's caught you in. */
	static float lieChance(ServerPlayer player, Mob captor) {
		float c = LIE_BASE + Presence.talk(player) + FeatsTrade.actorLie(player);
		Temperaments.Temperament t = Temperaments.of(captor);
		if (t != null) {
			c += switch (t) {
				case SUSPICIOUS -> -0.2F;
				case PROUD, BRAVE -> -0.05F;
				// (riches are what he wants to hear of)
				case GREEDY -> 0.15F;
				case TIMID, KINDHEARTED, CHEERFUL -> 0.1F;
				default -> 0.0F;
			};
		}
		Map<UUID, Integer> caught = CAUGHT_LYING.get(captor.getUUID());
		c -= 0.2F * (caught == null ? 0 : caught.getOrDefault(player.getUUID(), 0));
		return Mth.clamp(c, LIE_LEAST, LIE_MOST);
	}

	/** A caravan on the road within {@link #TIP_RANGE} of the camp holding {@code player}, or null. */
	private static @Nullable BlockPos caravanNear(ServerLevel level, ServerPlayer player) {
		Camps.CampData data = Camps.data(level.getServer(), StoryHard.shackleCamp(player));
		BlockPos from = data != null ? data.center() : player.blockPosition();
		BlockPos best = null;
		for (Caravans.Caravan c : Caravans.all(level.getServer())) {
			if (c.at().closerThan(from, TIP_RANGE) && (best == null || c.at().distSqr(from) < best.distSqr(from))) {
				best = c.at();
			}
		}
		return best;
	}

	// ---- looking away -----------------------------------------------------------------------------------------------

	/**
	 * {@code captor} was paid to look the other way at {@code player}'s next try: he doesn't see it ({@link CaptiveConduct}).
	 * The try is reckoned from the first time he'd have looked, for {@link #LOOK_TRY}; then the deal is spent.
	 */
	static boolean lookingAway(Mob captor, net.minecraft.world.entity.player.Player player) {
		Look look = LOOKING.get(player.getUUID());
		if (look == null || !look.captor.equals(captor.getUUID())) {
			return false;
		}
		long now = captor.level().getGameTime();
		if (now >= look.until || look.started >= 0L && now - look.started > LOOK_TRY) {
			LOOKING.remove(player.getUUID());
			return false;
		}
		if (look.started < 0L) {
			look.started = now;
		}
		return true;
	}

	// ---- helpers ----------------------------------------------------------------------------------------------------

	private static String key(Enum<?> e) {
		return e.name().toLowerCase(java.util.Locale.ROOT);
	}

	private static Component words(ServerLevel level, Mob captor, String kind) {
		return Dialects.trShared(captor, "speech.jaymoskingdoms.captor." + kind + "." + level.getRandom().nextInt(LINES));
	}

	private static void say(ServerLevel level, Mob captor, ServerPlayer player, String kind, int color) {
		Speech.sayTo(level, captor, player, words(level, captor, kind), color);
	}
}
