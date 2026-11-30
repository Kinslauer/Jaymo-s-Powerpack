package com.jaymoskingdoms;

import com.google.common.collect.ImmutableSet;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A realm's powder maker (Andy's blast effects picks, i-powder). Once a realm has a powder garrison ({@link PowderMagazine})
 * the town takes one on ({@link TownTrades}). By day the powder maker walks to the garrison and grinds black powder there out
 * of the storehouse: three saltpetre, a sulphur and a charcoal make {@link #TRUE_BATCH} measures when the realm has the true
 * salts (Jaymo's Powers' minerals), else a charcoal (or coal) and two bone meal make {@link #BONE_BATCH} (the bone heap's
 * way, as the crafting recipe, done by a practised hand). The powder goes into the garrison's barrels, and what they can't
 * hold goes to the storehouse. Before grinding they carry over any gunpowder the storehouse got in trade. They also sell
 * gunpowder and buy charcoal and bone meal (the data pack's trades). With a powder maker at work, the weaponsmith leaves
 * the milling to them ({@link Jobs}).
 */
public final class PowderMakers {
	/** A batch every this many ticks at the garrison (a minute). */
	static final int WORK_EVERY = 1200;
	/** At the garrison when this near its middle (blocks), and how fast they walk there. */
	static final double AT = 4.5;
	static final float WALK = 0.5F;
	/** What a batch makes: from the bone heap's makings, and from the true salts. */
	static final int BONE_BATCH = 2, TRUE_BATCH = 4;
	/** The garrison is kept topped up to this (more than the weaponsmith's {@link Jobs#POWDER_KEEP}: it's their whole trade). */
	static final int KEEP = 48;
	/** Up to this much traded gunpowder is carried over from the storehouse at once. */
	static final int CARRY = 16;
	/** How far round the realm's seat a powder maker counts as the realm's. */
	static final double RANGE = Economy.POPULATION_RANGE;

	/** Jaymo's Powers' true salts, when it's there. */
	static final Identifier SALTPETRE = Identifier.fromNamespaceAndPath("jaymospowers", "saltpetre");
	static final TagKey<Item> SULPHUR = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("jaymospowers", "sulphur"));

	private static final Map<UUID, Long> LAST = new HashMap<>();

	private PowderMakers() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST.clear());
	}

	/** The profession: no job-site block (the garrison is where they work), and the data pack's trades. */
	static VillagerProfession profession() {
		Int2ObjectOpenHashMap<ResourceKey<TradeSet>> trades = new Int2ObjectOpenHashMap<>();
		for (int level = 1; level <= 2; level++) {
			trades.put(level, ResourceKey.create(Registries.TRADE_SET, JaymosKingdoms.id("powder_maker/level_" + level)));
		}
		return new VillagerProfession(Component.translatable("entity.minecraft.villager.jaymoskingdoms.powder_maker"), PoiType.NONE, PoiType.NONE,
			ImmutableSet.of(), ImmutableSet.of(), SoundEvents.VILLAGER_WORK_WEAPONSMITH, trades);
	}

	/** Whether {@code v} is a powder maker. */
	static boolean is(Villager v) {
		return !v.isBaby() && v.getVillagerData().profession().value() == Professions.POWDER_MAKER;
	}

	/** Whether {@code f} has a powder maker about its seat. */
	static boolean any(ServerLevel level, Faction f) {
		return !level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(RANGE), v -> v.isAlive() && is(v)).isEmpty();
	}

	/** By day: {@code v} goes to the garrison and, once there, grinds a batch every {@link #WORK_EVERY}. */
	static void work(ServerLevel level, Faction f, Villager v, long now) {
		if (v.isSleeping() || !f.type().isRealm()) {
			return;
		}
		BlockPos garrison = PowderMagazine.nearest(level, f, v.blockPosition());
		if (garrison == null) {
			return;
		}
		Vec3 at = Vec3.atBottomCenterOf(garrison);
		if (v.position().distanceToSqr(at) > AT * AT) {
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(garrison, WALK, 1));
			return;
		}
		v.getLookControl().setLookAt(at.x, at.y + 0.5, at.z);
		if (level.getRandom().nextInt(3) == 0) {
			// the grinding: a dry scrape and a little dark dust
			level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.GRINDSTONE_USE, SoundSource.NEUTRAL, 0.4F, 0.8F);
			level.sendParticles(ParticleTypes.SMOKE, v.getX(), v.getY() + 1.0, v.getZ(), 3, 0.2, 0.1, 0.2, 0.005);
		}
		if (now - LAST.getOrDefault(v.getUUID(), 0L) < WORK_EVERY || !Storage.loaded(level, f)) {
			return;
		}
		LAST.put(v.getUUID(), now);
		if (grind(level, f)) {
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.getX(), v.getY() + 2.1, v.getZ(), 3, 0.2, 0.1, 0.2, 0.0);
		}
	}

	/** One batch into {@code f}'s garrison: traded powder carried over, or ground from the storehouse; true if any went in. */
	static boolean grind(ServerLevel level, Faction f) {
		if (PowderMagazine.powder(level, f) >= KEEP) {
			return false;
		}
		ItemStack traded = Storage.take(level, f, Items.GUNPOWDER, CARRY);
		if (!traded.isEmpty()) {
			return store(level, f, traded.getCount()) < traded.getCount();
		}
		Item saltpetre = BuiltInRegistries.ITEM.getOptional(SALTPETRE).orElse(null);
		if (saltpetre != null && Storage.count(level, f, saltpetre) >= 3 && Storage.count(level, f, s -> s.is(SULPHUR)) >= 1
			&& Storage.count(level, f, Items.CHARCOAL) >= 1) {
			Storage.take(level, f, saltpetre, 3);
			Storage.take(level, f, s -> s.is(SULPHUR), 1);
			Storage.take(level, f, Items.CHARCOAL, 1);
			store(level, f, TRUE_BATCH);
			return true;
		}
		if (Storage.count(level, f, Items.BONE_MEAL) >= 2 && Storage.count(level, f, s -> s.is(Items.CHARCOAL) || s.is(Items.COAL)) >= 1) {
			Storage.take(level, f, Items.BONE_MEAL, 2);
			Storage.take(level, f, s -> s.is(Items.CHARCOAL) || s.is(Items.COAL), 1);
			store(level, f, BONE_BATCH);
			return true;
		}
		return false;
	}

	/** {@code count} gunpowder into the garrison, the rest to the storehouse; how much didn't go into the garrison. */
	private static int store(ServerLevel level, Faction f, int count) {
		int left = PowderMagazine.put(level, f, count);
		if (left > 0) {
			Storage.put(level, f, Items.GUNPOWDER, left);
		}
		return left;
	}
}
