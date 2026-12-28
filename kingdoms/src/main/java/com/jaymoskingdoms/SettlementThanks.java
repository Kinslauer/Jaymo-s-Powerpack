package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A settlement that was saved (Andy's Black Panther pick C6: its village renown; our own code). When a war band
 * ({@link Raids}) falling on a village, fiefdom or kingdom is beaten, everyone who fought it there is thanked:
 * <ul>
 * <li>its people come out cheering (each one near the seat jumps for joy);</li>
 * <li>the one nearest each defender presses supplies on them ({@link #SUPPLIES}), thrown into their hands with a word of thanks;</li>
 * <li>they are the Hero of the Village there for a while (longer and stronger the more raiders they put down);</li>
 * <li>they are remembered: every villager there thinks well of them (a vanilla villager's gossip, an MCA villager's
 * hearts), the settlement's good name for them rises ({@link #REP_SAVED}), and from then on its people now and
 * then greet them in the street as the one who stood with them ({@link #SAVED}).</li>
 * </ul>
 */
public final class SettlementThanks {
	// ===== the knobs ================================================================================================
	/** The people this near the seat cheer and remember; defenders this near it are thanked. */
	public static final double THANKS_RANGE = 64.0, DEFENDER_RANGE = 96.0;
	/** Hero of the Village: how long (ticks: a day), raiders put down for each level more, and the highest level (0-based). */
	public static final int HERO_TICKS = 24000, HERO_PER_FELLED = 2, HERO_MAX = 4;
	/** Remembered: reputation with the settlement, an MCA villager's hearts, a vanilla villager's gossip. */
	public static final int REP_SAVED = 40, HEARTS_SAVED = 10, GOSSIP_SAVED = 25;
	/** Supplies: rolls from {@link #SUPPLIES}, each this many of it at most. */
	public static final int SUPPLY_ROLLS = 4, SUPPLY_MOST = 4;
	/** Remembered greetings: looked for this often (ticks), from someone this near (blocks), at most this often for a player (ticks). */
	public static final int GREET_EVERY = 100, GREET_COOLDOWN = 6000;
	public static final double GREET_NEAR = 5.0, GREET_SEAT = 96.0;
	// ================================================================================================================

	static final Item[] SUPPLIES = {Items.BREAD, Items.BAKED_POTATO, Items.COOKED_MUTTON, Items.COOKED_CHICKEN, Items.APPLE, Items.ARROW, Items.TORCH};

	/** On a player: the settlements (faction id) they helped save, and when. Saved, kept through death. */
	public static final AttachmentType<Map<String, Long>> SAVED = AttachmentRegistry.create(JaymosKingdoms.id("settlements_saved"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());

	/** For each camp at war on a settlement now: who has fought its raiders, and how many each put down. */
	private static final Map<Integer, Map<UUID, Integer>> DEFENDERS = new HashMap<>();
	/** When each player was last greeted. */
	private static final Map<UUID, Long> GREETED = new HashMap<>();

	private SettlementThanks() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof Mob raider && source.getEntity() instanceof ServerPlayer player && Raids.isRaider(raider)) {
				int camp = Raids.campOfRaider(raider);
				if (camp >= 0) {
					DEFENDERS.computeIfAbsent(camp, k -> new HashMap<>()).merge(player.getUUID(), 0, Integer::sum);
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(SettlementThanks::greet);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DEFENDERS.clear();
			GREETED.clear();
		});
	}

	/** From {@link Raids#raiderDied}: {@code player} put down one of {@code camp}'s raiders. */
	static void felled(int camp, ServerPlayer player) {
		DEFENDERS.computeIfAbsent(camp, k -> new HashMap<>()).merge(player.getUUID(), 1, Integer::sum);
	}

	/** From {@link Raids}: {@code camp}'s raid is over (beaten if {@code beaten}): whoever fought it at {@code target} is thanked. */
	static void over(ServerLevel level, int camp, @Nullable Faction target, boolean beaten) {
		Map<UUID, Integer> defenders = DEFENDERS.remove(camp);
		if (beaten && target != null && target.type() != FactionType.BARBARIAN) {
			CrabLegion.victory(level, target, defenders);
		}
		if (!beaten || defenders == null || target == null || target.type() == FactionType.BARBARIAN) {
			return;
		}
		MinecraftServer server = level.getServer();
		Vec3 seat = Vec3.atCenterOf(target.seat());
		List<Villager> people = level.getEntitiesOfClass(Villager.class, new AABB(seat, seat).inflate(THANKS_RANGE),
			v -> v.isAlive() && !v.isBaby() && !Downed.isDowned(v));
		boolean anyone = false;
		for (Map.Entry<UUID, Integer> e : defenders.entrySet()) {
			if (!(server.getPlayerList().getPlayer(e.getKey()) instanceof ServerPlayer player) || player.level() != level
				|| player.position().distanceTo(seat) > DEFENDER_RANGE) {
				continue;
			}
			anyone = true;
			int level0 = Math.min(HERO_MAX, e.getValue() / HERO_PER_FELLED);
			player.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, HERO_TICKS, level0, false, false, true));
			Reputation.change(player, target, REP_SAVED);
			CastleCourts.deed(level, player, target, "raid");
			PlayerStory.add(player, PlayerStory.Kind.RAID, "", target);
			for (Villager v : people) {
				v.getGossips().add(player.getUUID(), GossipType.MAJOR_POSITIVE, GOSSIP_SAVED);
				McaCompat.hearts(v, player, HEARTS_SAVED);
			}
			Map<String, Long> saved = new HashMap<>(player.getAttachedOrElse(SAVED, Map.of()));
			saved.put(Integer.toString(target.id()), level.getGameTime());
			player.setAttached(SAVED, saved);
			Villager giver = nearest(people, player.position());
			if (giver != null) {
				for (int i = 0; i < SUPPLY_ROLLS; i++) {
					Item item = SUPPLIES[level.getRandom().nextInt(SUPPLIES.length)];
					BehaviorUtils.throwItem(giver, new ItemStack(item, 1 + level.getRandom().nextInt(SUPPLY_MOST)), player.position());
				}
				Speech.sayTo(level, giver, player, Component.translatable("speech.jaymoskingdoms.saved.thanks." + level.getRandom().nextInt(3)), Speech.GOLD);
			}
		}
		if (!anyone) {
			return;
		}
		for (Villager v : people) {
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.getX(), v.getY() + v.getBbHeight() + 0.3, v.getZ(), 5, 0.3, 0.2, 0.3, 0.0);
			v.getJumpControl().jump();
		}
		level.playSound(null, target.seat(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.2F, 1.0F);
	}

	private static @Nullable Villager nearest(List<Villager> people, Vec3 to) {
		Villager best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Villager v : people) {
			double d = v.position().distanceToSqr(to);
			if (d < bestDistance) {
				best = v;
				bestDistance = d;
			}
		}
		return best;
	}

	/** Now and then, someone of a settlement a player saved greets them as the one who stood with them. */
	private static void greet(MinecraftServer server) {
		if (server.getTickCount() % GREET_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Map<String, Long> saved = player.getAttached(SAVED);
			long now = player.level().getGameTime();
			if (saved == null || saved.isEmpty() || now - GREETED.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) < GREET_COOLDOWN) {
				continue;
			}
			Set<String> near = new HashSet<>();
			for (Faction f : Factions.all(server)) {
				if (saved.containsKey(Integer.toString(f.id())) && player.position().distanceTo(Vec3.atCenterOf(f.seat())) < GREET_SEAT) {
					near.add(Integer.toString(f.id()));
				}
			}
			if (near.isEmpty() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}
			List<Villager> by = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(GREET_NEAR),
				v -> v.isAlive() && !v.isBaby() && !Downed.isDowned(v) && v.hasLineOfSight(player));
			Villager greeter = nearest(by, player.position());
			if (greeter != null) {
				GREETED.put(player.getUUID(), now);
				Speech.sayTo(level, greeter, player, Component.translatable("speech.jaymoskingdoms.saved.greet." + level.getRandom().nextInt(4)), Speech.GOLD);
			}
		}
	}
}
