package com.jaymoskingdoms;

import com.jaymoskingdoms.blossomland.BlossomWilds;
import com.jaymoskingdoms.seas.Mohknee;
import java.util.Comparator;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Those who went (structures-4-mohknee; Andy, 2026-11-26: travellers are seen and heard going to Mohknee and coming back
 * with its special materials as keepsakes, and those who went either tell you gladly or keep it secret).
 * <p>A few of the home continent's villagers made the crossing once, in a blossom trader's wake, and came home: most
 * among a ship's crew, some by the shore, hardly any inland ({@link #went}, the same villagers always). Each brought back
 * one of Mohknee's own things ({@link #keepsake}): iron sand, red ironstone or its iron, a maple or ginkgo seedling, a
 * red spider lily. Asked about the east ("Ask About the East" on the Interact page), half tell it gladly, naming what
 * they keep; the rest say they never went ({@link #secretive}). Their neighbours give them away: now and then a
 * villager's gossip of the east is of someone nearby who went ({@link #gossip}).
 */
public final class MohkneeTravellers {
	/** The Interact action. */
	public static final String ACTION = "ask_east";
	// ================================================================================================================
	// Tuning
	/** One in this many of a ship's crew went, of the shore's villagers, and of inland ones. */
	static final int SAILOR_ONE_IN = 4, SHORE_ONE_IN = 20, INLAND_ONE_IN = 150;
	/** How near the one asked must stand; how far a gossip looks for a neighbour who went. */
	static final double NEAR = 6.0, NEIGHBOURS = 48.0;
	/** Lines: glad tellings, denials, and the neighbours' gossip. */
	static final int GLAD_LINES = 5, SECRET_LINES = 5, GOSSIP_LINES = 5;
	// ================================================================================================================

	private MohkneeTravellers() {
	}

	/** {@code v} is a home-continent villager who made the crossing and came back (the same ones always, by who they are). */
	static boolean went(ServerLevel level, LivingEntity v) {
		if (!(v instanceof Villager) || v.isBaby() || level.dimension() != Level.OVERWORLD || Mohknee.distance(v.getX(), v.getZ()) < Mohknee.edge()) {
			return false;
		}
		int oneIn = Crewmen.tagged(v) ? SAILOR_ONE_IN : Havens.shore(level, v.blockPosition()) ? SHORE_ONE_IN : INLAND_ONE_IN;
		return Math.floorMod(seed(v), oneIn) == 0;
	}

	/** {@code v} keeps the crossing to themselves. */
	static boolean secretive(LivingEntity v) {
		return (seed(v) >>> 7 & 1) == 0;
	}

	/** What {@code v} brought back. */
	static Item keepsake(LivingEntity v) {
		ItemLike[] things = {BlossomSteel.IRON_SAND, RedIronstone.RAW, RedIronstone.INGOT, BlossomWilds.MAPLE_SAPLING, BlossomWilds.GINKGO_SAPLING,
			BlossomWilds.SPIDER_LILY};
		return things[Math.floorMod(seed(v) >>> 9, things.length)].asItem();
	}

	private static Component named(Item item) {
		return new net.minecraft.world.item.ItemStack(item).getHoverName();
	}

	private static int seed(LivingEntity v) {
		return v.getUUID().hashCode() * 0x9E3779B1;
	}

	// ---- asking them -------------------------------------------------------------------------------------------------

	/** {@code v} went, and stands near enough to ask. */
	static boolean offers(ServerPlayer player, LivingEntity v) {
		return v.distanceTo(player) <= NEAR && went(player.level(), v);
	}

	/** {@code player} pressed "Ask About the East": a glad telling of the crossing and the keepsake, or a denial. */
	static void talk(ServerPlayer player, LivingEntity v) {
		if (!offers(player, v)) {
			return;
		}
		ServerLevel level = player.level();
		int n = level.getRandom().nextInt(secretive(v) ? SECRET_LINES : GLAD_LINES);
		Component line = secretive(v) ? Component.translatable("talk.jaymoskingdoms.east.secret." + n)
			: Component.translatable("talk.jaymoskingdoms.east.glad." + n, named(keepsake(v)));
		Speech.tell(level, v, player, line, Speech.WHITE);
	}

	// ---- what the neighbours say ---------------------------------------------------------------------------------------

	/** ({@link MohkneeTalk}) {@code speaker}'s gossip of a neighbour who went and what they brought back, or null if none lives near. */
	static @Nullable Component gossip(ServerLevel level, LivingEntity speaker) {
		Villager neighbour = level.getEntitiesOfClass(Villager.class, speaker.getBoundingBox().inflate(NEIGHBOURS), v -> v != speaker && went(level, v))
			.stream().min(Comparator.comparingDouble(speaker::distanceToSqr)).orElse(null);
		if (neighbour == null) {
			return null;
		}
		return Component.translatable("talk.jaymoskingdoms.gossip.east.went." + level.getRandom().nextInt(GOSSIP_LINES), neighbour.getName(),
			named(keepsake(neighbour)));
	}
}
