package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The landlord (Andy's pick A13, question q64): "Empty houses and shops in realm towns, bought from the steward; rent set
 * from lowest to highest, paid weekly; broken blocks need mending or the tenant leaves; villagers move in as tenants."
 * <p>
 * The steward is whoever keeps a town's property: its leader, a trade city's market steward, or the town's cartographer
 * (who keeps its surveys, as {@link EstateCharters} has it). Hailed ({@link Hails.Act#PROPERTY}) they open a short menu
 * ({@link Menus}):
 * <ul>
 * <li>empty houses and shops of the town for sale (an empty house has beds and nobody's home in it; an empty shop has no
 * bed and nobody at work in it, as {@link Homemaking} has it), at a price by their size;</li>
 * <li>an empty house to rent for yourself, by the week ({@link #lodger}; the lease is lost the day the paid weeks run out, with a warning a day or two before,
 * unless paid, and the rent is taken from your {@link CityBank} account if you keep one);</li>
 * <li>your own properties: set the rent ({@link Rent}, lowest to highest), see who lives there, pay your rent, or sell it
 * back to the town at half price.</li>
 * </ul>
 * Everything is kept world-wide on the overworld ({@link #BOOK}), so tenants and rent go on while the owner is away. Each
 * week a let property's tenant pays the owner ({@link CityBank#credit}); a house or shop with none draws one (a homeless
 * villager of the town, else a new one), the less likely the dearer it is; a tenant may leave, the likelier the dearer. A
 * property whose solid blocks have fallen below {@link #MENDED} of what they were warns its tenant (they say so; the owner
 * is told if they're about), and a tenant still unhappy a week on leaves. High rent wears at the landlord's {@link
 * Purity}; low rent gives them a little karma light.
 */
public final class Landlord {
	// ---- tuning ----------------------------------------------------------------------------------------------------
	/** How far from a steward the town's buildings are looked for, and the most of each kind a menu lists. */
	static final int REACH = 96, LISTED = 5;
	/** The people of a town past this many take no new tenants made out of nothing. */
	static final int CROWD = 80;
	/** Days between the weekly rounds, and how many days before the lease runs out an unpaying lodger is warned (the lease is lost on the day it runs out). */
	static final int WEEK = 7, WARN_DAYS = 2;
	/** How many properties a page of the list of one's own holds. */
	static final int PAGE = LISTED + 1;
	/** How many weeks ahead a lodger may pay. */
	static final int AHEAD = 4;
	/** A property whose solid blocks are under this share of what they were needs mending. */
	static final float MENDED = 0.9F;
	/** How often (ticks) the books are looked at. */
	static final int EVERY = 200;

	/** The rent {@code Fair} fetches a week is this share of a property's price; a lodger pays this share. */
	static final long FAIR_DIVISOR = 12L, LODGER_DIVISOR = 10L;

	/** The rent a landlord sets: how much of a fair rent it is, how likely it draws a tenant each week, how likely one leaves, and what it does to the landlord. */
	enum Rent {
		LOWEST(0.4F, 0.9F, 0.0F, 0.0F, 0.5F), LOW(0.7F, 0.7F, 0.01F, 0.0F, 0.25F), FAIR(1.0F, 0.5F, 0.03F, 0.0F, 0.0F),
		HIGH(1.6F, 0.25F, 0.12F, 2.0F, 0.0F), HIGHEST(2.5F, 0.1F, 0.25F, 5.0F, 0.0F);

		final float times, takers, leaves, wear, light;

		Rent(float times, float takers, float leaves, float wear, float light) {
			this.times = times;
			this.takers = takers;
			this.leaves = leaves;
			this.wear = wear;
			this.light = light;
		}

		String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	// ---- what's kept -----------------------------------------------------------------------------------------------

	/**
	 * A house or shop that's been sold or let out: {@code id} (its middle's position), the town ({@code faction}), whether it's
	 * a {@code shop}, its box, its {@code price}; {@code owner}, the player who bought it (empty: the town's, rented to
	 * {@code lodger}, who pays till day {@code paidUntil}); {@code rent}, an index of {@link Rent} (-1: not let); its
	 * villager {@code tenant} and their {@code tenantName}; {@code solid}, how many solid blocks it had at best; {@code warned},
	 * the day the tenant (or a lodger's rent) was last spoken of as wanting mending or paying, 0 for none; {@code checked}, the
	 * day of the last weekly round; {@code bought}, what the owner actually paid (in milli; 0 if they bought it in creative), or
	 * -1 where it was not kept (then the price).
	 */
	record Property(long id, int faction, boolean shop, BlockPos min, BlockPos max, long price, Optional<UUID> owner, Optional<UUID> lodger, long paidUntil,
		int rent, Optional<UUID> tenant, String tenantName, int solid, long warned, long checked, long bought) {
		static final Codec<Property> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("id").forGetter(Property::id),
			Codec.INT.fieldOf("faction").forGetter(Property::faction),
			Codec.BOOL.optionalFieldOf("shop", false).forGetter(Property::shop),
			BlockPos.CODEC.fieldOf("min").forGetter(Property::min),
			BlockPos.CODEC.fieldOf("max").forGetter(Property::max),
			Codec.LONG.optionalFieldOf("price", 0L).forGetter(Property::price),
			UUIDUtil.CODEC.optionalFieldOf("owner").forGetter(Property::owner),
			UUIDUtil.CODEC.optionalFieldOf("lodger").forGetter(Property::lodger),
			Codec.LONG.optionalFieldOf("paid_until", 0L).forGetter(Property::paidUntil),
			Codec.INT.optionalFieldOf("rent", -1).forGetter(Property::rent),
			UUIDUtil.CODEC.optionalFieldOf("tenant").forGetter(Property::tenant),
			Codec.STRING.optionalFieldOf("tenant_name", "").forGetter(Property::tenantName),
			Codec.INT.optionalFieldOf("solid", 0).forGetter(Property::solid),
			Codec.LONG.optionalFieldOf("warned", 0L).forGetter(Property::warned),
			Codec.LONG.optionalFieldOf("checked", 0L).forGetter(Property::checked),
			Codec.LONG.optionalFieldOf("bought", -1L).forGetter(Property::bought)).apply(i, Property::new));

		BoundingBox box() {
			return BoundingBox.fromCorners(this.min, this.max);
		}

		boolean ownedBy(UUID player) {
			return this.owner.isPresent() && this.owner.get().equals(player);
		}

		boolean heldBy(UUID player) {
			return this.ownedBy(player) || this.lodger.isPresent() && this.lodger.get().equals(player);
		}

		Property tenant(Optional<UUID> who, String name) {
			return new Property(this.id, this.faction, this.shop, this.min, this.max, this.price, this.owner, this.lodger, this.paidUntil, this.rent, who, name,
				this.solid, this.warned, this.checked, this.bought);
		}

		Property rent(int level) {
			return new Property(this.id, this.faction, this.shop, this.min, this.max, this.price, this.owner, this.lodger, this.paidUntil, level, this.tenant,
				this.tenantName, this.solid, this.warned, this.checked, this.bought);
		}

		Property paid(long until, long warned) {
			return new Property(this.id, this.faction, this.shop, this.min, this.max, this.price, this.owner, this.lodger, until, this.rent, this.tenant,
				this.tenantName, this.solid, warned, this.checked, this.bought);
		}

		Property mended(int solid, long warned, long checked) {
			return new Property(this.id, this.faction, this.shop, this.min, this.max, this.price, this.owner, this.lodger, this.paidUntil, this.rent, this.tenant,
				this.tenantName, solid, warned, checked, this.bought);
		}
	}

	/** Every property, and what the landlords owe in purity and karma light, by player id (applied when they're about). */
	record Book(List<Property> properties, Map<String, Float> wear, Map<String, Float> light) {
		static final Book EMPTY = new Book(List.of(), Map.of(), Map.of());
		static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
			Property.CODEC.listOf().optionalFieldOf("properties", List.of()).forGetter(Book::properties),
			Codec.unboundedMap(Codec.STRING, Codec.FLOAT).optionalFieldOf("wear", Map.of()).forGetter(Book::wear),
			Codec.unboundedMap(Codec.STRING, Codec.FLOAT).optionalFieldOf("light", Map.of()).forGetter(Book::light)).apply(i, Book::new));
	}

	/** World-wide, on the overworld: tenants and rent go on while a landlord is away. */
	static final AttachmentType<Book> BOOK = AttachmentRegistry.create(JaymosKingdoms.id("landlord"), builder -> builder.persistent(Book.CODEC));

	/** A building that could be sold or let: its box and whether it's a shop. */
	private record Listing(BlockPos min, BlockPos max, boolean shop) {
		BoundingBox box() {
			return BoundingBox.fromCorners(this.min, this.max);
		}

		long id() {
			return new BlockPos((this.min.getX() + this.max.getX()) / 2, this.min.getY(), (this.min.getZ() + this.max.getZ()) / 2).asLong();
		}
	}

	private Landlord() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("landlord attachment: {}", BOOK);
		ServerTickEvents.END_SERVER_TICK.register(Landlord::tick);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> MISSING.clear());
		// (a tenant who dies is a tenant no more)
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Villager v && entity.level() instanceof ServerLevel level) {
				Book book = book(level.getServer());
				for (Property p : book.properties()) {
					if (p.tenant().isPresent() && p.tenant().get().equals(v.getUUID())) {
						replace(level.getServer(), p.id(), p.tenant(Optional.empty(), ""));
					}
				}
			}
		});
	}

	// ---- who owns or rents what (for the rest of the mod) ------------------------------------------------------------

	/**
	 * Where {@code player}'s home is, if they have a house of their own to live in: the house they rent from a steward, else one
	 * they own that has no tenant; the floor at its middle. Null if they have none.
	 */
	public static @Nullable BlockPos homeOf(ServerPlayer player) {
		BoundingBox box = homeBox(player);
		return box == null ? null : new BlockPos(box.getCenter().getX(), box.minY(), box.getCenter().getZ());
	}

	/** The box of the house {@link #homeOf} means, or null. */
	public static @Nullable BoundingBox homeBox(ServerPlayer player) {
		UUID id = player.getUUID();
		BoundingBox owned = null;
		for (Property p : book(player.level().getServer()).properties()) {
			if (p.shop()) {
				continue;
			}
			if (p.lodger().isPresent() && p.lodger().get().equals(id)) {
				return p.box();
			}
			if (owned == null && p.ownedBy(id) && p.tenant().isEmpty()) {
				owned = p.box();
			}
		}
		return owned;
	}

	/** Whether {@code player} owns or rents the house or shop that holds {@code pos}. */
	public static boolean ownsOrRents(ServerPlayer player, BlockPos pos) {
		for (Property p : book(player.level().getServer()).properties()) {
			if (p.heldBy(player.getUUID()) && p.box().isInside(pos)) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code pos} lies inside a house or shop that {@code player} neither owns nor rents (the town's, or another's). */
	public static boolean heldByOther(ServerPlayer player, BlockPos pos) {
		for (Property p : book(player.level().getServer()).properties()) {
			if (!p.heldBy(player.getUUID()) && p.box().isInside(pos)) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code player} owns or rents a house (not a shop) anywhere. */
	public static boolean hasHouse(ServerPlayer player) {
		for (Property p : book(player.level().getServer()).properties()) {
			if (!p.shop() && p.heldBy(player.getUUID())) {
				return true;
			}
		}
		return false;
	}

	// ---- the book --------------------------------------------------------------------------------------------------

	private static Book book(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(BOOK, Book.EMPTY);
	}

	private static void save(MinecraftServer server, Book book) {
		server.overworld().setAttached(BOOK, book);
	}

	private static void replace(MinecraftServer server, long id, @Nullable Property next) {
		Book book = book(server);
		List<Property> out = new ArrayList<>();
		for (Property p : book.properties()) {
			if (p.id() != id) {
				out.add(p);
			} else if (next != null) {
				out.add(next);
			}
		}
		save(server, new Book(List.copyOf(out), book.wear(), book.light()));
	}

	private static void add(MinecraftServer server, Property property) {
		Book book = book(server);
		List<Property> out = new ArrayList<>(book.properties());
		out.add(property);
		save(server, new Book(List.copyOf(out), book.wear(), book.light()));
	}

	private static @Nullable Property find(MinecraftServer server, long id) {
		for (Property p : book(server).properties()) {
			if (p.id() == id) {
				return p;
			}
		}
		return null;
	}

	// ---- money -----------------------------------------------------------------------------------------------------

	/** The price of a house or shop of this size. */
	static long priceOf(BoundingBox box, boolean shop) {
		long area = (long)box.getXSpan() * box.getZSpan();
		long base = Math.clamp(40L + area * 3L, 80L, 360L);
		return shop ? base * 3L / 2L : base;
	}

	/** What a week's rent at {@code level} fetches for a property priced {@code price} (emeralds' worth, in milli). */
	static long rentOf(long price, Rent level) {
		return Math.max(1L, Math.round((double)Money.worth(price) / FAIR_DIVISOR * level.times));
	}

	/** What a lodger pays the town a week for a house priced {@code price}. */
	static long lodgerRent(long price) {
		return Math.max(1L, Money.worth(price) / LODGER_DIVISOR);
	}

	// ---- the steward -----------------------------------------------------------------------------------------------

	/** The town {@code who} keeps property for, if they're its steward: its leader, a market steward, or its cartographer. */
	private static @Nullable Faction town(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof Villager v) || v.isBaby() || !v.isAlive() || !(v.level() instanceof ServerLevel level) || level != Factions.level(level.getServer())) {
			return null;
		}
		VillagerProfession job = v.getVillagerData().profession().value();
		Faction f = Factions.around(level.getServer(), level, v.blockPosition(), REACH);
		if (f == null || f.fallen() || f.type() == FactionType.BARBARIAN) {
			return null;
		}
		boolean steward = f.leader().isPresent() && f.leader().get().equals(v.getUUID()) || job == TradeCities.STEWARD || v.getVillagerData().profession().is(VillagerProfession.CARTOGRAPHER);
		return steward ? f : null;
	}

	/** {@code player} can deal in property with {@code who}: a steward of a town. */
	static boolean offered(ServerPlayer player, LivingEntity who) {
		return town(player, who) != null;
	}

	/** {@code player} hailed {@code mob}, a steward: the menu. */
	static void ask(ServerLevel level, ServerPlayer player, Mob mob) {
		Faction f = town(player, mob);
		if (f == null) {
			return;
		}
		menu(level, player, mob, f);
	}

	// ---- the menus -------------------------------------------------------------------------------------------------

	private static void menu(ServerLevel level, ServerPlayer player, Mob steward, Faction f) {
		menu(level, player, steward, f, Component.translatable("landlord.jaymoskingdoms.words." + level.getRandom().nextInt(3), f.name()));
	}

	/** Back at the menu from one of its pages: only the choices, the steward's greeting not said again. */
	private static void again(ServerLevel level, ServerPlayer player, Mob steward, Faction f) {
		menu(level, player, steward, f, Component.empty());
	}

	private static void menu(ServerLevel level, ServerPlayer player, Mob steward, Faction f, Component words) {
		List<Listing> sale = forSale(level, f, steward);
		long mine = book(level.getServer()).properties().stream().filter(p -> p.heldBy(player.getUUID())).count();
		long houses = sale.stream().filter(l -> !l.shop()).count(), shops = sale.size() - houses;
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(Component.translatable("landlord.jaymoskingdoms.menu.houses", houses), houses > 0L,
			p -> listing(level, p, steward, f, false, false)));
		choices.add(Menus.Choice.of(Component.translatable("landlord.jaymoskingdoms.menu.shops", shops), shops > 0L,
			p -> listing(level, p, steward, f, true, false)));
		choices.add(Menus.Choice.of(Component.translatable("landlord.jaymoskingdoms.menu.rent", houses), houses > 0L && !hasLodging(level, player),
			p -> listing(level, p, steward, f, false, true)));
		choices.add(Menus.Choice.of(Component.translatable("landlord.jaymoskingdoms.menu.mine", mine), mine > 0L, p -> mine(level, p, steward, f, 0)));
		// (its builders put up a house for you, where you choose: HouseOrders)
		choices.add(Menus.Choice.of(Component.translatable("house_orders.jaymoskingdoms.menu.hire"), HouseOrders.builds(f), p -> HouseOrders.menu(level, p, steward, f)));
		// (Andy's Taverns & Adventurers pick g1: the town's guild tavern, sold whole)
		Works.Built tavern = guildTavern(level, f);
		if (tavern != null) {
			long price = Money.worth(tavernPrice(tavern));
			choices.add(Menus.Choice.of(Component.translatable("landlord.jaymoskingdoms.menu.tavern", GuildTaverns.tierOf(tavern.variant()), Money.text(f, price)),
				Money.canPay(player, f, price), p -> buyTavern(level, p, steward, f)));
		}
		// (a player ruler's realm: its walls rising as it grows, or not, WalledTowns)
		if (Crowns.rules(level.getServer(), f, player.getUUID())) {
			boolean on = WalledTowns.walling(level.getServer(), f);
			choices.add(Menus.Choice.of(Component.translatable("realm_walls.jaymoskingdoms.menu." + (on ? "on" : "off")), p -> walling(level, p, steward, f, !on)));
		}
		Menus.ask(player, steward, words, choices);
	}

	/** The ruler turns their realm's walling on or off; the steward says so, and back to the menu. */
	private static void walling(ServerLevel level, ServerPlayer player, Mob steward, Faction f, boolean on) {
		Faction now = Factions.get(level.getServer(), f.id());
		if (now == null || !Crowns.rules(level.getServer(), now, player.getUUID())) {
			return;
		}
		WalledTowns.setWalling(level.getServer(), now, on);
		Menus.ask(player, steward, Component.translatable("realm_walls.jaymoskingdoms.words." + (on ? "on" : "off"), now.name()),
			List.of(Menus.Choice.of(Component.translatable("landlord.jaymoskingdoms.back"), p -> again(level, p, steward, now))));
	}

	// ---- the guild's tavern -----------------------------------------------------------------------------------------

	/** Emeralds' worth for each of a guild tavern's tiers. */
	static final long TAVERN_PER_TIER = 250L;

	/** {@code f}'s own guild tavern ({@link GuildTaverns}), standing and not anyone's yet; or null. */
	static Works.@Nullable Built guildTavern(ServerLevel level, Faction f) {
		MinecraftServer server = level.getServer();
		for (Works.Built b : Works.of(server, f.id()).built()) {
			if (b.entry().equals(Planner.TAVERN) && b.ruined() == 0L && GuildTaverns.marked(b.variant())
				&& !overlaps(server, BoundingBox.fromCorners(b.min(), b.top()))) {
				return b;
			}
		}
		return null;
	}

	static long tavernPrice(Works.Built b) {
		return TAVERN_PER_TIER * GuildTaverns.tierOf(b.variant());
	}

	/** {@code player} buys the town's guild tavern: theirs as a property (to keep, let or grow), the company with it. */
	private static void buyTavern(ServerLevel level, ServerPlayer player, Mob steward, Faction f) {
		MinecraftServer server = level.getServer();
		Works.Built b = guildTavern(level, f);
		if (b == null) {
			say(level, player, steward, "gone");
			return;
		}
		long price = tavernPrice(b);
		if (!Money.charge(player, f, Money.worth(price))) {
			say(level, player, steward, "poor");
			return;
		}
		BoundingBox box = BoundingBox.fromCorners(b.min(), b.top());
		long id = BlockPos.containing(box.getCenter().getX(), box.getCenter().getY(), box.getCenter().getZ()).asLong();
		add(server, new Property(id, f.id(), true, new BlockPos(box.minX(), box.minY(), box.minZ()), new BlockPos(box.maxX(), box.maxY(), box.maxZ()), price,
			Optional.of(player.getUUID()), Optional.empty(), 0L, -1, Optional.empty(), "", solids(level, box), 0L, Deeds.today(server),
			player.hasInfiniteMaterials() ? 0L : Money.worth(price)));
		// (the town's builders can grow it for them now: HouseOrders)
		HouseOrders.adopt(level, f, player, b);
		level.playSound(null, steward.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
		player.sendOverlayMessage(Component.translatable("landlord.jaymoskingdoms.bought", Component.translatable("landlord.jaymoskingdoms.tavern")));
		Speech.sayTo(level, steward, player, Component.translatable("landlord.jaymoskingdoms.tavern_sold"), Speech.WHITE);
	}

	/**
	 * A house {@code f}'s builders put up for {@code owner} ({@link HouseOrders}) is theirs: kept as one of their
	 * properties (so they may let it here), {@code paid} what they paid for it.
	 */
	static void own(ServerLevel level, Faction f, UUID owner, BlockPos min, BlockPos max, long paid) {
		MinecraftServer server = level.getServer();
		BoundingBox box = BoundingBox.fromCorners(min, max);
		long id = BlockPos.containing(box.getCenter().getX(), box.getCenter().getY(), box.getCenter().getZ()).asLong();
		if (find(server, id) != null) {
			return;
		}
		add(server, new Property(id, f.id(), false, min, max, priceOf(box, false), Optional.of(owner), Optional.empty(), 0L, -1, Optional.empty(), "",
			solids(level, box), 0L, Deeds.today(server), paid));
	}

	/** {@code owner}'s house from {@code min} to {@code max} has a wing ({@code wingMin} to {@code wingMax}) added: one property, the larger. */
	static void widen(ServerLevel level, UUID owner, BlockPos min, BlockPos max, BlockPos wingMin, BlockPos wingMax) {
		MinecraftServer server = level.getServer();
		BoundingBox house = BoundingBox.fromCorners(min, max);
		for (Property p : book(server).properties()) {
			if (p.ownedBy(owner) && p.box().intersects(house)) {
				BoundingBox all = BoundingBox.fromCorners(min, max).encapsulate(BoundingBox.fromCorners(wingMin, wingMax)).encapsulate(p.box());
				BlockPos lo = new BlockPos(all.minX(), all.minY(), all.minZ()), hi = new BlockPos(all.maxX(), all.maxY(), all.maxZ());
				replace(server, p.id(), new Property(p.id(), p.faction(), p.shop(), lo, hi, p.price(), p.owner(), p.lodger(), p.paidUntil(), p.rent(), p.tenant(),
					p.tenantName(), solids(level, all), p.warned(), p.checked(), p.bought()));
				return;
			}
		}
	}

	private static boolean hasLodging(ServerLevel level, ServerPlayer player) {
		for (Property p : book(level.getServer()).properties()) {
			if (p.lodger().isPresent() && p.lodger().get().equals(player.getUUID())) {
				return true;
			}
		}
		return false;
	}

	/** The nearest {@link #LISTED} houses or shops for sale, to buy or (houses) to rent. */
	private static void listing(ServerLevel level, ServerPlayer player, Mob steward, Faction f, boolean shops, boolean rent) {
		List<Listing> found = new ArrayList<>();
		for (Listing l : forSale(level, f, steward)) {
			if (l.shop() == shops && found.size() < LISTED) {
				found.add(l);
			}
		}
		List<Menus.Choice> choices = new ArrayList<>();
		for (Listing l : found) {
			long price = priceOf(l.box(), l.shop());
			long cost = rent ? lodgerRent(price) : Money.worth(price);
			Component label = Component.translatable(rent ? "landlord.jaymoskingdoms.rent_item" : "landlord.jaymoskingdoms.buy_item",
				Component.translatable(shops ? "landlord.jaymoskingdoms.shop" : "landlord.jaymoskingdoms.house"), l.box().getCenter().getX(),
				l.box().getCenter().getZ(), Money.text(f, cost));
			choices.add(Menus.Choice.of(label, Money.canPay(player, f, cost), p -> take(level, p, steward, f, l, rent)));
		}
		choices.add(Menus.Choice.of(Component.translatable("landlord.jaymoskingdoms.back"), p -> again(level, p, steward, f)));
		Menus.ask(player, steward, Component.translatable(found.isEmpty() ? "landlord.jaymoskingdoms.none" : "landlord.jaymoskingdoms.pick"), choices);
	}

	/** {@code player} picked {@code l}: bought, or rented for the week. */
	private static void take(ServerLevel level, ServerPlayer player, Mob steward, Faction f, Listing l, boolean rent) {
		MinecraftServer server = level.getServer();
		if (!empty(level, f, l) || overlaps(server, l.box())) {
			say(level, player, steward, "gone");
			return;
		}
		long price = priceOf(l.box(), l.shop());
		long cost = rent ? lodgerRent(price) : Money.worth(price);
		if (!Money.charge(player, f, cost)) {
			say(level, player, steward, "poor");
			return;
		}
		long today = Deeds.today(server);
		int solid = solids(level, l.box());
		add(server, new Property(l.id(), f.id(), l.shop(), l.min(), l.max(), price, rent ? Optional.empty() : Optional.of(player.getUUID()),
			rent ? Optional.of(player.getUUID()) : Optional.empty(), rent ? today + WEEK : 0L, -1, Optional.empty(), "", solid, 0L, today,
			rent || player.hasInfiniteMaterials() ? 0L : cost));
		level.playSound(null, steward.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
		player.sendOverlayMessage(Component.translatable(rent ? "landlord.jaymoskingdoms.rented" : "landlord.jaymoskingdoms.bought",
			Component.translatable(l.shop() ? "landlord.jaymoskingdoms.shop" : "landlord.jaymoskingdoms.house")));
		say(level, player, steward, rent ? "rented" : "sold");
	}

	/** The properties {@code player} owns or rents, {@link #PAGE} to a page, "More..." leading on to the next. */
	private static void mine(ServerLevel level, ServerPlayer player, Mob steward, Faction f, int page) {
		List<Property> all = new ArrayList<>();
		for (Property p : book(level.getServer()).properties()) {
			if (p.heldBy(player.getUUID())) {
				all.add(p);
			}
		}
		int first = Math.max(0, Math.min(page, Math.max(0, (all.size() - 1) / PAGE))) * PAGE;
		List<Menus.Choice> choices = new ArrayList<>();
		for (Property p : all.subList(Math.min(first, all.size()), Math.min(all.size(), first + PAGE))) {
			long id = p.id();
			Component label = Component.translatable("landlord.jaymoskingdoms.mine_item", Component.translatable(p.shop() ? "landlord.jaymoskingdoms.shop" : "landlord.jaymoskingdoms.house"),
				p.box().getCenter().getX(), p.box().getCenter().getZ(), Component.translatable(p.owner().isEmpty() ? "landlord.jaymoskingdoms.state.rented"
					: p.rent() < 0 ? "landlord.jaymoskingdoms.state.unlet" : p.tenant().isPresent() ? "landlord.jaymoskingdoms.state.tenanted" : "landlord.jaymoskingdoms.state.vacant"));
			choices.add(Menus.Choice.of(label, pl -> one(level, pl, steward, f, id)));
		}
		if (first + PAGE < all.size()) {
			int next = first / PAGE + 1;
			choices.add(Menus.Choice.of(Component.translatable("landlord.jaymoskingdoms.more"), p -> mine(level, p, steward, f, next)));
		}
		choices.add(Menus.Choice.of(Component.translatable("landlord.jaymoskingdoms.back"), p -> again(level, p, steward, f)));
		Menus.ask(player, steward, Component.translatable("landlord.jaymoskingdoms.which"), choices);
	}

	/** One of {@code player}'s properties: its rent, its tenant, selling it back. */
	private static void one(ServerLevel level, ServerPlayer player, Mob steward, Faction f, long id) {
		Property p = find(level.getServer(), id);
		if (p == null || !p.heldBy(player.getUUID())) {
			mine(level, player, steward, f, 0);
			return;
		}
		List<Menus.Choice> choices = new ArrayList<>();
		Component words;
		if (p.owner().isPresent()) {
			for (Rent r : Rent.values()) {
				choices.add(Menus.Choice.of(Component.translatable("landlord.jaymoskingdoms.set." + r.key(), Money.text(f, rentOf(p.price(), r))), p.rent() != r.ordinal(),
					pl -> setRent(level, pl, steward, f, id, r)));
			}
			choices.add(Menus.Choice.of(Component.translatable("landlord.jaymoskingdoms.stop_letting"), p.rent() >= 0 && p.tenant().isEmpty(),
				pl -> setRent(level, pl, steward, f, id, null)));
			choices.add(Menus.Choice.of(Component.translatable("landlord.jaymoskingdoms.tenant"), pl -> tenant(level, pl, steward, f, id)));
			choices.add(Menus.Choice.of(Component.translatable("landlord.jaymoskingdoms.sell", Money.text(propertyTown(level, p, f), refund(p))), pl -> sellBack(level, pl, steward, f, id)));
			words = Component.translatable("landlord.jaymoskingdoms.own");
		} else {
			long rent = lodgerRent(p.price());
			long today = Deeds.today(level.getServer());
			choices.add(Menus.Choice.of(Component.translatable("landlord.jaymoskingdoms.pay", Money.text(f, rent)),
				p.paidUntil() < today + (long)WEEK * AHEAD && Money.canPay(player, f, rent), pl -> payRent(level, pl, steward, f, id)));
			choices.add(Menus.Choice.of(Component.translatable("landlord.jaymoskingdoms.give_up"), pl -> giveUp(level, pl, steward, f, id)));
			words = Component.translatable("landlord.jaymoskingdoms.lodging", Math.max(0L, p.paidUntil() - today));
		}
		choices.add(Menus.Choice.of(Component.translatable("landlord.jaymoskingdoms.back"), pl -> mine(level, pl, steward, f, 0)));
		Menus.ask(player, steward, words, choices);
	}

	private static void setRent(ServerLevel level, ServerPlayer player, Mob steward, Faction f, long id, @Nullable Rent rent) {
		Property p = find(level.getServer(), id);
		if (p != null && p.ownedBy(player.getUUID())) {
			replace(level.getServer(), id, p.rent(rent == null ? -1 : rent.ordinal()));
			player.sendOverlayMessage(Component.translatable(rent == null ? "landlord.jaymoskingdoms.unlet" : "landlord.jaymoskingdoms.let", rent == null ? "" : rent.key()));
		}
		one(level, player, steward, f, id);
	}

	private static void tenant(ServerLevel level, ServerPlayer player, Mob steward, Faction f, long id) {
		Property p = find(level.getServer(), id);
		if (p != null && p.ownedBy(player.getUUID())) {
			Component who = p.tenant().isEmpty() ? Component.translatable("landlord.jaymoskingdoms.nobody") : Component.literal(p.tenantName());
			player.sendOverlayMessage(p.tenant().isEmpty() ? who : Component.translatable("landlord.jaymoskingdoms.tenant_is", who,
				Money.text(f, rentOf(p.price(), Rent.values()[Math.max(0, p.rent())]))));
		}
		one(level, player, steward, f, id);
	}

	private static void sellBack(ServerLevel level, ServerPlayer player, Mob steward, Faction f, long id) {
		Property p = find(level.getServer(), id);
		if (p == null || !p.ownedBy(player.getUUID())) {
			return;
		}
		release(level, p);
		replace(level.getServer(), id, null);
		Money.pay(player, Factions.get(level.getServer(), p.faction()), refund(p));
		say(level, player, steward, "bought_back");
	}

	/** What selling {@code p} back pays: half of what its owner paid (nothing if it was bought in creative; the price where what was paid was not kept). */
	static long refund(Property p) {
		return (p.bought() < 0L ? Money.worth(p.price()) : p.bought()) / 2L;
	}

	private static void payRent(ServerLevel level, ServerPlayer player, Mob steward, Faction f, long id) {
		Property p = find(level.getServer(), id);
		long today = Deeds.today(level.getServer());
		if (p != null && p.lodger().isPresent() && p.lodger().get().equals(player.getUUID()) && p.paidUntil() < today + (long)WEEK * AHEAD
			&& Money.charge(player, f, lodgerRent(p.price()))) {
			replace(level.getServer(), id, p.paid(Math.max(p.paidUntil(), today) + WEEK, 0L));
			player.sendOverlayMessage(Component.translatable("landlord.jaymoskingdoms.paid", Math.max(p.paidUntil(), today) + WEEK - today));
		}
		one(level, player, steward, f, id);
	}

	private static void giveUp(ServerLevel level, ServerPlayer player, Mob steward, Faction f, long id) {
		Property p = find(level.getServer(), id);
		if (p != null && p.lodger().isPresent() && p.lodger().get().equals(player.getUUID())) {
			replace(level.getServer(), id, null);
			player.sendOverlayMessage(Component.translatable("landlord.jaymoskingdoms.gave_up"));
		}
		menu(level, player, steward, f);
	}

	/** The faction {@code p} is in, whose coin it was bought in; {@code other} if it is not known. */
	private static Faction propertyTown(ServerLevel level, Property p, Faction other) {
		Faction own = Factions.get(level.getServer(), p.faction());
		return own != null ? own : other;
	}

	private static void say(ServerLevel level, ServerPlayer player, Mob steward, String key) {
		Speech.sayTo(level, steward, player, Component.translatable("landlord.jaymoskingdoms." + key + "." + level.getRandom().nextInt(2)), Speech.WHITE);
	}

	// ---- what's for sale -------------------------------------------------------------------------------------------

	/**
	 * The empty houses and shops of {@code f}'s town within {@link #REACH} of {@code steward}, nearest first: finished
	 * buildings in its works, and the pieces of the village it stands in. Only what's all in loaded land is looked at.
	 */
	private static List<Listing> forSale(ServerLevel level, Faction f, Mob steward) {
		return listings(level, f, steward.blockPosition(), Seats.structureAt(level, steward.blockPosition(), Seats::village).start());
	}

	/** A newcomer may sleep in an unclaimed home, including before the village has a faction. */
	static @Nullable BlockPos freeHouse(ServerPlayer player, ServerLevel level, @Nullable Faction f, BlockPos village) {
		// A locate result points at the start chunk, often at y=0 and outside the first piece.
		var start = Seats.structureAt(level, village, Seats::village).start();
		var chunk = level.getChunkSource().getChunkNow(village.getX() >> 4, village.getZ() >> 4);
		if (start == null && chunk != null) {
			var registry = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
			for (var entry : chunk.getAllStarts().entrySet()) {
				if (entry.getValue().isValid() && Seats.village(registry.wrapAsHolder(entry.getKey()))) {
					start = entry.getValue();
					break;
				}
			}
		}
		BlockPos centre = start == null ? village : start.getBoundingBox().getCenter();
		for (Listing l : listings(level, f, centre, start)) {
			if (!l.shop()) {
				BlockPos feet = BurnedVillage.indoorFloor(level, l.box(), false);
				if (feet != null && !heldByOther(player, feet)) {
					return feet;
				}
			}
		}
		return null;
	}

	private static List<Listing> listings(ServerLevel level, @Nullable Faction f, BlockPos centre,
		net.minecraft.world.level.levelgen.structure.@Nullable StructureStart start) {
		MinecraftServer server = level.getServer();
		List<Listing> all = new ArrayList<>();
		for (Works.Built b : f == null ? List.<Works.Built>of() : Works.of(server, f.id()).built()) {
			boolean house = b.entry().equals("house");
			if (b.ruined() != 0L || !house && Interiors.trade(b.entry()) == null) {
				continue;
			}
			BlockPos top = b.top();
			all.add(new Listing(new BlockPos(Math.min(b.min().getX(), b.max().getX()), b.min().getY(), Math.min(b.min().getZ(), b.max().getZ())),
				new BlockPos(Math.max(b.min().getX(), b.max().getX()), top.getY(), Math.max(b.min().getZ(), b.max().getZ())), !house));
		}
		if (start != null) {
			for (Seats.Building b : Seats.buildings(start)) {
				if (b.church()) {
					continue;
				}
				boolean shop = Interiors.trade(b.name()) != null || b.store();
				all.add(new Listing(new BlockPos(b.box().minX(), b.box().minY(), b.box().minZ()), new BlockPos(b.box().maxX(), b.box().maxY(), b.box().maxZ()), shop));
			}
		}
		all.sort(Comparator.comparingDouble(l -> l.box().getCenter().distSqr(centre)));
		List<Listing> out = new ArrayList<>();
		for (Listing l : all) {
			if (l.box().getCenter().distSqr(centre) > (double)REACH * REACH || overlapsAny(out, l) || overlaps(server, l.box()) || !empty(level, f, l)) {
				continue;
			}
			out.add(l);
		}
		return out;
	}

	private static boolean overlapsAny(List<Listing> done, Listing l) {
		for (Listing o : done) {
			if (o.box().intersects(l.box())) {
				return true;
			}
		}
		return false;
	}

	/** {@code box} overlaps a property already sold or let. */
	private static boolean overlaps(MinecraftServer server, BoundingBox box) {
		for (Property p : book(server).properties()) {
			if (p.box().intersects(box)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * {@code l} is empty and all in loaded land: a house with beds and nobody's home in it (no villager of the town has their bed
	 * there, no home in it taken); a shop with no bed and nobody at work in it ({@link Homemaking}'s own reading).
	 */
	private static boolean empty(ServerLevel level, @Nullable Faction f, Listing l) {
		BoundingBox box = l.box();
		BlockPos middle = box.getCenter();
		int reach = Math.max(box.getXSpan(), Math.max(box.getYSpan(), box.getZSpan())) / 2 + 1;
		if (!Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ()) || !Loaded.poiReady(level, middle, reach)) {
			return false;
		}
		boolean bed = Interiors.hasBed(level, box);
		if (l.shop()) {
			return !bed && level.getPoiManager().getInSquare(h -> h.is(PoiTypeTags.ACQUIRABLE_JOB_SITE), middle, reach, PoiManager.Occupancy.IS_OCCUPIED)
				.noneMatch(r -> box.isInside(r.getPos()));
		}
		if (!bed || level.getPoiManager().getInSquare(h -> h.is(PoiTypes.HOME), middle, reach, PoiManager.Occupancy.IS_OCCUPIED).anyMatch(r -> box.isInside(r.getPos()))) {
			return false;
		}
		for (Villager v : f == null ? level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(middle).inflate(REACH), Villager::isAlive)
			: Villages.people(level, f)) {
			GlobalPos home = McaCompat.home(v).orElse(null);
			if (home != null && home.dimension() == level.dimension() && box.isInside(home.pos())) {
				return false;
			}
		}
		return true;
	}

	/** How many solid blocks {@code box} holds (anything but air and water). */
	private static int solids(ServerLevel level, BoundingBox box) {
		int n = 0;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int y = box.minY(); y <= box.maxY(); y++) {
				for (int z = box.minZ(); z <= box.maxZ(); z++) {
					BlockState st = level.getBlockState(at.set(x, y, z));
					if (!st.isAir() && st.getFluidState().isEmpty()) {
						n++;
					}
				}
			}
		}
		return n;
	}

	// ---- the weeks -------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0L) {
			return;
		}
		Book book = book(server);
		if (book.properties().isEmpty() && book.wear().isEmpty() && book.light().isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long today = Deeds.today(server);
		boolean changed = false;
		List<Property> out = new ArrayList<>();
		for (Property p : book.properties()) {
			Property next = p;
			if (p.lodger().isPresent()) {
				next = lodging(server, p, today);
			}
			if (next != null && next.owner().isPresent() && today - next.checked() >= WEEK && Loaded.made(level, next.min().getX(), next.min().getZ(), next.max().getX(), next.max().getZ())) {
				next = weekly(level, next, today);
			}
			changed |= next != p;
			if (next != null) {
				out.add(next);
			}
		}
		Book now = changed ? new Book(List.copyOf(out), book(server).wear(), book(server).light()) : book(server);
		now = applied(server, now);
		if (!now.equals(book(server))) {
			save(server, now);
		}
	}

	/**
	 * A lodger's rent, once the paid weeks run out: paid from their bank account if it holds enough, else the lease is lost on
	 * the day it runs out. A day or two before, a lodger who will not be covered by the bank is warned (overlay).
	 */
	private static @Nullable Property lodging(MinecraftServer server, Property p, long today) {
		UUID who = p.lodger().get();
		long rent = lodgerRent(p.price());
		boolean covered = CityBank.balance(server, who) >= rent;
		if (today < p.paidUntil()) {
			ServerPlayer player = server.getPlayerList().getPlayer(who);
			if (player != null && !covered && p.paidUntil() - today <= WARN_DAYS && p.warned() != today) {
				player.sendOverlayMessage(Component.translatable("landlord.jaymoskingdoms.due", p.paidUntil() - today));
				return p.paid(p.paidUntil(), today);
			}
			return p;
		}
		if (covered) {
			CityBank.debit(server, who, rent);
			return p.paid(p.paidUntil() + WEEK, 0L);
		}
		ServerPlayer player = server.getPlayerList().getPlayer(who);
		if (player != null) {
			player.sendOverlayMessage(Component.translatable("landlord.jaymoskingdoms.lost"));
		}
		return null;
	}

	/** Property ids whose tenant was missing at the last weekly round (a shop's tenant missing twice running is gone). */
	private static final java.util.Set<Long> MISSING = new java.util.HashSet<>();

	/**
	 * Whether the tenant of {@code p}, not found loaded anywhere, has truly gone: for a house, no bed in it is anyone's home
	 * any more (its land loaded); for a shop, missing two weekly rounds running.
	 */
	private static boolean gone(ServerLevel level, Property p) {
		if (!p.shop()) {
			BoundingBox box = p.box();
			BlockPos middle = box.getCenter();
			int reach = Math.max(box.getXSpan(), Math.max(box.getYSpan(), box.getZSpan())) / 2 + 1;
			if (!Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ()) || !Loaded.poiReady(level, middle, reach)) {
				return false;
			}
			return level.getPoiManager().getInSquare(h -> h.is(PoiTypes.HOME), middle, reach, PoiManager.Occupancy.IS_OCCUPIED)
				.noneMatch(r -> box.isInside(r.getPos()));
		}
		if (MISSING.remove(p.id())) {
			return true;
		}
		MISSING.add(p.id());
		return false;
	}

	/** One week of an owned property: the tenant pays or leaves, the repairs are looked at, a new tenant may come. */
	private static Property weekly(ServerLevel level, Property p, long today) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		UUID owner = p.owner().get();
		int solid = solids(level, p.box());
		boolean broken = p.solid() > 0 && solid < p.solid() * MENDED;
		long warned = p.warned();
		Optional<UUID> tenant = p.tenant();
		String name = p.tenantName();
		// (a tenant who is gone, or discarded, and is not loaded anywhere else, is no tenant, and pays no rent)
		Villager there = null;
		if (tenant.isPresent()) {
			for (ServerLevel l : server.getAllLevels()) {
				if (l.getEntity(tenant.get()) instanceof Villager v && v.isAlive() && !v.isRemoved()) {
					there = v;
					break;
				}
			}
			if (there == null && gone(level, p)) {
				tenant = Optional.empty();
				name = "";
				warned = 0L;
			}
		}
		if (p.rent() >= 0 && tenant.isPresent() && there == null) {
			// (out of reach this week, off in land nobody has loaded: no rent, and they stay the tenant)
			return new Property(p.id(), p.faction(), p.shop(), p.min(), p.max(), p.price(), p.owner(), p.lodger(), p.paidUntil(), p.rent(), tenant, name,
				Math.max(p.solid(), solid), warned, today, p.bought());
		}
		if (p.rent() >= 0 && tenant.isPresent()) {
			Rent rent = Rent.values()[p.rent()];
			boolean leaves = random.nextFloat() < rent.leaves;
			if (broken && warned != 0L) {
				leaves = true;
			} else if (broken) {
				warned = today;
				if (there != null) {
					Speech.say(level, there, Component.translatable("landlord.jaymoskingdoms.tenant_warns." + random.nextInt(3)), Speech.YELLOW, 16.0);
				}
				ServerPlayer o = server.getPlayerList().getPlayer(owner);
				if (o != null) {
					o.sendOverlayMessage(Component.translatable("landlord.jaymoskingdoms.needs_mending", p.box().getCenter().getX(), p.box().getCenter().getZ()));
				}
			}
			if (!broken) {
				warned = 0L;
			}
			if (leaves) {
				if (there != null) {
					Speech.say(level, there, Component.translatable("landlord.jaymoskingdoms.tenant_leaves." + random.nextInt(3)), Speech.YELLOW, 16.0);
					if (!p.shop()) {
						McaCompat.leaveHome(there);
					}
				}
				tenant = Optional.empty();
				name = "";
				warned = 0L;
				ServerPlayer o = server.getPlayerList().getPlayer(owner);
				if (o != null) {
					o.sendOverlayMessage(Component.translatable(broken ? "landlord.jaymoskingdoms.left_broken" : "landlord.jaymoskingdoms.left", p.box().getCenter().getX(),
						p.box().getCenter().getZ()));
				}
			} else {
				// (the rent, whoever's about; and what it does to the landlord)
				CityBank.credit(server, owner, rentOf(p.price(), rent));
				owe(server, owner, rent);
			}
		} else if (p.rent() >= 0 && !broken && random.nextFloat() < Rent.values()[p.rent()].takers) {
			Villager moved = moveIn(level, p);
			if (moved != null) {
				tenant = Optional.of(moved.getUUID());
				name = moved.getName().getString();
				warned = 0L;
				ServerPlayer o = server.getPlayerList().getPlayer(owner);
				if (o != null) {
					o.sendOverlayMessage(Component.translatable("landlord.jaymoskingdoms.moved_in", name, p.box().getCenter().getX(), p.box().getCenter().getZ()));
				}
			}
		}
		// (more solid than before: the new best to keep up)
		return p.tenant(tenant, name).mended(Math.max(p.solid(), solid), warned, today);
	}

	/** The landlord's rent is owed in purity (high rent) or karma light (low), for when they're about. */
	private static void owe(MinecraftServer server, UUID owner, Rent rent) {
		if (rent.wear <= 0.0F && rent.light <= 0.0F) {
			return;
		}
		Book book = book(server);
		Map<String, Float> wear = new HashMap<>(book.wear()), light = new HashMap<>(book.light());
		if (rent.wear > 0.0F) {
			wear.merge(owner.toString(), rent.wear, Float::sum);
		}
		if (rent.light > 0.0F) {
			light.merge(owner.toString(), rent.light, Float::sum);
		}
		save(server, new Book(book.properties(), Map.copyOf(wear), Map.copyOf(light)));
	}

	/** What's owed by landlords who are about is put to them; the rest waits. */
	private static Book applied(MinecraftServer server, Book book) {
		if (book.wear().isEmpty() && book.light().isEmpty()) {
			return book;
		}
		Map<String, Float> wear = new HashMap<>(book.wear()), light = new HashMap<>(book.light());
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			String id = player.getUUID().toString();
			Float w = wear.remove(id);
			if (w != null) {
				Purity.landlord(player, w);
			}
			Float l = light.remove(id);
			if (l != null) {
				Karma.light(player, l, "landlord_low_rent");
			}
		}
		return new Book(book.properties(), Map.copyOf(wear), Map.copyOf(light));
	}

	/** A new tenant for {@code p}: for a house, a homeless grown villager of the town or else a new one, given a bed there; for a shop, a new villager at its door. Null if none came. */
	private static @Nullable Villager moveIn(ServerLevel level, Property p) {
		Faction f = Factions.get(level.getServer(), p.faction());
		if (f == null) {
			return null;
		}
		BoundingBox box = p.box();
		BlockPos bed = p.shop() ? null : bedIn(level, box);
		if (!p.shop() && bed == null || !Loaded.made(level, box.minX() - 4, box.minZ() - 4, box.maxX() + 4, box.maxZ() + 4)) {
			return null;
		}
		if (!p.shop()) {
			Villager homeless = homeless(level, f);
			if (homeless != null && McaCompat.homeAt(homeless, level, bed) && McaCompat.home(homeless).filter(h -> box.isInside(h.pos())).isPresent()) {
				return homeless;
			}
		}
		if (Villages.people(level, f).size() >= CROWD) {
			return null;
		}
		BlockPos at = Construction.standable(level, bed != null ? bed : box.getCenter().atY(box.minY() + 1), 3);
		Villager v = McaCompat.newVillager(level, Vec3.atBottomCenterOf(at));
		if (v == null) {
			return null;
		}
		v.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		v.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
		v.setPersistenceRequired();
		level.addFreshEntity(v);
		if (bed != null && !(McaCompat.homeAt(v, level, bed) && McaCompat.home(v).filter(h -> box.isInside(h.pos())).isPresent())) {
			if (level.getPoiManager().take(type -> type.is(PoiTypes.HOME), (type, pos) -> pos.equals(bed), bed, 1).isPresent()) {
				v.getBrain().setMemory(MemoryModuleType.HOME, GlobalPos.of(level.dimension(), bed));
			} else {
				v.discard();
				return null;
			}
		}
		return v;
	}

	/** A grown villager of {@code f} with no home, who isn't a tenant already, or null. */
	private static @Nullable Villager homeless(ServerLevel level, Faction f) {
		List<UUID> tenants = new ArrayList<>();
		for (Property q : book(level.getServer()).properties()) {
			q.tenant().ifPresent(tenants::add);
		}
		for (Villager v : Villages.people(level, f)) {
			if (!v.isBaby() && McaCompat.home(v).isEmpty() && !tenants.contains(v.getUUID()) && !(f.leader().isPresent() && f.leader().get().equals(v.getUUID()))) {
				return v;
			}
		}
		return null;
	}

	private static @Nullable BlockPos bedIn(ServerLevel level, BoundingBox box) {
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			if (level.getBlockState(p).getBlock() instanceof BedBlock) {
				return p.immutable();
			}
		}
		return null;
	}

	/** {@code p} is sold back: its tenant gives up their bed and goes. */
	private static void release(ServerLevel level, Property p) {
		if (p.tenant().isPresent() && level.getEntity(p.tenant().get()) instanceof Villager v && !p.shop()) {
			McaCompat.leaveHome(v);
		}
	}
}
