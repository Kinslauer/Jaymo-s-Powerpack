package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import org.jspecify.annotations.Nullable;

/**
 * TaCZ's bullet out of our musket (bayonet ones too), flintlock pistol or blunderbuss, made into a real {@link LeadShot}
 * as it leaves the barrel ({@code TaczLeadShotMixin}): the line, the pace and the blow are TaCZ's (its spread, the falloff
 * over distance, whatever is fitted to the gun). Nothing of TaCZ is compiled against.
 */
public final class TaczLead {
	private static boolean looked;
	private static @Nullable Method gunId, damageAt;
	private static @Nullable Field headshot, armourIgnored, knockback;

	private TaczLead() {
	}

	/** What {@code name} (a gun of our gunpack's) fires, or null if its shot isn't TaCZ's to make lead of. */
	static LeadShot.@Nullable Kind kind(String name) {
		if (name.equals("musket") || name.startsWith("musket_bayonet_")) {
			return LeadShot.Kind.BALL;
		}
		return switch (name) {
			case "flintlock_pistol" -> LeadShot.Kind.PISTOL;
			case "blunderbuss" -> LeadShot.Kind.PELLET;
			default -> null;
		};
	}

	/** What should go into the world for {@code bullet}, which TaCZ is about to put there: our lead for an old gun's, else itself. */
	public static Entity of(Entity bullet) {
		if (!(bullet instanceof Projectile round) || !(bullet.level() instanceof ServerLevel level) || !(round.getOwner() instanceof LivingEntity shooter)
			|| !find(bullet.getClass())) {
			return bullet;
		}
		try {
			if (!(gunId.invoke(bullet) instanceof Identifier gun) || !JaymosPowers.MOD_ID.equals(gun.getNamespace())) {
				return bullet;
			}
			LeadShot.Kind kind = kind(gun.getPath());
			if (kind == null) {
				return bullet;
			}
			float head = headshot.getFloat(bullet), ignored = armourIgnored.getFloat(bullet), shove = knockback.getFloat(bullet);
			return LeadShot.of(level, shooter, kind, bullet.position(), bullet.getDeltaMovement(), at -> damage(bullet, at)).biting(head, ignored, shove);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't make lead of TaCZ's bullet, so it flies as TaCZ's: {}", e.toString());
			return bullet;
		}
	}

	private static double damage(Entity bullet, net.minecraft.world.phys.Vec3 at) {
		try {
			return damageAt.invoke(bullet, at) instanceof Float blow ? blow : 0.0;
		} catch (ReflectiveOperationException e) {
			JaymosPowers.LOGGER.warn("Couldn't ask TaCZ how hard its bullet hits: {}", e.toString());
			return 0.0;
		}
	}

	/** Finds what we ask of TaCZ's bullet ({@code type} is its class); false if this TaCZ hasn't got it. */
	private static boolean find(Class<?> type) {
		if (!looked) {
			looked = true;
			try {
				Class<?> bullet = Class.forName("com.tacz.guns.entity.EntityKineticBullet");
				Method id = bullet.getMethod("getGunId"), blow = bullet.getMethod("getDamage", net.minecraft.world.phys.Vec3.class);
				headshot = field(bullet, "headShot");
				armourIgnored = field(bullet, "armorIgnore");
				knockback = field(bullet, "knockback");
				damageAt = blow;
				gunId = id;
			} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
				JaymosPowers.LOGGER.warn("Couldn't find TaCZ's bullet ({}): the old guns' shots stay TaCZ's", e.toString());
			}
		}
		return gunId != null && gunId.getDeclaringClass().isAssignableFrom(type);
	}

	private static Field field(Class<?> of, String name) throws ReflectiveOperationException {
		Field field = of.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}
}
