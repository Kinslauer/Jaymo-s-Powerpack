package com.jaymospowers.rings;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.core.HeavyBlood;
import com.jaymospowers.core.Meditate;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.fx.MagicFx;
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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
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
 * The Farwatch's rings: which of the nine are out in the world, whether one works for its wearer, and the charge it carries.
 * <ul>
 * <li><b>One of each.</b> A ring that falls is given an id of its own, and the world remembers it ({@link #OUT}, kept as the Xeno-Band's
 * count is). While it's out, no star holds another. Destroyed, it goes back up, and a later star may hold it again. A ring that isn't the
 * one the world remembers is only a copy ({@link #SPARE}) and does nothing.</li>
 * <li><b>Worn and bonded</b>, in either ring slot. It works beside a power, but a wearer who has none gets all of it, and one who has gets
 * {@link #WITH_POWER} of it. The Solmeri's blood turns every ring away but the white one.</li>
 * <li><b>Charge</b>, on the ring itself: spent by its powers, back slowly while its wearer sits, meditates or lies down out of a fight, full
 * after a good night, and {@link #DEATH_LOSS} of it gone when its wearer dies.</li>
 * </ul>
 */
public final class WatchRings {
	// ---- tuning ----
	/** The most charge a ring holds. */
	public static final int CAPACITY = 1000;
	/** How often the worn rings are looked at (ticks), and how often a resting wearer's ring gains {@link #REST_GAIN}. */
	static final int BEAT = 20, REST_EVERY = 100;
	/** Empty to full in about 17 minutes of sitting. */
	static final int REST_GAIN = 5;
	/** How long since the last blow counts as out of a fight (ticks). */
	static final int CALM = 200;
	/** The share of a ring's strength its wearer gets beside a power of their own. */
	public static final float WITH_POWER = 0.6F;
	/** The share of its charge a ring loses when its wearer dies. */
	static final float DEATH_LOSS = 0.25F;
	/** Chance a broken star holds a ring, when one of ours is nowhere in the world. */
	public static final float STAR_CHANCE = 0.25F;

	/** Custom data on a ring: its own id, its charge (full when it has none written), and the mark of a copy. */
	static final String ID = "jaymos_ring", CHARGE = "jaymos_ring_charge", SPARE = "jaymos_ring_spare";

	/** On the overworld: the rings out in the world, each with the id of the one that counts (saved). */
	public static final AttachmentType<Map<String, UUID>> OUT = AttachmentRegistry.create(JaymosPowers.id("watch_rings"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, UUIDUtil.CODEC)));

	private static final Map<WatchRing, WatchRingItem> ITEMS = new EnumMap<>(WatchRing.class);

	private WatchRings() {
	}

	/** Called before {@link Baubles} drops a dead player's baubles, so the charge a death costs is off the ring first. */
	public static void init() {
		register(WatchRing.HOPE);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			HopeRing.tick(server);
			if (server.getTickCount() % BEAT == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					beat(player, server.getTickCount());
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HopeRing.clear());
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

	private static void register(WatchRing ring) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(ring.id));
		ITEMS.put(ring, Baubles.add(Registry.register(BuiltInRegistries.ITEM, key,
			new WatchRingItem(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.EPIC).fireResistant(), ring))));
	}

	/** The item {@code ring} is, or null while it isn't made yet. */
	public static @Nullable WatchRingItem item(WatchRing ring) {
		return ITEMS.get(ring);
	}

	// ---- one of each ---------------------------------------------------------------------------------------------------

	private static Map<String, UUID> out(MinecraftServer server) {
		Map<String, UUID> out = server.overworld().getAttached(OUT);
		return out == null ? Map.of() : out;
	}

	/** Whether {@code ring} is nowhere in the world, so a star may hold it. */
	public static boolean available(MinecraftServer server, WatchRing ring) {
		return !out(server).containsKey(ring.id);
	}

	/** Has the world remember {@code id} as the one {@code ring}, or none (null). */
	static void remember(MinecraftServer server, WatchRing ring, @Nullable UUID id) {
		Map<String, UUID> out = new HashMap<>(out(server));
		if (id == null) {
			out.remove(ring.id);
		} else {
			out.put(ring.id, id);
		}
		server.overworld().setAttached(OUT, Map.copyOf(out));
	}

	/** The one {@code ring}, new and out in the world from now on; empty if it is out already or isn't made yet. */
	public static ItemStack bring(MinecraftServer server, WatchRing ring) {
		WatchRingItem item = item(ring);
		if (item == null || !available(server, ring)) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = new ItemStack(item);
		UUID id = UUID.randomUUID();
		write(stack, id, false);
		remember(server, ring, id);
		return stack;
	}

	/**
	 * Settles whether a worn ring is the one the world remembers. With none remembered it becomes the one (it came some other way than a
	 * star); with another remembered it is marked as a copy.
	 */
	static void settle(MinecraftServer server, WatchRing ring, ItemStack stack) {
		UUID mine = idOf(stack), one = out(server).get(ring.id);
		if (one == null) {
			mine = mine == null ? UUID.randomUUID() : mine;
			remember(server, ring, mine);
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

	/** A dropped {@code stack} was destroyed: if it was the one ring, it's back among the stars. */
	static void destroyed(MinecraftServer server, ItemStack stack) {
		if (stack.getItem() instanceof WatchRingItem item) {
			UUID id = idOf(stack);
			if (id != null && id.equals(out(server).get(item.ring.id))) {
				remember(server, item.ring, null);
			}
		}
	}

	/** A star broken at {@code pos}: whether it held a ring, which then lies there. */
	public static boolean fromStar(ServerLevel level, BlockPos pos, RandomSource random) {
		if (random.nextFloat() >= STAR_CHANCE) {
			return false;
		}
		List<WatchRing> free = new ArrayList<>();
		for (WatchRing ring : ITEMS.keySet()) {
			if (available(level.getServer(), ring)) {
				free.add(ring);
			}
		}
		return !free.isEmpty() && fall(level, pos, free.get(random.nextInt(free.size())));
	}

	/** Leaves the one {@code ring} at {@code pos}; false if it's out in the world already. */
	static boolean fall(ServerLevel level, BlockPos pos, WatchRing ring) {
		ItemStack stack = bring(level.getServer(), ring);
		if (stack.isEmpty()) {
			return false;
		}
		Block.popResource(level, pos, stack);
		Vec3 at = Vec3.atCenterOf(pos);
		MagicFx.ring(level, at.add(0.0, -0.4, 0.0), 5.0F, ring.color);
		MagicFx.orb(level, at, 0.5F, ring.color, 40);
		level.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 1.0F, 1.3F);
		return true;
	}

	// ---- worn ----------------------------------------------------------------------------------------------------------

	/**
	 * The worn {@code ring} (the live stack) if it does anything for {@code player}, else empty. Either side; on a client, for the local
	 * player. In creative a ring works unbonded, as every bauble does, and so does a copy.
	 */
	public static ItemStack worn(Player player, WatchRing ring) {
		WatchRingItem item = item(ring);
		if (item == null || player.isSpectator()) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = Baubles.wornStack(player, item);
		if (stack.isEmpty() || Bonds.has(stack, SPARE) && !player.isCreative() || refused(player, ring)) {
			return ItemStack.EMPTY;
		}
		return stack;
	}

	/** Whether {@code player}'s blood turns {@code ring} away. */
	static boolean refused(Player player, WatchRing ring) {
		return ring != WatchRing.DAWN && HeavyBlood.is(player);
	}

	/** How much of a ring's strength {@code player} gets: all of it without a power, {@link #WITH_POWER} beside one. */
	public static float strength(Player player) {
		return Powers.of(player) == null ? 1.0F : WITH_POWER;
	}

	/** Every {@link #BEAT} ticks, for each player. */
	static void beat(ServerPlayer player, int tick) {
		if (!player.isAlive()) {
			return;
		}
		for (ItemStack stack : Baubles.worn(player)) {
			if (stack.getItem() instanceof WatchRingItem item) {
				if (!player.isCreative()) {
					// (a creative player tries rings out: theirs aren't the world's)
					settle(player.level().getServer(), item.ring, stack);
				}
				if (tick % REST_EVERY == 0 && resting(player)) {
					addCharge(stack, REST_GAIN);
				}
			}
		}
		HopeRing.passive(player, tick);
	}

	/** Sitting, meditating or lying down, and out of a fight. */
	static boolean resting(ServerPlayer player) {
		return (Meditate.seated(player) || player.isSleeping()) && !UltimateFilm.inCombat(player, CALM);
	}

	/** {@code player} slept a good night: what they wear is full again. */
	public static void slept(ServerPlayer player) {
		for (ItemStack stack : Baubles.worn(player)) {
			if (stack.getItem() instanceof WatchRingItem) {
				addCharge(stack, CAPACITY);
			}
		}
	}

	static void died(ServerPlayer player) {
		for (ItemStack stack : Baubles.worn(player)) {
			if (stack.getItem() instanceof WatchRingItem) {
				addCharge(stack, -Mth.ceil(charge(stack) * DEATH_LOSS));
			}
		}
	}

	// ---- charge --------------------------------------------------------------------------------------------------------

	public static int charge(ItemStack ring) {
		CustomData data = ring.get(DataComponents.CUSTOM_DATA);
		return data == null ? CAPACITY : Mth.clamp(data.copyTag().getIntOr(CHARGE, CAPACITY), 0, CAPACITY);
	}

	static void addCharge(ItemStack ring, int amount) {
		int was = charge(ring), now = Mth.clamp(was + amount, 0, CAPACITY);
		if (now != was) {
			CustomData.update(DataComponents.CUSTOM_DATA, ring, tag -> tag.putInt(CHARGE, now));
		}
	}
}
