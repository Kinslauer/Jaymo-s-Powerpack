package com.jaymospowers.wreaths;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.HeavyBlood;
import com.jaymospowers.core.Meditate;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.zfighter.incursion.Orchestrator;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Farwatch's sigil wreaths: which of the nine are out in the world, whether one works for its wearer, and the charge it carries.
 * <ul>
 * <li><b>One of each.</b> A wreath that falls is given an id of its own, and the world remembers it ({@link #OUT}, kept as the Xeno-Band's
 * count is). While it's out, no star holds another. Destroyed, it goes back up, and a later star may hold it again. A wreath that isn't the
 * one the world remembers is only a copy ({@link #SPARE}) and does nothing.</li>
 * <li><b>Worn and bonded</b>, in the amulet slot, so one at a time. It works beside a power, but a wearer who has none gets all of it, and one who has gets
 * {@link #WITH_POWER} of it. The Solmeri's blood turns every wreath away but the white one, and the white one asks more of anybody else
 * ({@link WreathRanks#worthy}). What each does is its {@link WreathKit}.</li>
 * <li><b>The longer it's worn</b> the stronger it is, and others' wreaths near bear on it ({@link WreathRanks}).</li>
 * <li><b>Charge</b>, on the wreath itself: spent by its powers, back slowly while its wearer sits, meditates or lies down out of a fight, full
 * after a good night, and {@link #DEATH_LOSS} of it gone when its wearer dies.</li>
 * </ul>
 */
public final class SigilWreaths {
	// ---- tuning ----
	/** The most charge a wreath holds. */
	public static final int CAPACITY = 1000;
	/** How often the worn wreaths are looked at (ticks), and how often a resting wearer's wreath gains {@link #REST_GAIN}. */
	static final int BEAT = 20, REST_EVERY = 100;
	/** Empty to full in about 17 minutes of sitting. */
	static final int REST_GAIN = 5;
	/** How long since the last blow counts as out of a fight (ticks). */
	static final int CALM = 200;
	/** The share of a wreath's strength its wearer gets beside a power of their own. */
	public static final float WITH_POWER = 0.6F;
	/** The share of its charge a wreath loses when its wearer dies. */
	static final float DEATH_LOSS = 0.25F;
	/** Chance a broken star holds a wreath, when one of ours is nowhere in the world. */
	public static final float STAR_CHANCE = 0.25F;
	/** How often the time a wreath has been worn is counted (ticks), and how often a friend's Azure Hope feeds Resolve, and by how much. */
	static final int COUNT_EVERY = 200, FEED_EVERY = 100, FEED_GAIN = 4;
	/** What a breath under water takes: one is needed about every seven seconds. */
	static final int BREATH_COST = 2;

	/** Custom data on a wreath: its own id, its charge (full when it has none written), and the mark of a copy. */
	static final String ID = "jaymos_wreath", CHARGE = "jaymos_wreath_charge", SPARE = "jaymos_wreath_spare";
	/** Custom data on Crimson Wrath: the bond it has clung for already, so one a priest has freed stays free till it's bonded afresh. */
	private static final String CLUNG = "jaymos_wreath_clung";

	/** On the overworld: the wreaths out in the world, each with the id of the one that counts (saved). */
	public static final AttachmentType<Map<String, UUID>> OUT = AttachmentRegistry.create(JaymosPowers.id("sigil_wreaths"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, UUIDUtil.CODEC)));

	private static final Map<SigilWreath, SigilWreathItem> ITEMS = new EnumMap<>(SigilWreath.class);
	/** Who has just put a wreath on themselves: its suit comes with it. */
	private static final java.util.Set<UUID> PUT_ON = new java.util.HashSet<>();
	private static final Map<SigilWreath, WreathKit> KITS = new EnumMap<>(Map.of(SigilWreath.RESOLVE, new ResolveWreath(), SigilWreath.HOPE, new HopeWreath(),
		SigilWreath.WRATH, new WrathWreath(), SigilWreath.DREAD, new DreadWreath(), SigilWreath.AVARICE, new AvariceWreath(),
		SigilWreath.MERCY, new MercyWreath(), SigilWreath.DEVOTION, new DevotionWreath(), SigilWreath.ECLIPSE, new EclipseWreath(),
		SigilWreath.DAWN, new DawnWreath()));

	private SigilWreaths() {
	}

	/** Called before {@link Baubles} drops a dead player's baubles, so the charge a death costs is off the wreath first. */
	public static void init() {
		for (SigilWreath wreath : SigilWreath.values()) {
			register(wreath);
		}
		WreathShapes.init();
		WreathHolds.init();
		WreathAllies.init();
		WreathCalls.init();
		WreathKeepers.init();
		WreathBeam.init();
		WreathBlocks.init();
		WreathFlight.init();
		WreathDuel.init();
		WreathEchoes.init();
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !(entity instanceof ServerPlayer player && DawnWreath.saves(player, source)));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			HopeWreath.tick(server);
			ResolveWreath.tick();
			WrathWreath.tick();
			WreathHolds.tick();
			WreathAllies.tick(server);
			WreathCalls.tick(server);
			WreathKeepers.tick(server);
			WreathBeam.tick(server);
			WreathDuel.tick(server);
			WreathEchoes.tick(server);
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				WreathSuit.tick(player);
				WreathFlight.tick(player);
			}
			if (server.getTickCount() % BEAT == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					beat(player, server.getTickCount());
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			PUT_ON.clear();
			HopeWreath.clear();
			ResolveWreath.clear();
			WrathWreath.clear();
			AvariceWreath.clear();
			WreathHolds.clear();
			WreathAllies.clear();
			WreathCalls.clear();
			WreathKeepers.clear();
			WreathBeam.clear();
			WreathFlight.clear();
			WreathDuel.clear();
			WreathEchoes.clear();
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				died(player);
				AvariceWreath.died(player);
			}
		});
		// (one picked up leaves an emptied stack behind: not destroyed)
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof ItemEntity item && entity.getRemovalReason() != null && entity.getRemovalReason().shouldDestroy()) {
				destroyed(level.getServer(), item.getItem());
			}
		});
	}

	private static void register(SigilWreath wreath) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(wreath.id));
		ITEMS.put(wreath, Baubles.add(Registry.register(BuiltInRegistries.ITEM, key,
			new SigilWreathItem(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.EPIC).fireResistant(), wreath))));
	}

	/** The item {@code wreath} is (null only before {@link #init}). */
	public static @Nullable SigilWreathItem item(SigilWreath wreath) {
		return ITEMS.get(wreath);
	}

	// ---- one of each ---------------------------------------------------------------------------------------------------

	private static Map<String, UUID> out(MinecraftServer server) {
		Map<String, UUID> out = server.overworld().getAttached(OUT);
		return out == null ? Map.of() : out;
	}

	/** The id of the one {@code wreath} that's out in the world, or null. */
	static @Nullable UUID one(MinecraftServer server, SigilWreath wreath) {
		return out(server).get(wreath.id);
	}

	/** Whether {@code wreath} is nowhere in the world, so a star may hold it. */
	public static boolean available(MinecraftServer server, SigilWreath wreath) {
		return !out(server).containsKey(wreath.id);
	}

	/** Has the world remember {@code id} as the one {@code wreath}, or none (null). */
	static void remember(MinecraftServer server, SigilWreath wreath, @Nullable UUID id) {
		Map<String, UUID> out = new HashMap<>(out(server));
		if (id == null) {
			out.remove(wreath.id);
		} else {
			out.put(wreath.id, id);
		}
		WreathKeepers.parted(server, wreath);
		server.overworld().setAttached(OUT, Map.copyOf(out));
	}

	/** The one {@code wreath}, new and out in the world from now on; empty if it is out already. */
	public static ItemStack bring(MinecraftServer server, SigilWreath wreath) {
		SigilWreathItem item = item(wreath);
		if (item == null || !available(server, wreath)) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = new ItemStack(item);
		UUID id = UUID.randomUUID();
		write(stack, id, false);
		remember(server, wreath, id);
		return stack;
	}

	/**
	 * Settles whether a worn wreath is the one the world remembers. With none remembered it becomes the one (it came some other way than a
	 * star); with another remembered it is marked as a copy.
	 */
	static void settle(MinecraftServer server, SigilWreath wreath, ItemStack stack) {
		UUID mine = idOf(stack), one = out(server).get(wreath.id);
		if (one == null) {
			mine = mine == null ? UUID.randomUUID() : mine;
			remember(server, wreath, mine);
			one = mine;
		}
		boolean spare = !one.equals(mine);
		if (spare != Bonds.has(stack, SPARE) || !spare && !mine.equals(idOf(stack))) {
			write(stack, mine, spare);
		}
	}

	private static void write(ItemStack stack, @Nullable UUID id, boolean spare) {
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			if (id != null) {
				tag.putString(ID, id.toString());
			}
			if (spare) {
				tag.putBoolean(SPARE, true);
			} else {
				tag.remove(SPARE);
			}
		});
	}

	static @Nullable UUID idOf(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		String id = data == null ? "" : data.copyTag().getStringOr(ID, "");
		try {
			return id.isEmpty() ? null : UUID.fromString(id);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** A dropped {@code stack} was destroyed: if it was the one wreath, it's back among the stars. */
	static void destroyed(MinecraftServer server, ItemStack stack) {
		if (stack.getItem() instanceof SigilWreathItem item) {
			UUID id = idOf(stack);
			if (id != null && id.equals(out(server).get(item.wreath.id))) {
				remember(server, item.wreath, null);
			}
		}
	}

	/** A star broken at {@code pos}: whether it held a wreath, which then lies there. */
	public static boolean fromStar(ServerLevel level, BlockPos pos, RandomSource random) {
		if (random.nextFloat() >= STAR_CHANCE) {
			return false;
		}
		List<SigilWreath> free = new ArrayList<>();
		for (SigilWreath wreath : ITEMS.keySet()) {
			if (available(level.getServer(), wreath) && !WreathCalls.onItsWay(level.getServer(), wreath) && !WreathKeepers.has(level.getServer(), wreath)
				&& (wreath != SigilWreath.DAWN || awaited(level.getServer())) && (wreath != SigilWreath.ECLIPSE || !gatekeepers(level.getServer()))) {
				free.add(wreath);
			}
		}
		return !free.isEmpty() && fall(level, pos, free.get(random.nextInt(free.size())));
	}

	/** Whether Ashen Eclipse is the Gatekeeper's (Jaymo's Kingdoms, {@code starlight.boss.TheGatekeeper}) till somebody beats him for it: no star holds it while he lives. */
	static boolean gatekeepers(MinecraftServer server) {
		return KingdomsCompat.loaded() && !Orchestrator.gone(server);
	}

	/** Whether anybody is here for Starlight Dawn: it never falls where nobody could wear it. */
	private static boolean awaited(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (WreathRanks.worthy(player)) {
				return true;
			}
		}
		return false;
	}

	/** Leaves the one {@code wreath} at {@code pos}; false if it's out in the world already. */
	static boolean fall(ServerLevel level, BlockPos pos, SigilWreath wreath) {
		ItemStack stack = bring(level.getServer(), wreath);
		if (stack.isEmpty()) {
			return false;
		}
		Block.popResource(level, pos, stack);
		Vec3 at = Vec3.atCenterOf(pos);
		MagicFx.ring(level, at.add(0.0, -0.4, 0.0), 5.0F, wreath.color);
		MagicFx.orb(level, at, 0.5F, wreath.color, 40);
		level.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 1.0F, 1.3F);
		return true;
	}

	// ---- worn ----------------------------------------------------------------------------------------------------------

	/**
	 * The worn {@code wreath} (the live stack) if it does anything for {@code player}, else empty. Either side; on a client, for the local
	 * player. In creative a wreath works unbonded, as every bauble does, and so does a copy.
	 */
	public static ItemStack worn(Player player, SigilWreath wreath) {
		SigilWreathItem item = item(wreath);
		if (item == null || player.isSpectator() || com.jaymospowers.core.Silence.is(player)) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = Baubles.wornStack(player, item);
		if (stack.isEmpty() || Bonds.has(stack, SPARE) && !player.isCreative() || refused(player, wreath)) {
			return ItemStack.EMPTY;
		}
		return stack;
	}

	/** Whether {@code player}'s worn wreath keeps them breathing in deep space (spending a little charge every few seconds). */
	public static boolean breathesInSpace(ServerPlayer player) {
		SigilWreath wreath = working(player);
		if (wreath == null) {
			return false;
		}
		if (player.isCreative()) {
			return true;
		}
		ItemStack stack = worn(player, wreath);
		if (charge(stack) < BREATH_COST) {
			return false;
		}
		if (player.level().getServer().getTickCount() % 100 == 0) {
			addCharge(stack, -BREATH_COST);
		}
		return true;
	}

	/** The wreath that works for {@code player} now, or null (either side, as {@link #worn}). */
	public static @Nullable SigilWreath working(Player player) {
		for (SigilWreath wreath : ITEMS.keySet()) {
			if (!worn(player, wreath).isEmpty()) {
				return wreath;
			}
		}
		return null;
	}

	// ---- the skill bar -------------------------------------------------------------------------------------------------

	/** What the worn wreath puts on the skill bar, whatever is in hand: its powers, then its suit (either side). */
	public static List<String> moves(Player player) {
		SigilWreath wreath = working(player);
		if (wreath == null) {
			return List.of();
		}
		List<String> moves = new ArrayList<>(KITS.get(wreath).moves());
		moves.add(WreathSuit.MOVE);
		moves.add(WreathBeam.MOVE);
		moves.addAll(WreathDuel.moves());
		moves.add(WreathEchoes.MOVE);
		return moves;
	}

	/** Whether {@code move} comes with any wreath, not one of the nine's own. */
	public static boolean shared(String move) {
		return WreathSuit.MOVE.equals(move) || WreathBeam.MOVE.equals(move) || WreathDuel.owns(move) || WreathEchoes.MOVE.equals(move);
	}

	public static boolean owns(String move) {
		if (shared(move)) {
			return true;
		}
		for (WreathKit kit : KITS.values()) {
			if (kit.moves().contains(move)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * {@code move} cast from the bar; whether it went (if not, it costs nothing and the bar's wait doesn't start). Blood and death are the
	 * forbidden arts, so Avarice's and Eclipse's are a crime where a realm's people see them.
	 */
	public static boolean cast(ServerPlayer player, String move) {
		SigilWreath wreath = working(player);
		if (wreath == null || !player.isAlive() || Downed.isDowned(player) || WreathHolds.is(player, WreathHolds.Kind.CRYSTAL)) {
			return false;
		}
		ItemStack stack = worn(player, wreath);
		if (WreathSuit.MOVE.equals(move)) {
			return WreathSuit.toggle(player, wreath, stack);
		}
		if (WreathBeam.MOVE.equals(move)) {
			return WreathBeam.toggle(player, wreath, stack);
		}
		if (WreathEchoes.MOVE.equals(move)) {
			return WreathEchoes.cast(player, wreath, stack);
		}
		if (WreathDuel.owns(move)) {
			return WreathDuel.cast(player, wreath, stack, move);
		}
		WreathKit kit = KITS.get(wreath);
		if (!kit.moves().contains(move)) {
			return false;
		}
		int price = price(player, wreath, kit.cost(move));
		if (!player.isCreative() && charge(stack) < price) {
			tooLow(player, stack);
			return false;
		}
		if (!kit.cast(new WreathKit.Cast(player, player.level(), strength(player)), move)) {
			player.sendOverlayMessage(Component.translatable(kit.idle(move)).withStyle(ChatFormatting.GRAY));
			return false;
		}
		if (!player.isCreative()) {
			addCharge(stack, -price);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath.left", stack.getHoverName(), SigilWreathItem.percent(stack))
				.withColor(wreath.color));
		}
		if (wreath == SigilWreath.AVARICE || wreath == SigilWreath.ECLIPSE) {
			KingdomsCompat.call("ForbiddenArts", "wreath", new Class<?>[] {ServerPlayer.class, boolean.class}, null, player, wreath == SigilWreath.AVARICE);
		}
		return true;
	}

	/** What a power of {@code wreath}'s that costs {@code cost} takes from {@code player}. */
	static int price(Player player, SigilWreath wreath, int cost) {
		return Mth.ceil(cost * WreathRanks.cheaper(player, wreath) * (wreath == SigilWreath.RESOLVE ? ResolveWreath.THRIFT : 1.0F) - 0.001F);
	}

	/** Tells {@code player} the wreath hasn't the charge for that. */
	static void tooLow(ServerPlayer player, ItemStack stack) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath.low", stack.getHoverName()).withStyle(ChatFormatting.GRAY));
	}

	/** Whether {@code wreath} won't have {@code player}: the Solmeri's blood turns all but the white one away, and that one asks them to be {@link WreathRanks#worthy}. */
	static boolean refused(Player player, SigilWreath wreath) {
		return wreath == SigilWreath.DAWN ? !player.isCreative() && !WreathRanks.worthy(player) : HeavyBlood.is(player);
	}

	/** How much of a wreath {@code player} gets: all of it without a power, {@link #WITH_POWER} beside one. */
	public static float share(Player player) {
		return Powers.of(player) == null ? 1.0F : WITH_POWER;
	}

	/** How strong the wreath that works for {@code player} is: their {@link #share}, their rank with it, and who's near ({@link WreathRanks}). */
	public static float strength(Player player) {
		SigilWreath wreath = working(player);
		return wreath == null ? share(player) : share(player) * WreathRanks.stronger(player, wreath) * WreathRanks.company(player, wreath);
	}

	/** Whether {@code stack} is Crimson Wrath with Azure Hope near its wearer, which makes it let go (either side). */
	public static boolean loosened(Player player, ItemStack stack) {
		return stack.getItem() instanceof SigilWreathItem item && item.wreath == SigilWreath.WRATH && WreathRanks.near(player, SigilWreath.HOPE, false);
	}

	/**
	 * Crimson Wrath won't come off once it has bonded: the clinging curse, put on it once for each bond. A priest lifts it as they do any,
	 * or Azure Hope near makes it let go ({@link #loosened}). Without Kingdoms there are no priests, and it doesn't cling.
	 */
	private static void cling(ServerPlayer player, ItemStack stack) {
		UUID bond = KingdomsCompat.loaded() && Bonds.bonded(player, stack) ? Bonds.idOf(stack) : null;
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (bond != null && data != null && !bond.toString().equals(data.copyTag().getStringOr(CLUNG, ""))) {
			CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
				tag.putString(CLUNG, bond.toString());
				tag.putString(Bonds.CURSE, "clinging");
			});
		}
	}

	/** Every {@link #BEAT} ticks, for each player. */
	static void beat(ServerPlayer player, int tick) {
		if (!player.isAlive()) {
			return;
		}
		for (ItemStack stack : Baubles.worn(player)) {
			if (stack.getItem() instanceof SigilWreathItem item) {
				if (!player.isCreative()) {
					// (a creative player tries wreaths out: theirs aren't the world's)
					if (WreathCalls.left(player.level().getServer(), stack)) {
						WreathCalls.vanish(player, stack, item.wreath);
						continue;
					}
					settle(player.level().getServer(), item.wreath, stack);
					if (item.wreath == SigilWreath.WRATH) {
						cling(player, stack);
					}
				}
				if (tick % REST_EVERY == 0 && resting(player) && !WreathSuit.on(player)) {
					addCharge(stack, REST_GAIN);
				}
			}
		}
		passive(player, tick);
		WreathBlocks.recharge(player);
	}

	/** {@code player} has put {@code stack} on, by hand or from the wheel of slots: if it's a wreath, its suit comes with it. */
	public static void putOn(Player player, ItemStack stack) {
		if (player instanceof ServerPlayer && stack.getItem() instanceof SigilWreathItem) {
			PUT_ON.add(player.getUUID());
		}
	}

	/** What the wreath that works for {@code player} does by itself, and the time they've worn it. */
	static void passive(ServerPlayer player, int tick) {
		SigilWreath wreath = working(player);
		if (wreath == null || Downed.isDowned(player)) {
			return;
		}
		ItemStack stack = worn(player, wreath);
		if (PUT_ON.remove(player.getUUID())) {
			// (or once it has bonded, the first time)
			WreathSuit.puts(player, wreath, stack);
		}
		KITS.get(wreath).passive(player, stack, tick);
		if (charge(stack) >= BREATH_COST && WreathWork.breathe(player) && !player.isCreative()) {
			addCharge(stack, -BREATH_COST);
		}
		if (tick % COUNT_EVERY == 0 && !player.isCreative()) {
			WreathRanks.worn(player, wreath, COUNT_EVERY / 20);
		}
		if (wreath == SigilWreath.RESOLVE && tick % FEED_EVERY == 0 && charge(stack) < CAPACITY && WreathRanks.near(player, SigilWreath.HOPE, true)) {
			addCharge(stack, FEED_GAIN);
			WreathWork.motes(player.level(), player, SigilWreath.HOPE.color, 2);
		}
	}

	/** Sitting, meditating or lying down, and out of a fight. */
	static boolean resting(ServerPlayer player) {
		return (Meditate.seated(player) || player.isSleeping()) && !UltimateFilm.inCombat(player, CALM);
	}

	/** {@code player} slept a good night: what they wear is full again. */
	public static void slept(ServerPlayer player) {
		for (ItemStack stack : Baubles.worn(player)) {
			if (stack.getItem() instanceof SigilWreathItem) {
				addCharge(stack, CAPACITY);
			}
		}
	}

	static void died(ServerPlayer player) {
		for (ItemStack stack : Baubles.worn(player)) {
			if (stack.getItem() instanceof SigilWreathItem) {
				addCharge(stack, -Mth.ceil(charge(stack) * DEATH_LOSS));
			}
		}
	}

	/**
	 * Something takes {@code amount} of the charge out of every wreath {@code player} wears, and it's seen going to {@code to} (the Gatekeeper
	 * of Jaymo's Kingdoms, {@code starlight.boss.TheGatekeeper}, who asks by name). A suit whose wreath runs dry goes back at once. Returns how
	 * much there was to take: nothing from a creative player, or one who wears none.
	 */
	public static int drained(ServerPlayer player, int amount, Vec3 to) {
		if (player.isCreative() || player.isSpectator() || !player.isAlive()) {
			return 0;
		}
		int taken = 0;
		for (ItemStack stack : Baubles.worn(player)) {
			if (!(stack.getItem() instanceof SigilWreathItem item)) {
				continue;
			}
			int was = charge(stack);
			addCharge(stack, -amount);
			int left = charge(stack);
			if (left == was) {
				continue;
			}
			taken += was - left;
			MagicFx.stroke(player.level(), WreathWork.chest(player), to, new Vec3(0.0, 1.2, 0.0), 0.2F, item.wreath.color, 16);
			player.sendOverlayMessage(Component.translatable(left > 0 ? "message.jaymospowers.sigil_wreath.left" : "message.jaymospowers.sigil_wreath.drained",
				stack.getHoverName(), SigilWreathItem.percent(stack)).withColor(item.wreath.color));
		}
		if (taken > 0) {
			SigilWreath wreath = working(player);
			if (WreathSuit.on(player) && (wreath == null || charge(worn(player, wreath)) == 0)) {
				WreathSuit.putAway(player);
			}
		}
		return taken;
	}

	/** The Long Dark, called by somebody who wears Ashen Eclipse and is no player (the Gatekeeper, who asks by name, and does the withering himself): only what's seen and heard of it. */
	public static void darkens(ServerLevel level, Vec3 at, double radius, int ticks) {
		EclipseWreath.falls(level, at, radius, ticks);
	}

	// ---- charge --------------------------------------------------------------------------------------------------------

	public static int charge(ItemStack wreath) {
		CustomData data = wreath.get(DataComponents.CUSTOM_DATA);
		return data == null ? CAPACITY : Mth.clamp(data.copyTag().getIntOr(CHARGE, CAPACITY), 0, CAPACITY);
	}

	static void addCharge(ItemStack wreath, int amount) {
		int was = charge(wreath), now = Mth.clamp(was + amount, 0, CAPACITY);
		if (now != was) {
			CustomData.update(DataComponents.CUSTOM_DATA, wreath, tag -> tag.putInt(CHARGE, now));
		}
	}
}
