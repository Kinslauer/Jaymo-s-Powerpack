package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.player.gear.NamedGear;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Scraps on the dead (Andy's pick B2, after Fable's crumbs). About one in three of the bandits, travellers, soldiers and
 * villagers who die carries something of the people they had: a letter from kin naming their village, a tally of what
 * they owed, a ring with a name in it, a crude map. Never a monster. The kin are real: an MCA villager's own family
 * (MCA's family tree), or, for one who had none of MCA's, someone of their home settlement, found when you ask there.
 * Hand it over ({@link Hails.Act#HAND_OVER}, or MCA's Gift) to the kin and they grieve, thank you and give you a little
 * something; unless word reached them that it was you who killed them (someone saw it, or their town wants you for it):
 * then they take it and turn you away. What a scrap says goes in your journal ({@link Crumbs}).
 *
 * <p>The same item is a private paper from a home's chest ({@link PrivatePapers}); its kinds tell them apart.
 */
public final class Scraps {
	/** The custom data key holding a scrap's facts. */
	static final String KEY = "jaymoskingdoms_scrap";
	/** The scraps the dead carry. */
	static final String LETTER = "letter", TALLY = "tally", MAP = "map", RING = "ring";
	static final Set<String> CARRIED = Set.of(LETTER, TALLY, MAP, RING);
	/** One of the dead in this many carries a scrap; of those, which kind (out of 100: letter, tally, ring, the rest a map). */
	static final float CARRY_CHANCE = 1.0F / 3.0F;
	static final int LETTER_ODDS = 45, TALLY_ODDS = 20, RING_ODDS = 15;
	/** Someone this near who could see it carries word of a killing (blocks). */
	static final double SEEN_RANGE = 24.0;
	/** Kin are looked for this near whoever is asked (blocks); a home town this near, failing their own (blocks). */
	static final double KIN_FIND = 48.0, TOWN_FAR = 1500.0;
	/** What a tally owed (coins), what grieving kin give (coins), the hearts it's worth, the hearts word of the killing costs. */
	static final int OWED_LEAST = 3, OWED_MOST = 20, GIFT_LEAST = 2, GIFT_MOST = 8, KIN_HEARTS = 3, ANGRY_HEARTS = 10;
	static final float LIGHT = 2.0F, ANGRY_TENSION = 3.0F;
	/** How often (ticks) what a player carries is read into their journal. */
	static final int READ_EVERY = 40;
	/** Spoken variants of each line, and letters' own lines. */
	static final int LINES = 3, LETTER_LINES = 6;

	public static Item SCRAP;

	private Scraps() {
	}

	static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("scrap"));
		SCRAP = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(1)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.insertAfter(Items.WRITABLE_BOOK, SCRAP));
		ServerTickEvents.END_SERVER_TICK.register(Scraps::tick);
	}

	// ---- the facts on a scrap ---------------------------------------------------------------------------------------------

	/** {@code stack}'s facts, or null if it's no scrap. */
	static @Nullable CompoundTag data(ItemStack stack) {
		if (SCRAP == null || !stack.is(SCRAP)) {
			return null;
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? null : data.copyTag().getCompound(KEY).orElse(null);
	}

	static String kind(CompoundTag d) {
		return d.getStringOr("kind", "");
	}

	/** A scrap of {@code kind} with the facts {@code d} (its id and kind are set here), dressed. */
	static ItemStack make(String kind, CompoundTag d) {
		d.putString("kind", kind);
		if (d.getStringOr("id", "").isEmpty()) {
			d.putString("id", UUID.randomUUID().toString());
		}
		ItemStack stack = new ItemStack(SCRAP);
		set(stack, d);
		return stack;
	}

	/** Writes {@code d} onto {@code stack} and dresses it again (its name, what it says, its look). */
	static void set(ItemStack stack, CompoundTag d) {
		CompoundTag root = new CompoundTag();
		CustomData was = stack.get(DataComponents.CUSTOM_DATA);
		if (was != null) {
			root = was.copyTag();
		}
		root.put(KEY, d.copy());
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
		String kind = kind(d);
		String look = CARRIED.contains(kind) ? kind : WaylaidPost.CROWN.equals(kind) ? LETTER : PrivatePapers.look(kind);
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(look), List.of()));
		stack.set(DataComponents.CUSTOM_NAME, title(d).copy().withStyle(style -> style.withItalic(false).withColor(ChatFormatting.WHITE)));
		stack.set(DataComponents.LORE, new ItemLore(text(d).stream()
			.map(c -> (Component)c.copy().withStyle(style -> style.withItalic(true).withColor(ChatFormatting.GRAY))).toList()));
	}

	/** What a scrap is called. */
	static Component title(CompoundTag d) {
		String kind = kind(d);
		if (WaylaidPost.CROWN.equals(kind)) {
			return WaylaidPost.title(d);
		}
		if (StagedScenes.KIND.equals(kind)) {
			return StagedScenes.title(d);
		}
		if (!CARRIED.contains(kind)) {
			return PrivatePapers.title(d);
		}
		return Component.translatable("item.jaymoskingdoms.scrap." + kind, d.getStringOr("aboutName", ""));
	}

	/** {@code d}'s kin, as the dead called them: "his sister Mara" or, not yet known by name, "his sister". */
	static Component kin(CompoundTag d) {
		String pronoun = d.getBooleanOr("female", false) ? "f" : "m";
		Component rel = Component.translatable("scrap.jaymoskingdoms.rel." + d.getStringOr("rel", "sibling_f"));
		String other = d.getStringOr("otherName", "");
		return other.isEmpty() ? Component.translatable("scrap.jaymoskingdoms.kin." + pronoun, rel)
			: Component.translatable("scrap.jaymoskingdoms.kin.named." + pronoun, rel, other);
	}

	/** What a scrap says, line by line. */
	static List<Component> text(CompoundTag d) {
		String kind = kind(d);
		if (WaylaidPost.CROWN.equals(kind)) {
			return WaylaidPost.text(d);
		}
		if (StagedScenes.KIND.equals(kind)) {
			return StagedScenes.text(d);
		}
		if (!CARRIED.contains(kind)) {
			return PrivatePapers.text(d);
		}
		List<Component> out = new ArrayList<>();
		String about = d.getStringOr("aboutName", ""), town = d.getStringOr("townName", "");
		switch (kind) {
			case LETTER -> {
				out.add(Component.translatable("scrap.jaymoskingdoms.letter.from", kin(d), town));
				out.add(Component.translatable("scrap.jaymoskingdoms.letter.line." + d.getIntOr("line", 0), about));
			}
			case TALLY -> {
				out.add(Component.translatable("scrap.jaymoskingdoms.tally.owed", about, kin(d), town, d.getIntOr("coins", OWED_LEAST)));
				out.add(Component.translatable("scrap.jaymoskingdoms.tally.marks"));
			}
			case RING -> {
				out.add(Component.translatable("scrap.jaymoskingdoms.ring.inside", d.getStringOr("otherName", "").isEmpty()
					? Component.translatable("scrap.jaymoskingdoms.ring.worn") : Component.literal(d.getStringOr("otherName", "")), about));
				out.add(Component.translatable("scrap.jaymoskingdoms.ring.from", kin(d), town));
			}
			default -> {
				if (d.contains("x")) {
					out.add(Component.translatable("scrap.jaymoskingdoms.map.cross", Rumours.words(at(d, "seat"), pos(d))));
				}
				out.add(Component.translatable("scrap.jaymoskingdoms.map.home", town, kin(d)));
			}
		}
		return out;
	}

	private static BlockPos pos(CompoundTag d) {
		return new BlockPos(d.getIntOr("x", 0), d.getIntOr("y", 64), d.getIntOr("z", 0));
	}

	private static Vec3 at(CompoundTag d, String prefix) {
		return new Vec3(d.getIntOr(prefix + "X", 0) + 0.5, 64.0, d.getIntOr(prefix + "Z", 0) + 0.5);
	}

	// ---- carried by the dead ----------------------------------------------------------------------------------------------

	/** Who can carry a scrap: grown villagers, settlement folk (guards, soldiers, bandits) and wandering traders; never a monster. */
	static boolean carrier(LivingEntity e) {
		return !e.isBaby() && (e instanceof Villager || e instanceof Folk || e instanceof WanderingTrader);
	}

	/** From {@code LivingEntityDeathLootMixin}, as {@code entity}'s gear drops: a scrap, one time in three, drops with it. */
	public static void died(ServerLevel level, LivingEntity entity, DamageSource source) {
		if (SCRAP == null || !(entity instanceof Mob mob) || !carrier(mob) || level != Factions.level(level.getServer())) {
			return;
		}
		RandomSource random = level.getRandom();
		if (random.nextFloat() >= CARRY_CHANCE) {
			return;
		}
		ItemStack scrap = scrapOf(level, mob, source, random);
		if (scrap != null) {
			mob.spawnAtLocation(level, scrap);
		}
	}

	private static @Nullable ItemStack scrapOf(ServerLevel level, Mob dead, DamageSource source, RandomSource random) {
		MinecraftServer server = level.getServer();
		Faction town = homeOf(level, dead);
		if (town == null) {
			return null;
		}
		CompoundTag d = new CompoundTag();
		boolean mca = McaCompat.isMca(dead);
		boolean female = mca ? McaCompat.female(dead) : random.nextBoolean();
		String name = mca || dead.hasCustomName() ? dead.getName().getString() : McaCompat.citizenName(dead, female);
		if (name.isBlank()) {
			return null;
		}
		d.putString("about", dead.getStringUUID());
		d.putString("aboutName", name);
		d.putBoolean("female", female);
		d.putInt("town", town.id());
		d.putString("townName", town.name());
		d.putInt("seatX", town.seat().getX());
		d.putInt("seatZ", town.seat().getZ());
		// who they had: their own family if MCA knows it, else someone of their town (found when you ask there)
		List<String[]> family = McaCompat.family(dead);
		if (mca && family.isEmpty()) {
			// (one of MCA's with no one left: no one to write to them)
			return null;
		}
		String[] spouse = null;
		for (String[] k : family) {
			if (k[2].startsWith("spouse")) {
				spouse = k;
			}
		}
		int roll = random.nextInt(100);
		String kind = roll < LETTER_ODDS ? LETTER : roll < LETTER_ODDS + TALLY_ODDS ? TALLY : roll < LETTER_ODDS + TALLY_ODDS + RING_ODDS ? RING : MAP;
		String[] kin;
		if (kind.equals(RING)) {
			kin = spouse != null ? spouse : !mca ? new String[] {"", "", "spouse_" + (female ? "m" : "f")} : null;
			if (kin == null) {
				kind = LETTER;
			}
		} else {
			kin = null;
		}
		if (kin == null) {
			kin = !family.isEmpty() ? family.get(random.nextInt(family.size()))
				: new String[] {"", "", new String[] {"spouse", "parent", "sibling"}[random.nextInt(3)] + (random.nextBoolean() ? "_f" : "_m")};
		}
		d.putString("other", kin[0]);
		d.putString("otherName", kin[1]);
		d.putString("rel", kin[2]);
		if (kind.equals(MAP)) {
			BlockPos place = Rumours.place(level, dead.blockPosition());
			if (place == null) {
				kind = LETTER;
			} else {
				d.putInt("x", place.getX());
				d.putInt("y", place.getY());
				d.putInt("z", place.getZ());
			}
		}
		d.putInt("line", random.nextInt(LETTER_LINES));
		d.putInt("coins", OWED_LEAST + random.nextInt(OWED_MOST - OWED_LEAST + 1));
		// who killed them, and whether anyone saw it to carry word
		LivingEntity killer = source.getEntity() instanceof LivingEntity k ? k : null;
		d.putString("killer", killer instanceof ServerPlayer p ? p.getStringUUID() : "");
		d.putBoolean("seen", killer != null && seen(level, dead, killer));
		d.putLong("day", level.getGameTime() / 24000L);
		return make(kind, d);
	}

	/** Someone besides {@code dead} and {@code killer} was near enough to see it. */
	private static boolean seen(ServerLevel level, LivingEntity dead, LivingEntity killer) {
		return !level.getEntitiesOfClass(LivingEntity.class, dead.getBoundingBox().inflate(SEEN_RANGE),
			e -> e != dead && e != killer && e.isAlive() && !e.isSleeping() && (e instanceof Villager || e instanceof Folk || e instanceof ServerPlayer)
				&& e.hasLineOfSight(dead)).isEmpty();
	}

	/** The settlement {@code mob} would have had kin in: their own, else the nearest settled one. */
	public static @Nullable Faction homeOf(ServerLevel level, Mob mob) {
		MinecraftServer server = level.getServer();
		Faction f = null;
		if (mob instanceof Folk folk) {
			f = Factions.get(server, folk.factionId());
		}
		if (f == null && Crooks.homeFaction(mob) >= 0) {
			f = Factions.get(server, Crooks.homeFaction(mob));
		}
		if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN) {
			f = Approaches.home(level, mob);
		}
		if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN) {
			f = nearestTown(server, mob.blockPosition());
		}
		return f;
	}

	static @Nullable Faction nearestTown(MinecraftServer server, BlockPos at) {
		Faction best = null;
		double bestSq = TOWN_FAR * TOWN_FAR;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN) {
				continue;
			}
			double sq = f.seat().distSqr(at);
			if (sq < bestSq) {
				bestSq = sq;
				best = f;
			}
		}
		return best;
	}

	// ---- read into the journal ------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (SCRAP == null || server.getTickCount() % READ_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			var inv = player.getInventory();
			for (int i = 0; i < inv.getContainerSize(); i++) {
				ItemStack s = inv.getItem(i);
				if (s.is(SCRAP)) {
					learn(player, s);
				}
			}
		}
		PrivatePapers.tick(server);
	}

	/** {@code player} has read {@code stack}: what it tells goes in their journal. */
	static void learn(ServerPlayer player, ItemStack stack) {
		CompoundTag d = data(stack);
		if (d == null) {
			return;
		}
		String kind = kind(d);
		if (WaylaidPost.CROWN.equals(kind)) {
			WaylaidPost.learn(player, d);
			return;
		}
		if (StagedScenes.KIND.equals(kind)) {
			StagedScenes.learn(player, d);
			return;
		}
		if (!CARRIED.contains(kind)) {
			PrivatePapers.learn(player, d);
			return;
		}
		String about = d.getStringOr("aboutName", ""), town = d.getStringOr("townName", "");
		Faction f = Factions.get(player.level().getServer(), d.getIntOr("town", -1));
		Crumbs.person(player, d.getStringOr("about", ""), about, Component.translatable("journal.jaymoskingdoms.crumbs.scrap." + kind, kin(d), town,
			d.getIntOr("coins", 0)));
		Crumbs.town(player, f, Component.translatable("journal.jaymoskingdoms.crumbs.kin_lives", about, kin(d)));
		String other = d.getStringOr("other", "");
		if (!other.isEmpty()) {
			Crumbs.person(player, other, d.getStringOr("otherName", ""), Component.translatable("journal.jaymoskingdoms.crumbs.kin_of", about, town));
		}
		if (kind.equals(MAP) && d.contains("x")) {
			BlockPos p = pos(d);
			Crumbs.note(player, Crumbs.PLACES, "map:" + d.getStringOr("id", ""), Component.translatable("journal.jaymoskingdoms.crumbs.cross", about),
				Component.translatable("journal.jaymoskingdoms.crumbs.cross.where", about, Rumours.words(at(d, "seat"), p), town), p);
		}
	}

	// ---- handing it over --------------------------------------------------------------------------------------------------

	/** Whether {@code player} has something in hand {@code mob} would take from them ({@link Hails.Act#HAND_OVER}). */
	static boolean offered(ServerPlayer player, Mob mob) {
		if (!(mob instanceof Villager v) || v.isBaby() || !McaCompat.isMca(v)) {
			return false;
		}
		ItemStack held = player.getMainHandItem();
		if (NamedGear.offered(player, v, held)) {
			return true;
		}
		CompoundTag d = data(held);
		if (d == null) {
			return false;
		}
		if (!CARRIED.contains(kind(d))) {
			return PrivatePapers.offered(player, v, d);
		}
		Faction here = Theft.lawAt(player.level(), v.blockPosition());
		return v.getStringUUID().equals(d.getStringOr("other", "")) || here != null && here.id() == d.getIntOr("town", -1);
	}

	/** MCA's Gift, with something only the hand-over takes: handed over instead (true), as {@link Hails.Act#HAND_OVER}. */
	public static boolean giftedBack(ServerPlayer player, Villager v) {
		if (!offered(player, v)) {
			return false;
		}
		handOver(player.level(), player, v);
		return true;
	}

	/** {@code player} hands {@code mob} what they hold. */
	static void handOver(ServerLevel level, ServerPlayer player, Mob mob) {
		if (!(mob instanceof Villager v) || !offered(player, mob)) {
			return;
		}
		ItemStack held = player.getMainHandItem();
		if (NamedGear.offered(player, v, held)) {
			NamedGear.handBack(level, player, v, held);
			return;
		}
		CompoundTag d = data(held);
		if (d == null) {
			return;
		}
		if (!CARRIED.contains(kind(d))) {
			PrivatePapers.handOver(level, player, v, held, d);
			return;
		}
		String other = d.getStringOr("other", "");
		if (other.equals(v.getStringUUID())) {
			kinMoment(level, player, v, held, d);
		} else if (other.isEmpty()) {
			findKin(level, player, v, held, d);
		} else {
			pointTo(level, player, v, d);
		}
	}

	/** The one asked works out who in town it's for: someone grown, about here, of the right sex for what they were to the dead. */
	private static void findKin(ServerLevel level, ServerPlayer player, Villager asked, ItemStack held, CompoundTag d) {
		String rel = d.getStringOr("rel", "sibling_f");
		boolean female = rel.endsWith("_f");
		int town = d.getIntOr("town", -1);
		List<Villager> found = level.getEntitiesOfClass(Villager.class, asked.getBoundingBox().inflate(KIN_FIND),
			v -> v != asked && v.isAlive() && !v.isBaby() && McaCompat.isMca(v) && McaCompat.female(v) == female && !v.getStringUUID().equals(d.getStringOr("about", ""))
				&& lives(level, v, town));
		RandomSource random = level.getRandom();
		if (found.isEmpty()) {
			Speech.sayTo(level, asked, player, Component.translatable("scrap.jaymoskingdoms.nobody." + random.nextInt(LINES), d.getStringOr("aboutName", "")), Speech.WHITE);
			return;
		}
		Villager kin = found.get(random.nextInt(found.size()));
		d.putString("other", kin.getStringUUID());
		d.putString("otherName", kin.getName().getString());
		set(held, d);
		learn(player, held);
		Speech.sayTo(level, asked, player, Component.translatable("scrap.jaymoskingdoms.point." + random.nextInt(LINES), kin.getName().getString(),
			Directions.heading(asked.position(), kin.position())), Speech.WHITE);
		asked.getLookControl().setLookAt(kin);
	}

	private static boolean lives(ServerLevel level, Villager v, int town) {
		Faction home = Approaches.home(level, v);
		return home != null && home.id() == town;
	}

	/** The one asked isn't the kin: they say which way they'd look. */
	private static void pointTo(ServerLevel level, ServerPlayer player, Villager asked, CompoundTag d) {
		RandomSource random = level.getRandom();
		String name = d.getStringOr("otherName", "");
		if (level.getEntity(UUID.fromString(d.getStringOr("other", ""))) instanceof Villager kin && kin.isAlive() && kin.distanceTo(asked) < KIN_FIND * 3) {
			Speech.sayTo(level, asked, player, Component.translatable("scrap.jaymoskingdoms.point." + random.nextInt(LINES), name,
				Directions.heading(asked.position(), kin.position())), Speech.WHITE);
			asked.getLookControl().setLookAt(kin);
		} else {
			Speech.sayTo(level, asked, player, Component.translatable("scrap.jaymoskingdoms.away." + random.nextInt(LINES), name), Speech.WHITE);
		}
	}

	/** What the dead were to their kin: the other side of {@code rel} ("sibling_f" from a dead man is "sibling_m"). */
	static String deadAs(CompoundTag d) {
		String rel = d.getStringOr("rel", "sibling_f");
		String role = rel.substring(0, rel.indexOf('_') < 0 ? rel.length() : rel.indexOf('_'));
		String back = switch (role) {
			case "parent" -> "child";
			case "child" -> "parent";
			default -> role;
		};
		return back + (d.getBooleanOr("female", false) ? "_f" : "_m");
	}

	/**
	 * The kin given the scrap: grief, thanks and a little something, or, if word reached them that it was you who killed
	 * them, the scrap taken from your hand and you turned away.
	 */
	private static void kinMoment(ServerLevel level, ServerPlayer player, Villager kin, ItemStack held, CompoundTag d) {
		RandomSource random = level.getRandom();
		MinecraftServer server = level.getServer();
		Faction town = Factions.get(server, d.getIntOr("town", -1));
		boolean killedThem = d.getStringOr("killer", "").equals(player.getStringUUID());
		boolean word = killedThem && (d.getBooleanOr("seen", false) || town != null && Theft.wanted(player, town.id()));
		String about = d.getStringOr("aboutName", "");
		Component was = Component.translatable("scrap.jaymoskingdoms.rel." + deadAs(d));
		held.shrink(1);
		kin.getLookControl().setLookAt(player);
		kin.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, kin.getX(), kin.getY(), kin.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.8F, 0.9F);
		if (word) {
			Speech.sayTo(level, kin, player, Component.translatable("scrap.jaymoskingdoms.kin.angry." + random.nextInt(LINES), was, about), Speech.RED);
			McaCompat.hearts(kin, player, -ANGRY_HEARTS);
			Hails.nudge(kin, player, ANGRY_TENSION);
			Crumbs.person(player, kin.getStringUUID(), kin.getName().getString(), Component.translatable("journal.jaymoskingdoms.crumbs.kin_knows", was, about));
			return;
		}
		Speech.sayTo(level, kin, player, Component.translatable("scrap.jaymoskingdoms.kin.grief." + random.nextInt(LINES), was, about), Speech.WHITE);
		McaCompat.hearts(kin, player, KIN_HEARTS);
		Karma.light(player, LIGHT, "kin_told");
		int coins = GIFT_LEAST + random.nextInt(GIFT_MOST - GIFT_LEAST + 1);
		Money.pay(player, town, Money.worth(coins));
		Crumbs.person(player, kin.getStringUUID(), kin.getName().getString(), Component.translatable("journal.jaymoskingdoms.crumbs.kin_grieves", was, about));
	}
}
