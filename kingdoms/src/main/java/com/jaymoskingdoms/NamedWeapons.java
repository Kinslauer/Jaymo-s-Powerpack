package com.jaymoskingdoms;

import com.jaymoskingdoms.player.gear.Relics;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import org.jspecify.annotations.Nullable;

/**
 * The weapons with a name (Andy's pick fg-legends, from Feudal Chronicles' Kensei weapons): seven, one of each in the
 * world, each carried by somebody its name fits ({@link Weapon#fits}). The eighth, the Blade of the Kensei, is the family
 * blade of the heirloom start ({@link HouseBlades#family}).
 * <ul>
 * <li><b>Carried</b>: a weapon nobody has goes to the first fitting holder found near a player ({@link #HOLDER_NEAR}).
 * They keep it; it falls at their feet when they die, and the one who picks it up has it.</li>
 * <li><b>Taken</b>: every player hears who has it now, and the people of the one who carried it hunt them for it
 * ({@link Hunts}, as for a house's stolen sword), or, if that one was nobody's, the nearest camp.</li>
 * <li><b>Never lost</b>: if whoever has it dies, or it lies about or sits in a chest unseen for {@link #LOST_TICKS}, or its
 * holder is gone from the world, it is made again and goes to a new holder. Each making has a number, and an old one is only
 * the plain weapon it is made from, its name gone.</li>
 * </ul>
 * Cost: every {@link #LOOK_TICKS} each player's pack is looked through, and each carrier looked up by id; while one has
 * nobody, a box round each player is searched every {@link #ASSIGN_TICKS}.
 */
public final class NamedWeapons {
	/** What each is, the weapon it is made from (ours, or vanilla's), and whether it's a club (its edge is weight, not sharpness). */
	enum Weapon {
		NAGINATA("naginata_of_the_nobushi", "diamond_naginata", false),
		ODACHI("odachi_of_the_shugodai", "diamond_odachi", false),
		YARI("yari_of_the_taisho", "diamond_yari", false),
		TANTO("tanto_of_tamatori_hime", "diamond_wakizashi", false),
		AXE("splitting_axe_of_kintaro", "", false),
		KANABO("kanabo_of_otakemaru", "diamond_kanabo", true),
		TETSUBO("tetsubo_of_the_hatamoto", "diamond_kanabo", true);

		final String id, base;
		final boolean club;

		Weapon(String id, String base, boolean club) {
			this.id = id;
			this.base = base;
			this.club = club;
		}

		/**
		 * {@code e} is one this is carried by: the Nobushi's naginata a camp's chief; the Shugodai's odachi the lord of a fief
		 * sworn to a clan; the Taisho's yari a clan's own ruler; the Hatamoto's tetsubo a great house's captain; Otakemaru's
		 * kanabo the Ogre King; Kintaro's axe a hermit; Tamatori-hime's tanto a fisher of a Mohknee village.
		 */
		boolean fits(MinecraftServer server, LivingEntity e) {
			if (!e.isAlive() || e.isBaby() || e instanceof ServerPlayer || Downed.isDowned(e)) {
				return false;
			}
			return switch (this) {
				case NAGINATA -> Rulers.role(e) == Folk.CHIEF;
				case ODACHI, YARI -> {
					Faction f = Rulers.is(e) ? Factions.get(server, Rulers.faction(e)) : null;
					yield HouseBlades.house(server, f) && (BlossomClans.ownClan(f) != null) == (this == YARI);
				}
				case TETSUBO -> {
					Faction f = GuardKit.serves(e);
					yield HouseBlades.house(server, f) && GuardKit.who(e, f) == GuardKit.LEAD;
				}
				case KANABO -> OgreHolds.king(e);
				case AXE -> Hermits.is(e);
				case TANTO -> e instanceof Villager v && BlossomClans.of(server, Factions.get(server, Rulers.faction(e))) != null
					&& BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath().equals("fisherman");
			};
		}

		ItemStack base() {
			return this == AXE ? new ItemStack(Items.DIAMOND_AXE) : EasternArms.stack(this.base);
		}
	}

	/** Waiting for a holder; carried by {@link Held#who}; lying where it fell; taken by the player {@link Held#who}. */
	enum State {
		WAITING, CARRIED, LOOSE, TAKEN
	}

	/**
	 * Where one is: which making it is, its state, whose it is, the faction of the one who carried it last (-1: none), when it
	 * was last seen, and that one's name.
	 */
	record Held(int made, State state, Optional<UUID> who, int from, long seen, String by) {
		static final Codec<Held> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("made").forGetter(Held::made),
			Codec.INT.xmap(n -> State.values()[Math.floorMod(n, State.values().length)], State::ordinal).fieldOf("state").forGetter(Held::state),
			UUIDUtil.CODEC.optionalFieldOf("who").forGetter(Held::who),
			Codec.INT.optionalFieldOf("from", -1).forGetter(Held::from),
			Codec.LONG.optionalFieldOf("seen", 0L).forGetter(Held::seen),
			Codec.STRING.optionalFieldOf("by", "").forGetter(Held::by)
		).apply(i, Held::new));

		static final Held FIRST = new Held(1, State.WAITING, Optional.empty(), -1, 0L, "");

		boolean with(UUID id) {
			return this.who.filter(id::equals).isPresent();
		}

		Held now(State state, @Nullable UUID who, int from, long seen, String by) {
			return new Held(this.made, state, Optional.ofNullable(who), from, seen, by);
		}

		/** Made again, for a new holder. */
		Held again() {
			return new Held(this.made + 1, State.WAITING, Optional.empty(), -1, 0L, "");
		}
	}

	/** Weapon id → where it is, on the Overworld. Saved. */
	static final AttachmentType<Map<String, Held>> HELD = AttachmentRegistry.create(JaymosKingdoms.id("named_weapons"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Held.CODEC)));
	/** The same, read once a server starts. */
	static final Map<Weapon, Held> ALL = new EnumMap<>(Weapon.class);

	static final int LOOK_TICKS = 100, ASSIGN_TICKS = 400;
	/** A holder is looked for this near a player (blocks). */
	static final double HOLDER_NEAR = 96.0;
	/** Lying about, in a chest, or with a player who's on and hasn't it on them, this long: it's made again (ticks). */
	static final long LOST_TICKS = 24000L * 8;
	static final int SHARPNESS = 4, KNOCKBACK = 2, UNBREAKING = 3;
	private static final String WEAPON = "jaymoskingdoms_named_weapon", MADE = "jaymoskingdoms_named_weapon_made";

	private NamedWeapons() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			ALL.clear();
			Map<String, Held> saved = Factions.level(server).getAttachedOrElse(HELD, Map.of());
			for (Weapon w : Weapon.values()) {
				ALL.put(w, saved.getOrDefault(w.id, Held.FIRST));
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ALL.clear());
		ServerTickEvents.END_SERVER_TICK.register(NamedWeapons::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.level() instanceof ServerLevel level) {
				died(level, entity);
			}
		});
		// (a holder gone from the world some other way, a despawn or a vanishing: it goes to another)
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (!ALL.isEmpty() && entity.getRemovalReason() == Entity.RemovalReason.DISCARDED) {
				for (Weapon w : Weapon.values()) {
					Held h = ALL.get(w);
					if (h != null && h.state() == State.CARRIED && h.with(entity.getUUID())) {
						put(level.getServer(), w, h.again());
					}
				}
			}
		});
	}

	static Held of(Weapon w) {
		return ALL.getOrDefault(w, Held.FIRST);
	}

	static void put(MinecraftServer server, Weapon w, Held h) {
		ALL.put(w, h);
		ServerLevel level = Factions.level(server);
		Map<String, Held> saved = new HashMap<>(level.getAttachedOrElse(HELD, Map.of()));
		saved.put(w.id, h);
		level.setAttached(HELD, Map.copyOf(saved));
	}

	static MutableComponent name(Weapon w) {
		return Component.translatable("named_weapon.jaymoskingdoms." + w.id);
	}

	// ---- the weapon itself -----------------------------------------------------------------------------------------------

	/** {@code w} as it is made now: the weapon it is made from, under its name and in its own shape. */
	static ItemStack make(ServerLevel level, Weapon w, Held h) {
		ItemStack stack = w.base();
		if (stack.isEmpty()) {
			stack = new ItemStack(Items.DIAMOND_SWORD);
		}
		stack.set(DataComponents.ITEM_MODEL, JaymosKingdoms.id("legends/" + w.id));
		stack.set(DataComponents.CUSTOM_NAME, name(w).withStyle(s -> s.withItalic(false).withColor(ChatFormatting.GOLD)));
		java.util.List<Component> lore = new java.util.ArrayList<>();
		lore.add(Component.translatable("named_weapon.jaymoskingdoms." + w.id + ".lore").withStyle(s -> s.withItalic(true).withColor(ChatFormatting.GRAY)));
		if (!h.by().isEmpty()) {
			lore.add(Component.translatable("named_weapon.jaymoskingdoms.from", h.by()).withStyle(s -> s.withItalic(false).withColor(ChatFormatting.DARK_GRAY)));
		}
		stack.set(DataComponents.LORE, new ItemLore(lore));
		enchant(level, stack, w.club ? Enchantments.KNOCKBACK : Enchantments.SHARPNESS, w.club ? KNOCKBACK : SHARPNESS);
		enchant(level, stack, Enchantments.UNBREAKING, UNBREAKING);
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			tag.putString(WEAPON, w.id);
			tag.putInt(MADE, h.made());
		});
		return stack;
	}

	private static void enchant(ServerLevel level, ItemStack stack, ResourceKey<Enchantment> key, int n) {
		Relics.enchantment(level, key).ifPresent(e -> stack.enchant(e, n));
	}

	/** Which named weapon {@code stack} is or was, or null. */
	static @Nullable Weapon weapon(ItemStack stack) {
		CustomData data = stack.isEmpty() ? null : stack.get(DataComponents.CUSTOM_DATA);
		String id = data == null ? "" : data.copyTag().getStringOr(WEAPON, "");
		for (Weapon w : Weapon.values()) {
			if (w.id.equals(id)) {
				return w;
			}
		}
		return null;
	}

	/** {@code stack} is {@code w} as it is made now, and no old making of it. */
	static boolean real(ItemStack stack, Weapon w) {
		CustomData data = weapon(stack) == w ? stack.get(DataComponents.CUSTOM_DATA) : null;
		return data != null && data.copyTag().getIntOr(MADE, 0) == of(w).made();
	}

	/** An old making: only the weapon it is made from. (Its enchantments stay: it's still a fine weapon.) */
	static void plain(ItemStack stack) {
		stack.remove(DataComponents.CUSTOM_NAME);
		stack.remove(DataComponents.LORE);
		stack.remove(DataComponents.ITEM_MODEL);
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			tag.remove(WEAPON);
			tag.remove(MADE);
		});
	}

	// ---- who has them ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		long now = Factions.level(server).getGameTime();
		if (ALL.isEmpty() || now % LOOK_TICKS != 13) {
			return;
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			look(server, p);
		}
		boolean assign = now % ASSIGN_TICKS == 13;
		Set<UUID> carrying = new HashSet<>();
		ALL.values().forEach(h -> h.who().ifPresent(carrying::add));
		for (Weapon w : Weapon.values()) {
			Held h = of(w);
			switch (h.state()) {
				case CARRIED -> {
					// (seen while they're about; a carrier far off keeps it as long as they live)
					Entity e = h.who().map(id -> find(server, id)).orElse(null);
					if (e != null && now - h.seen() > LOOK_TICKS * 12) {
						put(server, w, h.now(State.CARRIED, e.getUUID(), h.from(), now, h.by()));
					}
				}
				case TAKEN -> {
					ServerPlayer p = h.who().map(server.getPlayerList()::getPlayer).orElse(null);
					if (p == null) {
						// (their pack waits with them while they're away)
						put(server, w, h.now(State.TAKEN, h.who().orElse(null), h.from(), now, h.by()));
					} else if (now - h.seen() > LOST_TICKS) {
						put(server, w, h.again());
					}
				}
				case LOOSE -> {
					if (now - h.seen() > LOST_TICKS) {
						put(server, w, h.again());
					}
				}
				case WAITING -> {
					if (assign) {
						LivingEntity holder = holder(server, w, carrying);
						if (holder != null) {
							carry(server, w, holder);
							carrying.add(holder.getUUID());
						}
					}
				}
			}
		}
	}

	private static @Nullable Entity find(MinecraftServer server, UUID id) {
		for (ServerLevel level : server.getAllLevels()) {
			Entity e = level.getEntity(id);
			if (e != null && e.isAlive()) {
				return e;
			}
		}
		return null;
	}

	/** One {@code w} fits, near a player, who carries nothing of the kind yet. */
	private static @Nullable LivingEntity holder(MinecraftServer server, Weapon w, Set<UUID> carrying) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p.isSpectator()) {
				continue;
			}
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(HOLDER_NEAR),
				e -> !carrying.contains(e.getUUID()) && w.fits(server, e))) {
				return e;
			}
		}
		return null;
	}

	/** {@code holder} carries {@code w} now. */
	static void carry(MinecraftServer server, Weapon w, LivingEntity holder) {
		put(server, w, of(w).now(State.CARRIED, holder.getUUID(), Rulers.faction(holder), Factions.level(server).getGameTime(),
			holder.getDisplayName().getString()));
		JaymosKingdoms.LOGGER.info("The {} is carried by {}", w.id, holder.getDisplayName().getString());
	}

	/** {@code entity} died: what it carried falls at its feet; what a player had goes to someone new. */
	static void died(ServerLevel level, LivingEntity entity) {
		if (ALL.isEmpty()) {
			return;
		}
		MinecraftServer server = level.getServer();
		for (Weapon w : Weapon.values()) {
			Held h = of(w);
			if (!h.with(entity.getUUID())) {
				continue;
			}
			if (h.state() == State.CARRIED) {
				entity.spawnAtLocation(level, make(level, w, h));
				put(server, w, h.now(State.LOOSE, null, h.from(), Factions.level(server).getGameTime(), h.by()));
			} else if (h.state() == State.TAKEN) {
				put(server, w, h.again());
			}
		}
	}

	/** What named weapons {@code p} has on them: an old making loses its name, and the real one is theirs now. */
	static void look(MinecraftServer server, ServerPlayer p) {
		if (p.isSpectator() || p.isCreative()) {
			return;
		}
		Inventory pack = p.getInventory();
		long now = Factions.level(server).getGameTime();
		for (int i = 0; i < pack.getContainerSize(); i++) {
			ItemStack stack = pack.getItem(i);
			Weapon w = weapon(stack);
			if (w == null) {
				continue;
			}
			if (!real(stack, w)) {
				plain(stack);
				continue;
			}
			Held h = of(w);
			if (h.state() == State.TAKEN && h.with(p.getUUID())) {
				if (now - h.seen() > LOOK_TICKS * 12) {
					put(server, w, h.now(State.TAKEN, p.getUUID(), h.from(), now, h.by()));
				}
				continue;
			}
			put(server, w, h.now(State.TAKEN, p.getUUID(), h.from(), now, h.by()));
			JaymosKingdoms.LOGGER.info("The {} is taken by {}", w.id, p.getName().getString());
			server.getPlayerList().broadcastSystemMessage(Component.translatable("message.jaymoskingdoms.named_weapon.taken", p.getDisplayName(), name(w))
				.withStyle(ChatFormatting.GOLD), false);
		}
	}

	/**
	 * Who hunts {@code p} for a named weapon they have ({@link Hunts}): the people of the one who carried it, while they stand,
	 * else the nearest camp that could send after them; null for none.
	 */
	static @Nullable Faction wanted(MinecraftServer server, ServerPlayer p) {
		if (ALL.isEmpty()) {
			return null;
		}
		for (Weapon w : Weapon.values()) {
			Held h = of(w);
			if (h.state() != State.TAKEN || !h.with(p.getUUID())) {
				continue;
			}
			Faction from = h.from() < 0 ? null : Factions.get(server, h.from());
			if (from != null && !from.fallen() && from.member(p.getUUID()) == null) {
				return from;
			}
			Faction camp = null;
			double best = Hunts.SEND_FROM * Hunts.SEND_FROM;
			for (Faction f : Factions.all(server)) {
				double d = f.seat().distSqr(p.blockPosition());
				if (!f.fallen() && f.type() == FactionType.BARBARIAN && Camps.data(server, f.id()) != null && d < best) {
					camp = f;
					best = d;
				}
			}
			if (camp != null) {
				return camp;
			}
		}
		return null;
	}
}
