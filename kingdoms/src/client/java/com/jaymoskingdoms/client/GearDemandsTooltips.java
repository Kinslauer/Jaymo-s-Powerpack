package com.jaymoskingdoms.client;

import com.jaymoskingdoms.player.gear.GearDemands;
import com.jaymoskingdoms.player.skills.Stats;
import com.jaymoskingdoms.player.gear.WeaponNeeds;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * A weapon's requirements on its tooltip, Elden Ring's way (Andy's answer r-show: "requirement per attribute, red where you fall
 * short, plus the grades"; {@link GearDemands}): what it asks in Might, Finesse and Agility in its own grip, each in red where
 * you fall short, its scaling letters, and what the other grip asks.
 */
final class GearDemandsTooltips {
	private GearDemandsTooltips() {
	}

	static void register() {
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			LocalPlayer me = Minecraft.getInstance().player;
			if (me == null || stack.isEmpty()) {
				return;
			}
			GearDemands.Check check = GearDemands.own(me, stack);
			if (check == null) {
				return;
			}
			if (WeaponNeeds.relic(stack)) {
				lines.add(Component.translatable("tooltip.jaymoskingdoms.gear.relic").withStyle(ChatFormatting.GOLD));
			} else {
				MutableComponent needs = Component.empty();
				for (int i = 0; i < 3; i++) {
					if (i > 0) {
						needs.append(Component.literal("  "));
					}
					int need = check.need()[i];
					boolean short_ = !me.isCreative() && check.have()[i] < need;
					needs.append(GearDemands.statName(WeaponNeeds.ASKED[i]).copy().withStyle(ChatFormatting.GRAY)).append(" ")
						.append(Component.literal(need <= 0 ? "-" : Integer.toString(need)).withStyle(short_ ? ChatFormatting.RED : ChatFormatting.WHITE));
				}
				lines.add(Component.translatable("tooltip.jaymoskingdoms.gear.requires", needs).withStyle(ChatFormatting.GRAY));
			}
			MutableComponent grades = Component.empty();
			boolean any = false;
			for (Stats.Stat stat : WeaponNeeds.ASKED) {
				WeaponNeeds.Grade grade = check.kind().grade(stat);
				if (grade == WeaponNeeds.Grade.NONE) {
					continue;
				}
				if (any) {
					grades.append(Component.literal("  "));
				}
				any = true;
				grades.append(GearDemands.statName(stat).copy().withStyle(ChatFormatting.GRAY)).append(" ")
					.append(Component.literal(grade.letter()).withStyle(ChatFormatting.WHITE));
			}
			if (any) {
				lines.add(Component.translatable("tooltip.jaymoskingdoms.gear.scaling", grades).withStyle(ChatFormatting.GRAY));
			}
			if (WeaponNeeds.relic(stack) || check.kind().ranged() || check.kind() == WeaponNeeds.Kind.THROWN) {
				return;
			}
			int might = check.need()[0];
			if (check.twoHand()) {
				// a great weapon or polearm: what one hand asks
				int one = GearDemands.oneHandMight(stack);
				lines.add(Component.translatable("tooltip.jaymoskingdoms.gear.one_hand", one)
					.withStyle(!me.isCreative() && Stats.value(me, Stats.Stat.MIGHT) < one ? ChatFormatting.DARK_RED : ChatFormatting.DARK_GRAY));
			} else if (might > 0 && check.kind() != WeaponNeeds.Kind.DAGGER && check.kind() != WeaponNeeds.Kind.CLAW
				&& check.kind() != WeaponNeeds.Kind.FIST) {
				// a one-hander: what its Might need comes to with both hands on it
				lines.add(Component.translatable("tooltip.jaymoskingdoms.gear.both_hands", (int) Math.ceil(might / WeaponNeeds.TWO_HAND_MIGHT))
					.withStyle(ChatFormatting.DARK_GRAY));
			}
		});
	}
}
