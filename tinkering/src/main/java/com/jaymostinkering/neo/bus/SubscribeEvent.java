package com.jaymostinkering.neo.bus;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a static listener method found by {@link IEventBus#register(Class)}, as NeoForge's SubscribeEvent */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface SubscribeEvent {
  EventPriority priority() default EventPriority.NORMAL;

  boolean receiveCanceled() default false;
}
