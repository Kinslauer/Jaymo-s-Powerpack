package com.jaymospowers.wreaths;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.core.HeavyBlood;
import com.jaymospowers.core.Meditate;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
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
 * {@link #WITH_POWER} of it. The Solmeri's blood turns every wreath away but the white one.</li>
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

	/** Custom data on a wreath: its own id, its charge (full when it has none written), and the mark of a copy. */
	static final String ID = "jaymos_wreath", CHARGE = "jaymos_wreath_charge", SPARE = "jaymos_wreath_spare";

	/** On the overworld: the wreaths out in the world, each with the id of the one that counts (saved). */
	public static final AttachmentType<Map<String, UUID>> OUT = AttachmentRegistry.create(JaymosPowers.id("sigil_wreaths"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, UUIDUtil.CODEC)));

	private static final Map<SigilWreath, SigilWreathItem> ITEMS = new EnumMap<>(SigilWreath.class);

	private SigilWreaths() {
	}

	/** Called before {@link Baubles} drops a dead player's baubles, so the charge a death costs is off the wreath first. */
	public static void init() {
		register(SigilWreath.HOPE);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			HopeWreath.tick(server);
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				WreathSuit.tick(player);
			}
			if (server.getTickCount() % BEAT == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					beat(player, server.getTickCount());
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HopeWreath.clear());
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				died(player);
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

	/** The item {@code wreath} is, or null while it isn't made yet. */
	public static @Nullable SigilWreathItem item(SigilWreath wreath) {
		return ITEMS.get(wreath);
	}

	// ---- one of each ---------------------------------------------------------------------------------------------------

	private static Map<String, UUID> out(MinecraftServer server) {
		Map<String, UUID> out = server.overworld().getAttached(OUT);
		return out == null ? Map.of() : out;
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
		server.overworld().setAttached(OUT, Map.copyOf(out));
	}

	/** The one {@code wreath}, new and out in the world from now on; empty if it is out already or isn't made yet. */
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

	private static @Nullable UUID idOf(ItemStack stack) {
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
			if (available(level.getServer(), wreath)) {
				free.add(wreath);
			}
		}
		return !free.isEmpty() && fall(level, pos, free.get(random.nextInt(free.size())));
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
		if (item == null || player.isSpectator()) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = Baubles.wornStack(player, item);
		if (stack.isEmpty() || Bonds.has(stack, SPARE) && !player.isCreative() || refused(player, wreath)) {
			return ItemStack.EMPTY;
		}
		return stack;
	}

	/** The wreath that works for {@code player} now, or null (either side, as {@link #worn}). */
	static @Nullable SigilWreath working(Player player) {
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
		List<String> moves = new ArrayList<>(HopeWreath.moves(player));
		moves.add(WreathSuit.MOVE);
		return moves;
	}

	public static boolean owns(String move) {
		return WreathSuit.MOVE.equals(move) || HopeWreath.owns(move);
	}

	/** {@code move} cast from the bar; whether it went. */
	public static boolean cast(ServerPlayer player, String move) {
		if (!WreathSuit.MOVE.equals(move)) {
			return HopeWreath.cast(player, move);
		}
		SigilWreath wreath = working(player);
		return wreath != null && player.isAlive() && !Downed.isDowned(player) && WreathSuit.toggle(player, wreath, worn(player, wreath));
	}

	/** Tells {@code player} the wreath hasn't the charge for that. */
	static void tooLow(ServerPlayer player, ItemStack stack) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath.low", stack.getHoverName()).withStyle(ChatFormatting.GRAY));
	}

	/** Whether {@code player}'s blood turns {@code wreath} away. */
	static boolean refused(Player player, SigilWreath wreath) {
		return wreath != SigilWreath.DAWN && HeavyBlood.is(player);
	}

	/** How much of a wreath's strength {@code player} gets: all of it without a power, {@link #WITH_POWER} beside one. */
	public static float strength(Player player) {
		return Powers.of(player) == null ? 1.0F : WITH_POWER;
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
					settle(player.level().getServer(), item.wreath, stack);
				}
				if (tick % REST_EVERY == 0 && resting(player) && !WreathSuit.on(player)) {
					addCharge(stack, REST_GAIN);
				}
			}
		}
		HopeWreath.passive(player, tick);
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
