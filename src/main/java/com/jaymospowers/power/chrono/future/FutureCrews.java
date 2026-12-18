package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

/**
 * The crews of Los Perrito's rooftops (Andy, 2026-12-18: "encampments on rooftops ... the intelligent and armed will clash
 * on rooftops"; his picks: three crews of survivors, each with its own trust, and the Frostborn troopers' outposts).
 * <ul>
 * <li>{@link Crew#HOLDOUT}: the holdouts, the city's people who keep their heads down and grow what they can. They only
 * ever defend. Every survivor from before the rooftops is one of them, and the Omens' pilots side with them.</li>
 * <li>{@link Crew#MILITIA}: hard, drilled, well armed; they hunt the raiders and hold the high roofs.</li>
 * <li>{@link Crew#RAIDERS}: scavengers who take what the others grow and store.</li>
 * <li>{@link Crew#TROOPERS}: the Frostborn's outposts, at war with everyone.</li>
 * </ul>
 * <b>Who fights whom</b> ({@link #hostile}): the raiders and both other crews, and the troopers and everyone; the holdouts
 * and the militia leave each other be. <b>Who raids whom</b> ({@link #raids}): the raiders raid the holdouts and the
 * militia, the militia raid the raiders, the troopers raid anyone; the holdouts never raid.
 * <p>
 * <b>Trust</b> is kept per crew: the holdouts' is the old survivors' trust ({@link FutureSurvivors#TRUST}), the others'
 * in {@link #TRUST}. Killing one crew's people where its enemies see it earns with them ({@link #RIVAL_KILL}) and costs
 * with the crew that lost them. At {@link #JOIN} a crew's leader offers you a place, and its armband ({@link #ARMBAND});
 * while you carry one, that crew's enemies take you for theirs.
 */
public final class FutureCrews {
	public enum Crew {
		HOLDOUT("holdout", DyeColor.GREEN, Blocks.BANNER.pick(DyeColor.GREEN), Blocks.WOOL.pick(DyeColor.GREEN), Blocks.CARPET.pick(DyeColor.GREEN)),
		MILITIA("militia", DyeColor.BLUE, Blocks.BANNER.pick(DyeColor.BLUE), Blocks.WOOL.pick(DyeColor.BLUE), Blocks.CARPET.pick(DyeColor.BLUE)),
		RAIDERS("raiders", DyeColor.RED, Blocks.BANNER.pick(DyeColor.RED), Blocks.WOOL.pick(DyeColor.RED), Blocks.CARPET.pick(DyeColor.RED)),
		TROOPERS("troopers", DyeColor.LIGHT_BLUE, Blocks.BANNER.pick(DyeColor.LIGHT_BLUE), Blocks.WOOL.pick(DyeColor.WHITE), Blocks.CARPET.pick(DyeColor.LIGHT_BLUE));

		public final String id;
		public final DyeColor colour;
		public final Block banner, wool, carpet;

		Crew(String id, DyeColor colour, Block banner, Block wool, Block carpet) {
			this.id = id;
			this.colour = colour;
			this.banner = banner;
			this.wool = wool;
			this.carpet = carpet;
		}

		/** The tag on a survivor of this crew (none on a holdout: every survivor from before is one). */
		public String tag() {
			return "jaymospowers_crew_" + this.id;
		}

		/** A crew of survivors (not the troopers), who talk, trade and keep trust. */
		public boolean people() {
			return this != TROOPERS;
		}

		static @Nullable Crew of(String id) {
			for (Crew c : values()) {
				if (c.id.equals(id)) {
					return c;
				}
			}
			return null;
		}
	}

	/** A player's trust with the militia and the raiders (the holdouts' is {@link FutureSurvivors#TRUST}). Kept through death. */
	public static final AttachmentType<Map<String, Integer>> TRUST = AttachmentRegistry.create(JaymosPowers.id("crew_trust"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());
	/** The crew a player has joined. Kept through death. */
	public static final AttachmentType<String> JOINED = AttachmentRegistry.create(JaymosPowers.id("crew_joined"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath());

	/** On an armband: whose it is. */
	static final String ARMBAND = "jaymospowers_crew_armband";
	/** Trust at which a crew's leader offers you a place. */
	static final int JOIN = 36;
	/** What killing one of a crew's enemies' people earns with it, where it sees. */
	static final int RIVAL_KILL = 3;

	private FutureCrews() {
	}

	/** Whether crews {@code a} and {@code b} fight on sight. */
	public static boolean hostile(@Nullable Crew a, @Nullable Crew b) {
		if (a == null || b == null || a == b) {
			return false;
		}
		if (a == Crew.TROOPERS || b == Crew.TROOPERS) {
			return true;
		}
		return a == Crew.RAIDERS || b == Crew.RAIDERS;
	}

	/** Whether crew {@code a} goes raiding crew {@code b}'s roofs. */
	static boolean raids(Crew a, Crew b) {
		return switch (a) {
			case RAIDERS -> b == Crew.HOLDOUT || b == Crew.MILITIA;
			case MILITIA -> b == Crew.RAIDERS;
			case TROOPERS -> b != Crew.TROOPERS;
			case HOLDOUT -> false;
		};
	}

	/** The crew {@code e} fights for: a survivor's (a holdout without a tag), a pilot's (the holdouts'), a trooper's; else null. */
	public static @Nullable Crew of(@Nullable Entity e) {
		if (!(e instanceof LivingEntity)) {
			return null;
		}
		if (FutureTroopers.is(e)) {
			return Crew.TROOPERS;
		}
		if (FutureSurvivors.tagged(e)) {
			for (Crew c : Crew.values()) {
				if (c != Crew.HOLDOUT && e.entityTags().contains(c.tag())) {
					return c;
				}
			}
			return Crew.HOLDOUT;
		}
		return FutureOmenPilots.pilot(e) ? Crew.HOLDOUT : null;
	}

	/** Marks a survivor as one of {@code crew}'s. */
	static void enlist(Entity man, Crew crew) {
		for (Crew c : Crew.values()) {
			man.removeTag(c.tag());
		}
		if (crew != Crew.HOLDOUT) {
			man.addTag(crew.tag());
		}
	}

	// ---------------------------------------------------------------- trust

	/** {@code player}'s trust with {@code crew}. */
	public static int trust(Player player, Crew crew) {
		if (crew == Crew.HOLDOUT) {
			return FutureSurvivors.trust(player);
		}
		Map<String, Integer> all = player.getAttached(TRUST);
		return all == null ? 0 : all.getOrDefault(crew.id, 0);
	}

	/** They trust {@code player}: trade, let them in, give them work. */
	public static boolean trusted(Player player, Crew crew) {
		return crew.people() && trust(player, crew) >= FutureSurvivors.TRUSTED;
	}

	/** {@code player} is {@code crew}'s enemy: marked by them, or carrying the armband of a crew they fight. */
	public static boolean marked(Player player, Crew crew) {
		if (crew == Crew.TROOPERS) {
			// (a Frostborn recruit wears their colours)
			return joined(player) != Crew.TROOPERS;
		}
		if (trust(player, crew) < 0) {
			return true;
		}
		Crew joined = joined(player);
		return joined != null && hostile(joined, crew) && wearing(player, joined);
	}

	/**
	 * Adds {@code change} to {@code player}'s trust with {@code crew}, said through {@code witness} when it crosses a line.
	 * The holdouts' goes through {@link FutureSurvivors#earn} as it always has.
	 */
	static void earn(ServerLevel level, ServerPlayer player, Crew crew, int change, @Nullable LivingEntity witness) {
		if (!crew.people() || change == 0) {
			return;
		}
		if (crew == Crew.HOLDOUT || MawHoldouts.in(level)) {
			FutureSurvivors.earn(level, player, change, witness);
			return;
		}
		Map<String, Integer> all = new HashMap<>(player.getAttachedOrElse(TRUST, Map.of()));
		int before = all.getOrDefault(crew.id, 0);
		int after = Mth.clamp(before + change, FutureSurvivors.FLOOR, FutureSurvivors.TRUSTED * 4);
		all.put(crew.id, after);
		player.setAttached(TRUST, all);
		if (crew == joined(player) && after < FutureSurvivors.TRUSTED) {
			// fallen out with your own: they take the armband's place back
			leave(player);
		}
		if (witness == null) {
			return;
		}
		if (before < FutureSurvivors.TRUSTED && after >= FutureSurvivors.TRUSTED) {
			FutureSurvivors.say(level, player, witness, "trusted");
		} else if (before >= 0 && after < 0) {
			FutureSurvivors.say(level, player, witness, "marked");
		}
	}

	// ---------------------------------------------------------------- joining

	/** The crew {@code player} has joined, or null. */
	public static @Nullable Crew joined(Player player) {
		String id = player.getAttached(JOINED);
		return id == null ? null : Crew.of(id);
	}

	/** Whether {@code player} may be offered a place with {@code crew}. */
	static boolean mayJoin(Player player, Crew crew) {
		return crew.people() && joined(player) != crew && trust(player, crew) >= JOIN;
	}

	/** {@code player} joins {@code crew} (leaving any other) and is handed its armband. */
	static void join(ServerPlayer player, Crew crew) {
		player.setAttached(JOINED, crew.id);
		ItemStack band = armband(crew);
		if (!player.getInventory().add(band)) {
			player.drop(band, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		for (Crew rival : Crew.values()) {
			if (hostile(rival, crew) && rival.people()) {
				// their enemies hear of it soon enough
				earn(player.level(), player, rival, -FutureSurvivors.TRUSTED, null);
			}
		}
	}

	/** {@code player} is no longer one of their crew. */
	static void leave(Player player) {
		player.removeAttached(JOINED);
	}

	/** An armband of {@code crew}'s colour. */
	static ItemStack armband(Crew crew) {
		ItemStack band = new ItemStack(FutureItems.ARMBAND);
		band.set(DataComponents.DYED_COLOR, new DyedItemColor(crew.colour.getTextureDiffuseColor()));
		net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA, band, tag -> tag.putString(ARMBAND, crew.id));
		band.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymospowers.crew_armband." + crew.id));
		return band;
	}

	/** The crew of an armband, or null. */
	static @Nullable Crew bandOf(ItemStack stack) {
		if (!stack.is(FutureItems.ARMBAND)) {
			return null;
		}
		net.minecraft.world.item.component.CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? null : Crew.of(data.copyTag().getStringOr(ARMBAND, ""));
	}

	/** {@code player} carries {@code crew}'s armband (anywhere about them). */
	static boolean wearing(Player player, Crew crew) {
		for (ItemStack s : player.getInventory()) {
			if (bandOf(s) == crew) {
				return true;
			}
		}
		return false;
	}
}
