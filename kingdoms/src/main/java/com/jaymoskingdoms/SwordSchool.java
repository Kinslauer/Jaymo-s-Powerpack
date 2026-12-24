package com.jaymoskingdoms;

import com.jaymoskingdoms.forms.Duels;
import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

/**
 * Mohknee's sword school (Silveran666's build), by Andy's pick of 2026-12-24: "three masters, each harder than the last; beat all
 * three in fair duels and the last gives you their own blade". A duel is the ordinary fair kind ({@link Duels}): nobody dies of
 * it, and whoever is beaten may ask again once they are whole. A master won't cross blades with one who hasn't bested the one
 * before. {@value #STUDENTS} students live there too. How far each player has come is kept on them, a school at a time
 * ({@link #BESTED}).
 */
final class SwordSchool implements FarSites.Keeper {
	static final String NAME = "sword_school";
	static final int MASTERS = 3, STUDENTS = 4;
	/** Each master's health, blow, and time between blows (ticks). */
	static final double[] HEALTH = {60.0, 100.0, 160.0};
	static final float[] HARM = {4.0F, 6.5F, 9.0F};
	static final int[] PACE = {25, 20, 16};
	private static final String MASTER = "sword_master", STUDENT = "sword_student", BLADE = "executioner";
	private static final int LINES = 3;

	/** On a player: how many of the masters of each school they have bested, in turn. */
	static final AttachmentType<Map<String, Integer>> BESTED = AttachmentRegistry.create(JaymosKingdoms.id("sword_school"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());

	static void register() {
		FarSites.keep(NAME, new SwordSchool());
		FarFolk.role(MASTER, SwordSchool::master);
		FarFolk.role(STUDENT, (level, p, who, role) -> FarFolk.say(level, who, p, "school.student", LINES * 2));
	}

	@Override
	public FarSites.Site settle(ServerLevel level, StructureStart start, String key, FarSites.Site site) {
		List<BlockPos> beds = FarSites.beds(level, site, site.middle());
		for (int i = 0; i < MASTERS + STUDENTS; i++) {
			Villager v = FarSites.lodge(level, beds, i, site.middle(), i < MASTERS ? MASTER + "|" + i : STUDENT, null, i % 2 == 1);
			if (v == null) {
				continue;
			}
			if (i < MASTERS) {
				arm(v, i);
			} else {
				hold(v, new ItemStack(Items.WOODEN_SWORD));
			}
		}
		return site;
	}

	/** {@code v} is the {@code rank}th master. */
	static void arm(Villager v, int rank) {
		AttributeInstance health = v.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(HEALTH[rank]);
			v.setHealth(v.getMaxHealth());
		}
		hold(v, new ItemStack(katana(rank == MASTERS - 1 ? "netherite" : rank == 1 ? "diamond" : "iron")));
	}

	private static void hold(Villager v, ItemStack stack) {
		v.setItemSlot(EquipmentSlot.MAINHAND, stack);
		v.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
	}

	/** A katana of {@code metal} where the pack has them, or a sword. */
	static Item katana(String metal) {
		return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("weaponmod", "katana." + metal))
			.orElse(metal.equals("netherite") ? Items.NETHERITE_SWORD : metal.equals("diamond") ? Items.DIAMOND_SWORD : Items.IRON_SWORD);
	}

	static int bested(ServerPlayer p, String school) {
		return p.getAttachedOrElse(BESTED, Map.of()).getOrDefault(school, 0);
	}

	private static void master(ServerLevel level, ServerPlayer p, Villager who, String role) {
		Map.Entry<String, FarSites.Site> school = FarSites.at(level.getServer(), who, NAME);
		if (school == null) {
			return;
		}
		int rank = FarFolk.part(role), had = bested(p, school.getKey());
		if (had < rank) {
			FarFolk.say(level, who, p, "school.not_yet", LINES);
			return;
		}
		String line = had > rank ? "school.again." : "school.master" + rank + ".";
		FarFolk.ask(p, who, Component.translatable("talk.jaymoskingdoms." + line + level.getRandom().nextInt(LINES)),
			List.of(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.school.duel"), q -> duel(level, q, who, rank, school.getKey()))));
	}

	/** {@code p} and the {@code rank}th master of {@code school} cross blades; false if either is in no state to. */
	static boolean duel(ServerLevel level, ServerPlayer p, Villager who, int rank, String school) {
		boolean begun = Duels.bout(level, p, who, HARM[rank], PACE[rank], outcome -> ended(level, p, who, rank, school, outcome));
		if (!begun) {
			FarFolk.say(level, who, p, "school.hurt", LINES);
		}
		return begun;
	}

	static void ended(ServerLevel level, ServerPlayer p, Villager who, int rank, String school, Duels.Outcome outcome) {
		// (nothing is owed from one bout to the next)
		if (who.isAlive() && outcome != Duels.Outcome.OFF) {
			who.setHealth(who.getMaxHealth());
		}
		if (outcome != Duels.Outcome.WON || bested(p, school) != rank) {
			return;
		}
		Map<String, Integer> next = new HashMap<>(p.getAttachedOrElse(BESTED, Map.of()));
		next.put(school, rank + 1);
		p.setAttached(BESTED, Map.copyOf(next));
		if (rank < MASTERS - 1) {
			FarFolk.say(level, who, p, "school.bested", LINES);
			return;
		}
		FarFolk.say(level, who, p, "school.blade", LINES);
		ItemStack blade = blade(level, who);
		String name = blade.getHoverName().getString();
		Money.give(p, blade);
		Post.report(p.getUUID(), Component.translatable("message.jaymoskingdoms.school.blade", who.getDisplayName(), name).withStyle(ChatFormatting.GOLD));
	}

	/** The last master's own: a royal relic, the best katana there is. */
	static ItemStack blade(ServerLevel level, @Nullable Villager giver) {
		ItemStack made = Relics.make(level, BLADE + "@" + BuiltInRegistries.ITEM.getKey(katana("netherite")) + "@royal", giver == null ? "" : giver.getName().getString());
		return made.isEmpty() ? new ItemStack(katana("netherite")) : made;
	}
}
