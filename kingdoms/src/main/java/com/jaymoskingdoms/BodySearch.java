package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.Hearing;
import com.jaymoskingdoms.fight.stealth.Senses;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Skills;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-09): "search should take some time, and make noise while you ruffle through their inventory like tarkov or
 * arc raiders" (his picks, db picks/andy). Jaymo's Kitchen times the search of a body ({@code CorpseSearch}); this is
 * Kingdoms' side of it, and the same search for someone downed or tied (his pick: "searching someone downed or tied works
 * the same way as a body"):
 * <ul>
 * <li><b>Who's faster</b> ({@link #pace}): each Stealth level takes {@link #STEALTH_SHARE} off the time and the noise, a
 * Thief's hands {@link #THIEF_SHARE} more.</li>
 * <li><b>Who hears</b> ({@link #rummaged}): the rummaging is a noise ({@link Hearing#noise}) monsters and guards hear; going
 * through one of a realm's own dead where its law holds, its people near enough to hear come to look
 * ({@link Senses#lure}), and taking from it is the robbing they see now ({@code Looters.playerRobbed}).</li>
 * <li><b>Someone downed or tied</b> ({@link #openTick}, {@link PocketSearchMenu}): the body menu's "Search them" fills a
 * short bar, then their pockets turn up one at a time by how rare each thing is; the sidearm at their belt shows at once.
 * Each player searches for themselves; closing keeps how far they got until the pockets are next rolled.</li>
 * <li>Getting hurt stops the bar and closes the screen.</li>
 * </ul>
 */
public final class BodySearch {
	// ===== the knobs ================================================================================================
	/** Each Stealth level takes this share off the time and the noise; a Thief's hands this much more (a share left). */
	static final double STEALTH_SHARE = 0.025, THIEF_SHARE = 0.8;
	/** The bar before the screen opens (ticks, before pace and sneaking), as Kitchen's. */
	static final int OPEN_TICKS = 12;
	/** Ticks to turn up an empty pocket, and a common, uncommon, rare and epic thing: Kitchen's numbers. */
	static final int EMPTY_TICKS = 6, COMMON_TICKS = 10, UNCOMMON_TICKS = 16, RARE_TICKS = 24, EPIC_TICKS = 32;
	/** How far (blocks) the rummaging carries; sneaking, this share of it, and this many times as long. */
	static final double REACH = 16.0, SNEAK_QUIET = 0.5, SNEAK_SLOW = 1.5;
	/** A rummaging sound every this many ticks; a noise for the ears every this many. */
	static final int RUMMAGE_EVERY = 8, NOISE_EVERY = 20;
	/** At most this many of the dead's people come to look at one rummage. */
	static final int COME_TO_LOOK = 3;
	// ================================================================================================================

	/** A bar under way on someone downed or tied: whose, from when, last ticked, how long; hurt stops it. */
	private static final class Opening {
		final int body;
		final long start;
		long last;
		final int ticks;
		boolean hurt;

		Opening(int body, long start, int ticks) {
			this.body = body;
			this.start = start;
			this.last = start;
			this.ticks = ticks;
		}
	}

	private static final Map<UUID, Opening> OPENING = new HashMap<>();
	/** Someone downed or tied → when their pockets were rolled, and player → how many pockets they've turned up since. */
	private record Searched(long rolled, Map<UUID, Integer> by) {
	}

	private static final Map<Mob, Searched> SEARCHED = new WeakHashMap<>();

	private BodySearch() {
	}

	static void register() {
		KitchenCompat.searchHooks(BodySearch::pace, o -> {
			if (o.length >= 3 && o[0] instanceof ServerPlayer player && o[1] instanceof Entity body && o[2] instanceof Double reach) {
				rummaged(player, body, reach, true);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damage, blocked) -> {
			if (entity instanceof ServerPlayer player && !blocked && damage > 0.0F) {
				Opening o = OPENING.get(player.getUUID());
				if (o != null) {
					o.hurt = true;
				}
				if (player.containerMenu instanceof PocketSearchMenu menu && menu.searches()) {
					player.closeContainer();
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			OPENING.clear();
			SEARCHED.clear();
		});
	}

	/** The share of the time and the noise {@code player}'s skill leaves: Stealth, and a Thief's hands. */
	public static double pace(Player player) {
		int stealth = Skills.level(Skills.of(player).xp(Skills.Pillar.STEALTH), Skills.MAX_LEVEL);
		double share = 1.0 - STEALTH_SHARE * stealth;
		if (Classes.is(player, Classes.PlayerClass.THIEF)) {
			share *= THIEF_SHARE;
		}
		return Math.max(0.3, share);
	}

	/**
	 * {@code player} going through {@code body}, heard {@code reach} blocks round: a noise monsters and guards hear, and
	 * ({@code dead}) where a realm's law holds and the body is one of its own, its people near enough come to look.
	 */
	static void rummaged(ServerPlayer player, Entity body, double reach, boolean dead) {
		if (!(body.level() instanceof ServerLevel level) || player.isCreative() || player.isSpectator()) {
			return;
		}
		Hearing.noise(level, body.position(), reach, player.getUUID(), Hearing.Kind.ACTION);
		if (!dead) {
			return;
		}
		Faction f = Theft.lawAt(level, body.blockPosition());
		if (f == null || !Bearers.who(level, body).ours(f)) {
			return;
		}
		double r2 = reach * reach;
		List<Mob> theirs = new ArrayList<>(level.getEntitiesOfClass(Mob.class, new AABB(body.position(), body.position()).inflate(reach),
			m -> m.isAlive() && !m.isSleeping() && !m.isBaby() && m.getTarget() == null && m.distanceToSqr(body) < r2 && ours(level, f, m)));
		theirs.sort(Comparator.comparingDouble(m -> m.distanceToSqr(body)));
		for (int i = 0; i < theirs.size() && i < COME_TO_LOOK; i++) {
			Senses.lure(theirs.get(i), body.position(), player.getUUID(), reach);
		}
	}

	/** One of {@code f}'s people, as a witness to a theft is ({@code Theft.witnesses}). */
	private static boolean ours(ServerLevel level, Faction f, Mob m) {
		if (m instanceof Folk folk) {
			return folk.factionId() == f.id() && !Outlaws.is(folk);
		}
		if (m instanceof Villager) {
			Faction theirs = Theft.lawAt(level, m.blockPosition());
			return theirs != null && theirs.id() == f.id();
		}
		return false;
	}

	// ---- someone downed or tied -----------------------------------------------------------------------------------------

	/**
	 * One tick of the body menu's "Search them" on {@code body} for {@code player}: the bar fills, rummaging, and once full
	 * their pockets open to be searched. True while the bar fills.
	 */
	static boolean openTick(ServerPlayer player, Mob body) {
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		long now = level.getGameTime();
		Opening o = OPENING.get(player.getUUID());
		if (o == null || o.body != body.getId() || now - o.last > 2) {
			o = new Opening(body.getId(), now, Math.max(4, (int) Math.ceil(OPEN_TICKS * pace(player))));
			OPENING.put(player.getUUID(), o);
		}
		o.last = now;
		if (o.hurt || player.containerMenu != player.inventoryMenu) {
			OPENING.remove(player.getUUID());
			return false;
		}
		long held = now - o.start;
		boolean sneaking = player.isShiftKeyDown();
		int ticks = sneaking ? (int) Math.ceil(o.ticks * SNEAK_SLOW) : o.ticks;
		if (held % RUMMAGE_EVERY == 0) {
			rummage(level, player, body, sneaking);
		}
		HudBars.hold(player, "pocket_search", Math.min(1.0F, held / (float) ticks), HudBars.GREY,
			Component.translatable("bar.jaymoskingdoms.searching", body.getDisplayName()), true);
		if (held < ticks) {
			return true;
		}
		OPENING.remove(player.getUUID());
		NpcPockets.open(player, body, sneaking);
		return false;
	}

	/** How many of {@code body}'s pockets {@code player} has turned up since they were last rolled. */
	static int searchedBy(Mob body, Player player) {
		Searched s = SEARCHED.get(body);
		Long rolled = body.getAttached(NpcPockets.ROLLED);
		return s == null || rolled == null || s.rolled() != rolled ? 0 : s.by().getOrDefault(player.getUUID(), 0);
	}

	static void setSearchedBy(Mob body, Player player, int found) {
		Long rolled = body.getAttached(NpcPockets.ROLLED);
		long now = rolled == null ? 0L : rolled;
		Searched s = SEARCHED.get(body);
		if (s == null || s.rolled() != now) {
			s = new Searched(now, new HashMap<>());
			SEARCHED.put(body, s);
		}
		s.by().merge(player.getUUID(), found, Math::max);
	}

	/** How long (ticks) turning up {@code stack} takes, before pace and sneaking. */
	static int ticks(ItemStack stack) {
		if (stack.isEmpty()) {
			return EMPTY_TICKS;
		}
		return switch (stack.getRarity()) {
			case UNCOMMON -> UNCOMMON_TICKS;
			case RARE -> RARE_TICKS;
			case EPIC -> EPIC_TICKS;
			default -> COMMON_TICKS;
		};
	}

	/** How far (blocks) {@code player}'s rummaging carries now. */
	static double reach(Player player, boolean sneaking) {
		return REACH * (sneaking ? SNEAK_QUIET : 1.0) * pace(player);
	}

	/** One rummage through {@code body}'s pockets: its sound, and every so often the noise. */
	static void rummage(ServerLevel level, ServerPlayer player, LivingEntity body, boolean sneaking) {
		double reach = reach(player, sneaking);
		sound(level, body, rummageSound(body, level.getRandom().nextInt(3)), 0.55F, 0.85F + level.getRandom().nextFloat() * 0.3F, reach);
		if (level.getGameTime() % NOISE_EVERY < RUMMAGE_EVERY) {
			rummaged(player, body, reach, false);
		}
	}

	/** A thing turned up: a pick-up sound, louder and lower for a rarer one. */
	static void found(ServerLevel level, Player player, LivingEntity body, ItemStack stack, boolean sneaking) {
		if (stack.isEmpty()) {
			return;
		}
		float volume = switch (stack.getRarity()) {
			case UNCOMMON -> 0.5F;
			case RARE -> 0.75F;
			case EPIC -> 1.0F;
			default -> 0.3F;
		};
		float pitch = switch (stack.getRarity()) {
			case RARE -> 1.0F;
			case EPIC -> 0.85F;
			default -> 1.3F + level.getRandom().nextFloat() * 0.2F;
		};
		sound(level, body, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.ITEM_PICKUP), volume, pitch, reach(player, sneaking));
	}

	/** What going through {@code body}'s clothes sounds like, by what it wears on its chest and legs. */
	static Holder<SoundEvent> rummageSound(LivingEntity body, int roll) {
		String worn = id(body.getItemBySlot(EquipmentSlot.CHEST)) + " " + id(body.getItemBySlot(EquipmentSlot.LEGS));
		if (worn.contains("chain")) {
			return roll == 0 ? SoundEvents.ARMOR_EQUIP_CHAIN : SoundEvents.ARMOR_EQUIP_LEATHER;
		}
		if (worn.contains("iron") || worn.contains("netherite") || worn.contains("diamond") || worn.contains("gold") || worn.contains("plate")
			|| worn.contains("steel")) {
			return roll == 0 ? SoundEvents.ARMOR_EQUIP_IRON : SoundEvents.ARMOR_EQUIP_LEATHER;
		}
		return roll == 1 ? BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.BUNDLE_INSERT) : SoundEvents.ARMOR_EQUIP_LEATHER;
	}

	private static String id(ItemStack stack) {
		return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
	}

	/** {@code sound} at {@code at}, to the players within {@code reach} blocks only (fainter the farther). */
	static void sound(ServerLevel level, Entity at, Holder<SoundEvent> sound, float volume, float pitch, double reach) {
		double r2 = reach * reach;
		long seed = level.getRandom().nextLong();
		for (ServerPlayer near : level.players()) {
			double d2 = near.distanceToSqr(at);
			if (d2 > r2) {
				continue;
			}
			float share = (float) (1.0 - Math.sqrt(d2) / Math.max(1.0, reach));
			near.connection.send(new ClientboundSoundPacket(sound, SoundSource.PLAYERS, near.getX() + (at.getX() - near.getX()) * 0.25,
				near.getY() + (at.getY() - near.getY()) * 0.25, near.getZ() + (at.getZ() - near.getZ()) * 0.25, volume * Math.max(0.15F, share), pitch,
				seed));
		}
	}

	/** Whether {@code player} is filling the bar to search {@code body}. */
	static boolean opening(Player player, @Nullable Entity body) {
		Opening o = OPENING.get(player.getUUID());
		return o != null && body != null && o.body == body.getId();
	}
}
