package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.night.vampires.Accusations;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

/**
 * Private papers (Andy's pick B4, after Fable's crumbs). About half the chests in folk's homes hold one to three papers,
 * written from the owner's real life the first time anyone opens it: a diary of who they can't abide
 * ({@link Neighbours#regard}), a letter never sent to the one they love (and they may be married to someone else), an IOU,
 * a crook's tally of what they took ({@link Crooks#isCrook}), a will that cuts out their own. Reading one in the chest is
 * rummaging, a crime if you're seen; taking it is theft (both {@link Theft}'s, as with anything in a home's chest). What
 * you read goes in your journal ({@link Crumbs#SECRETS}).
 *
 * <p>What a paper is good for ({@link Hails.Act#HAND_OVER} or MCA's Gift, and {@link Hails.Act#KNOW_ABOUT}):
 * <ul>
 * <li><b>Hand it back</b> to its owner: relief, hearts, a little light.</li>
 * <li><b>Matchmake</b>: an unsent love letter, given to the one it was written to, brings the two together.</li>
 * <li><b>Accuse at the priest</b>: a crook's tally, shown to a priest, has the crook found out (their bounty posted).</li>
 * <li><b>Blackmail</b>: "I know about..." with the paper in hand, to its owner. That's malice. By their temper they
 * pay you each week, beg you for it, or turn on you in front of everyone.</li>
 * </ul>
 */
public final class PrivatePapers {
	/** The kinds of private paper. */
	static final String DIARY = "diary", LOVE = "love", IOU = "iou", CROOK = "crook", WILL = "will";
	/** A home's chest holds papers this often, one to this many. */
	static final float CHANCE = 0.5F;
	static final int MOST = 3;
	/** The owner's bed is this near the chest (blocks); folk this near are looked over for the owner and the people in their life. */
	static final int BED_NEAR = 7;
	static final double FOLK_NEAR = 64.0;
	/** Who counts as a feud, a love (neighbours' regard, -100..100); old enough to write a will (a share of their life). */
	static final int FEUD = -25, LOVE_AT = 45;
	static final float OLD_SHARE = 0.6F;
	/** An IOU's coins; a blackmail's first payment and weekly one (coins); a week (days). */
	static final int OWED_LEAST = 4, OWED_MOST = 30, PAY_LEAST = 5, PAY_MOST = 12, WEEK = 7;
	/** Malice for the threat, for each payment taken, for keeping a begged-for paper; light and hearts for a paper given back. */
	static final float MALICE_THREAT = 4.0F, MALICE_PAY = 1.0F, MALICE_KEPT = 2.0F, LIGHT_BACK = 1.0F, LIGHT_ACCUSE = 3.0F;
	static final int BACK_HEARTS = 3, MATCH_HEARTS = 4, TURN_HEARTS = 10, TURN_REP = 6, MATCH_REGARD = 30;
	static final float TURN_TENSION = 4.0F;
	/** A blackmail victim pays when the blackmailer is this near (blocks). */
	static final double PAY_NEAR = 12.0;
	static final int LINES = 3, DIARY_LINES = 4;

	/** On a chest's block entity: its papers have been rolled. Saved. */
	static final AttachmentType<Boolean> ROLLED = AttachmentRegistry.create(JaymosKingdoms.id("papers_rolled"),
		builder -> builder.persistent(Codec.BOOL));

	/** A blackmail: who pays, how much, the next day they owe. */
	record Payment(String player, int coins, long next) {
		static final Codec<Payment> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("player").forGetter(Payment::player),
			Codec.INT.fieldOf("coins").forGetter(Payment::coins),
			Codec.LONG.fieldOf("next").forGetter(Payment::next)).apply(i, Payment::new));
	}

	/** On a villager: the blackmails they pay. Saved. */
	static final AttachmentType<List<Payment>> PAYS = AttachmentRegistry.create(JaymosKingdoms.id("papers_blackmail"),
		builder -> builder.persistent(Payment.CODEC.listOf()));

	/** Crooks a priest has been shown a tally of, not about just then: found out when next they're about. Not kept. */
	private static final Map<UUID, Integer> FOUND_OUT = new HashMap<>();

	private PrivatePapers() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("papers attachments: {} {}", ROLLED, PAYS);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!FOUND_OUT.isEmpty() && entity instanceof Villager v) {
				Integer f = FOUND_OUT.remove(v.getUUID());
				if (f != null) {
					Crooks.foundOut(level, v, f);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> FOUND_OUT.clear());
	}

	// ---- written ---------------------------------------------------------------------------------------------------------

	/** The look of a paper of {@code kind} (the scrap item's model). */
	static String look(String kind) {
		return kind.equals(LOVE) ? "love" : kind.equals(IOU) || kind.equals(CROOK) ? "tally" : "paper";
	}

	static Component title(CompoundTag d) {
		// (Andy's pick D10) a letter taken out of the post is called what it is
		String posted = d.getBooleanOr("posted", false) ? ".posted" : "";
		return Component.translatable("item.jaymoskingdoms.scrap." + Scraps.kind(d) + posted, d.getStringOr("aboutName", ""));
	}

	static List<Component> text(CompoundTag d) {
		String about = d.getStringOr("aboutName", ""), other = d.getStringOr("otherName", "");
		List<Component> out = new ArrayList<>();
		switch (Scraps.kind(d)) {
			case DIARY -> out.add(other.isEmpty() ? Component.translatable("paper.jaymoskingdoms.diary.plain." + d.getIntOr("line", 0))
				: Component.translatable("paper.jaymoskingdoms.diary.feud." + d.getIntOr("line", 0), other));
			case LOVE -> {
				out.add(Component.translatable("paper.jaymoskingdoms.love.to", other));
				out.add(Component.translatable("paper.jaymoskingdoms.love.line." + d.getIntOr("line", 0) % LINES, other));
				out.add(Component.translatable(d.getBooleanOr("posted", false) ? "paper.jaymoskingdoms.love.posted" : "paper.jaymoskingdoms.love.unsent", about));
			}
			case IOU -> out.add(Component.translatable("paper.jaymoskingdoms.iou.text", about, other, d.getIntOr("coins", OWED_LEAST)));
			case CROOK -> {
				if (d.getBooleanOr("posted", false)) {
					// (Andy's pick D10) a crook's letter to their fence, taken out of the post
					out.add(Component.translatable("paper.jaymoskingdoms.deal.to", Component.translatable("paper.jaymoskingdoms.deal.fence." + d.getIntOr("fence", 0)),
						d.getStringOr("toTown", "")));
					out.add(Component.translatable("paper.jaymoskingdoms.deal.line." + d.getIntOr("line", 0) % LINES));
					out.add(Component.translatable("paper.jaymoskingdoms.deal.signed", about));
				} else {
					out.add(Component.translatable("paper.jaymoskingdoms.crook.from", other));
					out.add(Component.translatable("paper.jaymoskingdoms.crook.line." + d.getIntOr("line", 0) % LINES));
				}
			}
			default -> {
				out.add(Component.translatable("paper.jaymoskingdoms.will.to", about, other));
				String kin = d.getStringOr("kinName", "");
				if (!kin.isEmpty()) {
					out.add(Component.translatable("paper.jaymoskingdoms.will.not", kin));
				}
			}
		}
		return out;
	}

	/** What a paper tells you, as it goes in your journal. */
	static void learn(ServerPlayer player, CompoundTag d) {
		String kind = Scraps.kind(d), about = d.getStringOr("aboutName", ""), other = d.getStringOr("otherName", "");
		String partner = d.getStringOr("partnerName", ""), kin = d.getStringOr("kinName", "");
		Component secret = switch (kind) {
			case DIARY -> other.isEmpty() ? null : Component.translatable("journal.jaymoskingdoms.crumbs.secret.feud", about, other);
			case LOVE -> partner.isEmpty() ? Component.translatable("journal.jaymoskingdoms.crumbs.secret.love", about, other)
				: Component.translatable("journal.jaymoskingdoms.crumbs.secret.affair", about, other, partner);
			case IOU -> Component.translatable("journal.jaymoskingdoms.crumbs.secret.iou", about, other, d.getIntOr("coins", 0));
			case CROOK -> d.getBooleanOr("posted", false) ? Component.translatable("journal.jaymoskingdoms.crumbs.secret.deal", about, d.getStringOr("toTown", ""))
				: Component.translatable("journal.jaymoskingdoms.crumbs.secret.crook", about, other);
			default -> kin.isEmpty() ? Component.translatable("journal.jaymoskingdoms.crumbs.secret.will", about, other)
				: Component.translatable("journal.jaymoskingdoms.crumbs.secret.will_cut", about, other, kin);
		};
		if (secret == null) {
			// (a plain diary: what you learn is only of them)
			Crumbs.person(player, d.getStringOr("about", ""), about, Component.translatable("journal.jaymoskingdoms.crumbs.diary", about));
			return;
		}
		Crumbs.note(player, Crumbs.SECRETS, "paper:" + d.getStringOr("id", ""), title(d), secret, null);
		Crumbs.person(player, d.getStringOr("about", ""), about, secret);
	}

	// ---- in a home's chest -------------------------------------------------------------------------------------------------

	/**
	 * From {@link Theft}, as {@code player} opens the container at {@code pos}: a home's chest is given its papers the
	 * first time anyone opens it (when its owner is about to be known), and whatever papers lie in it are read.
	 */
	static void opened(ServerPlayer player, ServerLevel level, BlockPos pos) {
		if (Scraps.SCRAP == null || level != Factions.level(level.getServer())) {
			return;
		}
		BlockEntity be = level.getBlockEntity(pos);
		if (!(be instanceof Container c)) {
			return;
		}
		if (!be.getAttachedOrElse(ROLLED, false) && Theft.lawAt(level, pos) != null && Factions.storageOwner(level.getServer(), pos) == null
			&& StolenGoods.homeChest(level, pos) && !Placed.byPlayer(player, level, pos, level.getBlockState(pos))) {
			Villager owner = owner(level, pos);
			if (owner != null) {
				be.setAttached(ROLLED, true);
				be.setChanged();
				if (level.getRandom().nextFloat() < CHANCE) {
					fill(level, c, owner);
				}
			}
		}
		for (int i = 0; i < c.getContainerSize(); i++) {
			ItemStack s = c.getItem(i);
			if (s.is(Scraps.SCRAP)) {
				Scraps.learn(player, s);
			}
		}
	}

	/** Whose chest it is: a grown villager of MCA's whose bed is beside it. */
	private static @Nullable Villager owner(ServerLevel level, BlockPos pos) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(pos).inflate(FOLK_NEAR),
			v -> v.isAlive() && !v.isBaby() && McaCompat.isMca(v))) {
			GlobalPos home = McaCompat.home(v).orElse(null);
			if (home != null && home.dimension() == level.dimension() && home.pos().closerThan(pos, BED_NEAR)) {
				return v;
			}
		}
		return null;
	}

	/** One to three papers from {@code owner}'s life go into {@code chest}'s empty slots. */
	private static void fill(ServerLevel level, Container chest, Villager owner) {
		RandomSource random = level.getRandom();
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, owner.getBoundingBox().inflate(FOLK_NEAR),
			v -> v != owner && v.isAlive() && !v.isBaby() && McaCompat.isMca(v));
		List<CompoundTag> papers = new ArrayList<>();
		// a diary: who they can't abide, or only their days
		Villager foe = null;
		int worst = FEUD;
		Villager love = null;
		int best = LOVE_AT;
		for (Villager v : folk) {
			int r = Neighbours.regard(owner, v);
			int kin = McaCompat.kin(owner, v);
			if (r <= worst) {
				worst = r;
				foe = v;
			}
			if (r >= best && kin == McaCompat.STRANGERS) {
				best = r;
				love = v;
			}
		}
		CompoundTag diary = base(owner, foe);
		diary.putInt("line", random.nextInt(DIARY_LINES));
		papers.add(withKind(diary, DIARY));
		// a letter never sent to one they love (married or not)
		if (love != null) {
			CompoundTag d = withKind(base(owner, love), LOVE);
			for (String[] k : McaCompat.family(owner)) {
				if (k[2].startsWith("spouse")) {
					d.putString("partner", k[0]);
					d.putString("partnerName", k[1]);
				}
			}
			d.putInt("line", random.nextInt(LINES));
			papers.add(d);
		}
		// what they owe a neighbour
		List<Villager> strangers = new ArrayList<>();
		for (Villager v : folk) {
			if (McaCompat.kin(owner, v) == McaCompat.STRANGERS) {
				strangers.add(v);
			}
		}
		if (!strangers.isEmpty() && random.nextBoolean()) {
			CompoundTag d = withKind(base(owner, strangers.get(random.nextInt(strangers.size()))), IOU);
			d.putInt("coins", OWED_LEAST + random.nextInt(OWED_MOST - OWED_LEAST + 1));
			papers.add(d);
		}
		// a crook's tally of what they took, and from whom
		if (Crooks.isCrook(owner) && !strangers.isEmpty()) {
			CompoundTag d = withKind(base(owner, strangers.get(random.nextInt(strangers.size()))), CROOK);
			d.putInt("line", random.nextInt(LINES));
			papers.add(d);
		}
		// an old one's will: to their own, or (one time in three) to someone not their own at all
		if (owner instanceof Aging a && CourtWizards.grownDays(level, a) >= OldAge.lifespan(a) * OLD_SHARE) {
			List<String[]> family = McaCompat.family(owner);
			CompoundTag d;
			if (!family.isEmpty() && (strangers.isEmpty() || random.nextInt(3) > 0)) {
				String[] heir = family.get(random.nextInt(family.size()));
				d = withKind(base(owner, null), WILL);
				d.putString("other", heir[0]);
				d.putString("otherName", heir[1]);
			} else if (!strangers.isEmpty()) {
				d = withKind(base(owner, strangers.get(random.nextInt(strangers.size()))), WILL);
				if (!family.isEmpty()) {
					String[] cut = family.get(random.nextInt(family.size()));
					d.putString("kin", cut[0]);
					d.putString("kinName", cut[1]);
				}
			} else {
				d = null;
			}
			if (d != null) {
				papers.add(d);
			}
		}
		// the diary always, and up to two more of what their life holds
		CompoundTag first = papers.removeFirst();
		Collections.shuffle(papers, new java.util.Random(random.nextLong()));
		List<CompoundTag> kept = new ArrayList<>();
		kept.add(first);
		int more = random.nextInt(MOST);
		for (int i = 0; i < Math.min(more, papers.size()); i++) {
			kept.add(papers.get(i));
		}
		for (CompoundTag d : kept) {
			int slot = emptySlot(chest, random);
			if (slot < 0) {
				return;
			}
			chest.setItem(slot, Scraps.make(Scraps.kind(d), d));
		}
		chest.setChanged();
	}

	private static CompoundTag withKind(CompoundTag d, String kind) {
		d.putString("kind", kind);
		return d;
	}

	/** The facts every paper of {@code owner}'s has, and who else it's about ({@code other}, or none). */
	private static CompoundTag base(Villager owner, @Nullable Villager other) {
		CompoundTag d = new CompoundTag();
		d.putString("about", owner.getStringUUID());
		d.putString("aboutName", owner.getName().getString());
		Faction f = Theft.lawAt((ServerLevel)owner.level(), owner.blockPosition());
		d.putInt("town", f == null ? -1 : f.id());
		if (other != null) {
			d.putString("other", other.getStringUUID());
			d.putString("otherName", other.getName().getString());
		}
		return d;
	}

	private static int emptySlot(Container c, RandomSource random) {
		List<Integer> empty = new ArrayList<>();
		for (int i = 0; i < c.getContainerSize(); i++) {
			if (c.getItem(i).isEmpty()) {
				empty.add(i);
			}
		}
		return empty.isEmpty() ? -1 : empty.get(random.nextInt(empty.size()));
	}

	// ---- handed over ------------------------------------------------------------------------------------------------------

	/** Whether {@code v} would take paper {@code d} from {@code player}: its owner, the one a love letter's to, a priest a crook's tally. */
	static boolean offered(ServerPlayer player, Villager v, CompoundTag d) {
		String id = v.getStringUUID(), kind = Scraps.kind(d);
		return id.equals(d.getStringOr("about", "")) || kind.equals(LOVE) && id.equals(d.getStringOr("other", ""))
			|| kind.equals(CROOK) && Accusations.priest(v);
	}

	/** {@code player} gives {@code v} the paper {@code held}. */
	static void handOver(ServerLevel level, ServerPlayer player, Villager v, ItemStack held, CompoundTag d) {
		RandomSource random = level.getRandom();
		String kind = Scraps.kind(d), id = v.getStringUUID();
		String about = d.getStringOr("aboutName", "");
		held.shrink(1);
		v.getLookControl().setLookAt(player);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.8F, 1.0F);
		if (id.equals(d.getStringOr("about", ""))) {
			// handed back: relief, and any blackmail over it ends
			Speech.sayTo(level, v, player, Component.translatable("paper.jaymoskingdoms.back." + random.nextInt(LINES)), Speech.WHITE);
			McaCompat.hearts(v, player, BACK_HEARTS);
			Karma.light(player, LIGHT_BACK, "paper_returned");
			stopPaying(v, player);
			Crumbs.person(player, id, v.getName().getString(), Component.translatable("journal.jaymoskingdoms.crumbs.paper_back", title(d)));
			return;
		}
		if (kind.equals(LOVE)) {
			// matchmade: the one it was written to reads it, and the two are drawn together
			Speech.sayTo(level, v, player, Component.translatable("paper.jaymoskingdoms.match." + random.nextInt(LINES), about), Speech.WHITE);
			McaCompat.hearts(v, player, MATCH_HEARTS);
			if (level.getEntity(UUID.fromString(d.getStringOr("about", ""))) instanceof Villager writer) {
				Neighbours.shift(writer, v, MATCH_REGARD);
			}
			Crumbs.person(player, id, v.getName().getString(), Component.translatable("journal.jaymoskingdoms.crumbs.matched", about));
			return;
		}
		// a priest shown a crook's tally: the crook is found out
		Faction f = Theft.lawAt(level, v.blockPosition());
		int faction = f == null ? d.getIntOr("town", -1) : f.id();
		Speech.say(level, v, Component.translatable("paper.jaymoskingdoms.priest." + random.nextInt(LINES), about), Speech.GOLD, 16.0);
		Karma.light(player, LIGHT_ACCUSE, "crook_accused");
		UUID crook = UUID.fromString(d.getStringOr("about", ""));
		if (level.getEntity(crook) instanceof Villager c && c.isAlive()) {
			Crooks.foundOut(level, c, faction);
		} else {
			FOUND_OUT.put(crook, faction);
		}
		Crumbs.person(player, d.getStringOr("about", ""), about, Component.translatable("journal.jaymoskingdoms.crumbs.crook_named", about));
	}

	// ---- blackmail ---------------------------------------------------------------------------------------------------------

	/** "I know about..." is offered: {@code player} holds a paper of {@code v}'s. */
	static boolean blackmailable(ServerPlayer player, Villager v) {
		CompoundTag d = Scraps.data(player.getMainHandItem());
		// (a plain diary holds nothing to hold over anyone)
		return d != null && !Scraps.CARRIED.contains(Scraps.kind(d)) && !(Scraps.kind(d).equals(DIARY) && d.getStringOr("other", "").isEmpty())
			&& v.getStringUUID().equals(d.getStringOr("about", "")) && !v.isBaby();
	}

	/** {@code player} says "I know about..." to {@code v}, their paper in hand: by their temper they pay, beg, or turn on you. */
	static void blackmail(ServerLevel level, ServerPlayer player, Villager v) {
		if (!blackmailable(player, v)) {
			return;
		}
		RandomSource random = level.getRandom();
		Karma.malice(player, MALICE_THREAT, "blackmail");
		Temperaments.Temperament t = Temperaments.of(v);
		Faction f = Theft.lawAt(level, v.blockPosition());
		String how = t == null ? "beg" : switch (t) {
			case TIMID, PROUD, DUTIFUL, GLOOMY -> "pay";
			case KINDHEARTED, CHEERFUL, DEVOUT -> "beg";
			default -> "turn";
		};
		if (how.equals("pay") && paying(v, player)) {
			Speech.sayTo(level, v, player, Component.translatable("paper.jaymoskingdoms.blackmail.already." + random.nextInt(LINES)), Speech.YELLOW);
			return;
		}
		switch (how) {
			case "pay" -> {
				int coins = PAY_LEAST + random.nextInt(PAY_MOST - PAY_LEAST + 1);
				Speech.sayTo(level, v, player, Component.translatable("paper.jaymoskingdoms.blackmail.pay." + random.nextInt(LINES), coins), Speech.YELLOW);
				Money.pay(player, f, Money.worth(coins));
				List<Payment> pays = new ArrayList<>(v.getAttachedOrElse(PAYS, List.of()));
				pays.add(new Payment(player.getStringUUID(), coins, level.getGameTime() / 24000L + WEEK));
				v.setAttached(PAYS, List.copyOf(pays));
				McaCompat.hearts(v, player, -TURN_HEARTS / 2);
				Crumbs.person(player, v.getStringUUID(), v.getName().getString(), Component.translatable("journal.jaymoskingdoms.crumbs.pays", coins));
			}
			case "beg" -> {
				List<Menus.Choice> choices = new ArrayList<>();
				choices.add(Menus.Choice.of(Component.translatable("paper.jaymoskingdoms.blackmail.give"), p -> {
					CompoundTag now = Scraps.data(p.getMainHandItem());
					if (now != null && v.isAlive() && v.getStringUUID().equals(now.getStringOr("about", ""))) {
						handOver(p.level(), p, v, p.getMainHandItem(), now);
					}
				}));
				choices.add(Menus.Choice.of(Component.translatable("paper.jaymoskingdoms.blackmail.keep"), p -> {
					Karma.malice(p, MALICE_KEPT, "blackmail");
					McaCompat.hearts(v, p, -TURN_HEARTS / 2);
					Speech.sayTo(p.level(), v, p, Component.translatable("paper.jaymoskingdoms.blackmail.sob." + p.level().getRandom().nextInt(LINES)), Speech.YELLOW);
				}));
				Menus.ask(player, v, Component.translatable("paper.jaymoskingdoms.blackmail.beg." + random.nextInt(LINES)), choices);
			}
			default -> {
				// they turn on you, out loud, for all to hear
				Speech.say(level, v, Component.translatable("paper.jaymoskingdoms.blackmail.turn." + random.nextInt(LINES), Post.nameOf(player)), Speech.RED, 24.0);
				McaCompat.hearts(v, player, -TURN_HEARTS);
				Hails.nudge(v, player, TURN_TENSION);
				if (f != null) {
					Reputation.change(player, f, -TURN_REP);
				}
				Crumbs.person(player, v.getStringUUID(), v.getName().getString(), Component.translatable("journal.jaymoskingdoms.crumbs.turned"));
			}
		}
	}

	private static boolean paying(Villager v, ServerPlayer player) {
		for (Payment p : v.getAttachedOrElse(PAYS, List.of())) {
			if (p.player().equals(player.getStringUUID())) {
				return true;
			}
		}
		return false;
	}

	private static void stopPaying(Villager v, ServerPlayer player) {
		List<Payment> pays = new ArrayList<>(v.getAttachedOrElse(PAYS, List.of()));
		if (pays.removeIf(p -> p.player().equals(player.getStringUUID()))) {
			v.setAttached(PAYS, List.copyOf(pays));
		}
	}

	/** (Scraps' tick) Those who pay a blackmailer, with a week gone by, pay up when the blackmailer is near. */
	static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerLevel level = player.level();
			long day = level.getGameTime() / 24000L;
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(PAY_NEAR),
				v -> v.isAlive() && !v.isSleeping() && v.hasAttached(PAYS))) {
				List<Payment> pays = new ArrayList<>(v.getAttachedOrElse(PAYS, List.of()));
				for (int i = 0; i < pays.size(); i++) {
					Payment p = pays.get(i);
					if (!p.player().equals(player.getStringUUID()) || day < p.next() || !v.hasLineOfSight(player)) {
						continue;
					}
					pays.set(i, new Payment(p.player(), p.coins(), day + WEEK));
					v.setAttached(PAYS, List.copyOf(pays));
					v.getLookControl().setLookAt(player);
					Speech.sayTo(level, v, player, Component.translatable("paper.jaymoskingdoms.blackmail.weekly." + level.getRandom().nextInt(LINES), p.coins()),
						Speech.YELLOW);
					Money.pay(player, Theft.lawAt(level, v.blockPosition()), Money.worth(p.coins()));
					Karma.malice(player, MALICE_PAY, "blackmail");
					return;
				}
			}
		}
	}
}
