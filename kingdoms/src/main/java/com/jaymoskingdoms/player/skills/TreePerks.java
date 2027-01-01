package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.SorcererElements;
import com.jaymoskingdoms.WildShapes;
import com.jaymoskingdoms.world.hunters.HunterWays;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * The class trees' own perks at work (docs/ClassTrees-Plan.md): each class's are in a file of their own, registered here,
 * and what they do to a blow is asked here once ({@link #dealt}, from the hurt mixin).
 */
public final class TreePerks {
	private TreePerks() {
	}

	public static void register() {
		Sigils.register();
		SorcererElements.register();
		ClassForks.register();
		Workshop.register();
		TinkerPerks.register();
		Discipline.register();
		Fury.register();
		com.jaymoskingdoms.equestrian.Horsemanship.register();
		KiArts.register();
		OathGifts.register();
		Litany.register();
		WildShapes.register();
		PactArts.register();
		RogueExtras.register();
		WarExtras.register();
		FaithExtras.register();
		ArcaneExtras.register();
		HolyUpgrades.register();
		HunterWays.register();
		WayOfForce.register();
		ForceSkills.register();
		// rpg-classes-6: the grave knight
		GraveKnight.register();
		GraveSkills.register();
		// RPG classes patch 5: the Ranger's archer crossroads (its skills register from it)
		ArcherWays.register();
		RangedArts.register();
		ClassFeatures.register();
	}

	/** What the trees' perks do to a blow on {@code target}: after the class perks, before the heritages. */
	public static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (amount <= 0.0F) {
			return amount;
		}
		float dealt = TinkerPerks.dealt(target, source, Workshop.dealt(target, source, ClassForks.dealt(target, source, amount)));
		dealt = OathGifts.dealt(target, source, KiArts.dealt(target, source, Fury.dealt(target, source, Discipline.dealt(target, source, dealt))));
		dealt = PactArts.dealt(target, source, WildShapes.dealt(target, source, Litany.dealt(target, source, dealt)));
		dealt = ArcaneExtras.dealt(target, source, FaithExtras.dealt(target, source, RogueExtras.dealt(target, source, dealt)));
		// (class trees: Protective Banner, Serenity, Pain Suppression)
		dealt = HolyUpgrades.dealt(target, source, dealt);
		dealt = HunterWays.dealt(target, source, dealt);
		dealt = WayOfForce.dealt(target, source, dealt);
		// rpg-classes-6: the grave knight's taunt and bone guard
		dealt = GraveSkills.dealt(target, source, dealt);
		// RPG classes patch 5: chills, Shatter and Point Blank
		dealt = ArcherWays.dealt(target, source, dealt);
		dealt = RangedArts.dealt(target, source, dealt);
		dealt = ClassFeatures.dealt(target, source, dealt);
		return com.jaymoskingdoms.equestrian.Horsemanship.dealt(target, source, dealt);
	}
}
