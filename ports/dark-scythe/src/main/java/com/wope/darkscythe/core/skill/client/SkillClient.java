package com.wope.darkscythe.core.skill.client;

import com.wope.armorrebalance.core.skill.client.SkillClient.Bodies;
import com.wope.armorrebalance.hero.client.HeroClient;
import com.wope.darkscythe.core.Core;

public final class SkillClient extends com.wope.armorrebalance.core.skill.client.SkillClient {
   public static Bodies bodies = HeroClient.plain();

   public static int left(int skill) {
      return com.wope.armorrebalance.core.skill.client.SkillClient.left(Core.HERO.first() + skill);
   }
}
