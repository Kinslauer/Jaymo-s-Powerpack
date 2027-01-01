package com.jaymoskingdoms;

import com.jaymoskingdoms.forms.Duels;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.player.gear.Relics;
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
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The great houses' swords (Andy's Mohknee pick mo-heirloom: "Each great house has one named sword. You can earn it, be left
 * it, or steal it and be hunted for it"). A great house is a standing realm of one of Mohknee's two clans ({@link BlossomClans}):
 * the clans' own and every fief sworn to them, each with a lord and a keep. Each has one katana with a name no other house's
 * sword has (while there are names), and it hangs in a frame on the wall nearest its lord's seat.
 * <ul>
 * <li><b>Earned</b>: its lord, asked about it ({@link #ACTION}), lets one the house honours stand against one of its guards in a
 * fair duel ({@link Duels}); win, and it's yours to carry.</li>
 * <li><b>Left</b>: a lord who dies leaves it to their husband or wife, or to whoever the house reveres most. It waits on the
 * wall for them.</li>
 * <li><b>Stolen</b>: it is lifted down as a painting is ({@link PaintingTheft}). Whoever has it is hunted wherever they go
 * ({@link Hunts}), at once if they were seen, else from the next day. Its guards take it back off a thief they bring down or
 * search. Handed back to the lord, the hunt is over.</li>
 * </ul>
 * It stays in the house: one earned or left goes home when its bearer dies, or if the house comes to hate them (and then it
 * counts as stolen); one stolen and not seen for {@link #LOST_TICKS} is forged again. Only one is ever the house's sword: each
 * making has a number, and a copy with an old number is only a good katana, its name gone ({@link #look}).
 */
public final class HouseBlades {
	/** "Ask About the Sword" on a lord's Interact page. */
	public static final String ACTION = "house_blade";
	/** How many names there are ({@code house_blade.jaymoskingdoms.name.N}). A sword's name is saved by its number: only add to the end. */
	static final int NAMES = 24;
	/** What it is made as: a folded steel katana. */
	static final String KATANA = "steel_katana";
	static final int SHARPNESS = 4, UNBREAKING = 3;
	/** The house honours you enough to let you fight for it; one who carries their own family's blade needs less. */
	static final int HONOURED = 400, OWN_HOUSE = 100;
	/** A lord leaves it to one the house reveres. */
	static final int REVERED = 800;
	/** What bringing it back is worth: to the thief, and to anyone else. */
	static final int BACK_THIEF = 40, BACK = 120;
	/** The guard who stands for the house: looked for this near its lord; a blow's harm, and the ticks between blows. */
	static final double GUARD_NEAR = 24.0;
	static final float HARM = 7.0F;
	static final int PACE = 18;
	static final double NEAR = 8.0;
	/** An unseen theft is traced to the thief after this; a stolen sword nobody has seen for this long is forged again (ticks). */
	static final long UNSEEN_TICKS = 24000L, LOST_TICKS = 24000L * 8;
	/** How far round the lord's seat a wall is looked for, and how long until it's looked for again if there is none. */
	static final int WALL = 7;
	static final long NO_WALL_TICKS = 20L * 60 * 5;
	/** How often players' packs are looked through (ticks). */
	static final int LOOK_TICKS = 100;
	private static final int LINES = 3;
	private static final String HOUSE = "jaymoskingdoms_house_blade", MADE = "jaymoskingdoms_house_blade_made";

	/** On its wall; on its wall and left to {@link Blade#holder}; given to them; stolen by them. */
	enum State {
		HOME, LEFT, GIVEN, STOLEN
	}

	/** A house's sword: its name, which making it is, where it is, whose hands it's in, when it was last seen, when its thief is known, who took it. */
	record Blade(int name, int made, State state, Optional<UUID> holder, long seen, long known, Optional<UUID> thief) {
		static final Codec<Blade> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("name").forGetter(Blade::name),
			Codec.INT.fieldOf("made").forGetter(Blade::made),
			Codec.INT.xmap(n -> State.values()[Math.floorMod(n, State.values().length)], State::ordinal).fieldOf("state").forGetter(Blade::state),
			UUIDUtil.CODEC.optionalFieldOf("holder").forGetter(Blade::holder),
			Codec.LONG.optionalFieldOf("seen", 0L).forGetter(Blade::seen),
			Codec.LONG.optionalFieldOf("known", 0L).forGetter(Blade::known),
			UUIDUtil.CODEC.optionalFieldOf("thief").forGetter(Blade::thief)
		).apply(i, Blade::new));

		boolean home() {
			return this.state == State.HOME || this.state == State.LEFT;
		}

		boolean with(UUID who) {
			return this.holder.filter(who::equals).isPresent();
		}

		Blade now(State state, @Nullable UUID holder, long seen, long known) {
			return new Blade(this.name, this.made, state, Optional.ofNullable(holder), seen, known, this.thief);
		}

		/** The next making of it. */
		Blade again(State state, @Nullable UUID holder) {
			return new Blade(this.name, this.made + 1, state, Optional.ofNullable(holder), 0L, 0L, Optional.empty());
		}

		Blade stolen(UUID by, long seen, long known) {
			return new Blade(this.name, this.made, State.STOLEN, Optional.of(by), seen, known, Optional.of(by));
		}
	}

	/** House (faction id) → its sword, on the Overworld. Saved. */
	static final AttachmentType<Map<String, Blade>> BLADES = AttachmentRegistry.create(JaymosKingdoms.id("house_blades"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Blade.CODEC)));
	/** The same, read once a server starts (a guard's search and a merchant ask it of every item). */
	static final Map<Integer, Blade> ALL = new HashMap<>();
	/** Houses whose hall had no wall for it → when to look again. */
	private static final Map<Integer, Long> NO_WALL = new HashMap<>();

	private HouseBlades() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			ALL.clear();
			Factions.level(server).getAttachedOrElse(BLADES, Map.of()).forEach((id, blade) -> ALL.put(Integer.parseInt(id), blade));
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ALL.clear();
			NO_WALL.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(HouseBlades::tick);
		// (a thief the house's own hunters bring down: they have it off them before anything falls)
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, damage) -> {
			if (entity instanceof ServerPlayer p && source.getEntity() != null && source.getEntity().entityTags().contains(Hunts.TAG)) {
				recovered(p);
			}
			return true;
		});
		// (one given is for a life)
		ServerPlayerEvents.AFTER_RESPAWN.register((old, now, alive) -> {
			if (!alive) {
				died(now);
			}
		});
	}

	// ---- the houses and their swords -------------------------------------------------------------------------------------

	/** {@code f} is a great house: a standing realm of a clan's, with a lord of its own. */
	static boolean house(MinecraftServer server, @Nullable Faction f) {
		return f != null && !f.fallen() && f.type().isRealm() && BlossomClans.of(server, f) != null;
	}

	static @Nullable Blade of(int house) {
		return ALL.get(house);
	}

	/** {@code f}'s sword, named now if it has none yet. */
	static Blade named(MinecraftServer server, Faction f) {
		Blade had = ALL.get(f.id());
		if (had != null) {
			return had;
		}
		Blade blade = new Blade(HouseCrests.pick(f.id(), borne(server)), 1, State.HOME, Optional.empty(), 0L, 0L, Optional.empty());
		put(server, f.id(), blade);
		return blade;
	}

	/** How many standing houses' swords bear each name. */
	private static int[] borne(MinecraftServer server) {
		int[] borne = new int[NAMES];
		ALL.forEach((id, blade) -> {
			Faction other = Factions.get(server, id);
			if (other != null && !other.fallen() && blade.name() >= 0 && blade.name() < NAMES) {
				borne[blade.name()]++;
			}
		});
		return borne;
	}

	private static void put(MinecraftServer server, int house, Blade blade) {
		ALL.put(house, blade);
		ServerLevel level = Factions.level(server);
		Map<String, Blade> saved = new HashMap<>(level.getAttachedOrElse(BLADES, Map.of()));
		saved.put(Integer.toString(house), blade);
		level.setAttached(BLADES, Map.copyOf(saved));
	}

	static MutableComponent name(int name) {
		return Component.translatable("house_blade.jaymoskingdoms.name." + Math.floorMod(name, NAMES));
	}

	/** {@code f}'s sword itself, as it is made now. */
	static ItemStack make(ServerLevel level, Faction f, Blade blade) {
		ItemStack stack = EasternArms.stack(KATANA);
		if (stack.isEmpty()) {
			stack = new ItemStack(Items.IRON_SWORD);
		}
		enchant(level, stack, SHARPNESS, UNBREAKING);
		stack.set(DataComponents.CUSTOM_NAME, name(blade.name()).withStyle(s -> s.withItalic(false).withColor(ChatFormatting.GOLD)));
		stack.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("house_blade.jaymoskingdoms.of", f.name())
			.withStyle(s -> s.withItalic(false).withColor(ChatFormatting.GRAY)))));
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			tag.putInt(HOUSE, f.id());
			tag.putInt(MADE, blade.made());
		});
		return stack;
	}

	private static void enchant(ServerLevel level, ItemStack stack, int sharpness, int unbreaking) {
		Relics.enchantment(level, Enchantments.SHARPNESS).ifPresent(h -> stack.enchant(h, sharpness));
		Relics.enchantment(level, Enchantments.UNBREAKING).ifPresent(h -> stack.enchant(h, unbreaking));
	}

	/**
	 * The blade of {@code player}'s own family, a house of Mohknee with nobody else left in it (the Family Blade start,
	 * {@link StoryKit#heirloom}): a katana, under a name no standing house's sword has.
	 */
	static ItemStack family(ServerPlayer player, Component family, int sharpness, int unbreaking) {
		ServerLevel level = player.level();
		ItemStack stack = EasternArms.stack("iron_katana");
		if (stack.isEmpty()) {
			stack = new ItemStack(Items.IRON_SWORD);
		} else {
			stack.set(DataComponents.ITEM_MODEL, JaymosKingdoms.id("family_blade"));
		}
		enchant(level, stack, sharpness, unbreaking);
		int name = HouseCrests.pick(player.getUUID().hashCode(), borne(level.getServer()));
		stack.set(DataComponents.CUSTOM_NAME, Component.translatable("item.jaymoskingdoms.heirloom", family, name(name))
			.withStyle(s -> s.withItalic(false).withColor(ChatFormatting.AQUA)));
		return stack;
	}

	/** Which house's sword {@code stack} is or was, or -1. */
	static int house(ItemStack stack) {
		CustomData data = stack.isEmpty() ? null : stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? -1 : data.copyTag().getIntOr(HOUSE, -1);
	}

	/** {@code stack} is the sword of house {@code house}, and no old making of it. */
	private static boolean real(ItemStack stack, int house, Blade blade) {
		CustomData data = stack.isEmpty() ? null : stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return false;
		}
		CompoundTag tag = data.copyTag();
		return tag.getIntOr(HOUSE, -1) == house && tag.getIntOr(MADE, 0) == blade.made();
	}

	/** {@code stack} is {@code house}'s sword, stolen: its people know it on sight, and no fence can clean it ({@link StolenGoods#known}). */
	static boolean stolenFrom(ItemStack stack, int house) {
		if (ALL.isEmpty() || house(stack) != house) {
			return false;
		}
		Blade blade = ALL.get(house);
		return blade != null && blade.state() == State.STOLEN && real(stack, house, blade);
	}

	private static boolean carries(ServerPlayer p, int house, Blade blade) {
		return p.getInventory().contains(s -> real(s, house, blade)) || real(p.containerMenu.getCarried(), house, blade);
	}

	private static void takeFrom(ServerPlayer p, int house) {
		Inventory pack = p.getInventory();
		for (int i = 0; i < pack.getContainerSize(); i++) {
			if (house(pack.getItem(i)) == house) {
				pack.setItem(i, ItemStack.EMPTY);
			}
		}
		if (house(p.containerMenu.getCarried()) == house) {
			p.containerMenu.setCarried(ItemStack.EMPTY);
		}
	}

	// ---- on its wall -----------------------------------------------------------------------------------------------------

	/** (Every few seconds while {@code f}'s seat is loaded, {@link BlossomClans}) the sword hangs by its lord's seat if it's home, and nowhere if it isn't. */
	static void tend(ServerLevel level, Faction f) {
		MinecraftServer server = level.getServer();
		if (!house(server, f)) {
			return;
		}
		Blade blade = named(server, f);
		long now = level.getGameTime();
		if (blade.state() == State.STOLEN && now - blade.seen() > LOST_TICKS) {
			put(server, f.id(), blade = blade.again(State.HOME, null));
		}
		Castle.Keep keep = Factions.keep(server, f.id());
		// (a house with no hall has no wall for it: its lord keeps it, and it can still be earned)
		if (keep == null || !level.isPositionEntityTicking(keep.throne())) {
			return;
		}
		ItemFrame hung = null;
		for (ItemFrame frame : frames(level, keep.throne())) {
			if (house(frame.getItem()) != f.id()) {
				continue;
			}
			if (blade.home() && hung == null && real(frame.getItem(), f.id(), blade)) {
				hung = frame;
			} else {
				frame.setItem(ItemStack.EMPTY, false);
			}
		}
		if (!blade.home() || hung != null || NO_WALL.getOrDefault(f.id(), 0L) > now) {
			return;
		}
		// (gone from the wall some other way than a thief's hands: the one hung now is the real one)
		Blade next = blade.again(blade.state(), blade.holder().orElse(null));
		if (hang(level, keep.throne(), make(level, f, next))) {
			put(server, f.id(), next);
		} else {
			NO_WALL.put(f.id(), now + NO_WALL_TICKS);
		}
	}

	private static List<ItemFrame> frames(ServerLevel level, BlockPos throne) {
		return level.getEntitiesOfClass(ItemFrame.class, new AABB(throne).inflate(WALL + 2), Entity::isAlive);
	}

	/** {@code stack} in a frame on the wall nearest over {@code throne}: an empty frame already there, or a new one. */
	static boolean hang(ServerLevel level, BlockPos throne, ItemStack stack) {
		for (ItemFrame frame : frames(level, throne)) {
			if (frame.getItem().isEmpty() && frame.entityTags().contains(HOUSE)) {
				frame.setItem(stack, false);
				return true;
			}
		}
		List<BlockPos> spots = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(throne.offset(-WALL, 1, -WALL), throne.offset(WALL, 4, WALL))) {
			if (level.getBlockState(p).isAir()) {
				spots.add(p.immutable());
			}
		}
		BlockPos over = throne.above(2);
		spots.sort(Comparator.comparingDouble(p -> p.distSqr(over)));
		for (BlockPos p : spots) {
			for (Direction out : Direction.Plane.HORIZONTAL) {
				BlockPos wall = p.relative(out.getOpposite());
				if (!level.getBlockState(wall).isFaceSturdy(level, wall, out)) {
					continue;
				}
				ItemFrame frame = new ItemFrame(level, p, out);
				if (frame.survives()) {
					frame.addTag(HOUSE);
					frame.setItem(stack, false);
					level.addFreshEntity(frame);
					return true;
				}
			}
		}
		return false;
	}

	/** The house whose sword hangs in {@code entity}, or null: a frame with one in it, that house still standing. */
	static @Nullable Faction hungIn(@Nullable Entity entity) {
		if (ALL.isEmpty() || !(entity instanceof ItemFrame frame) || !(entity.level() instanceof ServerLevel level)) {
			return null;
		}
		int id = house(frame.getItem());
		Blade blade = id < 0 ? null : ALL.get(id);
		Faction f = blade == null || !blade.home() || !real(frame.getItem(), id, blade) ? null : Factions.get(level.getServer(), id);
		return f == null || f.fallen() ? null : f;
	}

	/** (From {@link PaintingTheft}) {@code player} has {@code f}'s sword down off its wall: theirs by right, or stolen. */
	static void lifted(ServerLevel level, ServerPlayer player, ItemFrame frame, Faction f) {
		MinecraftServer server = level.getServer();
		Blade blade = named(server, f);
		ItemStack stack = frame.getItem().copy();
		frame.setItem(ItemStack.EMPTY, false);
		Money.give(player, stack);
		level.playSound(null, frame.blockPosition(), SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.PLAYERS, 1.0F, 0.8F);
		long now = Factions.level(server).getGameTime();
		if (rightful(server, f, blade, player)) {
			put(server, f.id(), blade.now(State.GIVEN, player.getUUID(), now, 0L));
			return;
		}
		boolean seen = !Theft.crimeWitnesses(level, f, player).isEmpty();
		stolen(server, f, blade, player, seen ? now : now + UNSEEN_TICKS);
		Theft.commit(player, level, f, Theft.Crime.TAKE, frame.blockPosition(), Theft.Weight.HEAVY, true);
	}

	/** It was left to {@code player}, or they rule the house. */
	private static boolean rightful(MinecraftServer server, Faction f, Blade blade, ServerPlayer player) {
		return blade.state() == State.LEFT && blade.with(player.getUUID()) || Crowns.rules(server, f, player.getUUID());
	}

	private static void stolen(MinecraftServer server, Faction f, Blade blade, ServerPlayer by, long known) {
		ServerLevel home = Factions.level(server);
		put(server, f.id(), blade.stolen(by.getUUID(), home.getGameTime(), known));
		JaymosKingdoms.LOGGER.info("The sword of {} was stolen by {}", f.name(), by.getName().getString());
		for (Faction any : Factions.all(server)) {
			if (house(server, any)) {
				TownCrier.town(home, any, "house_blade_stolen", name(blade.name()), Component.literal(f.name()));
			}
		}
	}

	// ---- out in the world ------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (ALL.isEmpty() || Factions.level(server).getGameTime() % LOOK_TICKS != 7) {
			return;
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			look(server, p);
		}
		for (Map.Entry<Integer, Blade> e : List.copyOf(ALL.entrySet())) {
			Blade blade = e.getValue();
			if (blade.state() != State.GIVEN) {
				continue;
			}
			ServerPlayer p = blade.holder().map(server.getPlayerList()::getPlayer).orElse(null);
			Faction f = Factions.get(server, e.getKey());
			if (p != null && f != null && !f.fallen() && Reputation.get(p, f.id()) <= Reputation.HOSTILE) {
				// (they've turned on the house that gave it: it's wanted back)
				stolen(server, f, blade, p, Factions.level(server).getGameTime());
			}
		}
	}

	/** What swords of the houses' {@code p} carries: an old making loses its name, and one that should be on its wall is stolen. */
	static void look(MinecraftServer server, ServerPlayer p) {
		Inventory pack = p.getInventory();
		long now = Factions.level(server).getGameTime();
		for (int i = 0; i < pack.getContainerSize(); i++) {
			ItemStack stack = pack.getItem(i);
			int house = house(stack);
			if (house < 0) {
				continue;
			}
			Blade blade = ALL.get(house);
			if (blade == null || !real(stack, house, blade)) {
				plain(stack);
				continue;
			}
			Faction f = Factions.get(server, house);
			if (f == null || f.fallen() || p.isCreative()) {
				continue;
			}
			if (blade.home()) {
				// (knocked off the wall, by an arrow or a blast, and picked up)
				if (rightful(server, f, blade, p)) {
					put(server, house, blade.now(State.GIVEN, p.getUUID(), now, 0L));
				} else {
					stolen(server, f, blade, p, now + UNSEEN_TICKS);
				}
			} else if (blade.state() == State.STOLEN) {
				// (whoever has it is the one they're after)
				put(server, house, blade.now(State.STOLEN, p.getUUID(), now, blade.with(p.getUUID()) ? blade.known() : Math.max(blade.known(), now + UNSEEN_TICKS)));
			}
		}
	}

	private static void plain(ItemStack stack) {
		stack.remove(DataComponents.CUSTOM_NAME);
		stack.remove(DataComponents.LORE);
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			tag.remove(HOUSE);
			tag.remove(MADE);
		});
	}

	/** The house whose stolen sword {@code p} has (or had last), if it knows that by now; null for none ({@link Hunts}). */
	static @Nullable Faction robbed(MinecraftServer server, ServerPlayer p) {
		if (ALL.isEmpty()) {
			return null;
		}
		long now = Factions.level(server).getGameTime();
		for (Map.Entry<Integer, Blade> e : ALL.entrySet()) {
			Blade blade = e.getValue();
			if (blade.state() == State.STOLEN && blade.with(p.getUUID()) && now >= blade.known()) {
				Faction f = Factions.get(server, e.getKey());
				if (f != null && !f.fallen()) {
					return f;
				}
			}
		}
		return null;
	}

	/** The hunters have {@code p} down: every stolen sword of their house's that they carry goes home. */
	static void recovered(ServerPlayer p) {
		MinecraftServer server = p.level().getServer();
		Faction from = Hunts.from(server, p.getUUID());
		Blade blade = from == null ? null : ALL.get(from.id());
		if (blade != null && blade.state() == State.STOLEN && carries(p, from.id(), blade)) {
			takeFrom(p, from.id());
			home(server, from);
		}
	}

	/** {@code f}'s sword is back with it: on its wall as soon as the hall is next looked to. The one that was out is no longer it. */
	static void home(MinecraftServer server, Faction f) {
		put(server, f.id(), named(server, f).again(State.HOME, null));
		NO_WALL.remove(f.id());
	}

	private static void died(ServerPlayer p) {
		MinecraftServer server = p.level().getServer();
		for (Map.Entry<Integer, Blade> e : List.copyOf(ALL.entrySet())) {
			Faction f = e.getValue().state() == State.GIVEN && e.getValue().with(p.getUUID()) ? Factions.get(server, e.getKey()) : null;
			if (f != null && !f.fallen()) {
				home(server, f);
			}
		}
	}

	// ---- left ------------------------------------------------------------------------------------------------------------

	/** {@code f}'s lord {@code ruler} died ({@code killer}, if a player's hand did it, gets nothing): who the sword is left to. */
	static void leave(ServerLevel level, Faction f, LivingEntity ruler, @Nullable ServerPlayer killer) {
		MinecraftServer server = level.getServer();
		if (!house(server, f) || !named(server, f).home()) {
			return;
		}
		ServerPlayer heir = null;
		int most = REVERED - 1;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p == killer || p.isSpectator()) {
				continue;
			}
			int worth = ruler instanceof Villager v && McaCompat.kinOf(v, p.getUUID()) == McaCompat.PARTNER ? Integer.MAX_VALUE : Reputation.get(p, f.id());
			if (worth > most) {
				heir = p;
				most = worth;
			}
		}
		if (heir == null) {
			return;
		}
		Blade blade = named(server, f);
		put(server, f.id(), blade.now(State.LEFT, heir.getUUID(), 0L, 0L));
		Post.report(heir.getUUID(), Component.translatable("message.jaymoskingdoms.house_blade.left", ruler.getDisplayName(), name(blade.name()), f.name())
			.withStyle(ChatFormatting.GOLD));
	}

	// ---- asked for -------------------------------------------------------------------------------------------------------

	private static @Nullable Faction lordOf(ServerPlayer player, LivingEntity v) {
		if (!Rulers.is(v) || v.distanceTo(player) > NEAR) {
			return null;
		}
		Faction f = Factions.get(player.level().getServer(), Rulers.faction(v));
		return house(player.level().getServer(), f) ? f : null;
	}

	/** {@code v} is the lord of a great house, near enough to ask about its sword. */
	static boolean offers(ServerPlayer player, LivingEntity v) {
		return lordOf(player, v) != null;
	}

	/** {@code player} pressed "Ask About the Sword" on lord {@code v}. */
	static void talk(ServerPlayer player, PathfinderMob v) {
		Faction f = lordOf(player, v);
		if (f == null) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		Blade blade = named(server, f);
		UUID id = player.getUUID();
		if (blade.state() == State.STOLEN) {
			if (carries(player, f.id(), blade)) {
				ask(player, v, "stolen", blade, "give_back", q -> giveBack(q, v, f.id()));
			} else {
				say(player, v, "gone", blade);
			}
		} else if (blade.state() == State.GIVEN) {
			if (blade.with(id) && carries(player, f.id(), blade)) {
				ask(player, v, "yours", blade, "give_back", q -> giveBack(q, v, f.id()));
			} else {
				say(player, v, blade.with(id) ? "where" : "lent", blade);
			}
		} else if (rightful(server, f, blade, player)) {
			give(player, f);
			say(player, v, "left", blade);
		} else if (Reputation.get(player, f.id()) < (StoryKit.holdsHeirloom(player) ? OWN_HOUSE : HONOURED)) {
			say(player, v, "not_yet", blade);
		} else {
			ask(player, v, StoryKit.holdsHeirloom(player) ? "fight_kin" : "fight", blade, "fight", q -> fight(q, v, f.id()));
		}
	}

	private static void ask(ServerPlayer player, PathfinderMob v, String line, Blade blade, String choice, java.util.function.Consumer<ServerPlayer> then) {
		Menus.ask(player, v, line(player, line, blade), List.of(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.house_blade." + choice), then),
			Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.house_blade.leave"), q -> {
			})));
	}

	private static void say(ServerPlayer player, PathfinderMob v, String line, Blade blade) {
		Speech.tell(player.level(), v, player, line(player, line, blade), Speech.WHITE);
	}

	private static Component line(ServerPlayer player, String line, Blade blade) {
		return Component.translatable("talk.jaymoskingdoms.house_blade." + line + "." + player.getRandom().nextInt(LINES), name(blade.name()));
	}

	/** {@code player} puts {@code house}'s sword back in its lord's hands. */
	static void giveBack(ServerPlayer player, PathfinderMob v, int house) {
		Faction f = lordOf(player, v);
		Blade blade = f == null || f.id() != house ? null : ALL.get(house);
		if (blade == null || blade.home() || !carries(player, house, blade)) {
			return;
		}
		boolean thief = blade.state() == State.STOLEN;
		takeFrom(player, house);
		home(player.level().getServer(), f);
		if (thief) {
			Reputation.change(player, f, blade.thief().filter(player.getUUID()::equals).isPresent() ? BACK_THIEF : BACK);
		}
		say(player, v, "back", blade);
	}

	/** The guard who stands for {@code f} beside its lord {@code v}: a sword master if there is one; null: nobody fit to. */
	static @Nullable PathfinderMob champion(ServerLevel level, PathfinderMob v, Faction f) {
		return level.getEntitiesOfClass(PathfinderMob.class, v.getBoundingBox().inflate(GUARD_NEAR), m -> {
			Faction serves = m == v || !m.isAlive() || Downed.isDowned(m) || GuardKit.archer(m) ? null : GuardKit.serves(m);
			return serves != null && serves.id() == f.id();
		}).stream().min(Comparator.<PathfinderMob>comparingInt(m -> BlossomClans.kensei(m) ? 0 : 1).thenComparingDouble(m -> m.distanceToSqr(v))).orElse(null);
	}

	private static void fight(ServerPlayer player, PathfinderMob v, int house) {
		Faction f = lordOf(player, v);
		Blade blade = f == null || f.id() != house ? null : ALL.get(house);
		if (blade == null || blade.state() != State.HOME) {
			return;
		}
		ServerLevel level = player.level();
		PathfinderMob guard = champion(level, v, f);
		if (guard == null || !Duels.bout(level, player, guard, HARM, PACE, outcome -> fought(player, house, outcome))) {
			say(player, v, "nobody", blade);
		}
	}

	/** The duel for {@code house}'s sword is over. */
	static void fought(ServerPlayer player, int house, Duels.Outcome outcome) {
		Faction f = Factions.get(player.level().getServer(), house);
		Blade blade = ALL.get(house);
		if (outcome != Duels.Outcome.WON || f == null || f.fallen() || blade == null || blade.state() != State.HOME) {
			return;
		}
		give(player, f);
		Post.report(player.getUUID(), Component.translatable("message.jaymoskingdoms.house_blade.earned", name(blade.name()), f.name()).withStyle(ChatFormatting.GOLD));
	}

	/** {@code f}'s sword is {@code player}'s to carry. (The one on the wall comes down when the hall is next looked to, {@link #tend}.) */
	static void give(ServerPlayer player, Faction f) {
		MinecraftServer server = player.level().getServer();
		Blade next = named(server, f).again(State.GIVEN, player.getUUID());
		put(server, f.id(), next);
		Money.give(player, make(Factions.level(server), f, next));
	}
}
