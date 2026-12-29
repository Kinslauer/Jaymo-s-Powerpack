package com.jaymospowers.baubles.rings;

import static net.minecraft.world.level.storage.loot.BuiltInLootTables.BASTION_TREASURE;
import static net.minecraft.world.level.storage.loot.BuiltInLootTables.BURIED_TREASURE;
import static net.minecraft.world.level.storage.loot.BuiltInLootTables.END_CITY_TREASURE;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.compat.KingdomsCompat;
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
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The twenty rings of power ({@link PowerRing}): which of them are out in the world, and where each turns up.
 * <ul>
 * <li><b>One of each.</b> Kept as the sigil wreaths' count is ({@code SigilWreaths}): a ring that turns up is given an id of its own, and the
 * world remembers it ({@link #OUT}). While it's out, no other is found. Destroyed, it can be found again. One that isn't the one the world
 * remembers is only a likeness ({@link #SPARE}) and does nothing.</li>
 * <li><b>Worn and bonded</b>, in either ring slot, as every strong bauble is.</li>
 * <li><b>Cursed:</b> the Unseen Band always clings, and each dead king's ring always has one of the four curses, put on it as it first turns
 * up, so one a cleric has freed stays free. The others have none.</li>
 * <li><b>Found, never made:</b> three in chests ({@link #HOMES}), the rest on the one who had it, whose death Jaymo's Kingdoms tells of
 * ({@link #fallen}).</li>
 * </ul>
 */
public final class PowerRings {
	// ---- tuning ----
	/** How often a patron's champion and a cryptbound revenant leave a ring that's theirs to leave; the great necromancer always does. */
	static final float CHAMPION_CHANCE = 1.0F / 3.0F, BARROW_CHANCE = 0.25F;
	/** How often a chest from a ring's home holds it. */
	static final float CHEST_CHANCE = 1.0F / 12.0F;
	/** How often worn rings are checked against the world's count (ticks). */
	private static final int BEAT = 20;

	/** Custom data on a ring: its own id, and the mark of a likeness. */
	static final String ID = "jaymos_ring", SPARE = "jaymos_ring_spare";
	private static final String CLINGING = "clinging";
	/** The curses Jaymo's Kingdoms knows how to act on, one of them on every dead king's ring. */
	static final List<String> CURSES = List.of(CLINGING, "thirst", "whispers", "misfortune");

	/** On the overworld: the rings out in the world, each with the id of the one that counts (saved). */
	public static final AttachmentType<Map<String, UUID>> OUT = AttachmentRegistry.create(JaymosPowers.id("power_rings"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, UUIDUtil.CODEC)));

	private static final Map<PowerRing, PowerRingItem> ITEMS = new EnumMap<>(PowerRing.class);
	/** The chests three of them are found in. The palace and the nest are Jaymo's Kingdoms'. */
	private static final Map<ResourceKey<LootTable>, PowerRing> HOMES = Map.of(BASTION_TREASURE, PowerRing.EMBERHEART,
		BURIED_TREASURE, PowerRing.CALM_SEA, kingdoms("chests/sunken_palace"), PowerRing.CALM_SEA,
		END_CITY_TREASURE, PowerRing.HIGH_WIND, kingdoms("chests/peak_harpy_nest"), PowerRing.HIGH_WIND);

	private PowerRings() {
	}

	private static ResourceKey<LootTable> kingdoms(String path) {
		return ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("jaymoskingdoms", path));
	}

	public static void init() {
		for (PowerRing ring : PowerRing.values()) {
			ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(ring.id));
			ITEMS.put(ring, Baubles.add(Registry.register(BuiltInRegistries.ITEM, key,
				new PowerRingItem(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.EPIC).fireResistant(), ring))));
		}
		RingEffects.init();
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % BEAT == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					settle(player);
				}
			}
		});
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			PowerRing ring = table.unwrapKey().map(HOMES::get).orElse(null);
			if (ring != null && context.getRandom().nextFloat() < CHEST_CHANCE) {
				ItemStack stack = bring(context.getLevel().getServer(), ring, context.getRandom());
				if (!stack.isEmpty()) {
					drops.add(stack);
				}
			}
		});
		// (one picked up leaves an emptied stack behind: not destroyed)
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof ItemEntity item && entity.getRemovalReason() != null && entity.getRemovalReason().shouldDestroy()) {
				destroyed(level.getServer(), item.getItem());
			}
		});
	}

	/** The item {@code ring} is (null only before {@link #init}). */
	public static @Nullable PowerRingItem item(PowerRing ring) {
		return ITEMS.get(ring);
	}

	// ---- one of each ---------------------------------------------------------------------------------------------------

	private static Map<String, UUID> out(MinecraftServer server) {
		Map<String, UUID> out = server.overworld().getAttached(OUT);
		return out == null ? Map.of() : out;
	}

	/** Whether {@code ring} is nowhere in the world, so it can still be found. */
	public static boolean available(MinecraftServer server, PowerRing ring) {
		return !out(server).containsKey(ring.id);
	}

	/** Has the world remember {@code id} as the one {@code ring}, or none (null). */
	static void remember(MinecraftServer server, PowerRing ring, @Nullable UUID id) {
		Map<String, UUID> out = new HashMap<>(out(server));
		if (id == null) {
			out.remove(ring.id);
		} else {
			out.put(ring.id, id);
		}
		server.overworld().setAttached(OUT, Map.copyOf(out));
	}

	/** The one {@code ring}, new and out in the world from now on; empty if it is out already. */
	static ItemStack bring(MinecraftServer server, PowerRing ring, RandomSource random) {
		if (!available(server, ring)) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = new ItemStack(item(ring));
		claim(server, ring, stack, random);
		return stack;
	}

	/** Makes {@code stack} the one {@code ring}: an id of its own, and its curse if it has none yet to be rid of. */
	private static void claim(MinecraftServer server, PowerRing ring, ItemStack stack, RandomSource random) {
		UUID was = idOf(stack), id = was == null ? UUID.randomUUID() : was;
		String curse = was == null ? curse(ring, random) : null;
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			tag.putString(ID, id.toString());
			tag.remove(SPARE);
			if (curse != null) {
				tag.putString(Bonds.CURSE, curse);
			}
		});
		remember(server, ring, id);
	}

	/** The curse {@code ring} comes with, or null (always without Jaymo's Kingdoms, which acts on them and whose clerics lift them). */
	private static @Nullable String curse(PowerRing ring, RandomSource random) {
		if (!KingdomsCompat.loaded()) {
			return null;
		}
		return ring == PowerRing.UNSEEN ? CLINGING : ring.kin == PowerRing.Kin.KING ? CURSES.get(random.nextInt(CURSES.size())) : null;
	}

	/**
	 * Settles whether the rings {@code player} wears are the ones the world remembers. With none remembered a worn one becomes it (it came some
	 * other way than by being found); with another remembered it is marked as a likeness. Creative players try rings out: theirs aren't the world's.
	 */
	static void settle(ServerPlayer player) {
		if (player.isCreative() || !player.isAlive()) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		for (int slot : Baubles.RING_SLOTS) {
			ItemStack stack = Baubles.at(player, slot);
			if (!(stack.getItem() instanceof PowerRingItem item)) {
				continue;
			}
			UUID one = out(server).get(item.ring.id);
			if (one == null) {
				claim(server, item.ring, stack, player.getRandom());
			} else if (one.equals(idOf(stack)) == Bonds.has(stack, SPARE)) {
				boolean spare = !one.equals(idOf(stack));
				CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
					if (spare) {
						tag.putBoolean(SPARE, true);
					} else {
						tag.remove(SPARE);
					}
				});
			}
		}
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

	/** A dropped {@code stack} was destroyed: if it was the one ring, it can be found again. */
	static void destroyed(MinecraftServer server, ItemStack stack) {
		if (stack.getItem() instanceof PowerRingItem item) {
			UUID id = idOf(stack);
			if (id != null && id.equals(out(server).get(item.ring.id))) {
				remember(server, item.ring, null);
			}
		}
	}

	// ---- where they turn up --------------------------------------------------------------------------------------------

	/**
	 * Somebody who might have had a ring has fallen at {@code at}, by a player's hand: one of the seven patrons' champions (by the patron's key), a
	 * barrow's lord ({@code "barrow"}) or the great necromancer, for good ({@code "necromancer"}). Jaymo's Kingdoms calls this
	 * ({@code PowersCompat.ringFalls}). Returns whether they left one.
	 */
	public static boolean fallen(ServerLevel level, Vec3 at, String who) {
		RandomSource random = level.getRandom();
		List<PowerRing> theirs = new ArrayList<>();
		for (PowerRing ring : PowerRing.values()) {
			if (who.equals(ring.keeper) && available(level.getServer(), ring)) {
				theirs.add(ring);
			}
		}
		if (theirs.isEmpty()) {
			return false;
		}
		PowerRing ring = theirs.get(random.nextInt(theirs.size()));
		float chance = switch (ring.kin) {
			case LONE -> 1.0F;
			case PATRON -> CHAMPION_CHANCE;
			case KING -> BARROW_CHANCE;
		};
		return random.nextFloat() < chance && leave(level, at, ring);
	}

	/** Leaves the one {@code ring} lying at {@code at}, with a flash of its stone; false if it's out in the world already. */
	static boolean leave(ServerLevel level, Vec3 at, PowerRing ring) {
		ItemStack stack = bring(level.getServer(), ring, level.getRandom());
		if (stack.isEmpty()) {
			return false;
		}
		ItemEntity drop = new ItemEntity(level, at.x, at.y + 0.5, at.z, stack);
		drop.setUnlimitedLifetime();
		level.addFreshEntity(drop);
		MagicFx.ring(level, at.add(0.0, 0.1, 0.0), 2.5F, ring.color);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.2F, 0.7F);
		return true;
	}
}
