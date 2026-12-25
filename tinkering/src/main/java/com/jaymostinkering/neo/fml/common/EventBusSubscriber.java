package com.jaymostinkering.neo.fml.common;

import com.jaymostinkering.neo.api.distmarker.Dist;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a class whose static {@link com.jaymostinkering.neo.bus.SubscribeEvent} methods listen on a bus, as NeoForge's
 * EventBusSubscriber. Fabric has no class scanning, so the mod initializer passes each such class to {@link Subscribers#register}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface EventBusSubscriber {
  String modid() default "";

  Bus bus() default Bus.GAME;

  /** Sides to listen on; empty means both */
  Dist[] value() default {};

  enum Bus { GAME, MOD }
}
