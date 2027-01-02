package com.wope.armorrebalance.core.skill;

import com.wope.armorrebalance.core.Core;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

public final class Skill {
   public final String id;
   public final int wait;
   final Skill.Does does;
   private Skill.Use use = Skill.Use.PRESS;
   private int pieces;
   private int charges = 1;
   private int cost;
   private int full = 20;
   private int delay;
   private int again;
   private int second = -1;
   private double far = 24.0;
   private double wide = 3.0;
   private boolean ultimate;
   private boolean still;
   Skills.Page page;

   public Skill(String id, double seconds, Skill.Does does) {
      this.id = id;
      this.wait = (int)Math.round(seconds * 20.0);
      this.does = does;
   }

   public Skill pieces(int n) {
      this.pieces = n;
      return this;
   }

   public Skill charges(int n) {
      this.charges = n;
      return this;
   }

   public Skill costs(int n) {
      this.cost = n;
      return this;
   }

   public Skill hold(double seconds) {
      this.use = Skill.Use.HOLD;
      this.full = (int)Math.round(seconds * 20.0);
      return this;
   }

   public Skill place(double far, double wide) {
      this.use = Skill.Use.PLACE;
      this.far = far;
      this.wide = wide;
      return this;
   }

   public Skill far(double blocks) {
      this.far = blocks;
      return this;
   }

   public Skill delay(int ticks) {
      this.delay = ticks;
      return this;
   }

   public Skill again(double seconds, int act) {
      this.again = (int)Math.round(seconds * 20.0);
      this.second = act;
      return this;
   }

   public Skill ultimate() {
      this.ultimate = true;
      return this;
   }

   public Skill grounded() {
      this.still = true;
      return this;
   }

   public Skill.Use use() {
      return this.use;
   }

   public int pieces() {
      return this.pieces;
   }

   public int charges() {
      return this.charges;
   }

   public int cost() {
      return this.cost;
   }

   public int full() {
      return this.full;
   }

   public int delay() {
      return this.delay;
   }

   public int again() {
      return this.again;
   }

   int second() {
      return this.second;
   }

   public double far() {
      return this.far;
   }

   public double wide() {
      return this.wide;
   }

   public boolean isUltimate() {
      return this.ultimate;
   }

   public boolean isGrounded() {
      return this.still;
   }

   public Skills.Page page() {
      return this.page;
   }

   private Identifier name() {
      return this.id.indexOf(58) < 0 ? Core.rl(this.id) : Identifier.parse(this.id);
   }

   public Identifier icon() {
      Identifier n = this.name();
      return Identifier.fromNamespaceAndPath(n.getNamespace(), "textures/gui/skill/" + n.getPath() + ".png");
   }

   public MutableComponent title() {
      Identifier n = this.name();
      return Component.translatable("skill." + n.getNamespace() + "." + n.getPath());
   }

   public MutableComponent about() {
      Identifier n = this.name();
      return Component.translatable("skill." + n.getNamespace() + "." + n.getPath() + ".about");
   }

   @FunctionalInterface
   public interface Does {
      boolean cast(Cast var1);
   }

   public static enum Use {
      PRESS,
      HOLD,
      PLACE;
   }
}
